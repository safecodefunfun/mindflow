interface NoteTypeIconProps {
  name: string
  size?: number
}

const stroke = {
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 1.5,
  strokeLinecap: 'round' as const,
  strokeLinejoin: 'round' as const,
}

/** / 菜单与笔记块共用的类型图标（文本类用 H1 / T 字形，其余用线性图标） */
export function NoteTypeIcon({ name, size = 18 }: NoteTypeIconProps) {
  if (name === 'text') return <span className="note-icon-letter" style={{ fontSize: size * 0.86 }}>T</span>
  if (/^h[1-4]$/.test(name)) {
    return (
      <span className="note-icon-letter note-icon-h" style={{ fontSize: size * 0.62 }}>
        H{name[1]}
      </span>
    )
  }

  const base = { width: size, height: size, viewBox: '0 0 24 24', ...stroke }

  switch (name) {
    case 'ul':
      return (
        <svg {...base}>
          <circle cx="5" cy="7" r="1.2" fill="currentColor" stroke="none" />
          <circle cx="5" cy="12" r="1.2" fill="currentColor" stroke="none" />
          <circle cx="5" cy="17" r="1.2" fill="currentColor" stroke="none" />
          <path d="M9.5 7h9M9.5 12h9M9.5 17h9" />
        </svg>
      )
    case 'ol':
      return (
        <svg {...base}>
          <path d="M4 6.5h1.4V10M3.6 10h2" />
          <path d="M3.6 14.1c.2-.6.8-1 1.4-.9.8.1 1.2.8 1 1.5-.2.7-2.4 2-2.4 2h2.6" />
          <path d="M9.5 7h9M9.5 12h9M9.5 17h9" />
        </svg>
      )
    case 'todo':
      return (
        <svg {...base}>
          <rect x="3.2" y="4.5" width="7" height="7" rx="1.8" />
          <path d="m5 8 1.3 1.3L8.7 6.9" />
          <path d="M13.5 8h7M3.2 16.5h7M13.5 16.5h7" />
        </svg>
      )
    case 'toggle':
      return (
        <svg {...base}>
          <path d="m4.5 8.5 3 3-3 3" />
          <path d="M11 10h9M11 16h6" />
        </svg>
      )
    case 'page':
      return (
        <svg {...base}>
          <path d="M6 3.5h7.5L18 8v12.5H6z" />
          <path d="M13 3.5V8h4.5M9 12.5h6M9 16h4" />
        </svg>
      )
    case 'callout':
      return (
        <svg {...base}>
          <rect x="3.5" y="5" width="17" height="14" rx="3" />
          <path d="M8 9.5h8M8 13h5" />
        </svg>
      )
    case 'quote':
      return (
        <svg {...base}>
          <path d="M9.5 7.5C7 8.4 5.6 10.3 5.6 13v3.4h4.2v-4.5H7.4c0-2 .8-3.2 2.7-3.8z" fill="currentColor" stroke="none" />
          <path d="M18 7.5c-2.5.9-3.9 2.8-3.9 5.5v3.4h4.2v-4.5h-2.4c0-2 .8-3.2 2.7-3.8z" fill="currentColor" stroke="none" />
        </svg>
      )
    case 'table':
      return (
        <svg {...base}>
          <rect x="3.5" y="4.5" width="17" height="15" rx="2.2" />
          <path d="M3.5 9.5h17M9.5 9.5v10M15 9.5v10" />
        </svg>
      )
    case 'divider':
      return (
        <svg {...base}>
          <path d="M3.5 12h17" />
          <path d="M3.5 7.5h5M3.5 16.5h8" opacity="0.55" />
        </svg>
      )
    case 'link-page':
      return (
        <svg {...base}>
          <path d="M6 3.5h7.5L18 8v12.5H6z" />
          <path d="M13 3.5V8h4.5" />
          <path d="M9 14h5.5M12.5 11.5 15 14l-2.5 2.5" />
        </svg>
      )
    case 'image':
      return (
        <svg {...base}>
          <rect x="3.5" y="5" width="17" height="14" rx="2.4" />
          <circle cx="9" cy="10" r="1.5" />
          <path d="m5 17 4.4-4.4a1.6 1.6 0 0 1 2.3 0l2 2M13 15l1.6-1.6a1.6 1.6 0 0 1 2.3 0L20 16.5" />
        </svg>
      )
    case 'video':
      return (
        <svg {...base}>
          <rect x="3.5" y="5" width="17" height="14" rx="2.6" />
          <path d="m10.2 9.2 4.8 2.8-4.8 2.8z" fill="currentColor" stroke="none" />
        </svg>
      )
    case 'audio':
      return (
        <svg {...base}>
          <path d="M5 10v4h3l4 3.5v-11L8 10z" />
          <path d="M15.5 9.5a3.6 3.6 0 0 1 0 5M18 7.5a6.8 6.8 0 0 1 0 9" />
        </svg>
      )
    case 'code':
      return (
        <svg {...base}>
          <path d="m9 8-4 4 4 4M15 8l4 4-4 4M13.2 5.5l-2.4 13" />
        </svg>
      )
    case 'file':
      return (
        <svg {...base}>
          <path d="M14.5 6.5 8.3 12.7a3 3 0 0 0 4.2 4.2l6.4-6.4a4.6 4.6 0 0 0-6.5-6.5l-6 6a6.2 6.2 0 0 0 8.8 8.8l5.3-5.3" />
        </svg>
      )
    case 'bookmark':
      return (
        <svg {...base}>
          <path d="M7 4.5h10v15l-5-3.4-5 3.4z" />
        </svg>
      )
    default:
      return <span className="note-icon-letter">•</span>
  }
}
