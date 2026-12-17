/**
 * OpenAI 兼容接口客户端（多服务商）。
 * - 内置服务商预设见 model-providers.ts，开发环境走 Vite 同源代理，避免浏览器跨域
 * - API key 按服务商分别保存在浏览器本地，不写入源码、不上传到其他服务
 */

import { baseUrlOf, isProviderId, presetOf, providerFromBaseUrl } from './model-providers'
import type { ProviderId } from './model-providers'

export interface ModelSettings {
  provider: ProviderId
  baseUrl: string
  apiKey: string
  model: string
}

export type ModelErrorKind =
  | 'config'
  | 'auth'
  | 'rate'
  | 'model'
  | 'cors'
  | 'timeout'
  | 'http'
  | 'network'
  | 'abort'
  | 'empty'

export class ModelError extends Error {
  kind: ModelErrorKind
  status?: number

  constructor(kind: ModelErrorKind, message: string, status?: number) {
    super(message)
    this.name = 'ModelError'
    this.kind = kind
    this.status = status
  }
}

/** 界面偏好（服务商、各服务商上次用的模型、自定义地址） */
const SETTINGS_KEY = 'mindflow.model.v1'
/** 各服务商的 API key，按服务商 id 分开保存 */
const KEYS_KEY = 'mindflow.model.keys.v1'

interface StoredSettings {
  provider?: unknown
  model?: unknown
  models?: unknown
  customBaseUrl?: unknown
  /** 旧版字段：单一接口地址 */
  baseUrl?: unknown
  /** 旧版字段：明文 key，迁移到 KEYS_KEY 后不再写入 */
  apiKey?: unknown
}

function textOf(value: unknown): string {
  return typeof value === 'string' ? value : ''
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === 'object' && !Array.isArray(value)
}

function readStored(): StoredSettings {
  try {
    const raw = localStorage.getItem(SETTINGS_KEY)
    if (!raw) return {}
    const parsed = JSON.parse(raw) as unknown
    return isRecord(parsed) ? (parsed as StoredSettings) : {}
  } catch {
    return {}
  }
}

function storedModels(stored = readStored()): Record<string, string> {
  if (!isRecord(stored.models)) return {}
  const result: Record<string, string> = {}
  for (const [key, value] of Object.entries(stored.models)) {
    if (typeof value === 'string') result[key] = value
  }
  return result
}

/** 读取全部服务商的 key（仅本机 localStorage） */
export function loadApiKeys(): Record<string, string> {
  try {
    const raw = localStorage.getItem(KEYS_KEY)
    if (!raw) return {}
    const parsed = JSON.parse(raw) as unknown
    if (!isRecord(parsed)) return {}
    const result: Record<string, string> = {}
    for (const [key, value] of Object.entries(parsed)) {
      if (typeof value === 'string') result[key] = value
    }
    return result
  } catch {
    return {}
  }
}

function writeApiKeys(keys: Record<string, string>): void {
  localStorage.setItem(KEYS_KEY, JSON.stringify(keys))
}

export function loadApiKey(provider: ProviderId): string {
  return loadApiKeys()[provider] ?? ''
}

export function saveApiKey(provider: ProviderId, apiKey: string): void {
  const keys = loadApiKeys()
  const trimmed = apiKey.trim()
  if (trimmed) keys[provider] = trimmed
  else delete keys[provider]
  writeApiKeys(keys)
}

/** 默认进入的服务商：热门预设里的第一个 */
export const DEFAULT_PROVIDER: ProviderId = 'deepseek'

export const DEFAULT_MODEL_SETTINGS: ModelSettings = {
  provider: DEFAULT_PROVIDER,
  baseUrl: baseUrlOf(presetOf(DEFAULT_PROVIDER)),
  apiKey: '',
  model: presetOf(DEFAULT_PROVIDER).defaultModel,
}

