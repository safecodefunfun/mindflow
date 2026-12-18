import type { ReactNode } from 'react'

export interface KbCoverPreset {
  id: string
  label: string
}

/** 知识库封面预设（纯 SVG，不依赖图片资源） */
export const KB_COVER_PRESETS: KbCoverPreset[] = [
  { id: 'mail', label: '信封' },
  { id: 'folder', label: '文件夹' },
  { id: 'book', label: '书页' },
  { id: 'coffee', label: '咖啡' },
  { id: 'vinyl', label: '唱片' },
  { id: 'sunrise', label: '日出' },
  { id: 'atom', label: '原子' },
]

const art: Record<string, ReactNode> = {
  mail: (
    <>
      <defs>
        <linearGradient id="kbc-mail" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#a9e0d3" />
          <stop offset="1" stopColor="#58b5a6" />
        </linearGradient>
      </defs>
      <rect width="96" height="96" rx="18" fill="url(#kbc-mail)" />
      <rect x="18" y="34" width="60" height="36" rx="9" fill="#effcf8" opacity="0.94" />
      <rect x="26" y="23" width="44" height="17" rx="6" fill="#ffffff" opacity="0.92" />
      <rect x="30" y="54" width="36" height="6" rx="3" fill="#79c6b7" />
    </>
  ),
  folder: (
    <>
      <defs>
        <linearGradient id="kbc-folder" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#62a1f8" />
          <stop offset="1" stopColor="#2c68df" />
        </linearGradient>
      </defs>
      <rect width="96" height="96" rx="18" fill="url(#kbc-folder)" />
      <path d="M14 32a7 7 0 0 1 7-7h18l7 8h29a7 7 0 0 1 7 7v30a7 7 0 0 1-7 7H21a7 7 0 0 1-7-7z" fill="#dbeafe" opacity="0.92" />
      <path d="M14 42h68v26a7 7 0 0 1-7 7H21a7 7 0 0 1-7-7z" fill="#ffffff" opacity="0.75" />
      <rect x="22" y="60" width="22" height="6" rx="3" fill="#7fb3fb" />
    </>
  ),
  book: (
    <>
      <defs>
        <linearGradient id="kbc-book" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#d3efb6" />
          <stop offset="1" stopColor="#8ccf78" />
        </linearGradient>
      </defs>
      <rect width="96" height="96" rx="18" fill="url(#kbc-book)" />
      <rect x="22" y="16" width="52" height="64" rx="7" fill="#ffffff" opacity="0.95" />
      <rect x="22" y="16" width="16" height="64" rx="7" fill="#79c163" />
      <path d="M30 16h8v22l-4-5-4 5z" fill="#2f7d2a" opacity="0.85" />
      <rect x="46" y="30" width="20" height="5" rx="2.5" fill="#b7dfa4" />
      <rect x="46" y="41" width="16" height="5" rx="2.5" fill="#cfe9c3" />
      <rect x="46" y="52" width="20" height="5" rx="2.5" fill="#cfe9c3" />
    </>
  ),
  coffee: (
    <>
      <defs>
        <linearGradient id="kbc-coffee" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#e7d3bf" />
          <stop offset="1" stopColor="#c3a084" />
        </linearGradient>
      </defs>
      <rect width="96" height="96" rx="18" fill="url(#kbc-coffee)" />
      <ellipse cx="46" cy="70" rx="30" ry="8" fill="#a57e60" opacity="0.4" />
      <path d="M30 32h32v22a16 16 0 0 1-32 0z" fill="#ffffff" opacity="0.96" />
      <path d="M62 37h6a8 8 0 0 1 0 16h-6" fill="none" stroke="#ffffff" strokeWidth="5" />
      <ellipse cx="46" cy="38" rx="14" ry="5" fill="#8a5a3b" />
      <rect x="38" y="22" width="4" height="9" rx="2" fill="#ffffff" opacity="0.55" />
      <rect x="48" y="19" width="4" height="11" rx="2" fill="#ffffff" opacity="0.4" />
    </>
  ),
  vinyl: (
    <>
      <defs>
        <linearGradient id="kbc-vinyl" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#ff9b90" />
          <stop offset="1" stopColor="#f45a50" />
        </linearGradient>
      </defs>
      <rect width="96" height="96" rx="18" fill="url(#kbc-vinyl)" />
      <path d="M96 96V36L20 96z" fill="#ffffff" opacity="0.12" />
      <circle cx="56" cy="46" r="27" fill="#1f1f24" />
      <circle cx="56" cy="46" r="10" fill="#ffffff" opacity="0.92" />
      <circle cx="56" cy="46" r="4" fill="#1f1f24" />
      <circle cx="56" cy="46" r="20" fill="none" stroke="#ffffff" strokeWidth="1.5" opacity="0.22" />
    </>
  ),
  sunrise: (
    <>
      <defs>
        <linearGradient id="kbc-sunrise" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#b9a2fb" />
          <stop offset="1" stopColor="#7a58ef" />
        </linearGradient>
        <linearGradient id="kbc-sun" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor="#ffb36b" />
          <stop offset="1" stopColor="#ff7a59" />
        </linearGradient>
      </defs>
      <rect width="96" height="96" rx="18" fill="url(#kbc-sunrise)" />
      <circle cx="48" cy="42" r="18" fill="url(#kbc-sun)" />
      <path d="M18 82l22-28 14 16 10-12 14 24z" fill="#ffffff" opacity="0.95" />
      <rect width="96" height="96" rx="18" fill="#ffffff" opacity="0.06" />
    </>
  ),
  atom: (
    <>
      <defs>
        <linearGradient id="kbc-atom" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#8292b0" />
          <stop offset="1" stopColor="#4a5876" />
        </linearGradient>
      </defs>
      <rect width="96" height="96" rx="18" fill="url(#kbc-atom)" />
      <g fill="none" stroke="#e8eefc" strokeWidth="2" opacity="0.45">
        <ellipse cx="48" cy="48" rx="30" ry="12" />
        <ellipse cx="48" cy="48" rx="30" ry="12" transform="rotate(60 48 48)" />
        <ellipse cx="48" cy="48" rx="30" ry="12" transform="rotate(-60 48 48)" />
      </g>
      <circle cx="48" cy="48" r="8" fill="#2f3a52" />
      <circle cx="48" cy="48" r="8" fill="none" stroke="#ffffff" strokeWidth="1.5" opacity="0.4" />
    </>
  ),
}

interface KbCoverProps {
  cover?: string
  /** 不传时铺满所在容器 */
  size?: number
  className?: string
}

/** 知识库封面：预设 SVG 或上传的图片 */
export function KbCover({ cover, size, className }: KbCoverProps) {
  if (!cover) return null
  const style = size ? { width: size, height: size } : undefined
  const cls = `kb-cover${className ? ` ${className}` : ''}`
  if (cover.startsWith('data:')) {
    return <img className={cls} style={style} src={cover} alt="" />
  }
  return (
    <svg className={cls} style={style} viewBox="0 0 96 96" aria-hidden="true">
      {art[cover] ?? art.mail}
    </svg>
  )
}
