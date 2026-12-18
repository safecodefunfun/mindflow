import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { Page } from '../types'
import type { KbCitation, KbMessage, KbMeta, KbSource } from '../lib/kb-types'
import { describeModel, hasModelSettings, loadModelSettings, ModelError, streamChat } from '../lib/model-client'
import { searchForChat } from '../lib/kb-search'
import { searchNotes } from '../lib/note-search'
import { deleteMessage, getSource, listMessages, putMessage } from '../lib/kb-store'
import {
  createRaySession,
  loadCurrentRaySession,
  loadRaySessions,
  raySessionTitle,
  RAY_LEGACY_THREAD,
  RAY_NEW_SESSION_TITLE,
  saveCurrentRaySession,
  saveRaySessions,
} from '../lib/ray-sessions'
import type { RaySession } from '../lib/ray-sessions'
import { AnswerContent, formatTime, Highlight } from './KbBits'
import {
  CheckIcon,
  ChevronDownIcon,
  CloseIcon,
  DatabaseIcon,
  DocIcon,
  PlusIcon,
  RefreshIcon,
  SendIcon,
  StopIcon,
} from './icons'

/** Ray 自己的会话线：与各知识库的问答记录分开存放，但检索仍走知识库 */
export const RAY_THREAD = RAY_LEGACY_THREAD
/** 检索范围里的「笔记」：思维导图节点与 Markdown 正文 */
export const RAY_NOTES_SCOPE = 'notes'

interface RayViewProps {
  kbMetas: KbMeta[]
  docs: Page[]
  scope: string[]
  modelVersion: number
  onToggleScope: (id: string) => void
  onOpenSettings: () => void
  onCreateNote: (title: string, body: string) => void
  onOpenNote: (docId: string, nodeId?: string) => void
  onToast: (message: string) => void
}

function citationNumber(text: string): number[] {
  return [...new Set([...text.matchAll(/\[(\d{1,2})\]/g)].map((match) => Number(match[1])))]
}

function buildNoteBody(question: string, answer: string, citations: KbCitation[], scopeNames: string[]): string {
  const lines = [
    `# ${question}`,
    '',
    `> 来源：知识库 ${scopeNames.join('、') || '（未指定）'} · ${formatTime(Date.now())}`,
    '',
    answer.trim(),
  ]
  if (citations.length) {
    lines.push('', '## 引用资料')
    for (const citation of citations) {
      lines.push('', `[${citation.n}] ${citation.kbName} / ${citation.sourceTitle}`, `> ${citation.snippet}`)
    }
  }
  return lines.join('\n')
}

