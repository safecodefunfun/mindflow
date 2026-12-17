import { useEffect, useMemo, useState } from 'react'
import type { KbMessage, KbMeta } from '../lib/kb-types'
import { clearMessages, listMessages } from '../lib/kb-store'
import { formatTime } from './KbBits'
import { RAY_THREAD } from './RayView'
import { ArrowLeftIcon, CheckIcon, ChevronDownIcon, DatabaseIcon, DocIcon, PlusIcon, SearchIcon } from './icons'

interface RaySidebarProps {
  kbMetas: KbMeta[]
  scope: string[]
  version: number
  threadVersion: number
  noteCount: number
  notesInScope: boolean
  onToggleNotes: () => void
  onBack: () => void
  onToggleScope: (id: string) => void
  onJump: (id: string) => void
  onFocusComposer: () => void
  onNewThread: () => void
  onToast: (message: string) => void
}

interface Group {
  label: string
  items: KbMessage[]
}

function groupMessages(list: KbMessage[]): Group[] {
  const startOfToday = new Date()
  startOfToday.setHours(0, 0, 0, 0)
  const todayStart = startOfToday.getTime()
  const thirtyDaysAgo = Date.now() - 30 * 24 * 60 * 60 * 1000
  const groups: Group[] = [
    { label: '今天', items: [] },
    { label: '过去 30 天', items: [] },
    { label: '更早', items: [] },
  ]
  for (const item of list) {
    if (item.createdAt >= todayStart) groups[0].items.push(item)
    else if (item.createdAt >= thirtyDaysAgo) groups[1].items.push(item)
    else groups[2].items.push(item)
  }
  return groups.filter((group) => group.items.length)
}

