import type { ReactNode } from 'react'
import { renderInlineMarkdown } from '../lib/inline-markdown'
import type { KbCitation, KbSource, KbSourceKind } from '../lib/kb-types'
import {
  DocIcon,
  FileTypeIcon,
  GlobeIcon,
  ImageIcon,
  PaperclipIcon,
} from './icons'

export function formatBytes(size?: number): string {
  if (!size) return '—'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(1)} MB`
}

export function formatTime(value?: number): string {
  if (!value) return '—'
  const date = new Date(value)
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  if (date.toDateString() === now.toDateString()) {
    return `今天 ${pad(date.getHours())}:${pad(date.getMinutes())}`
  }
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

export function sourceTypeLabel(kind: KbSourceKind): string {
  switch (kind) {
    case 'image':
      return '图片'
    case 'pdf':
      return 'PDF'
    case 'docx':
      return 'Word'
    case 'md':
      return 'Markdown'
    case 'url':
      return '网页'
    case 'text':
      return '文本'
    default:
      return 'TXT'
  }
}

export function SourceTypeIcon({ source, size = 14 }: { source: KbSource; size?: number }) {
  switch (source.kind) {
    case 'image':
      return <ImageIcon size={size} />
    case 'url':
      return <GlobeIcon size={size} />
    case 'pdf':
    case 'docx':
      return <FileTypeIcon size={size} />
    case 'text':
      return source.origin ? <PaperclipIcon size={size} /> : <FileTypeIcon size={size} />
    default:
      return <DocIcon size={size} />
  }
}

export const STATUS_LABEL: Record<KbSource['status'], string> = {
  queued: '排队中',
  parsing: '解析中',
  done: '完成',
  failed: '失败',
}

/** 关键词高亮（按整句 + 分词命中） */
export function Highlight({ text, query }: { text: string; query: string }) {
  const terms = [...new Set([query.trim(), ...query.trim().split(/\s+/)])]
    .filter((term) => term.length > 0)
    .sort((a, b) => b.length - a.length)
  if (!terms.length) return <>{text}</>
  const source = terms.map(escapeRegExp).join('|')
  const pattern = new RegExp(`(${source})`, 'gi')
  const matcher = new RegExp(`^(${source})$`, 'i')
  const parts = text.split(pattern)
  return (
    <>
      {parts.map((part, index) =>
        matcher.test(part) ? (
          <mark key={index} className="kb-mark">
            {part}
          </mark>
        ) : (
          <span key={index}>{part}</span>
        ),
      )}
    </>
  )
}

function escapeRegExp(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

interface AnswerContentProps {
  content: string
  citations: KbCitation[]
  onCite: (citation: KbCitation) => void
  /** 流式输出时只渲染纯文本，避免解析抖动 */
  streaming?: boolean
}

/** 回答正文：按行渲染标题 / 列表，并把 [1] 变成可点击引用 */
export function AnswerContent({ content, citations, onCite, streaming }: AnswerContentProps) {
  if (streaming) {
    return (
      <div className="kb-answer is-streaming">
        {content || '正在思考…'}
        <span className="kb-caret" />
      </div>
    )
  }
  const byNumber = new Map(citations.map((citation) => [citation.n, citation]))
  const inline = (text: string, key: string): ReactNode[] => {
    const parts = text.split(/(\[\d{1,2}\])/g)
    return parts.map((part, index) => {
      const match = part.match(/^\[(\d{1,2})\]$/)
      if (!match) return <span key={`${key}-${index}`}>{renderInlineMarkdown(part, `${key}-${index}`)}</span>
      const n = Number(match[1])
      const citation = byNumber.get(n)
      if (!citation) return <span key={`${key}-${index}`} className="kb-cite is-missing">[{n}]</span>
      return (
        <button
          key={`${key}-${index}`}
          type="button"
          className="kb-cite"
          title={`${citation.kbName} · ${citation.sourceTitle}`}
          onClick={() => onCite(citation)}
        >
          {n}
        </button>
      )
    })
  }
  const lines = content.split('\n')
  return (
    <div className="kb-answer">
      {lines.map((line, index) => {
        const heading = line.match(/^(#{1,4})\s+(.*)$/)
        if (heading) {
          return (
            <p key={index} className={`kb-answer-heading is-${heading[1].length}`}>
              {inline(heading[2], `h-${index}`)}
            </p>
          )
        }
        if (/^\s*[-*+]\s+/.test(line)) {
          return (
            <p key={index} className="kb-answer-li">
              <span className="kb-answer-bullet">•</span>
              {inline(line.replace(/^\s*[-*+]\s+/, ''), `li-${index}`)}
            </p>
          )
        }
        if (/^\s*\d+[.)]\s+/.test(line)) {
          const marker = line.match(/^\s*(\d+)[.)]\s+/)?.[1] ?? ''
          return (
            <p key={index} className="kb-answer-li">
              <span className="kb-answer-bullet">{marker}.</span>
              {inline(line.replace(/^\s*\d+[.)]\s+/, ''), `oli-${index}`)}
            </p>
          )
        }
        if (!line.trim()) return <div key={index} className="kb-answer-gap" />
        return (
          <p key={index} className="kb-answer-p">
            {inline(line, `p-${index}`)}
          </p>
        )
      })}
    </div>
  )
}