/** 读取当前生效的模型配置；旧版单地址 / 单 key 配置会迁移到对应服务商 */
export function loadModelSettings(): ModelSettings {
  const stored = readStored()
  const legacyBaseUrl = textOf(stored.baseUrl).trim()
  const provider: ProviderId = isProviderId(stored.provider)
    ? stored.provider
    : (providerFromBaseUrl(legacyBaseUrl) ?? DEFAULT_PROVIDER)
  const preset = presetOf(provider)

  const keys = loadApiKeys()
  const legacyKey = textOf(stored.apiKey).trim()
  if (legacyKey && !keys[provider]) {
    keys[provider] = legacyKey
    writeApiKeys(keys)
  }

  const models = storedModels(stored)
  const model =
    models[provider]?.trim() || textOf(stored.model).trim() || preset.defaultModel
  const customBaseUrl =
    textOf(stored.customBaseUrl).trim() || (provider === 'custom' ? legacyBaseUrl : '')

  return {
    provider,
    baseUrl: provider === 'custom' ? customBaseUrl : baseUrlOf(preset),
    apiKey: keys[provider] ?? '',
    model,
  }
}

/** 某个服务商的默认草稿：地址取预设，模型取上次使用或预设默认，key 自动回填 */
export function settingsForProvider(provider: ProviderId): ModelSettings {
  const preset = presetOf(provider)
  const stored = readStored()
  const models = storedModels(stored)
  const customBaseUrl = textOf(stored.customBaseUrl).trim()
  return {
    provider,
    baseUrl: provider === 'custom' ? customBaseUrl : baseUrlOf(preset),
    apiKey: loadApiKey(provider),
    model: models[provider]?.trim() || preset.defaultModel,
  }
}

export function saveModelSettings(settings: ModelSettings): void {
  const provider = isProviderId(settings.provider) ? settings.provider : 'custom'
  const stored = readStored()
  const models = storedModels(stored)
  models[provider] = settings.model.trim()
  const next = {
    provider,
    models,
    customBaseUrl:
      provider === 'custom'
        ? settings.baseUrl.trim()
        : textOf(stored.customBaseUrl).trim(),
    updatedAt: Date.now(),
  }
  localStorage.setItem(SETTINGS_KEY, JSON.stringify(next))
  saveApiKey(provider, settings.apiKey)
}

export function hasModelSettings(settings = loadModelSettings()): boolean {
  return Boolean(settings.baseUrl.trim() && settings.model.trim() && settings.apiKey.trim())
}

/** 紧凑的模型描述，例如「DeepSeek · deepseek-chat」 */
export function describeModel(settings: ModelSettings): string {
  const vendor = presetOf(settings.provider).vendor
  return `${vendor} · ${settings.model.trim() || '未选择模型'}`
}

/** 允许填写 base（…/v1）或完整接口地址（…/chat/completions） */
export function endpointOf(baseUrl: string): string {
  const value = baseUrl.trim().replace(/\/+$/, '')
  if (!value) return ''
  if (/\/chat\/completions$/i.test(value)) return value
  return `${value}/chat/completions`
}

interface ChatMessage {
  role: 'system' | 'user' | 'assistant'
  content: string
}

function headersOf(settings: ModelSettings): Record<string, string> {
  const headers: Record<string, string> = { 'Content-Type': 'application/json' }
  if (settings.apiKey.trim()) headers.Authorization = `Bearer ${settings.apiKey.trim()}`
  return headers
}

function errorDetail(body: string): string {
  const text = body.trim()
  if (!text) return '无响应内容'
  try {
    const parsed = JSON.parse(text) as { error?: { message?: string }; message?: string }
    return parsed.error?.message ?? parsed.message ?? text.slice(0, 200)
  } catch {
    return text.slice(0, 200)
  }
}

interface ProxyFailure {
  target: string
  code: string
}

/** 同源代理（vite.config.ts）连不上上游时会回一份带 source 标记的诊断信息 */
function proxyFailureOf(body: string): ProxyFailure | null {
  const text = body.trim()
  if (!text) return null
  try {
    const parsed = JSON.parse(text) as {
      error?: { source?: unknown; target?: unknown; code?: unknown }
    }
    const error = parsed.error
    if (!error || error.source !== 'mindflow-model-proxy') return null
    return {
      target: textOf(error.target) || '上游接口',
      code: textOf(error.code) || 'PROXY_ERROR',
    }
  } catch {
    return null
  }
}

