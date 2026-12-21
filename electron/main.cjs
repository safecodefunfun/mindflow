'use strict'

/**
 * MindFlow 桌面版主进程。
 *
 * 应用本身是一个纯前端 SPA（构建产物在 dist/），桌面端做三件事：
 * 1. 起一个只监听 127.0.0.1 的本地服务，提供静态文件、/file-api 文件服务、/model-proxy 模型代理；
 * 2. 用 BrowserWindow 打开这个本地地址，保持与浏览器一致的绝对路径与同源行为；
 * 3. 上传的文件落到用户数据目录，不写进安装目录，也不需要外部服务器。
 */

const http = require('node:http')
const https = require('node:https')
const fs = require('node:fs')
const path = require('node:path')
const { app, BrowserWindow, Menu, dialog, shell } = require('electron')

const APP_ID = 'com.mindflow.desktop'

/**
 * 固定端口。页面 origin 决定 localStorage / IndexedDB 的分区：
 * 端口一变就是另一个 origin，等于换了一份空数据，历史资料看起来「消失」。
 * 所以这里不再用 listen(0) 随机端口；端口被占用时宁可报错也不静默更换。
 */
const PREFERRED_PORT = Number(process.env.MINDFLOW_PORT) || 54044
const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.map': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
  '.gif': 'image/gif',
  '.ico': 'image/x-icon',
  '.woff': 'font/woff',
  '.woff2': 'font/woff2',
  '.ttf': 'font/ttf',
  '.wasm': 'application/wasm',
  '.pdf': 'application/pdf',
  '.txt': 'text/plain; charset=utf-8',
  '.md': 'text/markdown; charset=utf-8',
}

let mainWindow = null
let appUrl = ''
/** bridge.cjs 由 scripts/build-electron.mjs 生成，启动本地服务时载入 */
let bridge = null

app.setAppUserModelId(APP_ID)

const singleInstance = app.requestSingleInstanceLock()
if (!singleInstance) {
  app.quit()
} else {
  app.on('second-instance', () => {
    if (!mainWindow) return
    if (mainWindow.isMinimized()) mainWindow.restore()
    mainWindow.focus()
  })

  app
    .whenReady()
    .then(start)
    .catch((error) => {
      dialog.showErrorBox('MindFlow 启动失败', error instanceof Error ? error.message : String(error))
      app.quit()
    })
}

async function start() {
  Menu.setApplicationMenu(null)
  // 上传文件放在用户数据目录：卸载 / 升级应用不会丢文件，也不会写安装目录
  process.env.FILE_STORAGE_DIR = path.join(app.getPath('userData'), 'files')
  // 用户认证数据同样放在用户数据目录
  process.env.USERS_DIR = path.join(app.getPath('userData'), 'users')

  const server = await startLocalServer()
  const address = server.address()
  const port = typeof address === 'object' && address ? address.port : 0
  appUrl = `http://127.0.0.1:${port}/`

  createWindow()

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow()
  })
  app.on('window-all-closed', () => app.quit())
  app.on('before-quit', () => {
    server.close()
  })
}

/** 本地服务：静态资源 + 文件服务 + 模型代理，三者同源，前端无需任何改动 */
async function startLocalServer() {
  bridge = require('./bridge.cjs')
  const distDir = path.join(app.getAppPath(), 'dist')
  if (!fs.existsSync(path.join(distDir, 'index.html'))) {
    throw new Error(`未找到前端构建产物：${distDir}\n请先执行 npm run build:app`)
  }

  const proxyTargets = new Map()
  for (const preset of bridge.PROVIDER_PRESETS) {
    if (!preset.proxyPrefix || !preset.directBaseUrl) continue
    proxyTargets.set(preset.proxyPrefix, new URL(preset.directBaseUrl).origin)
  }

  const server = http.createServer((req, res) => {
    let url
    try {
      url = new URL(req.url || '/', 'http://localhost')
    } catch {
      res.statusCode = 400
      res.end()
      return
    }

    if (url.pathname.startsWith('/file-api')) {
      void bridge.fileServiceHandler(req, res, () => sendJson(res, 404, { error: 'Not Found' }))
      return
    }

    if (url.pathname.startsWith('/auth-api')) {
      void bridge.authServiceHandler(req, res, () => sendJson(res, 404, { error: 'Not Found' }))
      return
    }

    if (url.pathname.startsWith('/model-proxy')) {
      handleModelProxy(req, res, proxyTargets, url.pathname)
      return
    }

    void serveStatic(req, res, url, distDir)
  })

  await listenOnPort(server, PREFERRED_PORT)
  return server
}

