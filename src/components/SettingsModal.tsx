import { useEffect, useMemo, useState } from 'react'
import {
  describeModel,
  endpointOf,
  loadApiKey,
  loadModelSettings,
  ModelError,
  saveModelSettings,
  settingsForProvider,
  testConnection,
} from '../lib/model-client'
import type { ModelSettings } from '../lib/model-client'
import { PROVIDER_PRESETS, presetOf } from '../lib/model-providers'
import type { ProviderId } from '../lib/model-providers'
import {
  getSyncStatus,
  loadSyncSettings,
  normalizeSyncBase,
  parseSyncCode,
  runSync,
  saveSyncSettings,
  subscribeSyncStatus,
  testSyncConnection,
} from '../lib/sync'
import type { SyncSettings, SyncStatus } from '../lib/sync'
import { CheckIcon, CloseIcon, SettingsIcon } from './icons'
import { ProviderLogo } from './provider-logos'

interface SettingsModalProps {
  open: boolean
  onClose: () => void
  onSaved: () => void
  onToast: (message: string) => void
}

/** 模型设置：三步选择服务商 / 模型 / key，key 按服务商分别保存在本机 */
export function SettingsModal({ open, onClose, onSaved, onToast }: SettingsModalProps) {
  const [draft, setDraft] = useState<ModelSettings>(() => loadModelSettings())
  const [showKey, setShowKey] = useState(false)
  const [testing, setTesting] = useState(false)
  const [testResult, setTestResult] = useState<{ ok: boolean; message: string } | null>(null)
  const [syncDraft, setSyncDraft] = useState<SyncSettings>(() => loadSyncSettings())
  const [syncStatus, setSyncStatus] = useState<SyncStatus>(() => getSyncStatus())
  const [showToken, setShowToken] = useState(false)
  /** 部署脚本输出的连接码原文，粘贴后自动回填地址与令牌 */
  const [syncCode, setSyncCode] = useState('')
  const [syncTesting, setSyncTesting] = useState(false)
  const [syncTest, setSyncTest] = useState<{ ok: boolean; message: string } | null>(null)

  useEffect(() => subscribeSyncStatus(() => setSyncStatus(getSyncStatus())), [])

  useEffect(() => {
    if (!open) return
    setDraft(loadModelSettings())
    setTestResult(null)
    setShowKey(false)
    setSyncDraft(loadSyncSettings())
    setSyncStatus(getSyncStatus())
    setShowToken(false)
    setSyncCode('')
    setSyncTest(null)
    setSyncTesting(false)
  }, [open])

  useEffect(() => {
    if (!open) return
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKey, true)
    return () => window.removeEventListener('keydown', onKey, true)
  }, [open, onClose])

  const preset = presetOf(draft.provider)
  const isCustom = draft.provider === 'custom'
  /** 已保存 key 的服务商，用于在卡片上标注（只显示状态，不显示内容） */
  const savedProviders = useMemo(() => {
    if (!open) return new Set<ProviderId>()
    return new Set(
      PROVIDER_PRESETS.map((item) => item.id).filter((id) => Boolean(loadApiKey(id))),
    )
  }, [open, draft.provider, draft.apiKey])

  if (!open) return null

  const update = (patch: Partial<ModelSettings>) => setDraft((current) => ({ ...current, ...patch }))

  const selectProvider = (provider: ProviderId) => {
    setDraft(settingsForProvider(provider))
    setTestResult(null)
    setShowKey(false)
  }

  const save = () => {
    if (!draft.baseUrl.trim()) {
      onToast(isCustom ? '请填写自定义接口地址' : '该服务商缺少接口地址，请重新选择服务商')
      return
    }
    if (!draft.model.trim()) {
      onToast('请选择或输入模型名称')
      return
    }
    saveModelSettings(draft)
    const savedSync = saveSyncSettings({
      ...syncDraft,
      baseUrl: normalizeSyncBase(syncDraft.baseUrl),
    })
    setSyncDraft(savedSync)
    window.dispatchEvent(new Event('mindflow:sync-settings'))
    onSaved()
    onToast(`已保存：${describeModel(draft)}`)
    onClose()
  }

  const runTest = async () => {
    if (!draft.apiKey.trim()) {
      setTestResult({ ok: false, message: '请先填入 API key：服务商会用它鉴权，没有 key 无法测试' })
      return
    }
    setTesting(true)
    setTestResult(null)
    const started = performance.now()
    try {
      const message = await testConnection({
        provider: draft.provider,
        baseUrl: draft.baseUrl.trim(),
        apiKey: draft.apiKey.trim(),
        model: draft.model.trim(),
      })
      const elapsed = Math.round(performance.now() - started)
      setTestResult({ ok: true, message: `${message}（${elapsed} ms）` })
    } catch (error) {
      const message =
        error instanceof ModelError
          ? error.message
          : error instanceof Error
            ? error.message
            : '连接失败'
      setTestResult({ ok: false, message })
    } finally {
      setTesting(false)
    }
  }

  const endpoint = endpointOf(draft.baseUrl)
  const lastSyncAt = syncStatus.lastSyncAt ?? syncDraft.lastSyncAt
  const lastSyncText = lastSyncAt ? new Date(lastSyncAt).toLocaleString('zh-CN') : '尚未同步'

  const persistSync = (): boolean => {
    const raw = syncDraft.baseUrl.trim()
    if (!raw) {
      onToast('请填写同步服务器地址')
      return false
    }
    const saved = saveSyncSettings({ ...syncDraft, baseUrl: normalizeSyncBase(raw) })
    setSyncDraft(saved)
    window.dispatchEvent(new Event('mindflow:sync-settings'))
    return true
  }

  const syncNow = async () => {
    if (!persistSync()) return
    const result = await runSync()
    if (result.ok) {
      onToast(`同步完成：${result.pages} 页 · ${result.sources} 条资料`)
    } else {
      onToast(result.error ?? '同步失败')
    }
  }

  /** 粘贴连接码即回填地址与令牌，仍保留原文便于用户核对是否复制完整 */
  const applySyncCode = (value: string) => {
    setSyncCode(value)
    const parsed = parseSyncCode(value)
    if (!parsed) return
    setSyncDraft((current) => ({ ...current, baseUrl: parsed.baseUrl, token: parsed.token }))
    setSyncTest({ ok: true, message: '已解析出服务器地址与令牌，建议先点「测试连接」验证' })
  }

  const runSyncTest = async () => {
    setSyncTesting(true)
    setSyncTest(null)
    const result = await testSyncConnection({
      baseUrl: syncDraft.baseUrl,
      token: syncDraft.token,
    })
    setSyncTest(result)
    setSyncTesting(false)
  }

  // 代理只替换前缀，路径里的版本段（/v1、/api/paas/v4 等）由请求地址保留，所以这里转发到服务商 origin
  const proxyOrigin = preset.directBaseUrl ? new URL(preset.directBaseUrl).origin : ''
  const nginxSample = preset.proxyPrefix
    ? `location ${preset.proxyPrefix}/ {
  proxy_pass ${proxyOrigin}/;
  proxy_http_version 1.1;
  proxy_set_header Authorization $http_authorization;
  proxy_buffering off;
  proxy_read_timeout 300s;
}`
    : ''

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal kb-settings-modal"
        role="dialog"
        aria-label="模型与同步"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head">
          <div>
            <h2>
              <SettingsIcon size={18} /> 模型与同步
            </h2>
            <p className="modal-sub">配置 AI 模型与服务器同步 · key / 令牌只保存在本机</p>
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <CloseIcon size={15} />
          </button>
        </div>

        <div className="kb-settings-body">
          {/* 第一步：服务商 */}
          <section className="kb-step">
            <div className="kb-step-head">
              <span className="kb-step-num">1</span>
              <div>
                <strong>选择服务商</strong>
                <small>内置预设已带好接口地址和常用模型，开发环境由同源代理转发</small>
              </div>
            </div>
            <div className="kb-provider-grid">
              {PROVIDER_PRESETS.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  className={`kb-provider-card${item.id === draft.provider ? ' is-active' : ''}`}
                  aria-pressed={item.id === draft.provider}
                  onClick={() => selectProvider(item.id)}
                >
                  <span className="kb-provider-logo">
                    <ProviderLogo id={item.id} size={22} />
                  </span>
                  <span className="kb-provider-text">
                    <span className="kb-provider-name">{item.label}</span>
                    <span className="kb-provider-meta">
                      {item.proxyPrefix ? item.proxyPrefix : '自行填写地址'}
                    </span>
                  </span>
                  {savedProviders.has(item.id) ? (
                    <span className="kb-provider-flag">
                      <CheckIcon size={10} /> 已存 key
                    </span>
                  ) : null}
                </button>
              ))}
            </div>
            {isCustom ? (
              <label className="kb-field kb-step-extra">
                <span>自定义接口地址</span>
                <input
                  className="kb-input"
                  value={draft.baseUrl}
                  placeholder="https://your-host/v1 或 https://your-host/v1/chat/completions"
                  spellCheck={false}
                  onChange={(event) => update({ baseUrl: event.target.value })}
                />
                <small>
                  支持 Base URL（…/v1）或完整地址（…/chat/completions）。自定义地址浏览器直连，
                  需要服务商允许跨域；否则请先自建反向代理再填写其地址。
                </small>
              </label>
            ) : null}
          </section>

          {/* 第二步：模型 */}
          <section className="kb-step">
            <div className="kb-step-head">
              <span className="kb-step-num">2</span>
              <div>
                <strong>选择或输入模型名称</strong>
                <small>点选常用模型，或直接输入服务商支持的任意模型名</small>
              </div>
            </div>
            {preset.models.length ? (
              <div className="kb-model-chips">
                {preset.models.map((model) => (
                  <button
                    key={model}
                    type="button"
                    className={`kb-scope-chip${draft.model === model ? ' is-active' : ''}`}
                    aria-pressed={draft.model === model}
                    onClick={() => {
                      update({ model })
                      setTestResult(null)
                    }}
                  >
                    {model}
                  </button>
                ))}
              </div>
            ) : null}
            <label className="kb-field">
              <span>模型名</span>
              <input
                className="kb-input"
                value={draft.model}
                placeholder={preset.defaultModel || 'model-name'}
                spellCheck={false}
                onChange={(event) => {
                  update({ model: event.target.value })
                  setTestResult(null)
                }}
              />
              {preset.models.length ? (
                <small>预设默认：{preset.defaultModel}（可改成任意值，例如服务商新上线的模型）。</small>
              ) : (
                <small>填写该服务商的模型标识，例如 gpt-5-mini、qwen3-max。</small>
              )}
            </label>
          </section>

          {/* 第三步：key */}
          <section className="kb-step">
            <div className="kb-step-head">
              <span className="kb-step-num">3</span>
              <div>
                <strong>填入 API key</strong>
                <small>按服务商分别保存，切换服务商时自动回填；只写入本机 localStorage</small>
              </div>
            </div>
            <label className="kb-field">
              <span>{preset.label} 的 API key</span>
              <div className="kb-key-row">
                <input
                  className="kb-input"
                  type={showKey ? 'text' : 'password'}
                  value={draft.apiKey}
                  placeholder={preset.keyHint}
                  spellCheck={false}
                  autoComplete="off"
                  onChange={(event) => {
                    update({ apiKey: event.target.value })
                    setTestResult(null)
                  }}
                />
                <button type="button" className="ghost-btn" onClick={() => setShowKey((value) => !value)}>
                  {showKey ? '隐藏' : '显示'}
                </button>
              </div>
              <small>
                {savedProviders.has(draft.provider)
                  ? '该服务商已保存过 key（内容不回显），留空保存会清除它。'
                  : '还没有保存该服务商的 key。'}
                {preset.keyUrl ? (
                  <>
                    {' '}
                    <a href={preset.keyUrl} target="_blank" rel="noreferrer">
                      获取 API key
                    </a>
                  </>
                ) : null}
              </small>
            </label>
          </section>

          {/* 第四步：服务器同步 */}
          <section className="kb-step">
            <div className="kb-step-head">
              <span className="kb-step-num">4</span>
              <div>
                <strong>服务器同步</strong>
                <small>页面与知识库自动双向同步；地址与令牌只保存在本机</small>
              </div>
            </div>

            <label className="kb-field">
              <span>连接码（推荐）</span>
              <div className="kb-key-row">
                <input
                  className="kb-input"
                  value={syncCode}
                  placeholder="粘贴部署完成后输出的 MFSYNC:..."
                  spellCheck={false}
                  autoComplete="off"
                  onChange={(event) => applySyncCode(event.target.value)}
                />
                <button
                  type="button"
                  className="ghost-btn"
                  onClick={() => void runSyncTest()}
                  disabled={syncTesting}
                >
                  {syncTesting ? '测试中…' : '测试连接'}
                </button>
              </div>
              <small>部署脚本会输出一行连接码，粘贴后自动填入下面两项，无需手抄令牌。</small>
            </label>

            {syncTest ? (
              <p className={`kb-step-tip${syncTest.ok ? '' : ' is-error'}`}>{syncTest.message}</p>
            ) : null}

            <label className="kb-field">
              <span>同步服务器</span>
              <input
                className="kb-input"
                value={syncDraft.baseUrl}
                placeholder="/sync-api 或 http://服务器地址:8790/sync-api"
                spellCheck={false}
                onChange={(event) =>
                  setSyncDraft((current) => ({ ...current, baseUrl: event.target.value }))
                }
              />
              <small>
                开发环境默认由 Vite 提供 <code>/sync-api</code>；线上把 <code>/sync-api</code>{' '}
                反向代理到 <code>npm run storage</code>。
              </small>
            </label>

            <label className="kb-field">
              <span>访问令牌（可选）</span>
              <div className="kb-key-row">
                <input
                  className="kb-input"
                  type={showToken ? 'text' : 'password'}
                  value={syncDraft.token}
                  placeholder="与服务器 SYNC_TOKEN 一致"
                  spellCheck={false}
                  autoComplete="off"
                  onChange={(event) =>
                    setSyncDraft((current) => ({ ...current, token: event.target.value }))
                  }
                />
                <button type="button" className="ghost-btn" onClick={() => setShowToken((value) => !value)}>
                  {showToken ? '隐藏' : '显示'}
                </button>
              </div>
              <small>服务端设置 SYNC_TOKEN 后必须填写；服务器未启用令牌时留空即可。</small>
            </label>

            <label className="kb-sync-toggle">
              <input
                type="checkbox"
                checked={syncDraft.auto}
                onChange={(event) =>
                  setSyncDraft((current) => ({ ...current, auto: event.target.checked }))
                }
              />
              <span>自动同步：编辑停止后自动合并上传，启动或回到页面时自动拉取</span>
            </label>

            <div className="kb-endpoint-line">
              <span>同步状态</span>
              <code>
                {syncStatus.running
                  ? '同步中…'
                  : syncStatus.lastError
                    ? syncStatus.lastError
                    : `${lastSyncText}${syncStatus.lastRevision ? ` · r${syncStatus.lastRevision}` : ''}`}
              </code>
            </div>

            {syncStatus.lastMessage && !syncStatus.lastError && !syncStatus.running ? (
              <p className="kb-step-tip">{syncStatus.lastMessage}</p>
            ) : null}

            <div className="kb-sync-actions">
              <button
                type="button"
                className="ghost-btn"
                onClick={() => void syncNow()}
                disabled={syncStatus.running}
              >
                {syncStatus.running ? '同步中…' : '立即同步'}
              </button>
              <span className="muted">同步范围：全部仓库页面 + 知识库资料 / 片段 / 会话</span>
            </div>
          </section>

          <div className="kb-endpoint-line">
            <span>实际请求</span>
            <code>{endpoint || '（未填写地址）'}</code>
          </div>

          {preset.tip ? <p className="kb-step-tip">{preset.tip}</p> : null}

          <div className="kb-cors-note">
            <strong>跨域与生产环境</strong>
            <p>
              开发环境由 Vite 按白名单转发：只认下列前缀，未登记的路径不会转发，dev server 不会变成开放代理。
            </p>
            <p className="kb-proxy-list">
              {PROVIDER_PRESETS.filter((item) => item.proxyPrefix).map((item) => (
                <code key={item.id}>{item.proxyPrefix} → {item.directBaseUrl}</code>
              ))}
            </p>
            {nginxSample ? (
              <>
                <p>生产部署需要为每个前缀配置同样的反向代理，保留 Authorization 请求头。Nginx 示例：</p>
                <pre className="kb-cors-code">{nginxSample}</pre>
              </>
            ) : (
              <p>自定义地址不经过内置代理，需要服务商本身允许跨域，或由你自行部署反向代理。</p>
            )}
            <p>
              错误会按类型提示：鉴权失败、限流/额度不足、模型不存在、跨域拦截、超时。
              无真实 key 时可运行 <code>npm run mock:model</code> 做本地联调。
            </p>
          </div>

          {testResult ? (
            <div className={`kb-banner ${testResult.ok ? 'is-success' : 'is-error'}`}>
              {testResult.ok ? <CheckIcon size={13} /> : null}
              {testResult.message}
            </div>
          ) : null}
        </div>

        <div className="modal-foot">
          <div className="kb-foot-left">
            <button
              type="button"
              className="ghost-btn"
              onClick={() => {
                const fresh = settingsForProvider(draft.provider)
                setDraft({ ...fresh, model: preset.defaultModel, baseUrl: isCustom ? '' : fresh.baseUrl })
                setTestResult(null)
              }}
            >
              恢复默认模型
            </button>
            <button type="button" className="ghost-btn" onClick={() => void runTest()} disabled={testing}>
              {testing ? '测试中…' : '测试连通性'}
            </button>
          </div>
          <button type="button" className="primary-btn" onClick={save}>
            保存
          </button>
        </div>
      </div>
    </div>
  )
}