/** 服务商的错误文本里是否在说「模型不存在 / 不支持」 */
function looksLikeModelIssue(detail: string): boolean {
  if (/模型/.test(detail) && /(不存在|未开通|不支持|无可用)/.test(detail)) return true
  if (/无可用渠道/.test(detail)) return true
  if (!/model/i.test(detail)) return false
  return /(not[\s_-]*(found|exist|supported|available)|does[\s_-]*not[\s_-]*exist|invalid[\s_-]*model|unsupported[\s_-]*model|no[\s_-]*such[\s_-]*model|unknown[\s_-]*model)/i.test(
    detail,
  )
}

function providerNote(settings: ModelSettings): string {
  return `服务商：${presetOf(settings.provider).label}，模型：${settings.model || '（未填写）'}`
}

function httpError(status: number, body: string, settings: ModelSettings): ModelError {
  const detail = errorDetail(body)
  const model = settings.model.trim() || '（未填写模型）'
  if (status === 401 || status === 403) {
    return new ModelError(
      'auth',
      `鉴权失败（${status}）：key 无效、已过期，或没有该模型的权限。${providerNote(settings)}。${detail}`,
      status,
    )
  }
  if (status === 402) {
    return new ModelError('rate', `账户额度或余额不足（402）：${detail}`, status)
  }
  if (status === 429) {
    return new ModelError('rate', `请求被限流（429）：调用过于频繁或额度不足，请稍后重试。${detail}`, status)
  }
  if (status === 404) {
    if (looksLikeModelIssue(detail)) {
      return new ModelError(
        'model',
        `模型不存在（404）：${presetOf(settings.provider).label} 没有模型「${model}」，请在控制台确认模型名或开通权限。${detail}`,
        status,
      )
    }
    return new ModelError(
      'http',
      `接口地址不存在（404）：请检查接口地址是否包含正确的版本路径。当前地址：${endpointOf(settings.baseUrl)}`,
      status,
    )
  }
  if (status === 400 && looksLikeModelIssue(detail)) {
    return new ModelError(
      'model',
      `模型不可用（400）：${presetOf(settings.provider).label} 拒绝了模型「${model}」。${detail}`,
      status,
    )
  }
  if (status >= 500) {
    const proxyFailure = status >= 502 && status <= 504 ? proxyFailureOf(body) : null
    if (proxyFailure) {
      return new ModelError(
        'network',
        `同源代理连不上 ${proxyFailure.target}（${proxyFailure.code}）：请求没有到达服务商，与 key、模型名无关。` +
          '请确认运行 MindFlow 的机器能访问该地址；受限网络请设置 HTTPS_PROXY，本地 / 内网地址放进 NO_PROXY。',
        status,
      )
    }
    const gateway = status === 502 || status === 503 || status === 504
    return new ModelError(
      'http',
      gateway
        ? `网关返回 ${status}：请求没有到达服务商，通常是同源代理连不上上游，或部署环境没有为 /model-proxy 配置反向代理。${detail}`
        : `服务商返回 ${status}（服务端异常或代理不可达），请稍后重试。${detail}`,
      status,
    )
  }
  return new ModelError('http', `接口返回 ${status}：${detail}`, status)
}

function connectError(error: unknown): ModelError {
  if (error instanceof ModelError) return error
  if (error instanceof DOMException && error.name === 'AbortError') {
    return new ModelError('abort', '已停止生成')
  }
  const message = error instanceof Error ? error.message : String(error)
  if (/Failed to fetch|NetworkError|Load failed/i.test(message)) {
    return new ModelError(
      'cors',
      '无法连接模型接口：可能是跨域（CORS）被浏览器拦截，或网络不可达。内置服务商请使用默认地址（同源代理），自定义地址请确认服务商允许跨域或改用自建代理。',
    )
  }
  return new ModelError('network', `网络错误：${message}`)
}

/** 各服务商响应字段差异：content 可能是字符串、数组或多段对象 */
function contentOf(value: unknown): string {
  if (typeof value === 'string') return value
  if (Array.isArray(value)) return value.map((item) => contentOf(item)).join('')
  if (isRecord(value)) {
    if (typeof value.text === 'string') return value.text
    if (value.content !== undefined) return contentOf(value.content)
  }
  return ''
}

