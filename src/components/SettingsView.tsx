import { useEffect, useMemo, useState } from 'react'
import type { NoteMode } from '../lib/note-mode'
import { NOTE_MODE_HINTS, NOTE_MODE_LABELS } from '../lib/note-mode'
import { describeModel, loadModelSettings } from '../lib/model-client'
import { getSyncStatus, loadSyncSettings, subscribeSyncStatus } from '../lib/sync'
import type { SyncStatus } from '../lib/sync'
import {
  FONT_SCALE_OPTIONS,
  loadUiSettings,
  saveUiSettings,
} from '../lib/ui-settings'
import type { UiSettings } from '../lib/ui-settings'
import {
  ChevronRightIcon,
  CloseIcon,
  DatabaseIcon,
  HelpIcon,
  SettingsIcon,
  SparklesIcon,
} from './icons'

interface SettingsViewProps {
  onClose: () => void
  onOpenModel: () => void
  onOpenSync: () => void
  onOpenHelp: () => void
  onToast: (message: string) => void
  noteMode: NoteMode
  onNoteModeChange: (mode: NoteMode) => void
  /** 模型设置保存后递增，用于刷新摘要 */
  modelVersion: number
}

function timeText(timestamp?: number): string {
  if (!timestamp) return ''
  try {
    return new Date(timestamp).toLocaleString('zh-CN', {
      month: 'numeric',
      day: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
    })
  } catch {
    return ''
  }
}

