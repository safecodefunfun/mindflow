import { useEffect, useState } from 'react'
import type { KbMeta } from '../lib/kb-types'
import { CloseIcon, DatabaseIcon, PlusIcon } from './icons'

interface KbPickerModalProps {
  nodeTitle: string
  kbs: KbMeta[]
  busy?: boolean
  onPick: (kbId: string) => void
  onCreate: (name: string) => void
  onClose: () => void
}

/** 从画布节点加入知识库时选择目标知识库 */
export function KbPickerModal({ nodeTitle, kbs, busy, onPick, onCreate, onClose }: KbPickerModalProps) {
  const [newName, setNewName] = useState('')

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKey, true)
    return () => window.removeEventListener('keydown', onKey, true)
  }, [onClose])

  const create = () => {
    const value = newName.trim()
    if (!value) return
    onCreate(value)
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal kb-dialog kb-picker-modal"
        role="dialog"
        aria-label="加入知识库"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head">
          <div>
            <h2>加入知识库</h2>
            <p className="modal-sub">把节点「{nodeTitle || '空白节点'}」及其子节点、笔记整理为一条资料</p>
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <CloseIcon size={15} />
          </button>
        </div>

        {kbs.length ? (
          <ul className="kb-picker-list">
            {kbs.map((kb) => (
              <li key={kb.id}>
                <button type="button" disabled={busy} onClick={() => onPick(kb.id)}>
                  <span className="kb-picker-icon">
                    <DatabaseIcon size={15} />
                  </span>
                  <span className="kb-picker-main">
                    <strong>{kb.name}</strong>
                    <small>{kb.sourceCount} 条资料</small>
                  </span>
                  <PlusIcon size={14} />
                </button>
              </li>
            ))}
          </ul>
        ) : (
          <p className="kb-preview-muted">还没有知识库，先在下面创建一个。</p>
        )}

        <div className="kb-picker-create">
          <input
            className="kb-input"
            value={newName}
            placeholder="新建知识库名称"
            spellCheck={false}
            onChange={(event) => setNewName(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') create()
            }}
          />
          <button type="button" className="ghost-btn" disabled={busy || !newName.trim()} onClick={create}>
            新建并加入
          </button>
        </div>
      </div>
    </div>
  )
}
