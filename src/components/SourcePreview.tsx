import { useEffect, useRef, useState } from 'react'
import type { KbSource } from '../lib/kb-types'
import {
  formatBytes,
  formatTime,
  Highlight,
  sourceTypeLabel,
  SourceTypeIcon,
  STATUS_LABEL,
} from './KbBits'
import { CloseIcon, PaperclipIcon, RefreshIcon, TagIcon, TrashIcon } from './icons'
import { fileUrlOf } from '../lib/kb-files'
import { PdfReader } from './PdfReader'

interface SourcePreviewProps {
  source: KbSource
  kbName: string
  highlight?: string
  busy?: boolean
  onClose: () => void
  onRetry: (source: KbSource) => void
  onDelete: (source: KbSource) => void
  onInsert: (source: KbSource) => void
  onUpdateTags: (sourceId: string, tags: string[]) => void
}

/** 资料预览：文本高亮、图片原图、标签编辑与沉淀动作 */
export function SourcePreview({
  source,
  kbName,
  highlight,
  busy,
  onClose,
  onRetry,
  onDelete,
  onInsert,
  onUpdateTags,
}: SourcePreviewProps) {
  const [tagDraft, setTagDraft] = useState('')
  const [tags, setTags] = useState(source.tags)
  const [mode, setMode] = useState<'page' | 'text'>(
    highlight || !source.fileKey ? 'text' : 'page',
  )
  const bodyRef = useRef<HTMLDivElement>(null)

  const isPdf = source.kind === 'pdf'
  const pageMode = isPdf && source.status === 'done' && mode === 'page'

  // 检索命中或无原文件时默认看文本；有云端原文件时优先看原始页面
  useEffect(() => {
    setMode(highlight || !source.fileKey ? 'text' : 'page')
  }, [source.id, source.fileKey, highlight])


  useEffect(() => {
    if (!highlight) return
    const timer = window.setTimeout(() => {
      bodyRef.current?.querySelector('mark')?.scrollIntoView({ block: 'center' })
    }, 80)
    return () => window.clearTimeout(timer)
  }, [highlight, source.id])

  useEffect(() => {
    setTags(source.tags)
  }, [source.id, source.tags])

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKey, true)
    return () => window.removeEventListener('keydown', onKey, true)
  }, [onClose])

  const addTag = () => {
    const value = tagDraft.trim()
    if (!value || tags.includes(value)) {
      setTagDraft('')
      return
    }
    const next = [...tags, value]
    setTags(next)
    setTagDraft('')
    onUpdateTags(source.id, next)
  }

  const removeTag = (tag: string) => {
    const next = tags.filter((item) => item !== tag)
    setTags(next)
    onUpdateTags(source.id, next)
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className={`modal kb-preview-modal${pageMode ? ' is-pdf-mode' : ''}`}
        role="dialog"
        aria-label="资料预览"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head">
          <div className="kb-preview-head">
            <span className={`kb-source-icon kind-${source.kind}`}>
              <SourceTypeIcon source={source} size={16} />
            </span>
            <div>
              <h2>{source.title}</h2>
              <p className="modal-sub">
                {kbName} · {sourceTypeLabel(source.kind)} · {STATUS_LABEL[source.status]}
              </p>
            </div>
          </div>
          <div className="kb-preview-head-actions">
            {isPdf && source.status === 'done' ? (
              <div className="kb-view-switch" role="group" aria-label="预览方式">
                <button
                  type="button"
                  className={mode === 'page' ? 'is-active' : ''}
                  onClick={() => setMode('page')}
                >
                  原始页面
                </button>
                <button
                  type="button"
                  className={mode === 'text' ? 'is-active' : ''}
                  onClick={() => setMode('text')}
                >
                  提取文本
                </button>
              </div>
            ) : null}
            <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
              <CloseIcon size={15} />
            </button>
          </div>
        </div>

        <div className="kb-preview-meta">
          <span>来源：{source.source}</span>
          <span>大小：{formatBytes(source.size)}</span>
          <span>导入：{formatTime(source.createdAt)}</span>
          {source.parsedAt ? <span>解析：{formatTime(source.parsedAt)}</span> : null}
          {source.url ? (
            <a href={source.url} target="_blank" rel="noreferrer">
              {source.url}
            </a>
          ) : null}
        </div>

        <div className="kb-tag-row">
          <TagIcon size={13} />
          <div className="kb-tag-list">
            {tags.map((tag) => (
              <span key={tag} className="kb-tag">
                {tag}
                <button type="button" title="移除标签" onClick={() => removeTag(tag)}>
                  ×
                </button>
              </span>
            ))}
            <input
              className="kb-tag-input"
              value={tagDraft}
              placeholder="添加标签后回车"
              spellCheck={false}
              onChange={(event) => setTagDraft(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') {
                  event.preventDefault()
                  addTag()
                }
              }}
              onBlur={addTag}
            />
          </div>
        </div>

        {source.error ? (
          <div className="kb-banner is-error">解析失败：{source.error}</div>
        ) : null}
        {!source.error && source.warning ? (
          <div className="kb-banner is-warning">{source.warning}</div>
        ) : null}

        <div className={`kb-preview-body${pageMode ? ' is-pdf' : ''}`} ref={bodyRef}>
          {pageMode ? (
            source.fileKey ? (
              <PdfReader
                url={fileUrlOf(source.fileKey)}
                sourceId={source.id}
                title={source.title}
                fileKey={source.fileKey}
              />
            ) : (
              <p className="kb-pdf-missing">
                这份 PDF 没有可用的原文件（上传时文件服务不可用，或是旧版本导入的资料），暂时无法查看原始页面。
                切换到「提取文本」可阅读正文；重新上传同一份 PDF 即可恢复原始版式。
              </p>
            )
          ) : source.kind === 'image' && (source.fileKey || source.imageDataUrl) ? (
            <img
              className="kb-preview-image"
              src={source.fileKey ? fileUrlOf(source.fileKey) : source.imageDataUrl}
              alt={source.title}
            />
          ) : source.status === 'queued' || source.status === 'parsing' ? (
            <p className="kb-preview-muted">资料正在{STATUS_LABEL[source.status]}，完成后可预览正文。</p>
          ) : source.text ? (
            <>
              {source.kind === 'pdf' || source.kind === 'docx' ? (
                <p className="kb-preview-hint">以下为提取出的文本，原始版式不在此处渲染。</p>
              ) : null}
              <pre className="kb-preview-text">
                <Highlight text={source.text} query={highlight ?? ''} />
              </pre>
            </>
          ) : (
            <p className="kb-preview-muted">
              {source.warning || '这条资料没有可预览的正文，已保留标题与来源信息。'}
            </p>
          )}
        </div>

        <div className="modal-foot kb-preview-foot">
          <button type="button" className="ghost-btn" onClick={() => onInsert(source)} disabled={busy}>
            <PaperclipIcon size={14} />
            插入引用到导图
          </button>
          {source.status === 'failed' || source.kind === 'url' ? (
            <button type="button" className="ghost-btn" onClick={() => onRetry(source)}>
              <RefreshIcon size={14} />
              {source.status === 'failed' ? '重试解析' : '重新抓取'}
            </button>
          ) : null}
          <button type="button" className="ghost-btn is-danger" onClick={() => onDelete(source)}>
            <TrashIcon size={14} />
            删除资料
          </button>
          <button type="button" className="primary-btn" onClick={onClose}>
            关闭
          </button>
        </div>
      </div>
    </div>
  )
}
