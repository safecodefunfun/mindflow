import { HttpsProxyAgent } from 'https-proxy-agent'

/**
 * 模型上游出口规则：Vite 开发 / 预览服务器（vite.config.ts）与 Electron 桌面端
 * （electron/main.cjs 经由 bridge.cjs）共用同一套判断，避免两端行为不一致。
 *
 * - 受限网络通过 HTTPS_PROXY / https_proxy 出网；这里只读地址，不打印请求头或 key
 * - 本机 / 内网地址与 NO_PROXY 命中的目标一律直连：把 127.0.0.1 的 mock 或内网网关
 *   塞进公网出口代理会被代理侧拒绝（403 / 502），表现为「所有服务商都 502」
 */

/** 本机 / 内网地址：这些目标不能塞进公网出口代理 */
const LOOPBACK_OR_PRIVATE =
  /^(localhost|0\.0\.0\.0|::1|\[::1\])$|^127\.|^10\.|^192\.168\.|^172\.(1[6-9]|2\d|3[01])\.|^169\.254\./

const upstreamProxy = process.env.HTTPS_PROXY || process.env.https_proxy || ''
const proxyAgent = upstreamProxy ? new HttpsProxyAgent(upstreamProxy) : undefined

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

/** 该上游是否应绕过 HTTPS_PROXY 直连 */
export function shouldBypassUpstreamProxy(target: string | URL): boolean {
  const origin = typeof target === 'string' ? new URL(target) : target
  const hostname = origin.hostname.toLowerCase()
  const port = origin.port || (origin.protocol === 'http:' ? '80' : '443')
  return LOOPBACK_OR_PRIVATE.test(hostname) || matchesNoProxy(hostname, port)
}

/**
 * 上游请求该用的 agent：没配 HTTPS_PROXY、目标是 http、或目标应直连时返回 undefined。
 * 目前内置服务商都是 https，http 上游（本地 mock、内网网关）始终直连。
 */
export function upstreamAgentFor(target: string | URL): HttpsProxyAgent<string> | undefined {
  if (!proxyAgent) return undefined
  const origin = typeof target === 'string' ? new URL(target) : target
  if (origin.protocol !== 'https:') return undefined
  return shouldBypassUpstreamProxy(origin) ? undefined : proxyAgent
}

export interface ModelProxyFailure {
  error: {
    /** 前端据此识别「请求没到达服务商」，与 key / 模型名无关 */
    source: 'mindflow-model-proxy'
    target: string
    code: string
    message: string
  }
}

/** 上游连接失败时统一的 502 诊断体（Vite 代理与桌面端代理都用它） */
export function modelProxyFailureBody(target: string, error: unknown): ModelProxyFailure {
  const code =
    error && typeof error === 'object' && 'code' in error && typeof error.code === 'string'
      ? error.code
      : 'PROXY_ERROR'
  const detail = error instanceof Error ? error.message : String(error)
  return {
    error: {
      source: 'mindflow-model-proxy',
      target,
      code,
      message: `同源代理无法连接 ${target}：${detail}`,
    },
  }
}
