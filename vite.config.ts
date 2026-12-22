import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import type { ProxyOptions } from 'vite'
import type { Plugin } from 'vite'
import { PROVIDER_PRESETS, proxyTargetOf } from './src/lib/model-providers.ts'
import { upstreamAgentFor } from './server/upstream-proxy.ts'
import { fileServiceHandler } from './server/file-service.ts'
import { authServiceHandler } from './server/auth-service.ts'
import { mcpSnapshotHandler } from './server/mcp-snapshot.ts'
import { syncServiceHandler } from './server/sync-service.ts'

/**
 * 开发环境的同源模型代理：
 * 浏览器请求 /model-proxy/deepseek/v1/chat/completions
 *   → Vite dev server 转发到 https://api.deepseek.com/v1/chat/completions
 * 这样页面不需要跨域，也不需要额外启动代理进程。
 *
 * 只转发 src/lib/model-providers.ts 里登记的服务商前缀（白名单），
 * 未登记的路径不会被转发，避免 dev server 变成任意地址的开放代理。
 *
 * 受限网络下由 server/upstream-proxy.ts 统一决定是否经 HTTPS_PROXY 出网，
 * 并保证本机 / 内网地址直连；这里只读取地址，不打印任何请求头或 key。
 */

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
    agent: upstreamAgentFor(target),
    rewrite: (path: string) => (path.startsWith(prefix) ? path.slice(prefix.length) : path),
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

/** 账户认证：开发 / 预览环境同源挂载，生产由 `npm run storage` 提供同样接口 */
const authServicePlugin = (): Plugin => ({
  name: 'mindflow-auth-service',
  configureServer(server) {
    server.middlewares.use((req, res, next) => {
      void authServiceHandler(req, res, next)
    })
  },
  configurePreviewServer(server) {
    server.middlewares.use((req, res, next) => {
      void authServiceHandler(req, res, next)
    })
  },
})

/** 服务器同步：开发 / 预览环境同源挂载，生产由 `npm run storage` 提供同样接口 */
const syncServicePlugin = (): Plugin => ({
  name: 'mindflow-sync-service',
  configureServer(server) {
    server.middlewares.use((req, res, next) => {
      void syncServiceHandler(req, res, next)
    })
  },
  configurePreviewServer(server) {
    server.middlewares.use((req, res, next) => {
      void syncServiceHandler(req, res, next)
    })
  },
})

export default defineConfig({
  plugins: [
    react(),
    modelProxyMiddleware(),
    authServicePlugin(),
    fileServicePlugin(),
    mcpSnapshotPlugin(),
    syncServicePlugin(),
  ],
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
