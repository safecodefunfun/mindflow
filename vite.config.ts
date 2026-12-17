import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import type { ProxyOptions } from 'vite'
import type { Plugin } from 'vite'
import { HttpsProxyAgent } from 'https-proxy-agent'
import { PROVIDER_PRESETS, proxyTargetOf } from './src/lib/model-providers.ts'
import { fileServiceHandler } from './server/file-service.ts'
import { mcpSnapshotHandler } from './server/mcp-snapshot.ts'

/**
 * 开发环境的同源模型代理：
 * 浏览器请求 /model-proxy/deepseek/v1/chat/completions
 *   → Vite dev server 转发到 https://api.deepseek.com/v1/chat/completions
 * 这样页面不需要跨域，也不需要额外启动代理进程。
 *
 * 只转发 src/lib/model-providers.ts 里登记的服务商前缀（白名单），
 * 未登记的路径不会被转发，避免 dev server 变成任意地址的开放代理。
 *
 * 部分受限网络需要通过环境变量 HTTPS_PROXY 出网；这里只读取地址，不打印任何请求头或 key。
 * 本机 / 内网地址与 NO_PROXY 命中的目标不会走出口代理（否则会被代理侧拒绝成 502）。
 */
const upstreamProxy = process.env.HTTPS_PROXY || process.env.https_proxy
const proxyAgent = upstreamProxy ? new HttpsProxyAgent(upstreamProxy) : undefined

/** 本机 / 内网地址：这些目标不能塞进公网出口代理，否则会被代理侧拒绝（403 / 502） */
const LOOPBACK_OR_PRIVATE =
  /^(localhost|0\.0\.0\.0|::1|\[::1\])$|^127\.|^10\.|^192\.168\.|^172\.(1[6-9]|2\d|3[01])\.|^169\.254\./

/** NO_PROXY / no_proxy：支持 *、主机名、.域名 与 host:port */
const noProxyRules = (process.env.NO_PROXY || process.env.no_proxy || '')
  .split(',')
  .map((rule) => rule.trim().toLowerCase())
  .filter(Boolean)

function matchesNoProxy(hostname: string, port: string): boolean {
  return noProxyRules.some((rule) => {
    if (rule === '*') return true
    let ruleHost = rule
    let rulePort = ''
    const sep = rule.lastIndexOf(':')
    if (sep > 0 && !rule.includes(']')) {
      const tail = rule.slice(sep + 1)
      if (/^\d+$/.test(tail)) {
        ruleHost = rule.slice(0, sep)
        rulePort = tail
      }
    }
    if (rulePort && rulePort !== port) return false
    const name = ruleHost.replace(/^\[|\]$/g, '').replace(/^\*?\./, '')
    if (!name) return false
    return hostname === name || hostname.endsWith(`.${name}`)
  })
}

/**
 * 单个上游该不该经 HTTPS_PROXY：本机、内网与 NO_PROXY 命中一律直连。
 * 之前所有上游都无条件走出口代理，agent 环境变量指向不可用的代理时，
 * 每个服务商都会在 Vite 里变成 502；本地 mock 也会被代理拒绝。
 */
function agentFor(target: string) {
  if (!proxyAgent) return undefined
  const origin = new URL(target)
  const hostname = origin.hostname.toLowerCase()
  const port = origin.port || (origin.protocol === 'http:' ? '80' : '443')
  if (LOOPBACK_OR_PRIVATE.test(hostname) || matchesNoProxy(hostname, port)) return undefined
  return proxyAgent
}

/**
 * 上游连接失败时回可诊断的 JSON：Vite 默认只回空 body 的 502，
 * 前端只能提示「代理不可达」，无法区分 DNS、出口代理拒绝或端口不通。
 */
function proxyErrorReporter(target: string): ProxyOptions['configure'] {
  return (proxy) => {
    proxy.on('error', (error, _req, res) => {
      const origin = new URL(target)
      const code = (error as NodeJS.ErrnoException).code ?? 'PROXY_ERROR'
      console.error(`[model-proxy] 连接 ${origin.host} 失败：${code} ${error.message}`)
      if (!('writeHead' in res) || res.headersSent || res.writableEnded) return
      res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' })
      res.end(
        JSON.stringify({
          error: {
            source: 'mindflow-model-proxy',
            target: origin.host,
            code,
            message: `同源代理无法连接 ${origin.host}：${error.message}`,
          },
        }),
      )
    })
  }
}

