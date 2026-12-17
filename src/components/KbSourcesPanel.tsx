import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { KbMeta, KbSource } from '../lib/kb-types'
import {
  addFiles,
  addTextSource,
  addUrlSource,
  removeSource,
  resumePending,
  retrySource,
  setSourceTags,
  subscribeKbData,
} from '../lib/kb-ingest'
import { listSources } from '../lib/kb-store'
import { confirmAction } from '../lib/confirm'
import { collectTags, searchSources } from '../lib/kb-search'
import type { SourceSearchResult, SourceTypeFilter } from '../lib/kb-search'
import { FILE_ACCEPT } from '../lib/kb-parse'
import {
  formatBytes,
  formatTime,
  Highlight,
  sourceTypeLabel,
  SourceTypeIcon,
  STATUS_LABEL,
} from './KbBits'
import { SourcePreview } from './SourcePreview'
import {
  CloseIcon,
  DatabaseIcon,
  DocIcon,
  GlobeIcon,
  GridIcon,
  ListIcon,
  PaperclipIcon,
  RefreshIcon,
  SearchIcon,
  TrashIcon,
  UploadIcon,
} from './icons'

interface KbSourcesPanelProps {
  kb: KbMeta
  onToast: (message: string) => void
  onInsert: (source: KbSource) => Promise<string>
}

const TYPE_OPTIONS: { value: SourceTypeFilter; label: string }[] = [
  { value: 'all', label: '全部类型' },
  { value: 'txt', label: 'TXT' },
  { value: 'md', label: 'Markdown' },
  { value: 'text', label: '粘贴 / 画布' },
  { value: 'url', label: '网页' },
  { value: 'image', label: '图片' },
  { value: 'pdf', label: 'PDF' },
  { value: 'docx', label: 'Word' },
]

const VIEW_KEY = 'mindflow.kb.view.v1'

function loadView(): 'list' | 'grid' {
  try {
    return localStorage.getItem(VIEW_KEY) === 'grid' ? 'grid' : 'list'
  } catch {
    return 'list'
  }
}