/**
 * 绑定固定端口：先等一小会儿再重试，覆盖上一次进程刚退出的情况；
 * 仍然被占用时把原因说清楚，避免用户以为数据丢了。
 */
async function listenOnPort(server, port) {
  const attempts = 3
  for (let attempt = 1; attempt <= attempts; attempt += 1) {
    try {
      await listenOnce(server, port)
      return
    } catch (error) {
      if (!error || error.code !== 'EADDRINUSE') throw error
      if (attempt === attempts) {
        throw new Error(
          `本地端口 127.0.0.1:${port} 被其他程序占用。MindFlow 的页面与知识库数据绑定在这个端口对应的 origin 上，` +
            '换端口将读不到已有数据，因此不会自动更换。请关闭占用该端口的程序后重启应用。',
        )
      }
      await new Promise((resolve) => setTimeout(resolve, 800))
    }
  }
}

function listenOnce(server, port) {
  return new Promise((resolve, reject) => {
    const onError = (error) => {
      server.removeListener('listening', onListening)
      reject(error)
    }
    const onListening = () => {
      server.removeListener('error', onError)
      resolve()
    }
    server.once('error', onError)
    server.once('listening', onListening)
    server.listen(port, '127.0.0.1')
  })
}

function sendJson(res, status, body) {
  res.statusCode = status
  res.setHeader('Content-Type', 'application/json; charset=utf-8')
  res.end(JSON.stringify(body))
}

function findProxyTarget(prefixes, pathname) {
  for (const [prefix, origin] of prefixes) {
    if (pathname === prefix || pathname.startsWith(`${prefix}/`)) return { prefix, origin }
  }
  return null
}

/**
 * 模型代理：只转发 src/lib/model-providers.ts 里登记的服务商前缀，
 * 未登记的 /model-proxy 路径直接 404，避免桌面端变成任意地址的转发器。
 */
function handleModelProxy(req, res, proxyTargets, pathname) {
  const target = findProxyTarget(proxyTargets, pathname)

  if (!target) {
    sendJson(res, 404, {
      error: {
        message: '未登记的服务商代理前缀，桌面端不会转发到任意地址。',
      },
    })
    return
  }

  const origin = new URL(target.origin)
  const upstreamPath = (req.url || '/').slice(target.prefix.length) || '/'
  const upstreamHeaders = { ...req.headers, host: origin.host }
  delete upstreamHeaders.origin
  delete upstreamHeaders.referer
  delete upstreamHeaders.connection

  const client = origin.protocol === 'http:' ? http : https
  const agent = origin.protocol === 'https:' ? bridge.upstreamAgentFor(origin.origin) : undefined
  let upstreamFinished = false

  const fail = (error) => {
    upstreamFinished = true
    if (res.headersSent) {
      res.destroy()
      return
    }
    sendJson(res, 502, bridge.proxyFailureBody(error, origin.origin))
  }

  const upstream = client.request(
    {
      protocol: origin.protocol,
      hostname: origin.hostname,
      port: origin.port || (origin.protocol === 'http:' ? 80 : 443),
      method: req.method,
      path: upstreamPath,
      headers: upstreamHeaders,
      agent,
    },
    (upstreamRes) => {
      const responseHeaders = { ...upstreamRes.headers }
      delete responseHeaders.connection
      delete responseHeaders['transfer-encoding']
      res.writeHead(upstreamRes.statusCode || 502, responseHeaders)
      upstreamRes.pipe(res)
      upstreamRes.on('end', () => {
        upstreamFinished = true
      })
      upstreamRes.on('error', () => {
        upstreamFinished = true
        res.destroy()
      })
    },
  )

  upstream.on('error', fail)

  // 只监听响应侧的断开：req 的 close 在请求体读完后就会触发，
  // 用它销毁上游会让每个请求刚发出就被自己掐断（socket hang up → 必然 502）。
  res.on('close', () => {
    if (!res.writableEnded && !upstreamFinished) upstream.destroy()
  })

  req.pipe(upstream)
}

