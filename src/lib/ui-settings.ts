/**
 * 界面设置：字号缩放与动效偏好。
 *
 * 字号用 CSS zoom 作用在应用根节点上，文字、图标、间距会一起等比放大，
 * 不会出现只放大文字导致按钮装不下、图标和文字错位的问题。
 */

export interface UiSettings {
  /** 1 = 标准，0.9 / 1.1 / 1.2 对应小 / 大 / 特大 */
  fontScale: number
  /** 关闭过渡与动画 */
  reduceMotion: boolean
}

export const FONT_SCALE_OPTIONS = [
  { value: 0.9, label: '小' },
  { value: 1, label: '标准' },
  { value: 1.1, label: '大' },
  { value: 1.2, label: '特大' },
] as const

const SETTINGS_KEY = 'mindflow.ui.v1'

const DEFAULTS: UiSettings = {
  fontScale: 1,
  reduceMotion: false,
}

export function loadUiSettings(): UiSettings {
  try {
    const raw = localStorage.getItem(SETTINGS_KEY)
    if (!raw) return DEFAULTS
    const parsed = JSON.parse(raw) as Partial<UiSettings>
    const fontScale =
      typeof parsed.fontScale === 'number' && parsed.fontScale >= 0.8 && parsed.fontScale <= 1.4
        ? parsed.fontScale
        : DEFAULTS.fontScale
    return {
      fontScale,
      reduceMotion: parsed.reduceMotion === true,
    }
  } catch {
    return DEFAULTS
  }
}

export function applyUiSettings(settings: UiSettings): void {
  if (typeof document === 'undefined') return
  const root = document.documentElement
  root.style.setProperty('--ui-scale', String(settings.fontScale))
  root.dataset.reduceMotion = settings.reduceMotion ? 'true' : 'false'
}

export function saveUiSettings(settings: UiSettings): UiSettings {
  const next: UiSettings = {
    fontScale: settings.fontScale,
    reduceMotion: settings.reduceMotion,
  }
  applyUiSettings(next)
  try {
    localStorage.setItem(SETTINGS_KEY, JSON.stringify(next))
  } catch {
    // 写不进去时只影响下次启动，不影响当前会话
  }
  return next
}
