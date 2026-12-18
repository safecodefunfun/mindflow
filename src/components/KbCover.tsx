export interface KbCoverPreset {
  id: string
  label: string
}

/** 知识库封面预设：插画 PNG，按 id 从 public/brand/covers 读取 */
export const KB_COVER_PRESETS: KbCoverPreset[] = [
  { id: 'mail', label: '信封' },
  { id: 'folder', label: '文件夹' },
  { id: 'book', label: '书页' },
  { id: 'coffee', label: '咖啡' },
  { id: 'vinyl', label: '唱片' },
  { id: 'sunrise', label: '日出' },
  { id: 'atom', label: '原子' },
  { id: 'mindflow', label: '节点' },
]

const COVER_SRC: Record<string, string> = {
  mail: '/brand/covers/mail.png',
  folder: '/brand/covers/folder.png',
  book: '/brand/covers/book.png',
  coffee: '/brand/covers/coffee.png',
  vinyl: '/brand/covers/vinyl.png',
  sunrise: '/brand/covers/sunrise.png',
  atom: '/brand/covers/atom.png',
  mindflow: '/brand/covers/mindflow.png',
}

interface KbCoverProps {
  cover?: string
  /** 不传时铺满所在容器 */
  size?: number
  className?: string
}

/** 知识库封面：预设插画或上传的图片 */
export function KbCover({ cover, size, className }: KbCoverProps) {
  if (!cover) return null
  const style = size ? { width: size, height: size } : undefined
  const cls = `kb-cover${className ? ` ${className}` : ''}`
  const custom = cover.startsWith('data:') || cover.startsWith('http') || cover.startsWith('/')
  const src = custom ? cover : COVER_SRC[cover] ?? COVER_SRC.mail
  return <img className={cls} style={style} src={src} alt="" draggable={false} />
}
