import { createReadStream, createWriteStream, promises as fs } from 'node:fs'
import { randomBytes } from 'node:crypto'
import path from 'node:path'
import type { IncomingMessage, ServerResponse } from 'node:http'
import { resolveAuth, resolveToken, type AuthIdentity } from './auth-service.ts'

/**
 * 极简文件服务：上传 / 读取 / 删除
 *
 * 前端所有上传文件（PDF、图片、Word…）都先存到这里，再按 URL 展示。
 * - 开发环境：由 Vite 中间件直接挂载（见 vite.config.ts），无需额外进程
 * - 线上环境：npm run storage 单独启动，再用反向代理把 /file-api 指过来
 *
 * 文件落在 FILE_STORAGE_DIR（默认 ./storage/files）：
 *   账户用户：users/<userId>/<id>（原始字节）+ users/<userId>/<id>.json（元信息）
 *   旧版共享：仅旧版 SYNC_TOKEN 上传的文件留在根目录，路径不变
 *   <id>       原始字节
 *   <id>.json  元信息（原名、类型、大小、上传时间）
 *
 * 带 Bearer 会话令牌的上传按用户隔离；下载 /files/<userId>/<key> 只允许
 * 本人令牌访问，旧版根路径文件保持无鉴权可读，避免破坏已有笔记里的链接。
 */

export const FILE_API_PREFIX = '/file-api/files'

const STORAGE_ROOT = path.resolve(process.env.FILE_STORAGE_DIR ?? 'storage/files')
const LEGACY_TOKEN = (process.env.SYNC_TOKEN ?? '').trim()
/**
 * 桌面端本地文件服务专用：没有账户体系（USERS_DIR 里没有用户），
 * 允许匿名上传并把文件归到固定的本地身份目录下，否则桌面端离线时
 * 上传永远 401「上传文件需要先登录账户」。只有 Electron 启动本地服务时
 * 才设置这个开关，部署到服务器时保持关闭。
 */
const ALLOW_ANONYMOUS = (process.env.FILE_SERVICE_ALLOW_ANONYMOUS ?? '') === '1'
const LOCAL_IDENTITY: AuthIdentity = { userId: 'local', username: '本地' }
const MAX_UPLOAD_BYTES = 200 * 1024 * 1024
const KEY_PATTERN = /^[a-z0-9]{8,40}$/

interface FileMeta {
  key: string
  name: string
  type: string
  size: number
  createdAt: number
}

type Next = (error?: unknown) => void

function sendJson(res: ServerResponse, status: number, body: unknown) {
  res.statusCode = status
  res.setHeader('Content-Type', 'application/json; charset=utf-8')
  res.end(JSON.stringify(body))
}

async function readMeta(key: string, dir: string = STORAGE_ROOT): Promise<FileMeta | null> {
  try {
    const raw = await fs.readFile(path.join(dir, `${key}.json`), 'utf8')
    return JSON.parse(raw) as FileMeta
  } catch {
    return null
  }
}

function headerText(value: string | string[] | undefined): string {
  if (Array.isArray(value)) return value[0] ?? ''
  return value ?? ''
}

/** 解析请求身份：账户会话优先，其次旧版 SYNC_TOKEN，最后未认证 */
async function identityOf(req: IncomingMessage): Promise<AuthIdentity | 'legacy' | null> {
  const session = await resolveAuth(req)
  if (session) return session
  if (!LEGACY_TOKEN) return null
  const auth = headerText(req.headers.authorization).trim()
  if (/^Bearer\s+/i.test(auth) && auth.replace(/^Bearer\s+/i, '').trim() === LEGACY_TOKEN) return 'legacy'
  if (headerText(req.headers['x-sync-token']).trim() === LEGACY_TOKEN) return 'legacy'
  if (ALLOW_ANONYMOUS) return LOCAL_IDENTITY
  return null
}