interface ChatChoice {
  delta?: { content?: unknown }
  message?: { content?: unknown }
  text?: unknown
  finish_reason?: unknown
}

function choiceOf(payload: unknown): ChatChoice | null {
  if (!isRecord(payload)) return null
  const choices = payload.choices
  if (!Array.isArray(choices) || !choices.length) return null
  const choice = choices[0]
  return isRecord(choice) ? (choice as ChatChoice) : null
}

/** 响应体里的错误对象（有的服务商会在 200 的流里返回 error） */
function payloadError(payload: unknown): string {
  if (!isRecord(payload)) return ''
  const error = payload.error
  if (typeof error === 'string') return error
  if (isRecord(error)) {
    return textOf(error.message) || textOf(error.code)
  }
  return ''
}

function finishReasonOf(choice: ChatChoice | null): string {
  return choice && typeof choice.finish_reason === 'string' ? choice.finish_reason : ''
}

function describeEmptyFinish(finishReason: string): string {
  if (finishReason === 'length') return '模型输出被长度限制截断，没有返回内容，请缩短资料或换用上下文更长的模型'
  if (finishReason === 'content_filter') return '模型输出被内容过滤拦截，没有返回内容'
  return '模型返回了空内容，请检查模型名、账户额度或该服务商是否支持流式输出'
}

export interface StreamChatOptions {
  settings: ModelSettings
  messages: ChatMessage[]
  signal?: AbortSignal
  onDelta?: (delta: string, full: string) => void
  timeoutMs?: number
}

/** 流式对话，返回完整回答；错误按鉴权 / 限流 / 模型不存在 / 跨域 / 超时分类 */
export async function streamChat(options: StreamChatOptions): Promise<string> {
  const { settings, messages, signal, onDelta, timeoutMs = 90000 } = options
  if (!settings.baseUrl.trim()) {
    throw new ModelError('config', '还没有配置接口地址：内置服务商请重新选择一次，自定义服务商请填写完整地址')
  }
  if (!settings.model.trim()) {
    throw new ModelError('config', '还没有选择或填写模型名，请先在「模型设置」中配置')
  }
  const endpoint = endpointOf(settings.baseUrl)
  const controller = new AbortController()
  let timedOut = false
  let timer = window.setTimeout(() => {
    timedOut = true
    controller.abort()
  }, timeoutMs)
  const resetTimer = () => {
    window.clearTimeout(timer)
    timer = window.setTimeout(() => {
      timedOut = true
      controller.abort()
    }, timeoutMs)
  }
  const onAbort = () => controller.abort()
  if (signal) {
    if (signal.aborted) throw new ModelError('abort', '已停止生成')
    signal.addEventListener('abort', onAbort, { once: true })
  }

  try {
    const response = await fetch(endpoint, {
      method: 'POST',
      headers: headersOf(settings),
      body: JSON.stringify({ model: settings.model, messages, stream: true }),
      signal: controller.signal,
    })
    if (!response.ok) {
      throw httpError(response.status, await response.text(), settings)
    }
    const type = response.headers.get('content-type') ?? ''
    if (/text\/html/i.test(type)) {
      throw new ModelError(
        'config',
        `接口返回的是网页而不是模型响应：${endpoint} 没有指向 OpenAI 兼容接口。` +
          '内置服务商请确认部署环境已按 README 为 /model-proxy 配置同源反向代理。',
      )
    }
    if (/application\/json/i.test(type)) {
      const data = (await response.json()) as unknown
      const errorMessage = payloadError(data)
      if (errorMessage) throw httpError(response.status, JSON.stringify(data), settings)
      const choice = choiceOf(data)
      const content =
        contentOf(choice?.message?.content) ||
        contentOf(choice?.delta?.content) ||
        contentOf(choice?.text)
      if (!content.trim()) {
        throw new ModelError('empty', describeEmptyFinish(finishReasonOf(choice)))
      }
      onDelta?.(content, content)
      return content
    }
    if (!response.body) throw new ModelError('empty', '接口没有返回可读取的流式内容')

    const reader = response.body.getReader()
    const decoder = new TextDecoder()
    let buffer = ''
    let full = ''
    let finished = false
    let finishReason = ''
    let streamError = ''
    while (!finished) {
      const { done, value } = await reader.read()
      if (done) break
      resetTimer()
      buffer += decoder.decode(value, { stream: true })
      const lines = buffer.split(/\r?\n/)
      buffer = lines.pop() ?? ''
      for (const line of lines) {
        const trimmed = line.trim()
        if (!trimmed || trimmed.startsWith(':')) continue
        if (!trimmed.startsWith('data:')) continue
        const payload = trimmed.slice(5).trim()
        if (!payload) continue
        if (payload === '[DONE]') {
          finished = true
          continue
        }
        let parsed: unknown
        try {
          parsed = JSON.parse(payload)
        } catch {
          // 忽略心跳 / 非 JSON 行
          continue
        }
        const errorMessage = payloadError(parsed)
        if (errorMessage) {
          streamError = errorMessage
          finished = true
          continue
        }
        const choice = choiceOf(parsed)
        const reason = finishReasonOf(choice)
        if (reason) finishReason = reason
        const delta =
          contentOf(choice?.delta?.content) ||
          contentOf(choice?.message?.content) ||
          contentOf(choice?.text)
        if (delta) {
          full += delta
          onDelta?.(delta, full)
        }
        // 收到结束标记就收尾，避免部分服务端在 [DONE] 前长时间保持连接
        if (reason) finished = true
      }
      if (finished) {
        try {
          await reader.cancel()
        } catch {
          // 忽略取消异常
        }
      }
    }
    if (!full.trim()) {
      if (streamError) throw new ModelError('http', `服务商返回错误：${streamError}`)
      throw new ModelError('empty', describeEmptyFinish(finishReason))
    }
    return full
  } catch (error) {
    if (timedOut) {
      throw new ModelError('timeout', `请求超时：模型接口在 ${Math.round(timeoutMs / 1000)} 秒内没有响应`)
    }
    if (signal?.aborted) throw new ModelError('abort', '已停止生成')
    throw connectError(error)
  } finally {
    window.clearTimeout(timer)
    signal?.removeEventListener('abort', onAbort)
  }
}