/** Ray 页面：知识库检索 + 问答，风格对齐 ima copilot 首页 */
export function RayView({
  kbMetas,
  docs,
  scope,
  modelVersion,
  onToggleScope,
  onOpenSettings,
  onCreateNote,
  onOpenNote,
  onToast,
}: RayViewProps) {
  const [messages, setMessages] = useState<KbMessage[]>([])
  const [sessions, setSessions] = useState<RaySession[]>([])
  const [activeSessionId, setActiveSessionId] = useState(
    () => loadCurrentRaySession() ?? RAY_LEGACY_THREAD,
  )
  const [sessionOpen, setSessionOpen] = useState(false)
  const [input, setInput] = useState('')
  const [streamingId, setStreamingId] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [settingsReady, setSettingsReady] = useState(() => hasModelSettings())
  const [modelName, setModelName] = useState(() => describeModel(loadModelSettings()))
  const [scopeOpen, setScopeOpen] = useState(false)
  const [peek, setPeek] = useState<{ citation: KbCitation; source: KbSource | null; missing?: boolean } | null>(null)
  const abortRef = useRef<AbortController | null>(null)
  const messagesRef = useRef<KbMessage[]>([])
  const activeSessionIdRef = useRef(activeSessionId)
  activeSessionIdRef.current = activeSessionId
  const scrollRef = useRef<HTMLDivElement>(null)
  const peekTextRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLTextAreaElement>(null)
  const scopeRef = useRef<HTMLDivElement>(null)
  const sessionRef = useRef<HTMLDivElement>(null)
  messagesRef.current = messages

  useEffect(() => {
    let cancelled = false
    void (async () => {
      try {
        let list = loadRaySessions()
        if (!list.length) {
          // 旧版本只有一条 kbId = "ray" 的会话，首次加载时迁移过来
          const legacy = await listMessages(RAY_LEGACY_THREAD)
          const firstUser = legacy.find((message) => message.role === 'user')
          const last = legacy[legacy.length - 1]
          const session: RaySession = {
            id: RAY_LEGACY_THREAD,
            title: firstUser ? raySessionTitle(firstUser.content) : RAY_NEW_SESSION_TITLE,
            createdAt: firstUser?.createdAt ?? Date.now(),
            updatedAt: last?.createdAt ?? Date.now(),
          }
          list = [session]
          saveRaySessions(list)
          saveCurrentRaySession(session.id)
        }
        const stored = loadCurrentRaySession()
        const activeId =
          stored && list.some((session) => session.id === stored) ? stored : list[0].id
        const thread = await listMessages(activeId)
        if (cancelled) return
        saveCurrentRaySession(activeId)
        setSessions(list)
        setActiveSessionId(activeId)
        activeSessionIdRef.current = activeId
        setMessages(thread)
      } catch {
        if (!cancelled) onToast('读取 Ray 会话失败')
      }
    })()
    return () => {
      cancelled = true
    }
  }, [onToast])

  useEffect(() => {
    const settings = loadModelSettings()
    setSettingsReady(hasModelSettings(settings))
    setModelName(describeModel(settings))
  }, [modelVersion])

  useEffect(() => {
    const element = scrollRef.current
    if (element) element.scrollTop = element.scrollHeight
  }, [messages, streamingId])

  useEffect(() => {
    if (!scopeOpen) return
    const onPointerDown = (event: MouseEvent) => {
      if (scopeRef.current && !scopeRef.current.contains(event.target as Node)) setScopeOpen(false)
    }
    document.addEventListener('mousedown', onPointerDown)
    return () => document.removeEventListener('mousedown', onPointerDown)
  }, [scopeOpen])

  useEffect(() => {
    if (!sessionOpen) return
    const onPointerDown = (event: MouseEvent) => {
      if (sessionRef.current && !sessionRef.current.contains(event.target as Node)) {
        setSessionOpen(false)
      }
    }
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setSessionOpen(false)
    }
    document.addEventListener('mousedown', onPointerDown)
    window.addEventListener('keydown', onKey, true)
    return () => {
      document.removeEventListener('mousedown', onPointerDown)
      window.removeEventListener('keydown', onKey, true)
    }
  }, [sessionOpen])

  useEffect(() => {
    if (!peek) return
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setPeek(null)
    }
    window.addEventListener('keydown', onKey, true)
    const timer = window.setTimeout(() => {
      peekTextRef.current?.querySelector('mark')?.scrollIntoView({ block: 'center' })
    }, 80)
    return () => {
      window.clearTimeout(timer)
      window.removeEventListener('keydown', onKey, true)
    }
  }, [peek])

  useEffect(
    () => () => {
      abortRef.current?.abort()
    },
    [],
  )

  const scopeMetas = useMemo(
    () => kbMetas.filter((item) => scope.includes(item.id)),
    [kbMetas, scope],
  )
  /** 检索范围是否包含本地笔记 */
  const notesInScope = scope.includes(RAY_NOTES_SCOPE)

  const scopeLabel = (() => {
    const parts: string[] = []
    if (scopeMetas.length) {
      parts.push(scopeMetas.length === 1 ? scopeMetas[0].name : `${scopeMetas.length} 个知识库`)
    }
    if (notesInScope) parts.push('笔记')
    if (parts.length) return parts.join(' + ')
    return kbMetas.length || docs.length ? '未选择检索范围' : '全部来源'
  })()

  const persist = useCallback((message: KbMessage) => {
    void putMessage(message).catch(() => onToast('会话保存失败'))
  }, [onToast])

  const touchSession = useCallback((sessionId: string, question: string) => {
    setSessions((current) => {
      const next = current.map((session) =>
        session.id === sessionId
          ? {
              ...session,
              title:
                session.title === RAY_NEW_SESSION_TITLE
                  ? raySessionTitle(question)
                  : session.title,
              updatedAt: Date.now(),
            }
          : session,
      )
      return saveRaySessions(next)
    })
  }, [])

  const switchSession = useCallback(
    async (id: string) => {
      setSessionOpen(false)
      if (id === activeSessionIdRef.current) return
      abortRef.current?.abort()
      setStreamingId(null)
      setInput('')
      setError(null)
      setActiveSessionId(id)
      activeSessionIdRef.current = id
      saveCurrentRaySession(id)
      setMessages([])
      try {
        const list = await listMessages(id)
        if (activeSessionIdRef.current === id) setMessages(list)
      } catch {
        onToast('读取 Ray 会话失败')
      }
    },
    [onToast],
  )

  const newSession = useCallback(() => {
    setSessionOpen(false)
    abortRef.current?.abort()
    setStreamingId(null)
    setError(null)
    setInput('')
    const current = sessions.find((session) => session.id === activeSessionIdRef.current)
    // 当前会话还是空白时不重复建会话，直接聚焦输入框
    if (current && current.title === RAY_NEW_SESSION_TITLE && !messagesRef.current.length) {
      inputRef.current?.focus()
      return
    }
    const session = createRaySession()
    const next = saveRaySessions([session, ...sessions])
    setSessions(next)
    setActiveSessionId(session.id)
    activeSessionIdRef.current = session.id
    saveCurrentRaySession(session.id)
    setMessages([])
    window.setTimeout(() => inputRef.current?.focus(), 0)
  }, [sessions])

  const activeSession = sessions.find((session) => session.id === activeSessionId)
  const activeSessionTitle = activeSession?.title ?? RAY_NEW_SESSION_TITLE

  const ask = useCallback(
    async (question: string) => {
      const trimmed = question.trim()
      if (!trimmed || streamingId) return
      if (!scopeMetas.length && !notesInScope && (kbMetas.length || docs.length)) {
        setError('检索范围里还没有选择知识库或笔记，请在输入框左下角至少选择一个。')
        return
      }
      const settings = loadModelSettings()
      if (!hasModelSettings(settings)) {
        setSettingsReady(false)
        setError('还没有配置模型。请先在「模型设置」中选择服务商、选择或输入模型名，并填入 API key。')
        return
      }
      setSettingsReady(true)
      setError(null)
      setInput('')

      const sessionId = activeSessionIdRef.current || RAY_LEGACY_THREAD
      const scopes = scopeMetas
      const scopeIds = [...scopes.map((item) => item.id), ...(notesInScope ? [RAY_NOTES_SCOPE] : [])]
      const history = messagesRef.current.filter((message) => !message.failed)
      const userMessage: KbMessage = {
        id: `ray${Date.now().toString(36)}u${Math.random().toString(36).slice(2, 5)}`,
        kbId: sessionId,
        role: 'user',
        content: trimmed,
        createdAt: Date.now(),
        scope: scopeIds,
      }
      setMessages((current) => [...current, userMessage])
      persist(userMessage)
      touchSession(sessionId, trimmed)

      const assistantId = `ray${Date.now().toString(36)}a${Math.random().toString(36).slice(2, 5)}`
      const placeholder: KbMessage = {
        id: assistantId,
        kbId: sessionId,
        role: 'assistant',
        content: '',
        createdAt: Date.now(),
        question: trimmed,
        scope: scopeIds,
      }
      setMessages((current) => [...current, placeholder])
      setStreamingId(assistantId)

      const controller = new AbortController()
      abortRef.current = controller
      try {
        const hits = scopes.length
          ? await searchForChat(
              scopes.map((item) => ({ id: item.id, name: item.name })),
              trimmed,
              8,
            )
          : []
        const noteHits = notesInScope ? searchNotes(docs, trimmed, 6) : []
        const kbCitations: KbCitation[] = hits.map((hit, index) => ({
          n: index + 1,
          kbId: hit.source.kbId,
          kbName: hit.kbName,
          sourceId: hit.source.id,
          sourceTitle: hit.source.title,
          chunkId: hit.chunk.id,
          snippet: hit.snippet,
        }))
        const noteCitations: KbCitation[] = noteHits.map((hit, index) => ({
          n: hits.length + index + 1,
          kbId: RAY_NOTES_SCOPE,
          kbName: '笔记',
          sourceId: hit.docId,
          sourceTitle: hit.nodeLabel ? `${hit.docTitle} · ${hit.nodeLabel}` : hit.docTitle,
          chunkId: hit.nodeId ?? 'body',
          snippet: hit.snippet,
        }))
        const citations = [...kbCitations, ...noteCitations]
        const contextParts = [
          ...hits.map(
            (hit, index) =>
              `[${index + 1}] 来源：${hit.kbName} / ${hit.source.title}\n${hit.chunk.text.slice(0, 1200)}`,
          ),
          ...noteHits.map(
            (hit, index) =>
              `[${hits.length + index + 1}] 来源：笔记 / ${hit.docTitle}${hit.nodeLabel ? ` / ${hit.nodeLabel}` : ''}\n${hit.text.slice(0, 1200)}`,
          ),
        ]
        const context = contextParts.length
          ? contextParts.join('\n\n')
          : '（没有检索到相关资料）'
        const system = [
          '你是 Ray，一个知识库与笔记问答助手。只依据下面给出的资料回答，不要编造资料之外的事实。',
          '回答时在相关句子后用 [编号] 标注引用，编号必须来自下面的资料列表。',
          '如果资料不足以回答，请明确说明缺少什么，并建议补充哪些资料。',
          '',
          '资料列表：',
          context,
        ].join('\n')
        const requestMessages = [
          { role: 'system' as const, content: system },
          ...history.slice(-6).map((message) => ({
            role: message.role,
            content: message.content,
          })),
          { role: 'user' as const, content: trimmed },
        ]
        const answer = await streamChat({
          settings,
          messages: requestMessages,
          signal: controller.signal,
          onDelta: (_delta, full) => {
            setMessages((current) =>
              current.map((message) => (message.id === assistantId ? { ...message, content: full } : message)),
            )
          },
        })
        const used = new Set(citationNumber(answer))
        const finalMessage: KbMessage = {
          ...placeholder,
          content: answer,
          citations: citations.filter((citation) => used.has(citation.n)),
        }
        setMessages((current) =>
          current.map((message) => (message.id === assistantId ? finalMessage : message)),
        )
        persist(finalMessage)
      } catch (caught) {
        const err = caught instanceof ModelError ? caught : null
        if (err?.kind === 'abort') {
          const partial = messagesRef.current.find((message) => message.id === assistantId)?.content ?? ''
          if (partial.trim()) {
            const partialMessage: KbMessage = { ...placeholder, content: partial, citations: [] }
            setMessages((current) =>
              current.map((message) => (message.id === assistantId ? partialMessage : message)),
            )
            persist(partialMessage)
          } else {
            setMessages((current) => current.filter((message) => message.id !== assistantId))
          }
          onToast('已停止生成')
        } else {
          const message = err?.message ?? (caught instanceof Error ? caught.message : '调用模型失败')
          const failedMessage: KbMessage = { ...placeholder, content: message, failed: true }
          setMessages((current) =>
            current.map((item) => (item.id === assistantId ? failedMessage : item)),
          )
          persist(failedMessage)
          setError(message)
        }
      } finally {
        abortRef.current = null
        setStreamingId(null)
      }
    },
    [docs, kbMetas, notesInScope, onToast, persist, scopeMetas, streamingId, touchSession],
  )

  const stop = () => {
    abortRef.current?.abort()
  }

  const regenerate = (message: KbMessage) => {
    if (streamingId || !message.question) return
    const question = message.question
    setMessages((current) => current.filter((item) => item.id !== message.id))
    void deleteMessage(message.id)
    void ask(question)
  }

  const saveAsNote = (message: KbMessage) => {
    const question = message.question ?? '知识库问答'
    const title = `问答：${question.replace(/\s+/g, ' ').slice(0, 24)}`
    const scopeNames = [
      ...scopeMetas.map((item) => item.name),
      ...(notesInScope ? ['笔记'] : []),
    ]
    onCreateNote(title, buildNoteBody(question, message.content, message.citations ?? [], scopeNames))
  }

  const openCitation = (citation: KbCitation) => {
    // 笔记来源直接跳到对应文档 / 节点
    if (citation.kbId === RAY_NOTES_SCOPE) {
      onOpenNote(citation.sourceId, citation.chunkId !== 'body' ? citation.chunkId : undefined)
      return
    }
    void getSource(citation.sourceId)
      .then((source) => setPeek({ citation, source, missing: !source }))
      .catch(() => setPeek({ citation, source: null, missing: true }))
  }

  const renderComposer = (docked: boolean) => (
    <div className={`ray-composer${docked ? ' is-docked' : ''}`}>
      <textarea
        ref={inputRef}
        className="ray-input"
        value={input}
        rows={docked ? 1 : 2}
        placeholder="有问题尽管问 Ray"
        title="Enter 发送 · Shift+Enter 换行"
        onChange={(event) => setInput(event.target.value)}
        onKeyDown={(event) => {
          if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
            event.preventDefault()
            void ask(input)
          }
        }}
        disabled={Boolean(streamingId)}
      />
      <div className="ray-composer-foot">
        <button type="button" className="ray-chip" title="模型设置" onClick={onOpenSettings}>
          <span className={`ray-dot${settingsReady ? '' : ' is-warn'}`} />
          <span>{settingsReady ? modelName || '已配置模型' : '未配置模型'}</span>
          <ChevronDownIcon size={12} />
        </button>
        <div className="ray-scope-wrap" ref={scopeRef}>
          <button
            type="button"
            className={`ray-chip${scopeOpen ? ' is-open' : ''}`}
            title="选择检索范围"
            onClick={() => setScopeOpen((value) => !value)}
          >
            <DatabaseIcon size={14} />
            <span>{scopeLabel}</span>
            <ChevronDownIcon size={12} />
          </button>
          {scopeOpen ? (
            <div className="ray-scope-menu" role="listbox" aria-multiselectable="true">
              <div className="ray-scope-head">
                <span>检索范围</span>
                <span className="ray-scope-count">
                  {scopeMetas.length + (notesInScope ? 1 : 0)}/{kbMetas.length + 1}
                </span>
              </div>
              <button
                type="button"
                className={`ray-scope-item${notesInScope ? ' is-on' : ''}`}
                role="option"
                aria-selected={notesInScope}
                onClick={() => onToggleScope(RAY_NOTES_SCOPE)}
              >
                <span className="ray-scope-check">{notesInScope ? <CheckIcon size={11} /> : null}</span>
                <span className="ray-scope-name">笔记（导图 / 文档）</span>
                <span className="ray-scope-meta">{docs.length} 篇</span>
              </button>
              {kbMetas.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  className={`ray-scope-item${scope.includes(item.id) ? ' is-on' : ''}`}
                  role="option"
                  aria-selected={scope.includes(item.id)}
                  onClick={() => onToggleScope(item.id)}
                >
                  <span className="ray-scope-check">{scope.includes(item.id) ? <CheckIcon size={11} /> : null}</span>
                  <span className="ray-scope-name">{item.name}</span>
                  <span className="ray-scope-meta">{item.sourceCount} 资料</span>
                </button>
              ))}
              {!kbMetas.length ? (
                <div className="ray-scope-empty">还没有知识库，可在「知识库」里新建并导入资料；笔记始终可检索</div>
              ) : null}
            </div>
          ) : null}
        </div>
        <span className="ray-foot-spacer" />
        {streamingId ? (
          <button type="button" className="ray-send is-stop" title="停止生成" onClick={stop}>
            <StopIcon size={15} />
          </button>
        ) : (
          <button
            type="button"
            className="ray-send"
            title={
              !scopeMetas.length && !notesInScope && (kbMetas.length || docs.length)
                ? '请先选择检索范围'
                : '发送'
            }
            disabled={!input.trim() || (!scopeMetas.length && !notesInScope && (kbMetas.length > 0 || docs.length > 0))}
            onClick={() => void ask(input)}
          >
            <SendIcon size={16} />
          </button>
        )}
      </div>
    </div>
  )

  const empty = !messages.length && !streamingId

  return (
    <div className={`ray-view${empty ? ' is-empty' : ''}`}>
      <div className="ray-session-bar">
        <div className="ray-session-picker" ref={sessionRef}>
          <button
            type="button"
            className={`ray-session-btn${sessionOpen ? ' is-open' : ''}`}
            title="切换 Ray 会话"
            aria-haspopup="listbox"
            aria-expanded={sessionOpen}
            onClick={() => setSessionOpen((value) => !value)}
          >
            <span className="ray-session-dot" />
            <span className="ray-session-current">{activeSessionTitle}</span>
            <ChevronDownIcon size={13} />
          </button>
          {sessionOpen ? (
            <div className="ray-session-menu" role="listbox" aria-label="Ray 会话">
              <div className="ray-session-head">
                <span>会话</span>
                <span>{sessions.length}</span>
              </div>
              {sessions.map((session) => (
                <button
                  key={session.id}
                  type="button"
                  className={`ray-session-item${session.id === activeSessionId ? ' is-active' : ''}`}
                  role="option"
                  aria-selected={session.id === activeSessionId}
                  onClick={() => void switchSession(session.id)}
                >
                  <span className="ray-session-item-main">
                    <span className="ray-session-item-title">{session.title}</span>
                    <span className="ray-session-item-meta">{formatTime(session.updatedAt)}</span>
                  </span>
                  {session.id === activeSessionId ? <CheckIcon size={12} /> : null}
                </button>
              ))}
              {!sessions.length ? <div className="ray-session-empty">还没有会话</div> : null}
            </div>
          ) : null}
        </div>
        <button
          type="button"
          className="ray-session-new"
          title="新建会话"
          aria-label="新建会话"
          onClick={newSession}
        >
          <PlusIcon size={15} />
        </button>
      </div>

      {error ? (
        <div className="kb-banner is-error ray-banner">
          <span>{error}</span>
          <button type="button" className="kb-text-btn" onClick={onOpenSettings}>
            去设置
          </button>
        </div>
      ) : null}

      {empty ? (
        <div className="ray-home">
          <div className="ray-home-inner">
            <span className="ray-pill">
              <span className="ray-pill-dot" />
              {kbMetas.length || docs.length
                ? `已连接 ${kbMetas.length} 个知识库 · ${docs.length} 篇笔记`
                : '还没有可检索的内容'}
            </span>
            <div className="ray-lockup" role="img" aria-label="Ray copilot">
              <img
                className="ray-lockup-avatar"
                src="/brand/ray/svg/ray-avatar.svg"
                width={68}
                height={68}
                alt=""
              />
              <span className="ray-lockup-type">
                <span className="ray-lockup-name">Ray</span>
                <span className="ray-lockup-sub">copilot</span>
              </span>
            </div>
            {renderComposer(false)}
          </div>
        </div>
      ) : (
        <>
          <div className="ray-thread" ref={scrollRef}>
            <div className="ray-thread-inner">
              {messages.map((message) =>
                message.role === 'user' ? (
                  <div key={message.id} id={`ray-msg-${message.id}`} className="ray-msg is-user">
                    <div className="ray-bubble">{message.content}</div>
                  </div>
                ) : (
                  <div
                    key={message.id}
                    id={`ray-msg-${message.id}`}
                    className={`ray-msg is-assistant${message.failed ? ' is-failed' : ''}`}
                  >
                    <span className="ray-msg-avatar">
                      <img
                        src={
                          message.id === streamingId && !message.content
                            ? '/brand/ray/svg/ray-thinking.svg'
                            : '/brand/ray/svg/ray-avatar-24.svg'
                        }
                        width={26}
                        height={26}
                        alt=""
                      />
                    </span>
                    <div className="ray-msg-body">
                      {message.failed ? (
                        <p className="kb-msg-failed">{message.content}</p>
                      ) : (
                        <AnswerContent
                          content={message.content}
                          citations={message.citations ?? []}
                          onCite={openCitation}
                          streaming={message.id === streamingId}
                        />
                      )}
                      {message.citations?.length ? (
                        <div className="kb-citation-list">
                          {message.citations.map((citation) => (
                            <button
                              key={citation.n}
                              type="button"
                              className="kb-citation-chip"
                              title={citation.snippet}
                              onClick={() => openCitation(citation)}
                            >
                              <b>{citation.n}</b>
                              <span>
                                {citation.kbName} · {citation.sourceTitle}
                              </span>
                            </button>
                          ))}
                        </div>
                      ) : null}
                      <div className="ray-msg-foot">
                        <span>{formatTime(message.createdAt)}</span>
                        {message.id === streamingId ? (
                          <span className="kb-msg-streaming">
                            <img src="/brand/ray/svg/ray-loading.svg" width={14} height={14} alt="" />
                            生成中…
                          </span>
                        ) : (
                          <>
                            <button type="button" className="kb-text-btn" onClick={() => regenerate(message)}>
                              <RefreshIcon size={12} />
                              {message.failed ? '重试' : '重新生成'}
                            </button>
                            {!message.failed ? (
                              <button type="button" className="kb-text-btn" onClick={() => saveAsNote(message)}>
                                <DocIcon size={12} />
                                保存为笔记
                              </button>
                            ) : null}
                          </>
                        )}
                      </div>
                    </div>
                  </div>
                ),
              )}
            </div>
          </div>
          <div className="ray-dock">{renderComposer(true)}</div>
        </>
      )}

      {peek ? (
        <div className="modal-backdrop" onClick={() => setPeek(null)}>
          <div
            className="modal kb-dialog kb-citation-peek"
            role="dialog"
            aria-label="引用原文"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="modal-head">
              <div>
                <h2>
                  引用 [{peek.citation.n}] · {peek.citation.sourceTitle}
                </h2>
                <p className="modal-sub">{peek.citation.kbName} · 已定位到命中的原文片段</p>
              </div>
              <button type="button" className="icon-btn" onClick={() => setPeek(null)}>
                <CloseIcon size={15} />
              </button>
            </div>
            {peek.source ? (
              <>
                <div className="kb-preview-meta">
                  <span>来源：{peek.source.source}</span>
                  <span>类型：{peek.source.kind.toUpperCase()}</span>
                  {peek.source.url ? (
                    <a href={peek.source.url} target="_blank" rel="noreferrer">
                      {peek.source.url}
                    </a>
                  ) : null}
                </div>
                <div className="kb-citation-text" ref={peekTextRef}>
                  <Highlight text={peek.source.text || peek.citation.snippet} query={peek.citation.snippet} />
                </div>
              </>
            ) : (
              <p className="kb-preview-muted">这条资料已被删除，无法定位原文。</p>
            )}
            <div className="modal-foot">
              <button type="button" className="primary-btn" onClick={() => setPeek(null)}>
                关闭
              </button>
            </div>
          </div>
        </div>
      ) : null}
    </div>
  )
}