/** Ray 页第二列：会话历史、知识库范围、新对话 */
export function RaySidebar({
  kbMetas,
  scope,
  version,
  threadVersion,
  noteCount,
  notesInScope,
  onToggleNotes,
  onBack,
  onToggleScope,
  onJump,
  onFocusComposer,
  onNewThread,
  onToast,
}: RaySidebarProps) {
  const [history, setHistory] = useState<KbMessage[]>([])
  const [kbOpen, setKbOpen] = useState(false)
  const [searchOpen, setSearchOpen] = useState(false)
  const [query, setQuery] = useState('')

  useEffect(() => {
    let cancelled = false
    void listMessages(RAY_THREAD)
      .then((list) => {
        if (!cancelled) setHistory(list)
      })
      .catch(() => {
        if (!cancelled) onToast('读取 Ray 会话失败')
      })
    return () => {
      cancelled = true
    }
  }, [version, threadVersion, onToast])

  const questions = useMemo(() => {
    const list = history.filter((item) => item.role === 'user')
    const seen = new Set<string>()
    return list
      .filter((item) => {
        if (seen.has(item.content)) return false
        seen.add(item.content)
        return true
      })
      .sort((a, b) => b.createdAt - a.createdAt)
      .filter((item) => (query.trim() ? item.content.includes(query.trim()) : true))
      .slice(0, 30)
  }, [history, query])

  const groups = useMemo(() => groupMessages(questions), [questions])
  const totalSources = kbMetas.reduce((sum, kb) => sum + kb.sourceCount, 0)

  const newThread = () => {
    if (!history.length) {
      onFocusComposer()
      return
    }
    if (!window.confirm('开启新对话会清空 Ray 当前的会话记录，确定吗？')) return
    void clearMessages(RAY_THREAD)
      .then(() => {
        setHistory([])
        onNewThread()
        onFocusComposer()
      })
      .catch(() => onToast('清空会话失败'))
  }

  return (
    <aside className="sidebar ray-side" aria-label="Ray 会话">
      <div className="ray-side-head">
        <button type="button" className="icon-btn" title="收起列表栏" aria-label="收起列表栏" onClick={onBack}>
          <ArrowLeftIcon size={16} />
        </button>
        <span className="ray-side-title">Ray</span>
        <button type="button" className="icon-btn" title="新对话" aria-label="新对话" onClick={newThread}>
          <PlusIcon size={16} />
        </button>
      </div>

      <div className="ray-side-nav">
        <button type="button" className="ray-nav-row is-active" onClick={onFocusComposer}>
          <span className="ray-nav-icon is-ray">
            <img src="/brand/ray/svg/ray-avatar-24.svg" width={18} height={18} alt="" />
          </span>
          <span className="ray-nav-text">
            <b>问问 Ray</b>
            <small>在知识库里检索，回答带引用</small>
          </span>
          <span className="ray-nav-tag">快捷问答</span>
        </button>

        <button
          type="button"
          className={`ray-nav-row${kbOpen ? ' is-open' : ''}`}
          aria-expanded={kbOpen}
          onClick={() => setKbOpen((value) => !value)}
        >
          <span className="ray-nav-icon">
            <DatabaseIcon size={16} />
          </span>
          <span className="ray-nav-text">
            <b>我的知识库</b>
            <small>
              {kbMetas.length} 个 · {totalSources} 份资料
            </small>
          </span>
          <ChevronDownIcon size={13} />
        </button>

        {kbOpen ? (
          <div className="ray-kb-list">
            {kbMetas.length ? (
              kbMetas.map((kb) => (
                <button
                  key={kb.id}
                  type="button"
                  className={`ray-kb-row${scope.includes(kb.id) ? ' is-on' : ''}`}
                  onClick={() => onToggleScope(kb.id)}
                  title={scope.includes(kb.id) ? '从检索范围中移除' : '加入检索范围'}
                >
                  <span className="ray-kb-check">{scope.includes(kb.id) ? <CheckIcon size={10} /> : null}</span>
                  <span className="ray-kb-name">{kb.name}</span>
                  <span className="ray-kb-count">{kb.sourceCount}</span>
                </button>
              ))
            ) : (
              <p className="ray-kb-empty">还没有知识库，先在侧栏里新建。</p>
            )}
          </div>
        ) : null}

        <button
          type="button"
          className="ray-nav-row"
          aria-pressed={notesInScope}
          title={notesInScope ? '从检索范围中移除笔记' : '把笔记加入检索范围'}
          onClick={onToggleNotes}
        >
          <span className="ray-nav-icon">
            <DocIcon size={16} />
          </span>
          <span className="ray-nav-text">
            <b>笔记</b>
            <small>{noteCount} 篇 · 导图节点与文档正文</small>
          </span>
          <span className={`ray-note-check${notesInScope ? ' is-on' : ''}`}>
            {notesInScope ? <CheckIcon size={10} /> : null}
          </span>
        </button>

        <div className="ray-side-divider" />

        <div className="ray-hist-head">
          <span>会话历史</span>
          <button
            type="button"
            className={`icon-btn is-mini${searchOpen ? ' is-active' : ''}`}
            title="搜索历史"
            aria-label="搜索历史"
            onClick={() => setSearchOpen((value) => !value)}
          >
            <SearchIcon size={14} />
          </button>
        </div>

        {searchOpen ? (
          <input
            className="ray-hist-search-input"
            value={query}
            placeholder="搜索提问"
            autoFocus
            onChange={(event) => setQuery(event.target.value)}
          />
        ) : null}

        <div className="ray-hist">
          {groups.length ? (
            groups.map((group) => (
              <div key={group.label} className="ray-hist-group">
                <div className="ray-hist-label">{group.label}</div>
                {group.items.map((item) => (
                  <button
                    key={item.id}
                    type="button"
                    className="ray-hist-row"
                    title={item.content}
                    onClick={() => onJump(item.id)}
                  >
                    <DocIcon size={13} />
                    <span className="ray-hist-text">
                      <b>{item.content}</b>
                      <small>{formatTime(item.createdAt)}</small>
                    </span>
                  </button>
                ))}
              </div>
            ))
          ) : (
            <p className="ray-hist-empty">{query.trim() ? '没有匹配的提问' : '还没有提问记录'}</p>
          )}
        </div>
      </div>

      <div className="ray-side-foot">提问记录只保存在这台设备的浏览器里</div>
    </aside>
  )
}