/** 白名单前缀，用于拦截未登记的 /model-proxy 路径 */
const allowedProxyPrefixes = PROVIDER_PRESETS.map((preset) => preset.proxyPrefix).filter(Boolean)

/**
 * 同源代理中间件：
 * - 未登记的服务商前缀直接 404，避免 dev server 被当成任意地址的开放代理
 * - 已登记的请求删掉本地 Origin / Referer，再交给代理转发
 */
const modelProxyMiddleware = (): Plugin => {
  const middleware = (
    req: { url?: string; headers: Record<string, string | string[] | undefined> },
    res: {
      statusCode: number
      setHeader: (key: string, value: string) => void
      end: (body?: string) => void
    },
    next: () => void,
  ) => {
    const url = req.url ?? ''
    if (!url.startsWith('/model-proxy')) {
      next()
      return
    }
    const matched = allowedProxyPrefixes.some(
      (prefix) => url === prefix || url.startsWith(`${prefix}/`),
    )
    if (!matched) {
      res.statusCode = 404
      res.setHeader('Content-Type', 'application/json; charset=utf-8')
      res.end(
        JSON.stringify({
          error: {
            message:
              '未登记的服务商代理前缀，开发服务器不会转发到任意地址。请在 src/lib/model-providers.ts 中登记服务商。',
          },
        }),
      )
      return
    }
    delete req.headers.origin
    delete req.headers.referer
    next()
  }
  return {
    name: 'model-proxy-guard',
    configureServer(server) {
      server.middlewares.use(middleware)
    },
    configurePreviewServer(server) {
      server.middlewares.use(middleware)
    },
  }
}

/**
 * 开发 / 预览环境直接挂载文件服务：和页面同源，上传与 PDF 内嵌预览都不需要处理跨域。
 * 线上部署时改由 `npm run storage` 提供同样的 /file-api 接口。
 */
const fileServicePlugin = (): Plugin => ({
  name: 'mindflow-file-service',
  configureServer(server) {
    server.middlewares.use((req, res, next) => {
      void fileServiceHandler(req, res, next)
    })
  },
  configurePreviewServer(server) {
    server.middlewares.use((req, res, next) => {
      void fileServiceHandler(req, res, next)
    })
  },
})

/** 按预设生成白名单代理：/model-proxy/<id> → 对应服务商的接口路径 */
const modelProxy: Record<string, ProxyOptions> = {}
for (const preset of PROVIDER_PRESETS) {
  if (!preset.proxyPrefix) continue
  const prefix = preset.proxyPrefix
  const target = proxyTargetOf(preset)
  modelProxy[prefix] = {
    target,
    changeOrigin: true,
    secure: true,
    ws: false,
    agent: agentFor(target),
    rewrite: (path: string) => (path.startsWith(prefix) ? path.slice(prefix.length) : path),
    configure: proxyErrorReporter(target),
  }
}

// https://vite.dev/config/
/** MCP 快照服务：开发 / 预览环境同源挂载，前端导出与 MCP 进程共用同一份快照 */
const mcpSnapshotPlugin = (): Plugin => ({
  name: 'mindflow-mcp-snapshot',
  configureServer(server) {
    server.middlewares.use((req, res, next) => {
      void mcpSnapshotHandler(req, res, next)
    })
  },
  configurePreviewServer(server) {
    server.middlewares.use((req, res, next) => {
      void mcpSnapshotHandler(req, res, next)
    })
  },
})

export default defineConfig({
  plugins: [react(), modelProxyMiddleware(), fileServicePlugin(), mcpSnapshotPlugin()],
  server: {
    host: '0.0.0.0',
    port: 5173,
    strictPort: true,
    // 允许云端预览域名通过反向代理访问（否则非 localhost 的 Host 会被 403）
    allowedHosts: true,
    proxy: modelProxy,
  },
  preview: {
    host: '0.0.0.0',
    port: 4173,
    strictPort: true,
    allowedHosts: true,
    proxy: modelProxy,
  },
})
