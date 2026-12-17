import { useState } from 'react'
import { renderInlineMarkdown } from '../lib/inline-markdown'
import {
  fileNameOf,
  hostOf,
  safeImageUrl,
  safeUrl,
  videoSource,
} from '../lib/note-blocks'
import type { NoteBlock } from '../lib/note-blocks'
import { CheckIcon, ChevronRightIcon } from './icons'
import { NoteTypeIcon } from './note-icons'

interface NoteBlockViewProps {
  block: NoteBlock
  index: number
  collapsed: boolean
  onActivate: () => void
  onToggleTodo: () => void
  onToggleCollapse: () => void
  /** 图片块的替换 / 删除：图片行不进入源码编辑，避免 base64 刷屏 */
  onReplaceImage?: () => void
  onDeleteImage?: () => void
}

const mediaFallback = (label: string) => <div className="note-media-error">链接无效或不受支持：{label}</div>

interface NoteImageProps {
  src: string
  alt: string
  index: number
  onReplace?: () => void
  onDelete?: () => void
}

/** 图片加载失败时回退为紧凑提示，避免出现大片占位 */
function NoteImage({ src, alt, index, onReplace, onDelete }: NoteImageProps) {
  const [failed, setFailed] = useState(false)
  const actions = (
    <div className="note-image-actions">
      <button
        type="button"
        className="note-image-action"
        title="选择新图片替换"
        onClick={(event) => {
          event.stopPropagation()
          onReplace?.()
        }}
      >
        替换
      </button>
      <button
        type="button"
        className="note-image-action is-danger"
        title="删除这张图片"
        onClick={(event) => {
          event.stopPropagation()
          onDelete?.()
        }}
      >
        删除
      </button>
    </div>
  )
  if (failed) {
    return (
      <div className="note-media-error" data-line={index}>
        <span>图片无法加载{alt ? `：${alt}` : ''}</span>
        {actions}
      </div>
    )
  }
  return (
    <figure className="note-image-block" data-line={index}>
      <img src={src} alt={alt || '图片'} loading="lazy" onError={() => setFailed(true)} />
      {actions}
      {alt ? <figcaption>{alt}</figcaption> : null}
    </figure>
  )
}

