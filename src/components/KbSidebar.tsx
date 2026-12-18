import { useEffect, useRef, useState } from 'react'
import type { KbMeta } from '../lib/kb-types'
import { formatTime } from './KbBits'
import { KbCover } from './KbCover'
import { ChevronLeftIcon, DatabaseIcon, EditIcon, PlusIcon, TrashIcon } from './icons'

interface KbSidebarProps {
  kbMetas: KbMeta[]
  activeKbId: string | null
  onSelect: (id: string) => void
  onCreate: () => void
  onRename: (id: string, name: string) => void
  onDelete: (id: string) => void
  onCollapse: () => void
}

/** 知识库页第二列：知识库列表 */
export function KbSidebar({
  kbMetas,
  activeKbId,
  onSelect,
  onCreate,
  onRename,
  onDelete,
  onCollapse,
}: KbSidebarProps) {
  const [renamingId, setRenamingId] = useState<string | null>(null)
  const [draft, setDraft] = useState('')
  const cancelled = useRef(false)
  const inputRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    if (!renamingId) return
    inputRef.current?.focus()
    inputRef.current?.select()
  }, [renamingId])

  const startRename = (kb: KbMeta) => {
    cancelled.current = false
    setDraft(kb.name)
    setRenamingId(kb.id)
  }

  const finishRename = (kb: KbMeta) => {
    if (cancelled.current) {
      setRenamingId(null)
      return
    }
    const value = draft.trim()
    if (value && value !== kb.name) onRename(kb.id, value)
    setRenamingId(null)
  }

  const totalSources = kbMetas.reduce((sum, kb) => sum + kb.sourceCount, 0)

  return (
    <aside className="sidebar kb-side" aria-label="知识库列表">
      <div className="sidebar-head">
        <button
          type="button"
          className="sidebar-collapse"
          title="收起列表栏"
          aria-label="收起列表栏"
          onClick={onCollapse}
        >
          <ChevronLeftIcon size={20} />
        </button>
        <span className="sidebar-title">知识库</span>
        <span className="sidebar-actions">
          <button
            type="button"
            className="sidebar-add"
            title="新建知识库"
            aria-label="新建知识库"
            onClick={onCreate}
          >
            <PlusIcon size={20} />
          </button>
        </span>
      </div>
      <p className="sidebar-hint">
        {kbMetas.length} 个知识库 · {totalSources} 条资料
      </p>

      <div className="tree-scroll">
        {kbMetas.length ? (
          <ul className="kb-tree-list">
            {kbMetas.map((kb) => {
              const current = activeKbId === kb.id
              const renaming = renamingId === kb.id
              return (
                <li key={kb.id} className={`kb-tree-row${current ? ' is-current' : ''}`}>
                  {renaming ? (
                    <input
                      ref={inputRef}
                      className="kb-tree-rename"
                      value={draft}
                      spellCheck={false}
                      aria-label="重命名知识库"
                      onChange={(event) => setDraft(event.target.value)}
                      onBlur={() => finishRename(kb)}
                      onKeyDown={(event) => {
                        event.stopPropagation()
                        if (event.key === 'Enter') {
                          event.preventDefault()
                          finishRename(kb)
                        } else if (event.key === 'Escape') {
                          event.preventDefault()
                          cancelled.current = true
                          setRenamingId(null)
                        }
                      }}
                    />
                  ) : (
                    <>
                      <button
                        type="button"
                        className="kb-tree-main"
                        title={`${kb.name} · ${kb.sourceCount} 条资料`}
                        onClick={() => onSelect(kb.id)}
                        onDoubleClick={() => startRename(kb)}
                      >
                        <span className="kb-tree-icon">
                          {kb.cover ? (
                            <KbCover cover={kb.cover} size={24} className="kb-tree-cover" />
                          ) : (
                            <DatabaseIcon size={20} />
                          )}
                        </span>
                        <span className="kb-tree-text">
                          <span className="kb-tree-name">{kb.name}</span>
                          <span className="kb-tree-meta">
                            {kb.sourceCount} 条资料 · {formatTime(kb.updatedAt)}
                          </span>
                        </span>
                      </button>
                      <span className="kb-tree-actions">
                        <button
                          type="button"
                          className="kb-tree-action"
                          title="重命名"
                          aria-label="重命名"
                          onClick={() => startRename(kb)}
                        >
                          <EditIcon size={16} />
                        </button>
                        <button
                          type="button"
                          className="kb-tree-action is-danger"
                          title="删除知识库"
                          aria-label="删除知识库"
                          onClick={() => onDelete(kb.id)}
                        >
                          <TrashIcon size={16} />
                        </button>
                      </span>
                    </>
                  )}
                </li>
              )
            })}
          </ul>
        ) : (
          <div className="kb-side-empty">
            <DatabaseIcon size={24} />
            <p>还没有知识库</p>
            <span>新建后可以导入 PDF、Word、网页或粘贴文本</span>
          </div>
        )}
      </div>

      <div className="ray-side-foot">知识库资料保存在这台设备的浏览器里</div>
    </aside>
  )
}