async function handleUpload(
  req: IncomingMessage,
  res: ServerResponse,
  identity: AuthIdentity | 'legacy' | null,
) {
  if (!identity) {
    sendJson(res, 401, { error: '上传文件需要先登录账户' })
    return
  }
  const rawName = headerText(req.headers['x-file-name'])
  let name = '未命名文件'
  if (rawName) {
    try {
      name = decodeURIComponent(rawName)
    } catch {
      name = rawName
    }
  }
  const type = headerText(req.headers['content-type']) || 'application/octet-stream'
  const key = `${Date.now().toString(36)}${randomBytes(8).toString('hex')}`
  const dir = identity === 'legacy' ? STORAGE_ROOT : path.join(STORAGE_ROOT, 'users', identity.userId)
  await fs.mkdir(dir, { recursive: true })
  const target = path.join(dir, key)
  const temp = `${target}.part`
  const stream = createWriteStream(temp)
  let size = 0
  let overflow = false

  try {
    await new Promise<void>((resolve, reject) => {
      req.on('data', (chunk: Buffer) => {
        size += chunk.length
        if (size > MAX_UPLOAD_BYTES) {
          overflow = true
          req.destroy()
          reject(new Error('文件超过 200MB 上限'))
          return
        }
        if (!stream.write(chunk)) {
          req.pause()
          stream.once('drain', () => req.resume())
        }
      })
      req.on('end', () => {
        stream.end(() => resolve())
      })
      req.on('error', reject)
      stream.on('error', reject)
    })
    await fs.rename(temp, target)
    const meta: FileMeta = { key, name, type, size, createdAt: Date.now() }
    await fs.writeFile(`${target}.json`, JSON.stringify(meta))
    const url = identity === 'legacy'
      ? `${FILE_API_PREFIX}/${key}`
      : `${FILE_API_PREFIX}/users/${identity.userId}/${key}`
    sendJson(res, 200, { ...meta, url })
  } catch (error) {
    stream.destroy()
    await fs.rm(temp, { force: true })
    sendJson(res, overflow ? 413 : 500, {
      error: error instanceof Error ? error.message : '上传失败',
    })
  }
}

async function handleDownload(
  req: IncomingMessage,
  res: ServerResponse,
  rest: string,
  identity: AuthIdentity | 'legacy' | null,
  tokenQuery: string,
) {
  // 预览场景（img/video 标签）无法带 Authorization 头，允许 ?token= 传入会话令牌
  let sessionUser: AuthIdentity | null = identity === null || identity === 'legacy' ? null : identity
  if (!sessionUser && tokenQuery) sessionUser = await resolveToken(tokenQuery)
  // /files/users/<userId>/<key>：账户用户文件，只允许本人令牌访问
  const scoped =
    sessionUser && rest.startsWith('users/') ? rest.slice('users/'.length).split('/') : null
  if (scoped) {
    if (scoped.length !== 2 || scoped[0] !== sessionUser?.userId || !KEY_PATTERN.test(scoped[1])) {
      sendJson(res, 404, { error: '文件不存在' })
      return
    }
    downloadFrom(req, res, path.join(STORAGE_ROOT, 'users', scoped[0], scoped[1]), scoped[1])
    return
  }
  // 旧版根路径文件：只允许纯 key（不允许含 / 的路径），保持已有笔记里的链接可用
  if (rest.includes('/')) {
    sendJson(res, 404, { error: '文件不存在' })
    return
  }
  // 已登录用户：先找自己目录下的同名文件，再回退旧版根目录（兼容迁移期链接）
  if (sessionUser) {
    const own = path.join(STORAGE_ROOT, 'users', sessionUser.userId, rest)
    if (await fileExists(own)) {
      downloadFrom(req, res, own, rest)
      return
    }
  }
  downloadFrom(req, res, path.join(STORAGE_ROOT, rest), rest)
}

async function fileExists(filePath: string): Promise<boolean> {
  try {
    await fs.stat(filePath)
    return true
  } catch {
    return false
  }
}

