import { useEffect, useState } from 'react'
import type { KbMeta, KbSource } from '../lib/kb-types'
import { formatTime } from './KbBits'
import { KbSourcesPanel } from './KbSourcesPanel'
import { DatabaseIcon, SettingsIcon, TrashIcon } from './icons'

interface KnowledgeBaseViewProps {
  kb: KbMeta
  onToast: (message: string) => void
  onRename: (id: string, name: string) => void
  onUpdateDescription: (id: string, description: string) => void
  onDelete: (id: string) => void
  onOpenSettings: () => void
  onInsertSource: (source: KbSource) => Promise<string>
}

/** 知识库详情页：资料库 */
export function KnowledgeBaseView({
  kb,
  onToast,
  onRename,
  onUpdateDescription,
  onDelete,
  onOpenSettings,
  onInsertSource,
}: KnowledgeBaseViewProps) {
  const [nameDraft, setNameDraft] = useState(kb.name)
  const [descDraft, setDescDraft] = useState(kb.description)

  useEffect(() => {
    setNameDraft(kb.name)
  }, [kb.id, kb.name])

  useEffect(() => {
    setDescDraft(kb.description)
  }, [kb.id, kb.description])

  const commitName = () => {
    const value = nameDraft.trim()
    if (!value || value === kb.name) {
      setNameDraft(kb.name)
      return
    }
    onRename(kb.id, value)
  }

  const commitDescription = () => {
    if (descDraft.trim() === kb.description.trim()) return
    onUpdateDescription(kb.id, descDraft.trim())
  }

  return (
    <div className="kb-view">
      <header className="kb-head">
        <span className="kb-head-icon">
          <DatabaseIcon size={18} />
        </span>
        <div className="kb-head-main">
          <input
            className="kb-title-input"
            value={nameDraft}
            aria-label="知识库名称"
            spellCheck={false}
            onChange={(event) => setNameDraft(event.target.value)}
            onBlur={commitName}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                event.preventDefault()
                event.currentTarget.blur()
              }
              if (event.key === 'Escape') {
                setNameDraft(kb.name)
                event.currentTarget.blur()
              }
            }}
          />
          <input
            className="kb-desc-input"
            value={descDraft}
            placeholder="添加一句描述，说明这个知识库用来做什么"
            spellCheck={false}
            onChange={(event) => setDescDraft(event.target.value)}
            onBlur={commitDescription}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                event.preventDefault()
                event.currentTarget.blur()
              }
            }}
          />
          <p className="kb-head-meta">
            {kb.sourceCount} 条资料 · 更新于 {formatTime(kb.updatedAt)}
          </p>
        </div>
        <div className="kb-head-actions">
          <button type="button" className="ghost-btn" onClick={onOpenSettings}>
            <SettingsIcon size={14} />
            模型设置
          </button>
          <button
            type="button"
            className="ghost-btn is-danger"
            onClick={() => onDelete(kb.id)}
            title="删除知识库（不影响导图与文档）"
          >
            <TrashIcon size={14} />
            删除
          </button>
        </div>
      </header>

      <div className="kb-body">
        <KbSourcesPanel kb={kb} onToast={onToast} onInsert={onInsertSource} />
      </div>
    </div>
  )
}