/** 连通性测试：用一次极小的非流式请求验证地址、key 与模型名 */
export async function testConnection(settings: ModelSettings): Promise<string> {
  if (!settings.baseUrl.trim() || !settings.model.trim()) {
    throw new ModelError('config', '请先填写接口地址与模型名')
  }
  if (!settings.apiKey.trim()) {
    throw new ModelError('config', '请先填写 API key，未填 key 无法验证鉴权')
  }
  const endpoint = endpointOf(settings.baseUrl)
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), 20000)
  try {
    const response = await fetch(endpoint, {
      method: 'POST',
      headers: headersOf(settings),
      body: JSON.stringify({
        model: settings.model,
        messages: [{ role: 'user', content: '只回复 ok' }],
        stream: false,
      }),
      signal: controller.signal,
    })
    if (!response.ok) throw httpError(response.status, await response.text(), settings)
    const type = response.headers.get('content-type') ?? ''
    if (/text\/html/i.test(type)) {
      return `接口返回的是网页而不是 JSON：${endpoint} 没有指向 OpenAI 兼容接口，或部署环境没有为 /model-proxy 配置反向代理`
    }
    if (/application\/json/i.test(type)) {
      const data = (await response.json()) as unknown
      const errorMessage = payloadError(data)
      if (errorMessage) throw httpError(response.status, JSON.stringify(data), settings)
      const choice = choiceOf(data)
      const content =
        contentOf(choice?.message?.content) ||
        contentOf(choice?.delta?.content) ||
        contentOf(choice?.text)
      if (content.trim()) return `${presetOf(settings.provider).vendor} 连接成功，模型「${settings.model}」可用`
      return '接口有响应，但没有返回文本内容，请确认模型名与接口是否 OpenAI 兼容'
    }
    return '接口有响应，但返回的不是 JSON，请确认地址是否指向 OpenAI 兼容接口'
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw new ModelError('timeout', '连接超时（20 秒），请检查地址与网络')
    }
    throw connectError(error)
  } finally {
    window.clearTimeout(timer)
  }
}
