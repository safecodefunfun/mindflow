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
import {
  changePassword,
  loadAuth,
  loadAuthServer,
  login,
  logout,
  register,
  saveAuthServer,
  syncServerOrigin,
  type AuthUser,
} from '../lib/auth'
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
  const [authUser, setAuthUser] = useState<AuthUser | null>(() => loadAuth())
  const [authServer, setAuthServer] = useState(() => loadAuthServer() || syncServerOrigin())
  const [authMode, setAuthMode] = useState<'login' | 'register'>('login')
  const [authUsername, setAuthUsername] = useState('')
  const [authPassword, setAuthPassword] = useState('')
  const [authBusy, setAuthBusy] = useState(false)
  const [authError, setAuthError] = useState<string | null>(null)
  const [showAuthPwd, setShowAuthPwd] = useState(false)
  const [pwdBusy, setPwdBusy] = useState(false)
  const [authOldPassword, setAuthOldPassword] = useState('')
  const [authNewPassword, setAuthNewPassword] = useState('')
  const [authShowPwdChange, setAuthShowPwdChange] = useState(false)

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
    setAuthUser(loadAuth())
    setAuthServer(loadAuthServer() || syncServerOrigin())
    setAuthMode('login')
    setAuthUsername('')
    setAuthPassword('')
    setAuthError(null)
    setShowAuthPwd(false)
    setPwdBusy(false)
    setAuthOldPassword('')
    setAuthNewPassword('')
    setAuthShowPwdChange(false)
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

  /** 账户服务器：立即保存供认证使用，同时同步到同步服务器地址 */
  const updateAuthServer = (value: string) => {
    setAuthServer(value)
    saveAuthServer(value)
    const origin = value.trim().replace(/\/+$/, '').replace(/\/auth-api$/i, '')
    if (origin) {
      const next = { ...syncDraft, baseUrl: normalizeSyncBase(`${origin}/sync-api`) }
      setSyncDraft(next)
      saveSyncSettings(next)
      window.dispatchEvent(new Event('mindflow:sync-settings'))
    }
  }

  const runAuth = async () => {
    const username = authUsername.trim()
    if (!username || !authPassword) {
      setAuthError('请填写用户名和密码')
      return
    }
    setAuthBusy(true)
    setAuthError(null)
    const error =
      authMode === 'login'
        ? await login(username, authPassword)
        : await register(username, authPassword)
    setAuthBusy(false)
    if (error) {
      setAuthError(error)
      return
    }
    if (authMode === 'register') {
      setAuthMode('login')
      setAuthPassword('')
      onToast('注册成功，请登录')
      return
    }
    setAuthUser(loadAuth())
    setAuthPassword('')
    onToast(`已登录：${loadAuth()?.username ?? ''}`)

    // 登录后默认开启自动同步：不用再手动勾「自动同步」、再点「立即同步」。
    // 只在已经配了真实同步服务器地址（http/https）时开启，避免把相对路径
    // 当作可同步的服务器（桌面端 /sync-api 没有后端时会一直报错）。
    const afterLogin = loadSyncSettings()
    if (/^https?:\/\//i.test(afterLogin.baseUrl) && !afterLogin.auto) {
      const next = { ...afterLogin, auto: true }
      saveSyncSettings(next)
      setSyncDraft(next)
      window.dispatchEvent(new Event('mindflow:sync-settings'))
    }
  }

  const runLogout = async () => {
    await logout()
    setAuthUser(null)
    onToast('已退出登录')
  }

  const runChangePassword = async () => {
    if (!authOldPassword.trim() || !authNewPassword.trim()) {
      setAuthError('请填写旧密码和新密码')
      return
    }
    setPwdBusy(true)
    setAuthError(null)
    const error = await changePassword(authOldPassword, authNewPassword)
    setPwdBusy(false)
    if (error) {
      setAuthError(error)
      return
    }
    setAuthOldPassword('')
    setAuthNewPassword('')
    setShowAuthPwd(false)
    onToast('密码已修改')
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
            <p className="modal-sub">账户 · AI 模型 · 服务器同步 · key / 令牌只保存在本机</p>
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <CloseIcon size={15} />
          </button>
        </div>

        <div className="kb-settings-body">
          {/* 账户：登录 / 注册 / 退出 */}
          <section className="kb-step">
            <div className="kb-step-head">
              <span className="kb-step-num">0</span>
              <div>
                <strong>账户</strong>
                <small>登录后同步与文件上传按账户隔离 · 令牌只保存在本机</small>
              </div>
            </div>
            <div className="kb-auth-server">
              <label htmlFor="auth-server">服务器</label>
              <input
                id="auth-server"
                value={authServer}
                placeholder="http://服务器IP 或域名"
                spellCheck={false}
                onChange={(event) => updateAuthServer(event.target.value)}
              />
              <small>注册 / 登录与同步使用同一台服务器，可填根地址或含 /auth-api 的地址</small>
            </div>
            {authUser ? (
              <div className="kb-account">
                <div className="kb-account-info">
                  <strong>{authUser.username}</strong>
                  <small>已登录 · 同步数据按账户隔离</small>
                </div>
                <div className="kb-account-actions">
                  <button type="button" className="ghost-btn" onClick={() => setAuthShowPwdChange(true)}>
                    修改密码
                  </button>
                  <button type="button" className="ghost-btn" onClick={runLogout}>
                    退出登录
                  </button>
                </div>
                {authShowPwdChange && (
                  <div className="kb-auth-form kb-auth-form-inline">
                    <input
                      type="password"
                      value={authOldPassword}
                      placeholder="旧密码"
                      onChange={(event) => setAuthOldPassword(event.target.value)}
                    />
                    <input
                      type="password"
                      value={authNewPassword}
                      placeholder="新密码（至少 6 位）"
                      onChange={(event) => setAuthNewPassword(event.target.value)}
                    />
                    <button type="button" className="primary-btn" onClick={runChangePassword} disabled={pwdBusy}>
                      {pwdBusy ? '提交中…' : '确认修改'}
                    </button>
                    <button type="button" className="ghost-btn" onClick={() => setAuthShowPwdChange(false)}>
                      取消
                    </button>
                  </div>
                )}
              </div>
            ) : (
              <div className="kb-auth-form">
                <div className="kb-auth-tabs" role="tablist">
                  <button
                    type="button"
                    role="tab"
                    aria-selected={authMode === 'login'}
                    className={authMode === 'login' ? 'is-active' : ''}
                    onClick={() => setAuthMode('login')}
                  >
                    登录
                  </button>
                  <button
                    type="button"
                    role="tab"
                    aria-selected={authMode === 'register'}
                    className={authMode === 'register' ? 'is-active' : ''}
                    onClick={() => setAuthMode('register')}
                  >
                    注册
                  </button>
                </div>
                <input
                  value={authUsername}
                  placeholder="用户名（字母、数字、下划线或中文，2-32 位）"
                  onChange={(event) => setAuthUsername(event.target.value)}
                  autoComplete="username"
                />
                <input
                  type={showAuthPwd ? 'text' : 'password'}
                  value={authPassword}
                  placeholder="密码（至少 6 位）"
                  onChange={(event) => setAuthPassword(event.target.value)}
                  autoComplete={authMode === 'login' ? 'current-password' : 'new-password'}
                />
                <div className="kb-auth-row">
                  <button type="button" className="primary-btn" onClick={runAuth} disabled={authBusy}>
                    {authBusy ? '请稍候…' : authMode === 'login' ? '登录' : '注册'}
                  </button>
                  <button
                    type="button"
                    className="ghost-btn"
                    aria-label={showAuthPwd ? '隐藏密码' : '显示密码'}
                    onClick={() => setShowAuthPwd((value) => !value)}
                  >
                    {showAuthPwd ? '隐藏' : '显示'}
                  </button>
                </div>
                {authError && <p className="kb-auth-error">{authError}</p>}
              </div>
            )}
          </section>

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
