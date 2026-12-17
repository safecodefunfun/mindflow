import type { ReactNode } from 'react'
import { renderInlineMarkdown } from '../lib/inline-markdown'
import { countDocText } from '../lib/library'
import { safeImageUrl } from '../lib/note-blocks'

interface MarkdownReadingViewProps {
  title: string
  body: string
}

const isBlockStart = (line: string) =>
  /^(#{1,6})\s/.test(line) ||
  /^```/.test(line) ||
  /^>\s?/.test(line) ||
  /^\s*[-*+]\s+/.test(line) ||
  /^\s*\d+[.)]\s+/.test(line) ||
  /^\s*---+\s*$/.test(line) ||
  /^\s*!\[[^\]]*\]\([^)]+\)\s*$/.test(line)

/** Markdown 阅读模式：只读渲染标题、段落、列表、引用、代码块与图片 */
export function MarkdownReadingView({ title, body }: MarkdownReadingViewProps) {
  const nodes: ReactNode[] = []
  const lines = body.replace(/\r\n/g, '\n').split('\n')
  let index = 0
  let key = 0

  while (index < lines.length) {
    const line = lines[index]
    if (!line.trim()) {
      index += 1
      continue
    }

    if (/^```/.test(line)) {
      const buffer: string[] = []
      index += 1
      while (index < lines.length && !/^```/.test(lines[index])) {
        buffer.push(lines[index])
        index += 1
      }
      index += 1
      nodes.push(
        <pre key={`code-${key++}`} className="md-reader-code">
          {buffer.join('\n')}
        </pre>,
      )
      continue
    }

    const heading = line.match(/^(#{1,6})\s+(.*)$/)
    if (heading) {
      const level = heading[1].length
      const content = renderInlineMarkdown(heading[2], `hr-${key}`)
      nodes.push(
        <div key={`h-${key++}`} className={`md-reader-heading is-${level}`} role="heading" aria-level={level}>
          {content}
        </div>,
      )
      index += 1
      continue
    }

    if (/^\s*---+\s*$/.test(line)) {
      nodes.push(<hr key={`hr-${key++}`} className="md-reader-hr" />)
      index += 1
      continue
    }

    if (/^>\s?/.test(line)) {
      const buffer: string[] = []
      while (index < lines.length && /^>\s?/.test(lines[index])) {
        buffer.push(lines[index].replace(/^>\s?/, ''))
        index += 1
      }
      nodes.push(
        <blockquote key={`quote-${key++}`} className="md-reader-quote">
          {buffer.map((text, i) => (
            <p key={i}>{renderInlineMarkdown(text, `q-${key}-${i}`)}</p>
          ))}
        </blockquote>,
      )
      continue
    }

    if (/^\s*[-*+]\s+/.test(line)) {
      const items: string[] = []
      while (index < lines.length && /^\s*[-*+]\s+/.test(lines[index])) {
        items.push(lines[index].replace(/^\s*[-*+]\s+/, ''))
        index += 1
      }
      nodes.push(
        <ul key={`ul-${key++}`} className="md-reader-list">
          {items.map((text, i) => (
            <li key={i}>{renderInlineMarkdown(text, `li-${key}-${i}`)}</li>
          ))}
        </ul>,
      )
      continue
    }

    if (/^\s*\d+[.)]\s+/.test(line)) {
      const items: string[] = []
      while (index < lines.length && /^\s*\d+[.)]\s+/.test(lines[index])) {
        items.push(lines[index].replace(/^\s*\d+[.)]\s+/, ''))
        index += 1
      }
      nodes.push(
        <ol key={`ol-${key++}`} className="md-reader-list is-ordered">
          {items.map((text, i) => (
            <li key={i}>{renderInlineMarkdown(text, `oli-${key}-${i}`)}</li>
          ))}
        </ol>,
      )
      continue
    }

    const image = line.match(/^\s*!\[([^\]]*)\]\(([^)]+)\)\s*$/)
    if (image) {
      const url = safeImageUrl(image[2])
      nodes.push(
        url ? (
          <img key={`img-${key++}`} className="md-reader-image" src={url} alt={image[1]} />
        ) : (
          <p key={`img-${key++}`} className="md-reader-muted">
            图片无法预览
          </p>
        ),
      )
      index += 1
      continue
    }

    const paragraph: string[] = [line]
    index += 1
    while (index < lines.length && lines[index].trim() && !isBlockStart(lines[index])) {
      paragraph.push(lines[index])
      index += 1
    }
    nodes.push(
      <p key={`p-${key++}`} className="md-reader-p">
        {renderInlineMarkdown(paragraph.join(' '), `p-${key}`)}
      </p>,
    )
  }

  const { words, chars } = countDocText(body)

  return (
    <div className="md-reader">
      <div className="md-reader-bar">
        <span className="md-reader-mode">阅读模式</span>
        <span className="md-reader-bar-hint">只读排版 · 切回「编辑」可继续修改</span>
      </div>
      <div className="md-reader-scroll">
        <article className="md-reader-sheet">
          <span className="md-reader-eyebrow">文档视图</span>
          <h1 className="md-reader-title">{title}</h1>
          <div className="md-reader-body">
            {nodes.length ? nodes : <p className="md-reader-muted">这个页面还没有正文。</p>}
          </div>
          <div className="md-reader-words">
            {words} 词 · {chars} 字符
          </div>
        </article>
      </div>
    </div>
  )
}