/** 渲染单行笔记块（表格由外层单独处理） */
export function NoteBlockView({
  block,
  index,
  collapsed,
  onActivate,
  onToggleTodo,
  onToggleCollapse,
  onReplaceImage,
  onDeleteImage,
}: NoteBlockViewProps) {
  const line = `line-${index}`
  const indent = 'indent' in block ? Math.min(block.indent, 8) : 0

  if (block.type === 'blank') {
    return <div className="note-blank" data-line={index} onClick={onActivate} aria-hidden="true" />
  }

  if (block.type === 'hr') {
    return <div className="note-hr" data-line={index} onClick={onActivate} role="separator" />
  }

  if (block.type === 'heading') {
    return (
      <div className={`note-heading note-h${block.level}`} data-line={index} onClick={onActivate}>
        {renderInlineMarkdown(block.text, line)}
      </div>
    )
  }

  if (block.type === 'ul') {
    return (
      <div className="note-list" data-line={index} style={{ marginLeft: indent * 10 }} onClick={onActivate}>
        <span className="note-list-marker">•</span>
        <span className="note-list-text">{renderInlineMarkdown(block.text, line)}</span>
      </div>
    )
  }

  if (block.type === 'ol') {
    return (
      <div className="note-list" data-line={index} style={{ marginLeft: indent * 10 }} onClick={onActivate}>
        <span className="note-list-marker">{block.marker}.</span>
        <span className="note-list-text">{renderInlineMarkdown(block.text, line)}</span>
      </div>
    )
  }

  if (block.type === 'todo') {
    return (
      <div
        className={`note-todo${block.checked ? ' is-checked' : ''}`}
        data-line={index}
        style={{ marginLeft: indent * 10 }}
        onClick={onActivate}
      >
        <button
          type="button"
          className="note-check"
          aria-pressed={block.checked}
          title={block.checked ? '标记为未完成' : '标记为已完成'}
          onClick={(event) => {
            event.stopPropagation()
            onToggleTodo()
          }}
        >
          {block.checked ? <CheckIcon size={11} /> : null}
        </button>
        <span className="note-list-text">{renderInlineMarkdown(block.text, line)}</span>
      </div>
    )
  }

  if (block.type === 'toggle') {
    return (
      <div className="note-toggle" data-line={index} style={{ marginLeft: indent * 10 }} onClick={onActivate}>
        <button
          type="button"
          className={`note-toggle-btn${collapsed ? '' : ' is-open'}`}
          aria-expanded={!collapsed}
          title={collapsed ? '展开' : '折叠'}
          onClick={(event) => {
            event.stopPropagation()
            onToggleCollapse()
          }}
        >
          <ChevronRightIcon size={14} />
        </button>
        <span className="note-toggle-text">{renderInlineMarkdown(block.text, line)}</span>
      </div>
    )
  }

  if (block.type === 'callout') {
    return (
      <div className="note-callout" data-line={index} onClick={onActivate}>
        <span className="note-callout-icon" aria-hidden="true">
          <NoteTypeIcon name="callout" size={15} />
        </span>
        <span className="note-callout-text">{renderInlineMarkdown(block.text, line)}</span>
      </div>
    )
  }

  if (block.type === 'quote') {
    return (
      <div className="note-quote" data-line={index} onClick={onActivate}>
        {renderInlineMarkdown(block.text, line)}
      </div>
    )
  }

  if (block.type === 'tableRow') {
    // 表格行由 NoteEditor 统一渲染
    return null
  }

  if (block.type === 'image') {
    const src = safeImageUrl(block.src)
    if (!src) return <div data-line={index}>{mediaFallback('图片')}</div>
    return (
      <NoteImage
        src={src}
        alt={block.alt}
        index={index}
        onReplace={onReplaceImage}
        onDelete={onDeleteImage}
      />
    )
  }

  if (block.type === 'media') {
    if (block.media === 'video') {
      const source = videoSource(block.value)
      if (!source) return <div data-line={index} onClick={onActivate}>{mediaFallback('视频')}</div>
      return (
        <div className="note-video-block" data-line={index} onClick={onActivate}>
          {source.type === 'iframe' ? (
            <iframe
              src={source.src}
              title="嵌入视频"
              loading="lazy"
              allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
              allowFullScreen
            />
          ) : (
            <video controls preload="metadata" src={source.src} />
          )}
        </div>
      )
    }

    if (block.media === 'audio') {
      const src = safeUrl(block.value)
      if (!src) return <div data-line={index} onClick={onActivate}>{mediaFallback('音频')}</div>
      return (
        <div className="note-audio-block" data-line={index} onClick={onActivate}>
          <NoteTypeIcon name="audio" size={16} />
          <audio controls preload="metadata" src={src} />
        </div>
      )
    }

    if (block.media === 'file') {
      const src = safeUrl(block.value)
      if (!src) return <div data-line={index} onClick={onActivate}>{mediaFallback('文件')}</div>
      return (
        <a
          className="note-file-card"
          data-line={index}
          href={src}
          target="_blank"
          rel="noreferrer"
          onClick={(event) => event.stopPropagation()}
        >
          <span className="note-card-icon">
            <NoteTypeIcon name="file" size={17} />
          </span>
          <span className="note-card-text">
            <strong>{fileNameOf(src)}</strong>
            <small>{hostOf(src)}</small>
          </span>
        </a>
      )
    }

    if (block.media === 'bookmark') {
      const src = safeUrl(block.value)
      if (!src) return <div data-line={index} onClick={onActivate}>{mediaFallback('网页书签')}</div>
      const host = hostOf(src)
      return (
        <a
          className="note-bookmark-card"
          data-line={index}
          href={src}
          target="_blank"
          rel="noreferrer"
          onClick={(event) => event.stopPropagation()}
        >
          <span className="note-bookmark-badge" aria-hidden="true">
            {host.slice(0, 1).toUpperCase()}
          </span>
          <span className="note-card-text">
            <strong>{host}</strong>
            <small>{src}</small>
          </span>
          <span className="note-card-icon">
            <NoteTypeIcon name="bookmark" size={15} />
          </span>
        </a>
      )
    }

    return (
      <div className="note-page-card" data-line={index} onClick={onActivate}>
        <span className="note-card-icon">
          <NoteTypeIcon name="page" size={16} />
        </span>
        <span className="note-card-text">
          <strong>{block.value || '未命名页面'}</strong>
          <small>页面</small>
        </span>
        <span className="note-page-arrow" aria-hidden="true">
          <ChevronRightIcon size={14} />
        </span>
      </div>
    )
  }

  return (
    <div className="note-paragraph" data-line={index} onClick={onActivate}>
      {renderInlineMarkdown(block.text, line)}
    </div>
  )
}
