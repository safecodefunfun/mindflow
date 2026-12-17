import type { ReactNode } from 'react'

const COLOR_KEYS = 'gray|brown|orange|yellow|green|blue|purple|red'

const TOKEN_PATTERN = new RegExp(
  [
    '`[^`\\n]+`',
    '\\*\\*[^*\\n]+\\*\\*',
    '__[^_\\n]+__',
    '~~[^~\\n]+~~',
    `\\[c=(?:${COLOR_KEYS})\\][^\\n]*?\\[\\/c\\]`,
    `\\[bg=(?:${COLOR_KEYS})\\][^\\n]*?\\[\\/bg\\]`,
    '\\*[^*\\n]+\\*',
    '_[^_\\n]+_',
    '\\[[^\\]\\n]+\\]\\([^)\\s]+\\)',
  ].join('|'),
  'g',
)

function safeHref(raw: string): string | null {
  const value = raw.trim()
  // 只允许安全的链接协议，避免 javascript: 等注入
  return /^(https?:\/\/|mailto:|#)/i.test(value) ? value : null
}

const colorToken = new RegExp(`^\\[c=(${COLOR_KEYS})\\]([\\s\\S]*)\\[\\/c\\]$`)
const bgToken = new RegExp(`^\\[bg=(${COLOR_KEYS})\\]([\\s\\S]*)\\[\\/bg\\]$`)

/**
 * 轻量安全的行内 Markdown 渲染：加粗、斜体、删除线、行内代码、链接，
 * 以及应用内自定义的文本颜色 / 背景颜色标记（不解析、不执行任何 HTML）
 */
export function renderInlineMarkdown(text: string, keyPrefix = 'md'): ReactNode[] {
  const nodes: ReactNode[] = []
  const re = new RegExp(TOKEN_PATTERN.source, 'g')
  let lastIndex = 0
  let index = 0
  let match: RegExpExecArray | null

  while ((match = re.exec(text))) {
    if (match.index > lastIndex) nodes.push(text.slice(lastIndex, match.index))
    const token = match[0]
    const key = `${keyPrefix}-${index++}`
    const color = colorToken.exec(token)
    const bg = bgToken.exec(token)

    if (color) {
      nodes.push(
        <span key={key} className={`note-c-${color[1]}`}>
          {renderInlineMarkdown(color[2], key)}
        </span>,
      )
    } else if (bg) {
      nodes.push(
        <span key={key} className={`note-bg-${bg[1]}`}>
          {renderInlineMarkdown(bg[2], key)}
        </span>,
      )
    } else if (token.startsWith('`')) {
      nodes.push(
        <code key={key} className="note-inline-code">
          {token.slice(1, -1)}
        </code>,
      )
    } else if (token.startsWith('**') || token.startsWith('__')) {
      nodes.push(<strong key={key}>{renderInlineMarkdown(token.slice(2, -2), key)}</strong>)
    } else if (token.startsWith('~~')) {
      nodes.push(<del key={key}>{renderInlineMarkdown(token.slice(2, -2), key)}</del>)
    } else if (token.startsWith('[')) {
      const link = /^\[([^\]]+)\]\(([^)]+)\)$/.exec(token)
      const href = link ? safeHref(link[2]) : null
      if (link && href) {
        nodes.push(
          <a
            key={key}
            className="note-link"
            href={href}
            target="_blank"
            rel="noreferrer"
            onClick={(event) => event.stopPropagation()}
          >
            {renderInlineMarkdown(link[1], key)}
          </a>,
        )
      } else {
        nodes.push(link ? link[1] : token)
      }
    } else {
      nodes.push(<em key={key}>{renderInlineMarkdown(token.slice(1, -1), key)}</em>)
    }

    lastIndex = re.lastIndex
  }

  if (lastIndex < text.length) nodes.push(text.slice(lastIndex))
  return nodes
}