function downloadFrom(req: IncomingMessage, res: ServerResponse, filePath: string, key: string) {
  void (async () => {
    let size: number
    try {
      size = (await fs.stat(filePath)).size
    } catch {
      sendJson(res, 404, { error: '文件不存在' })
      return
    }
    const meta = await readMeta(key, path.dirname(filePath))
    res.setHeader('Content-Type', meta?.type || 'application/octet-stream')
    res.setHeader('Accept-Ranges', 'bytes')
    res.setHeader('Cache-Control', 'private, max-age=86400')
    res.setHeader(
      'Content-Disposition',
      `inline; filename*=UTF-8''${encodeURIComponent(meta?.name ?? key)}`,
    )

    const range = headerText(req.headers.range).trim()
    const match = range ? /^bytes=(\d*)-(\d*)$/.exec(range) : null
    if (match) {
      let start = match[1] ? Number(match[1]) : Number.NaN
      let end = match[2] ? Number(match[2]) : Number.NaN
      if (!Number.isNaN(start) || !Number.isNaN(end)) {
        if (Number.isNaN(start)) {
          start = Math.max(size - end, 0)
          end = size - 1
        } else if (Number.isNaN(end) || end >= size) {
          end = size - 1
        }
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
        createReadStream(filePath, { start, end }).pipe(res)
        return
      }
    }

    res.statusCode = 200
    res.setHeader('Content-Length', String(size))
    if (req.method === 'HEAD') {
      res.end()
      return
    }
    createReadStream(filePath).pipe(res)
  })().catch(() => sendJson(res, 500, { error: '文件服务内部错误' }))
}

async function handleDelete(res: ServerResponse, rest: string, identity: AuthIdentity | 'legacy' | null) {
  if (!identity) {
    sendJson(res, 401, { error: '删除文件需要先登录账户' })
    return
  }
  // /files/users/<userId>/<key>：只允许本人删除自己的文件
  const sessionUser: AuthIdentity | null = identity === 'legacy' ? null : identity
  const scoped =
    sessionUser && rest.startsWith('users/') ? rest.slice('users/'.length).split('/') : null
  const key = scoped ? scoped[1] ?? '' : rest
  if (scoped) {
    if (scoped.length !== 2 || scoped[0] !== sessionUser?.userId || !KEY_PATTERN.test(scoped[1] ?? '')) {
      sendJson(res, 404, { error: '文件不存在' })
      return
    }
  } else if (rest.includes('/')) {
    sendJson(res, 404, { error: '文件不存在' })
    return
  }
  const dir = identity === 'legacy' ? STORAGE_ROOT : path.join(STORAGE_ROOT, 'users', identity.userId)
  await fs.rm(path.join(dir, key), { force: true })
  await fs.rm(path.join(dir, `${key}.json`), { force: true })
  res.statusCode = 204
  res.end()
}

/** 同时兼容 Vite 中间件与独立 http 服务 */
export async function fileServiceHandler(
  req: IncomingMessage,
  res: ServerResponse,
  next: Next,
): Promise<void> {
  const url = new URL(req.url ?? '/', 'http://localhost')
  if (!url.pathname.startsWith(FILE_API_PREFIX)) {
    next()
    return
  }

  res.setHeader('Access-Control-Allow-Origin', '*')
  res.setHeader('Access-Control-Allow-Methods', 'GET, HEAD, POST, DELETE, OPTIONS')
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, X-File-Name, Range')
  res.setHeader('Access-Control-Expose-Headers', 'Content-Range, Accept-Ranges, Content-Length')

  if (req.method === 'OPTIONS') {
    res.statusCode = 204
    res.end()
    return
  }

  const rest = url.pathname.slice(FILE_API_PREFIX.length).replace(/^\//, '')
  // 账户文件路径 /files/<userId>/<key>，旧版为 /files/<key>（userId 是 UUID）
  const scopedPattern = /^users\/[0-9a-fA-F-]{36}\/[a-z0-9]{8,40}$/
  try {
    const identity = await identityOf(req)
    if (req.method === 'POST' && !rest) {
      await handleUpload(req, res, identity)
      return
    }
    if ((req.method === 'GET' || req.method === 'HEAD') && (KEY_PATTERN.test(rest) || scopedPattern.test(rest))) {
      await handleDownload(req, res, rest, identity, url.searchParams.get('token') ?? '')
      return
    }
    if (req.method === 'DELETE' && (KEY_PATTERN.test(rest) || scopedPattern.test(rest))) {
      await handleDelete(res, rest, identity)
      return
    }
    sendJson(res, 404, { error: '接口不存在' })
  } catch (error) {
    console.error('文件服务异常', error)
    sendJson(res, 500, { error: '文件服务内部错误' })
  }
}
