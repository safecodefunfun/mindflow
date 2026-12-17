import type { ProviderId } from '../lib/model-providers'

interface ProviderLogoProps {
  id: ProviderId
  size?: number
}

/**
 * 各服务商官方标识：
 * - deepseek / zhipu / kimi / qwen 使用官方品牌色图标（LobeHub Icons，MIT）
 * - openai 为官方单色标
 * - teleai 使用 teleai.com.cn 官网 favicon
 * - custom 使用 Lucide 的 sliders-horizontal 线性图标
 */
const LOGO_SRC: Record<ProviderId, string> = {
  deepseek: '/brand/providers/deepseek.svg',
  zhipu: '/brand/providers/zhipu.svg',
  moonshot: '/brand/providers/kimi.svg',
  dashscope: '/brand/providers/qwen.svg',
  openai: '/brand/providers/openai.svg',
  teleai: '/brand/providers/teleai.png',
  custom: '/brand/providers/custom.svg',
}

/** 服务商 logo：直接使用官方图标文件，不再自行绘制 */
export function ProviderLogo({ id, size = 20 }: ProviderLogoProps) {
  return (
    <img
      className="provider-logo-img"
      src={LOGO_SRC[id]}
      width={size}
      height={size}
      alt=""
      draggable={false}
    />
  )
}