async function serveStatic(req, res, url, root) {
  if (req.method !== 'GET' && req.method !== 'HEAD') {
    res.statusCode = 405
    res.end()
    return
  }

  let relative
  try {
    relative = decodeURIComponent(url.pathname).replace(/^\/+/, '')
  } catch {
    res.statusCode = 400
    res.end()
    return
  }

  let filePath = path.join(root, relative)
  if (path.relative(root, filePath).startsWith('..')) {
    res.statusCode = 403
    res.end()
    return
  }

  let stat = await statOf(filePath)
  if (stat && stat.isDirectory()) {
    filePath = path.join(filePath, 'index.html')
    stat = await statOf(filePath)
  }

  if (!stat) {
    const acceptsHtml = (req.headers.accept || '').includes('text/html')
    const fallback = path.join(root, 'index.html')
    if (acceptsHtml && (await statOf(fallback))) {
      filePath = fallback
      stat = await statOf(fallback)
    } else {
      res.statusCode = 404
      res.end('Not Found')
      return
    }
  }

  if (!stat) {
    res.statusCode = 404
    res.end('Not Found')
    return
  }

  const size = stat.size
  res.setHeader('Content-Type', MIME_TYPES[path.extname(filePath).toLowerCase()] || 'application/octet-stream')
  res.setHeader('Accept-Ranges', 'bytes')
  res.setHeader('Cache-Control', filePath.endsWith('index.html') ? 'no-cache' : 'public, max-age=31536000, immutable')

  const range = String(req.headers.range || '').trim()
  const match = range ? /^bytes=(\d*)-(\d*)$/.exec(range) : null
  if (match && (match[1] || match[2])) {
    let start = match[1] ? Number(match[1]) : size - Number(match[2])
    let end = match[2] ? Number(match[2]) : size - 1
    if (Number.isNaN(start) || start < 0) start = 0
    if (Number.isNaN(end) || end >= size) end = size - 1
    if (start > end || start >= size) {
      res.statusCode = 416
      res.setHeader('Content-Range', `bytes */${size}`)
      res.end()
      return
    }
    res.statusCode = 206
    res.setHeader('Content-Range', `bytes ${start}-${end}/${size}`)
    res.setHeader('Content-Length', String(end - start + 1))
    if (req.method === 'HEAD') {
      res.end()
      return
    }
    fs.createReadStream(filePath, { start, end }).pipe(res)
    return
  }

  res.statusCode = 200
  res.setHeader('Content-Length', String(size))
  if (req.method === 'HEAD') {
    res.end()
    return
  }
  fs.createReadStream(filePath).pipe(res)
}

async function statOf(filePath) {
  try {
    return await fs.promises.stat(filePath)
  } catch {
    return null
  }
}

function createWindow() {
  const iconPath = path.join(__dirname, 'icon.png')
  mainWindow = new BrowserWindow({
    width: 1440,
    height: 920,
    minWidth: 1024,
    minHeight: 680,
    title: 'MindFlow',
    backgroundColor: '#ffffff',
    show: false,
    autoHideMenuBar: true,
    icon: fs.existsSync(iconPath) ? iconPath : undefined,
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      spellcheck: false,
    },
  })

  mainWindow.once('ready-to-show', () => mainWindow.show())
  mainWindow.on('closed', () => {
    mainWindow = null
  })

  // 站外链接交给系统浏览器，应用内只保留本地页面
  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:/i.test(url)) void shell.openExternal(url)
    return { action: 'deny' }
  })
  mainWindow.webContents.on('will-navigate', (event, url) => {
    if (!url.startsWith(appUrl)) {
      event.preventDefault()
      if (/^https?:/i.test(url)) void shell.openExternal(url)
    }
  })
  mainWindow.webContents.on('before-input-event', (event, input) => {
    if (input.type !== 'keyDown' || !mainWindow) return
    const key = (input.key || '').toLowerCase()
    if (input.key === 'F12' || (input.control && input.shift && key === 'i')) {
      mainWindow.webContents.toggleDevTools()
      event.preventDefault()
    }
  })

  void mainWindow.loadURL(appUrl)
}