/** 全页设置：外观、编辑偏好、模型与同步入口 */
export function SettingsView({
  onClose,
  onOpenModel,
  onOpenSync,
  onOpenHelp,
  onToast,
  noteMode,
  onNoteModeChange,
  modelVersion,
}: SettingsViewProps) {
  const [ui, setUi] = useState<UiSettings>(() => loadUiSettings())
  const [syncStatus, setSyncStatus] = useState<SyncStatus>(() => getSyncStatus())
  const [syncTick, setSyncTick] = useState(0)

  useEffect(() => subscribeSyncStatus(() => setSyncStatus(getSyncStatus())), [])

  useEffect(() => {
    const reload = () => setSyncTick((value) => value + 1)
    window.addEventListener('mindflow:sync-settings', reload)
    return () => window.removeEventListener('mindflow:sync-settings', reload)
  }, [])

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      // 上面还开着模型 / 同步弹窗时，先让弹窗处理
      if (document.querySelector('.modal-backdrop')) return
      onClose()
    }
    window.addEventListener('keydown', onKey, true)
    return () => window.removeEventListener('keydown', onKey, true)
  }, [onClose])

  const modelSummary = useMemo(() => describeModel(loadModelSettings()), [modelVersion])

  const syncSummary = useMemo(() => {
    const sync = loadSyncSettings()
    if (!sync.baseUrl) return '尚未配置同步服务器'
    const mode = sync.auto ? '自动同步' : '手动同步'
    return `${mode} · ${sync.baseUrl.replace(/^https?:\/\//, '').replace(/\/sync-api$/, '')}`
  }, [syncTick, syncStatus.lastSyncAt])

  const lastSyncText = timeText(syncStatus.lastSyncAt)

  const updateUi = (patch: Partial<UiSettings>) => {
    setUi(saveUiSettings({ ...ui, ...patch }))
  }

  const resetUi = () => {
    setUi(saveUiSettings({ fontScale: 1, reduceMotion: false }))
    onToast('已恢复默认外观')
  }

  return (
    <div className="settings-page" role="dialog" aria-modal="true" aria-label="设置">
      <header className="settings-head">
        <div className="settings-head-main">
          <span className="settings-head-icon">
            <SettingsIcon size={20} />
          </span>
          <div>
            <h1>设置</h1>
            <p>外观、编辑与连接偏好 · 全部保存在本机</p>
          </div>
        </div>
        <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭设置">
          <CloseIcon size={18} />
        </button>
      </header>

      <div className="settings-scroll">
        <div className="settings-column">
          <section className="settings-card">
            <div className="settings-card-head">
              <div>
                <h2>外观</h2>
                <p>调整界面字号与动效</p>
              </div>
              <button type="button" className="settings-reset" onClick={resetUi}>
                恢复默认
              </button>
            </div>

            <div className="settings-row">
              <div className="settings-row-label">
                <strong>界面字号</strong>
                <small>文字与控件一起缩放，不会出现图标和文字错位</small>
              </div>
              <div className="settings-segment" role="group" aria-label="界面字号">
                {FONT_SCALE_OPTIONS.map((option) => (
                  <button
                    key={option.value}
                    type="button"
                    className={ui.fontScale === option.value ? 'is-active' : ''}
                    aria-pressed={ui.fontScale === option.value}
                    title={`${Math.round(option.value * 100)}%`}
                    onClick={() => updateUi({ fontScale: option.value })}
                  >
                    {option.label}
                  </button>
                ))}
              </div>
            </div>

            <div className="settings-preview" aria-hidden="true">
              <span>预览</span>
              <strong>把想法写成可以生长的结构</strong>
              <p>MindFlow 让页面、导图与知识库保持在同一个工作台里。</p>
            </div>

            <div className="settings-row">
              <div className="settings-row-label">
                <strong>减弱动效</strong>
                <small>关闭过渡与动画，减少视觉干扰</small>
              </div>
              <button
                type="button"
                role="switch"
                aria-checked={ui.reduceMotion}
                aria-label="减弱动效"
                className={`settings-switch${ui.reduceMotion ? ' is-on' : ''}`}
                onClick={() => updateUi({ reduceMotion: !ui.reduceMotion })}
              >
                <span />
              </button>
            </div>
          </section>

          <section className="settings-card">
            <div className="settings-card-head">
              <div>
                <h2>编辑</h2>
                <p>新建节点时的默认行为</p>
              </div>
            </div>
            <div className="settings-row">
              <div className="settings-row-label">
                <strong>节点模式</strong>
                <small>{NOTE_MODE_HINTS[noteMode]}</small>
              </div>
              <div className="settings-segment" role="group" aria-label="节点模式">
                {(['creation', 'flow', 'free'] as const).map((mode) => (
                  <button
                    key={mode}
                    type="button"
                    className={noteMode === mode ? 'is-active' : ''}
                    aria-pressed={noteMode === mode}
                    onClick={() => onNoteModeChange(mode)}
                  >
                    {NOTE_MODE_LABELS[mode]}
                  </button>
                ))}
              </div>
            </div>
          </section>

          <section className="settings-card">
            <div className="settings-card-head">
              <div>
                <h2>AI 与同步</h2>
                <p>模型和服务器连接</p>
              </div>
            </div>

            <button type="button" className="settings-link-row" onClick={onOpenModel}>
              <span className="settings-link-icon">
                <SparklesIcon size={20} />
              </span>
              <span className="settings-link-main">
                <strong>AI 模型</strong>
                <small>{modelSummary}</small>
              </span>
              <ChevronRightIcon size={18} />
            </button>

            <button type="button" className="settings-link-row" onClick={onOpenSync}>
              <span className="settings-link-icon">
                <DatabaseIcon size={20} />
              </span>
              <span className="settings-link-main">
                <strong>服务器同步</strong>
                <small>
                  {syncSummary}
                  {lastSyncText ? ` · 上次同步 ${lastSyncText}` : ''}
                </small>
              </span>
              <ChevronRightIcon size={18} />
            </button>
          </section>

          <section className="settings-card">
            <div className="settings-card-head">
              <div>
                <h2>关于</h2>
                <p>MindFlow 1.0.0 · 本地优先的知识工作台</p>
              </div>
            </div>
            <button type="button" className="settings-link-row" onClick={onOpenHelp}>
              <span className="settings-link-icon">
                <HelpIcon size={20} />
              </span>
              <span className="settings-link-main">
                <strong>键盘快捷键</strong>
                <small>查看导图、文档与搜索的快捷操作</small>
              </span>
              <ChevronRightIcon size={18} />
            </button>
          </section>
        </div>
      </div>
    </div>
  )
}
