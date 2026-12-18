import { useEffect, useMemo, useState } from 'react'
import type { Folder, Page } from '../types'
import { folderPath, titleOfDoc } from '../lib/library'
import { CloseIcon, DocIcon, MindMapIcon, PlusIcon, SearchIcon } from './icons'

interface NoteLinkPickerProps {
  /** flow：优先展示已有笔记；free：先选择新建还是链接 */
  variant: 'flow' | 'free'
  docs: Page[]
  folders: Folder[]
  currentDocId: string
  /** 新建笔记：父级负责创建节点并进入编辑 */
  onCreateNew: () => void
  onPick: (docId: string) => void
  onClose: () => void
}

/** 添加子节点时的小弹层：链接已有笔记，或改为新建笔记 */
export function NoteLinkPicker({
  variant,
  docs,
  folders,
  currentDocId,
  onCreateNew,
  onPick,
  onClose,
}: NoteLinkPickerProps) {
  const [step, setStep] = useState<'choose' | 'list'>(
    variant === 'free' ? 'choose' : 'list',
  )
  const [query, setQuery] = useState('')

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape' || event.isComposing) return
      event.preventDefault()
      event.stopImmediatePropagation()
      if (step === 'list' && variant === 'free') setStep('choose')
      else onClose()
    }
    window.addEventListener('keydown', onKeyDown, true)
    return () => window.removeEventListener('keydown', onKeyDown, true)
  }, [onClose, step, variant])

  const notes = useMemo(() => {
    const needle = query.trim().toLowerCase()
    return docs
      .filter((doc) => doc.id !== currentDocId)
      .filter((doc) => (needle ? titleOfDoc(doc).toLowerCase().includes(needle) : true))
      .sort((a, b) => {
        if (a.view !== b.view) return a.view === 'document' ? -1 : 1
        return (b.lastOpenedAt ?? b.updatedAt) - (a.lastOpenedAt ?? a.updatedAt)
      })
  }, [docs, currentDocId, query])

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal note-link-modal"
        role="dialog"
        aria-label="添加节点"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head">
          <div>
            <h2>{step === 'choose' ? '添加节点' : '链接已有笔记'}</h2>
            <p className="modal-sub">
              {step === 'choose'
                ? '这个新节点要新建一篇笔记，还是链接到已有笔记？'
                : '选中一篇笔记，节点会显示它的标题，点击节点即可打开'}
            </p>
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <CloseIcon size={16} />
          </button>
        </div>

        {step === 'choose' ? (
          <div className="note-link-choices">
            <button type="button" className="note-link-choice" onClick={onCreateNew}>
              <span className="note-link-choice-icon is-new">
                <PlusIcon size={16} />
              </span>
              <span>
                <strong>新建笔记</strong>
                <small>创建一个 Markdown 页面，节点标题与笔记标题同步</small>
              </span>
            </button>
            <button type="button" className="note-link-choice" onClick={() => setStep('list')}>
              <span className="note-link-choice-icon is-link">
                <DocIcon size={16} />
              </span>
              <span>
                <strong>链接已有笔记</strong>
                <small>从笔记库里选一篇已有页面挂到这个节点</small>
              </span>
            </button>
          </div>
        ) : (
          <>
            <div className="note-link-search">
              <SearchIcon size={14} />
              <input
                value={query}
                placeholder="搜索笔记标题"
                autoFocus
                spellCheck={false}
                onChange={(event) => setQuery(event.target.value)}
              />
            </div>
            <ul className="note-link-list">
              {notes.map((doc) => {
                const isMap = doc.view === 'map'
                return (
                  <li key={doc.id}>
                    <button
                      type="button"
                      className="note-link-row"
                      title={`${titleOfDoc(doc)} · ${folderPath(folders, doc.folderId)}`}
                      onClick={() => onPick(doc.id)}
                    >
                      <span className={`doc-type-icon ${isMap ? 'is-map' : 'is-md'}`}>
                        {isMap ? <MindMapIcon size={15} /> : <DocIcon size={15} />}
                      </span>
                      <span className="note-link-main">
                        <span className="note-link-name">{titleOfDoc(doc)}</span>
                        <span className="note-link-path">
                          {isMap ? '导图页面' : '文档页面'} · {folderPath(folders, doc.folderId)}
                        </span>
                      </span>
                    </button>
                  </li>
                )
              })}
              {!notes.length ? (
                <li className="note-link-empty">
                  {query.trim() ? '没有匹配的笔记' : '笔记库里还没有其他页面'}
                </li>
              ) : null}
            </ul>
          </>
        )}

        <div className="modal-foot note-link-foot">
          {step === 'list' && variant === 'free' ? (
            <button type="button" className="ghost-btn" onClick={() => setStep('choose')}>
              返回
            </button>
          ) : (
            <span className="muted">节点标题会跟随笔记标题</span>
          )}
          <button type="button" className="primary-btn" onClick={onCreateNew}>
            <PlusIcon size={14} />
            新建笔记
          </button>
        </div>
      </div>
    </div>
  )
}
