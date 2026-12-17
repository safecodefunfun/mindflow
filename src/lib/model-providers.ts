/**
 * 服务商预设：内置热门服务商的接口地址与常用模型。
 * 这里只放公开信息，不包含任何 API key；key 由用户在设置面板填写并只保存在浏览器本地。
 *
 * 同时被界面（src/lib/model-client.ts）与 Vite 配置（vite.config.ts）引用：
 * 开发环境按 proxyPrefix 白名单转发到对应服务商，未列出的路径一律不转发，避免变成开放代理。
 */

export type ProviderId =
  | 'deepseek'
  | 'zhipu'
  | 'moonshot'
  | 'dashscope'
  | 'openai'
  | 'teleai'
  | 'custom'

export interface ProviderPreset {
  id: ProviderId
  /** 界面展示名称 */
  label: string
  /** 服务商简称，用于状态栏等紧凑位置 */
  vendor: string
  /**
   * 同源代理前缀。自定义服务商为空：只能填写完整地址，由用户自行解决跨域。
   */
  proxyPrefix: string
  /** 代理前缀之后对应的真实接口路径，例如 /v1、/api/paas/v4 */
  apiPath: string
  /** 服务商真实接口地址，用于展示与生成生产环境代理配置 */
  directBaseUrl: string
  /** 预设默认模型（模型名允许改成任意值） */
  defaultModel: string
  /** 常用模型，界面以快捷选项展示 */
  models: string[]
  /** API key 输入框提示 */
  keyHint: string
  /** 获取 key 的控制台地址 */
  keyUrl?: string
  /** 额外提示（可选） */
  tip?: string
}

export const PROVIDER_PRESETS: ProviderPreset[] = [
  {
    id: 'deepseek',
    label: 'DeepSeek',
    vendor: 'DeepSeek',
    proxyPrefix: '/model-proxy/deepseek',
    apiPath: '/v1',
    directBaseUrl: 'https://api.deepseek.com/v1',
    defaultModel: 'deepseek-chat',
    models: ['deepseek-chat', 'deepseek-reasoner'],
    keyHint: 'sk-…（DeepSeek 控制台创建）',
    keyUrl: 'https://platform.deepseek.com/api_keys',
  },
  {
    id: 'zhipu',
    label: '智谱 GLM',
    vendor: '智谱',
    proxyPrefix: '/model-proxy/zhipu',
    apiPath: '/api/paas/v4',
    directBaseUrl: 'https://open.bigmodel.cn/api/paas/v4',
    defaultModel: 'glm-4.6',
    models: ['glm-4.6', 'glm-4.5', 'glm-4.5-air', 'glm-4.5-flash', 'glm-4v-plus'],
    keyHint: '形如 xxxxxxxx.xxxxxxxx 的 API Key',
    keyUrl: 'https://bigmodel.cn/usercenter/apikeys',
    tip: '智谱的接口路径是 /api/paas/v4，不是 /v1。',
  },
  {
    id: 'moonshot',
    label: '月之暗面 Kimi',
    vendor: 'Kimi',
    proxyPrefix: '/model-proxy/moonshot',
    apiPath: '/v1',
    directBaseUrl: 'https://api.moonshot.cn/v1',
    defaultModel: 'kimi-k2-thinking',
    models: ['kimi-k2-thinking', 'kimi-k2-turbo-preview', 'kimi-k2-0905-preview', 'kimi-latest'],
    keyHint: 'sk-…（Moonshot 控制台创建）',
    keyUrl: 'https://platform.moonshot.cn/console/api-keys',
  },
  {
    id: 'dashscope',
    label: '阿里云百炼 · 通义千问',
    vendor: '通义千问',
    proxyPrefix: '/model-proxy/dashscope',
    apiPath: '/compatible-mode/v1',
    directBaseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1',
    defaultModel: 'qwen3-max',
    models: ['qwen3-max', 'qwen-plus', 'qwen3-coder-plus', 'qwen-vl-max', 'qwen-long'],
    keyHint: 'sk-…（百炼控制台创建）',
    keyUrl: 'https://bailian.console.aliyun.com/',
    tip: '百炼的 OpenAI 兼容路径是 /compatible-mode/v1。',
  },
  {
    id: 'openai',
    label: 'OpenAI',
    vendor: 'OpenAI',
    proxyPrefix: '/model-proxy/openai',
    apiPath: '/v1',
    directBaseUrl: 'https://api.openai.com/v1',
    defaultModel: 'gpt-5',
    models: ['gpt-5', 'gpt-5-mini', 'gpt-5-nano', 'gpt-4.1', 'o3'],
    keyHint: 'sk-…（OpenAI Platform 创建）',
    keyUrl: 'https://platform.openai.com/api-keys',
  },
  {
    id: 'teleai',
    label: 'TeleAI',
    vendor: 'TeleAI',
    proxyPrefix: '/model-proxy/teleai',
    apiPath: '/v1',
    directBaseUrl: 'https://api-maas.teleai.com.cn/v1',
    defaultModel: 'Xing4.1-Preview',
    models: ['Xing4.1-Preview'],
    keyHint: 'TeleAI 平台创建的 API key',
  },
  {
    id: 'custom',
    label: '自定义',
    vendor: '自定义',
    proxyPrefix: '',
    apiPath: '',
    directBaseUrl: '',
    defaultModel: '',
    models: [],
    keyHint: 'sk-…（按你的服务商填写）',
    tip: '填写任意 OpenAI 兼容地址：可以是 Base URL（…/v1）或完整地址（…/chat/completions）。浏览器直连需要服务商允许跨域，否则请自建反向代理后填写其地址。',
  },
]

const PRESET_MAP = new Map<ProviderId, ProviderPreset>(PROVIDER_PRESETS.map((preset) => [preset.id, preset]))

export function isProviderId(value: unknown): value is ProviderId {
  return typeof value === 'string' && PRESET_MAP.has(value as ProviderId)
}

export function presetOf(id: ProviderId): ProviderPreset {
  return PRESET_MAP.get(id) ?? PROVIDER_PRESETS[PROVIDER_PRESETS.length - 1]
}

/** 预设在本应用内使用的 Base URL：开发环境默认走同源代理前缀 */
export function baseUrlOf(preset: ProviderPreset): string {
  if (!preset.proxyPrefix) return ''
  return `${preset.proxyPrefix}${preset.apiPath}`
}

/** 根据已保存的地址反推服务商，用于旧配置迁移与自定义地址识别 */
export function providerFromBaseUrl(rawBaseUrl: string): ProviderId | null {
  const value = rawBaseUrl.trim().replace(/\/+$/, '')
  if (!value) return null
  for (const preset of PROVIDER_PRESETS) {
    if (!preset.proxyPrefix) continue
    const proxyBase = baseUrlOf(preset)
    const direct = preset.directBaseUrl.replace(/\/+$/, '')
    if (value === proxyBase || value === direct) return preset.id
    // 兼容旧版本只写了 /model-proxy 的 TeleAI 配置
    if (preset.id === 'teleai' && value === '/model-proxy/v1') return 'teleai'
  }
  return null
}

/** Vite 代理目标：服务商地址的 origin */
export function proxyTargetOf(preset: ProviderPreset): string {
  return new URL(preset.directBaseUrl).origin
}
