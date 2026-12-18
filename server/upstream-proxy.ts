import { HttpsProxyAgent } from 'https-proxy-agent'

/**
 * 模型请求的出口规则：Vite 开发服务器与 Electron 桌面端共用一份实现。
 *
 * - 只有配置了 HTTPS_PROXY（或 https_proxy）才走代理，否则全部直连；
 * - NO_PROXY（或 no_proxy）支持 `*`、域名后缀（`example.com`、`.example.com`、`*.example.com`）与 `host:port`；
 * - 本机、内网网段与内网短主机名始终直连，避免把 127.0.0.1 的本地服务绕进代理；
 * - 连接失败统一返回带 target / code 的诊断体，便于区分「没网」「代理挂了」「服务商拒绝」。
 */

const PRIVATE_HOST =
  /^(localhost|127(?:\.\d{1,3}){3}|0\.0\.0\.0|::1|10(?:\.\d{1,3}){3}|192\.168(?:\.\d{1,3}){2}|169\.254(?:\.\d{1,3}){2}|172\.(?:1[6-9]|2\d|3[01])(?:\.\d{1,3}){2})$/i

function envValue(...names: string[]): string {
  for (const name of names) {
    const value = process.env[name]
    if (typeof value === 'string' && value.trim()) return value.trim()
  }
  return ''
}

/** 当前生效的出口代理地址，未配置时为空串 */
export function upstreamProxyUrl(): string {
  return envValue('HTTPS_PROXY', 'https_proxy')
}

/** NO_PROXY 规则列表，已转小写 */
export function noProxyList(): string[] {
  return envValue('NO_PROXY', 'no_proxy')
    .split(',')
    .map((item) => item.trim().toLowerCase())
    .filter(Boolean)
}

function matchesNoProxy(hostname: string, pattern: string): boolean {
  if (pattern === '*') return true
  const cleaned = pattern
    .replace(/^https?:\/\//, '')
    .replace(/\/.*$/, '')
    .replace(/:\d+$/, '')
  if (!cleaned) return false
  if (cleaned === hostname) return true
  const bare = cleaned.replace(/^\*?\./, '')
  return bare !== '' && (hostname === bare || hostname.endsWith(`.${bare}`))
}

/** 该主机是否应绕过代理：本机、内网、内网短主机名与 NO_PROXY 命中 */
export function shouldBypassProxy(hostname: string, patterns: string[] = noProxyList()): boolean {
  const host = hostname.trim().toLowerCase().replace(/^\[|\]$/g, '')
  if (!host) return true
  if (PRIVATE_HOST.test(host)) return true
  if (host.endsWith('.local')) return true
  // 不带点的主机名只可能是内网机器
  if (!host.includes('.')) return true
  return patterns.some((pattern) => matchesNoProxy(host, pattern))
}

const agentCache = new Map<string, HttpsProxyAgent<string>>()

/**
 * 目标地址对应的代理 agent：https 目标 + 已配置代理 + 未被 NO_PROXY 命中才返回，
 * 其余情况返回 undefined，让 Node 直接连接。
 */
export function upstreamAgentFor(target: string | URL): HttpsProxyAgent<string> | undefined {
  let url: URL
  try {
    url = typeof target === 'string' ? new URL(target) : target
  } catch {
    return undefined
  }
  if (url.protocol !== 'https:') return undefined
  if (shouldBypassProxy(url.hostname)) return undefined

  const proxyUrl = upstreamProxyUrl()
  if (!proxyUrl) return undefined

  const cached = agentCache.get(proxyUrl)
  if (cached) return cached
  const agent = new HttpsProxyAgent(proxyUrl, { keepAlive: true })
  agentCache.set(proxyUrl, agent)
  return agent
}

export interface UpstreamFailureBody {
  error: {
    message: string
    code: string
    target: string
    proxy: 'direct' | 'upstream'
  }
}

/** 统一的 502 诊断体：把目标地址、底层错误码与实际出口写清楚 */
export function proxyFailureBody(error: unknown, target: string): UpstreamFailureBody {
  const rawCode = (error as { code?: unknown } | null)?.code
  const code = typeof rawCode === 'string' && rawCode ? rawCode : 'UNKNOWN'
  const detail = error instanceof Error ? error.message : String(error)

  let exit: 'direct' | 'upstream' = 'direct'
  try {
    const host = new URL(target).hostname
    exit = upstreamProxyUrl() && !shouldBypassProxy(host) ? 'upstream' : 'direct'
  } catch {
    exit = 'direct'
  }

  const exitLabel = exit === 'upstream' ? '经 HTTPS_PROXY' : '直连'
  return {
    error: {
      message: `模型服务连接失败（${code}）：${detail}；目标 ${target}，出口${exitLabel}`,
      code,
      target,
      proxy: exit,
    },
  }
}
