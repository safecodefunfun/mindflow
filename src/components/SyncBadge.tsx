import { useEffect, useState } from 'react'
import { loadAuth } from '../lib/auth'
import { getSyncStatus, loadSyncSettings, subscribeSyncStatus } from '../lib/sync'
import type { SyncSettings, SyncStatus } from '../lib/sync'

/** 同步状态徽标的五种观感 */
export type SyncBadgeTone = 'ok' | 'busy' | 'err' | 'idle' | 'off'

export interface SyncBadgeView {
  tone: SyncBadgeTone
  label: string
  /** 悬停提示：说明「为什么是这个状态」+ 下一步该做什么 */
  title: string
}

/**
 * 把 SyncStatus + 同步设置归一成徽标要显示的状态（纯函数，方便以后补单测）。
 *
 * 优先级：没配置 / 没登录 → 同步中 → 最近一次失败 → 有同步记录 → 还没同步过。
 * `lastSyncAt / lastRevision` 在 `SyncStatus` 没值时回落到设置里持久化的水位
 * （刷新页面后 `SyncStatus` 是空的，但设置里的 lastSyncAt 还在）。
 */
export function syncBadgeView(
  status: SyncStatus,
  settings: Pick<SyncSettings, 'baseUrl' | 'auto' | 'token' | 'lastSyncAt' | 'lastRevision'>,
  hasAuth: boolean,
): SyncBadgeView {
  const configured = Boolean(settings.baseUrl.trim())
  const canAuth = hasAuth || Boolean(settings.token.trim())

  if (!configured) {
    return {
      tone: 'off',
      label: '未配置同步',
      title: '还没有配置同步服务器 · 点击打开「AI 与同步」设置',
    }
  }
  if (!canAuth) {
    return {
      tone: 'off',
      label: '未登录',
      title: '还没登录账户（也没有访问令牌）· 点击打开「AI 与同步」设置登录后自动同步',
    }
  }
  if (status.running) {
    return { tone: 'busy', label: '同步中…', title: '正在与服务器同步…' }
  }
  if (status.lastError) {
    return {
      tone: 'err',
      label: '同步失败',
      title: `同步失败：${status.lastError} · 点击查看同步设置`,
    }
  }

  const lastSyncAt = status.lastSyncAt ?? settings.lastSyncAt
  const revision = status.lastRevision ?? settings.lastRevision
  if (lastSyncAt) {
    const time = new Date(lastSyncAt).toLocaleTimeString('zh-CN', {
      hour: '2-digit',
      minute: '2-digit',
    })
    const autoNote = settings.auto ? '' : '（自动同步已关闭）'
    return {
      tone: 'ok',
      label: '已同步',
      title: `已同步 · ${time}${revision ? ` · r${revision}` : ''}${autoNote}`,
    }
  }
  return {
    tone: 'idle',
    label: settings.auto ? '等待同步' : '未同步',
    title: settings.auto ? '已开启自动同步，等待第一次同步…' : '自动同步未开启 · 点击打开同步设置',
  }
}

/** 圆环 + 对勾（用户给的那张参考图），其余状态用同规格的圆环变体。 */
function SyncGlyph({ tone }: { tone: SyncBadgeTone }) {
  const common = {
    width: 15,
    height: 15,
    viewBox: '0 0 24 24',
    fill: 'none',
    stroke: 'currentColor',
    strokeWidth: 2.2,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
    'aria-hidden': true,
    className: tone === 'busy' ? 'sync-badge-glyph is-spinning' : 'sync-badge-glyph',
  }
  if (tone === 'ok') {
    return (
      <svg {...common}>
        <circle cx="12" cy="12" r="9" />
        <path d="M7.8 12.4l2.9 2.9 5.5-6.1" />
      </svg>
    )
  }
  if (tone === 'busy') {
    return (
      <svg {...common}>
        <circle cx="12" cy="12" r="9" opacity="0.25" />
        <path d="M21 12a9 9 0 0 0-9-9" />
      </svg>
    )
  }
  if (tone === 'err') {
    return (
      <svg {...common}>
        <circle cx="12" cy="12" r="9" />
        <path d="M12 7.6v5.2" />
        <circle cx="12" cy="16.4" r="0.7" fill="currentColor" stroke="none" />
      </svg>
    )
  }
  if (tone === 'idle') {
    return (
      <svg {...common}>
        <circle cx="12" cy="12" r="9" />
        <circle cx="12" cy="12" r="2.4" fill="currentColor" stroke="none" />
      </svg>
    )
  }
  // off：未配置 / 未登录 —— 圆环加一条斜杠
  return (
    <svg {...common}>
      <circle cx="12" cy="12" r="9" />
      <path d="M6.4 6.4l11.2 11.2" />
    </svg>
  )
}

interface SyncBadgeProps {
  onOpen?: () => void
  /** 没有底部状态栏的页面（Ray / 知识库）用右下角浮标形态 */
  floating?: boolean
}

/**
 * 同步状态徽标：绿圈对勾 = 已同步；转圈 = 同步中；红圈叹号 = 失败；
 * 灰圈圆点 = 未同步；灰圈斜杠 = 未配置 / 未登录。
 * 点击打开「AI 与同步」设置。
 */
export function SyncBadge({ onOpen, floating = false }: SyncBadgeProps) {
  const [status, setStatus] = useState<SyncStatus>(() => getSyncStatus())
  // 设置变更（登录 / 改地址 / 开关自动同步）时强制重算一下徽标
  const [, setVersion] = useState(0)

  useEffect(() => {
    const offStatus = subscribeSyncStatus(() => setStatus(getSyncStatus()))
    const onSettings = () => setVersion((value) => value + 1)
    window.addEventListener('mindflow:sync-settings', onSettings)
    return () => {
      offStatus()
      window.removeEventListener('mindflow:sync-settings', onSettings)
    }
  }, [])

  const view = syncBadgeView(status, loadSyncSettings(), loadAuth() !== null)
  const className = `sync-badge tone-${view.tone}${floating ? ' is-floating' : ''}`

  return (
    <button
      type="button"
      className={className}
      title={view.title}
      aria-label={`同步状态：${view.label}`}
      data-sync-state={view.tone}
      onClick={onOpen}
    >
      <SyncGlyph tone={view.tone} />
      <span className="sync-badge-label">{view.label}</span>
    </button>
  )
}