/** 资料库：导入、队列状态、筛选检索、列表 / 卡片视图 */
export function KbSourcesPanel({ kb, onToast, onInsert }: KbSourcesPanelProps) {
  const [sources, setSources] = useState<KbSource[]>([])
  const [results, setResults] = useState<SourceSearchResult[]>([])
  const [query, setQuery] = useState('')
  const [typeFilter, setTypeFilter] = useState<SourceTypeFilter>('all')
  const [tagFilter, setTagFilter] = useState('')
  const [view, setView] = useState<'list' | 'grid'>(loadView)
  const [preview, setPreview] = useState<{ sourceId: string; highlight?: string } | null>(null)
  const [urlOpen, setUrlOpen] = useState(false)
  const [urlDraft, setUrlDraft] = useState('')
  const [pasteOpen, setPasteOpen] = useState(false)
  const [pasteTitle, setPasteTitle] = useState('')
  const [pasteText, setPasteText] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const fileRef = useRef<HTMLInputElement>(null)

  const reload = useCallback(async () => {
    try {
      const list = await listSources(kb.id)
      setSources(list)
      setError(null)
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : '读取本地知识库失败')
    }
  }, [kb.id])

  useEffect(() => {
    void reload()
    void resumePending(kb.id, () => void reload())
    return subscribeKbData(kb.id, () => {
      void reload()
    })
  }, [kb.id, reload])

  // 检索防抖：标题 + 片段 BM25
  useEffect(() => {
    let cancelled = false
    const timer = window.setTimeout(async () => {
      try {
        const next = await searchSources(kb.id, query, typeFilter, tagFilter || null)
        if (!cancelled) setResults(next)
      } catch (caught) {
        if (!cancelled) setError(caught instanceof Error ? caught.message : '检索失败')
      }
    }, 160)
    return () => {
      cancelled = true
      window.clearTimeout(timer)
    }
  }, [kb.id, query, typeFilter, tagFilter, sources])

  const tags = useMemo(() => collectTags(sources), [sources])

  const previewSource = preview ? sources.find((item) => item.id === preview.sourceId) : null

  const handleFiles = async (files: FileList | null) => {
    if (!files?.length) return
    setBusy(true)
    try {
      await addFiles(kb.id, [...files])
      onToast(`已加入 ${files.length} 个文件，进入解析队列`)
    } catch (caught) {
      onToast(caught instanceof Error ? caught.message : '导入文件失败')
    } finally {
      setBusy(false)
      if (fileRef.current) fileRef.current.value = ''
    }
  }

  const handleUrl = async () => {
    if (!urlDraft.trim()) return
    setBusy(true)
    try {
      await addUrlSource(kb.id, urlDraft)
      setUrlOpen(false)
      setUrlDraft('')
      onToast('已添加网页，正在抓取正文（可能受跨域限制）')
    } catch (caught) {
      onToast(caught instanceof Error ? caught.message : '添加网页失败')
    } finally {
      setBusy(false)
    }
  }

  const handlePaste = async () => {
    if (!pasteText.trim()) {
      onToast('请先粘贴正文内容')
      return
    }
    setBusy(true)
    try {
      const firstLine = pasteText.trim().split('\n')[0].slice(0, 40)
      await addTextSource({
        kbId: kb.id,
        title: pasteTitle.trim() || firstLine || '粘贴文本',
        text: pasteText,
        source: '粘贴文本',
      })
      setPasteOpen(false)
      setPasteTitle('')
      setPasteText('')
      onToast('已添加文本，正在解析')
    } catch (caught) {
      onToast(caught instanceof Error ? caught.message : '添加文本失败')
    } finally {
      setBusy(false)
    }
  }

  const handleDelete = async (source: KbSource) => {
    const ok = await confirmAction({
      title: `删除资料「${source.title}」？`,
      description: '关联的摘录文档不会删除。',
      confirmLabel: '删除',
    })
    if (!ok) return
    try {
      await removeSource(source)
      setPreview(null)
      onToast('资料已删除')
    } catch (caught) {
      onToast(caught instanceof Error ? caught.message : '删除失败')
    }
  }

  const handleInsert = async (source: KbSource) => {
    setBusy(true)
    try {
      const message = await onInsert(source)
      onToast(message)
    } catch (caught) {
      onToast(caught instanceof Error ? caught.message : '插入引用失败')
    } finally {
      setBusy(false)
    }
  }

  const changeView = (next: 'list' | 'grid') => {
    setView(next)
    try {
      localStorage.setItem(VIEW_KEY, next)
    } catch {
      // 忽略存储失败
    }
  }

  return (
    <div className="kb-sources">
      <div className="kb-import-bar">
        <button
          type="button"
          className="primary-btn"
          disabled={busy}
          onClick={() => fileRef.current?.click()}
        >
          <UploadIcon size={14} />
          上传文件
        </button>
        <button type="button" className="ghost-btn" onClick={() => setUrlOpen(true)}>
          <GlobeIcon size={14} />
          网页链接
        </button>
        <button type="button" className="ghost-btn" onClick={() => setPasteOpen(true)}>
          <DocIcon size={14} />
          粘贴文本
        </button>
        <input
          ref={fileRef}
          type="file"
          accept={FILE_ACCEPT}
          multiple
          hidden
          onChange={(event) => void handleFiles(event.target.files)}
        />
        <span className="kb-import-hint">支持 txt / md / pdf / docx / 图片</span>
        <div className="kb-view-toggle" role="group" aria-label="视图切换">
          <button
            type="button"
            className={view === 'list' ? 'is-active' : ''}
            title="列表视图"
            onClick={() => changeView('list')}
          >
            <ListIcon size={14} />
          </button>
          <button
            type="button"
            className={view === 'grid' ? 'is-active' : ''}
            title="卡片视图"
            onClick={() => changeView('grid')}
          >
            <GridIcon size={14} />
          </button>
        </div>
      </div>

      <div className="kb-filter-bar">
        <div className="kb-search">
          <SearchIcon size={13} />
          <input
            className="kb-search-input"
            value={query}
            placeholder="全文检索资料内容（标题与正文）"
            spellCheck={false}
            onChange={(event) => setQuery(event.target.value)}
          />
          {query ? (
            <button type="button" className="kb-search-clear" title="清空" onClick={() => setQuery('')}>
              <CloseIcon size={12} />
            </button>
          ) : null}
        </div>
        <select
          className="kb-select"
          value={typeFilter}
          onChange={(event) => setTypeFilter(event.target.value as SourceTypeFilter)}
          aria-label="按类型筛选"
        >
          {TYPE_OPTIONS.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>
        <select
          className="kb-select"
          value={tagFilter}
          onChange={(event) => setTagFilter(event.target.value)}
          aria-label="按标签筛选"
        >
          <option value="">全部标签</option>
          {tags.map((tag) => (
            <option key={tag} value={tag}>
              {tag}
            </option>
          ))}
        </select>
        <span className="kb-result-count">{results.length} 条</span>
      </div>

      {error ? <div className="kb-banner is-error">{error}</div> : null}

      {!results.length ? (
        <div className="kb-empty">
          <span className="kb-empty-icon">
            <DatabaseIcon size={22} />
          </span>
          <h3>{sources.length ? '没有匹配的资料' : '资料库还是空的'}</h3>
          <p>
            {sources.length
              ? '换个关键词，或调整类型与标签筛选。'
              : '上传本地文件、添加网页链接或粘贴文本，资料会进入解析队列。'}
          </p>
          {!sources.length ? (
            <div className="kb-empty-actions">
              <button type="button" className="primary-btn" onClick={() => fileRef.current?.click()}>
                <UploadIcon size={14} />
                上传文件
              </button>
              <button type="button" className="ghost-btn" onClick={() => setPasteOpen(true)}>
                粘贴文本
              </button>
            </div>
          ) : null}
        </div>
      ) : view === 'list' ? (
        <div className="kb-source-list">
          {results.map(({ source, snippet }) => (
            <div
              key={source.id}
              className="kb-source-row"
              role="button"
              tabIndex={0}
              onClick={() => setPreview({ sourceId: source.id, highlight: query || undefined })}
              onKeyDown={(event) => {
                if (event.key === 'Enter' || event.key === ' ') {
                  event.preventDefault()
                  setPreview({ sourceId: source.id, highlight: query || undefined })
                }
              }}
            >
              <span className={`kb-source-icon kind-${source.kind}`}>
                <SourceTypeIcon source={source} size={15} />
              </span>
              <div className="kb-source-main">
                <div className="kb-source-title-row">
                  <span className="kb-source-title">{source.title}</span>
                  <span className={`kb-status is-${source.status}`}>{STATUS_LABEL[source.status]}</span>
                  {source.tags.slice(0, 3).map((tag) => (
                    <span key={tag} className="kb-tag is-small">
                      {tag}
                    </span>
                  ))}
                </div>
                <p className="kb-source-snippet">
                  {snippet ? <Highlight text={snippet} query={query} /> : source.source}
                </p>
                <div className="kb-source-meta">
                  <span>{sourceTypeLabel(source.kind)}</span>
                  <span>{formatBytes(source.size)}</span>
                  <span>{formatTime(source.createdAt)}</span>
                  <span className="kb-source-origin">{source.source}</span>
                </div>
              </div>
              <span className="kb-source-actions">
                {source.status === 'failed' ? (
                  <button
                    type="button"
                    className="kb-icon-btn"
                    title="重试解析"
                    onClick={(event) => {
                      event.stopPropagation()
                      void retrySource(source)
                      onToast('已重新加入解析队列')
                    }}
                  >
                    <RefreshIcon size={14} />
                  </button>
                ) : null}
                <button
                  type="button"
                  className="kb-icon-btn"
                  title="插入引用到当前导图"
                  disabled={source.status !== 'done'}
                  onClick={(event) => {
                    event.stopPropagation()
                    void handleInsert(source)
                  }}
                >
                  <PaperclipIcon size={14} />
                </button>
                <button
                  type="button"
                  className="kb-icon-btn is-danger"
                  title="删除资料"
                  onClick={(event) => {
                    event.stopPropagation()
                    void handleDelete(source)
                  }}
                >
                  <TrashIcon size={14} />
                </button>
              </span>
            </div>
          ))}
        </div>
      ) : (
        <div className="kb-card-grid">
          {results.map(({ source, snippet }) => (
            <div
              key={source.id}
              className="kb-card"
              role="button"
              tabIndex={0}
              onClick={() => setPreview({ sourceId: source.id, highlight: query || undefined })}
              onKeyDown={(event) => {
                if (event.key === 'Enter' || event.key === ' ') {
                  event.preventDefault()
                  setPreview({ sourceId: source.id, highlight: query || undefined })
                }
              }}
            >
              <div className="kb-card-head">
                <span className={`kb-source-icon kind-${source.kind}`}>
                  <SourceTypeIcon source={source} size={15} />
                </span>
                <span className={`kb-status is-${source.status}`}>{STATUS_LABEL[source.status]}</span>
                <button
                  type="button"
                  className="kb-icon-btn is-danger"
                  title="删除资料"
                  onClick={(event) => {
                    event.stopPropagation()
                    void handleDelete(source)
                  }}
                >
                  <TrashIcon size={13} />
                </button>
              </div>
              <h4 className="kb-card-title">{source.title}</h4>
              <p className="kb-card-snippet">
                {snippet ? <Highlight text={snippet} query={query} /> : source.source}
              </p>
              <div className="kb-source-meta">
                <span>{sourceTypeLabel(source.kind)}</span>
                <span>{formatBytes(source.size)}</span>
                <span>{formatTime(source.createdAt)}</span>
              </div>
              <div className="kb-card-foot">
                {source.tags.slice(0, 2).map((tag) => (
                  <span key={tag} className="kb-tag is-small">
                    {tag}
                  </span>
                ))}
                {source.status === 'failed' ? (
                  <button
                    type="button"
                    className="kb-icon-btn"
                    title="重试解析"
                    onClick={(event) => {
                      event.stopPropagation()
                      void retrySource(source)
                      onToast('已重新加入解析队列')
                    }}
                  >
                    <RefreshIcon size={13} />
                  </button>
                ) : null}
                <button
                  type="button"
                  className="kb-icon-btn"
                  title="插入引用到当前导图"
                  disabled={source.status !== 'done'}
                  onClick={(event) => {
                    event.stopPropagation()
                    void handleInsert(source)
                  }}
                >
                  <PaperclipIcon size={13} />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {previewSource ? (
        <SourcePreview
          source={previewSource}
          kbName={kb.name}
          highlight={preview?.highlight}
          busy={busy}
          onClose={() => setPreview(null)}
          onRetry={(source) => {
            void retrySource(source)
            onToast('已重新加入解析队列')
          }}
          onDelete={(source) => void handleDelete(source)}
          onInsert={(source) => void handleInsert(source)}
          onUpdateTags={(sourceId, tagsNext) => {
            void setSourceTags(sourceId, tagsNext)
          }}
        />
      ) : null}

      {urlOpen ? (
        <div className="modal-backdrop" onClick={() => setUrlOpen(false)}>
          <div className="modal kb-dialog" role="dialog" aria-label="添加网页" onClick={(e) => e.stopPropagation()}>
            <div className="modal-head">
              <div>
                <h2>添加网页链接</h2>
                <p className="modal-sub">会尝试抓取正文；受跨域限制时会保留标题与链接</p>
              </div>
              <button type="button" className="icon-btn" onClick={() => setUrlOpen(false)}>
                <CloseIcon size={15} />
              </button>
            </div>
            <input
              className="kb-input"
              autoFocus
              value={urlDraft}
              placeholder="https://example.com/article"
              spellCheck={false}
              onChange={(event) => setUrlDraft(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') void handleUrl()
              }}
            />
            <div className="modal-foot">
              <button type="button" className="ghost-btn" onClick={() => setUrlOpen(false)}>
                取消
              </button>
              <button type="button" className="primary-btn" disabled={busy || !urlDraft.trim()} onClick={() => void handleUrl()}>
                添加
              </button>
            </div>
          </div>
        </div>
      ) : null}

      {pasteOpen ? (
        <div className="modal-backdrop" onClick={() => setPasteOpen(false)}>
          <div className="modal kb-dialog" role="dialog" aria-label="粘贴文本" onClick={(e) => e.stopPropagation()}>
            <div className="modal-head">
              <div>
                <h2>粘贴文本</h2>
                <p className="modal-sub">正文会切分为片段，用于全文检索与 AI 问答</p>
              </div>
              <button type="button" className="icon-btn" onClick={() => setPasteOpen(false)}>
                <CloseIcon size={15} />
              </button>
            </div>
            <input
              className="kb-input"
              value={pasteTitle}
              placeholder="标题（可选，默认取正文首行）"
              spellCheck={false}
              onChange={(event) => setPasteTitle(event.target.value)}
            />
            <textarea
              className="kb-textarea"
              value={pasteText}
              placeholder="粘贴需要整理的正文…"
              rows={10}
              onChange={(event) => setPasteText(event.target.value)}
            />
            <div className="modal-foot">
              <button type="button" className="ghost-btn" onClick={() => setPasteOpen(false)}>
                取消
              </button>
              <button type="button" className="primary-btn" disabled={busy} onClick={() => void handlePaste()}>
                添加文本
              </button>
            </div>
          </div>
        </div>
      ) : null}
    </div>
  )
}
