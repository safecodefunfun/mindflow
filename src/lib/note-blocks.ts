import { loadAuthToken } from './auth'

/** 笔记颜色：文本色 / 背景色共用同一组色板 */
export type NoteColorKey =
  | 'gray'
  | 'brown'
  | 'orange'
  | 'yellow'
  | 'green'
  | 'blue'
  | 'purple'
  | 'red'

export interface NoteColor {
  key: NoteColorKey
  name: string
  text: string
  bg: string
}

export const NOTE_COLORS: NoteColor[] = [
  { key: 'gray', name: '灰色', text: '#6b7280', bg: '#eceef2' },
  { key: 'brown', name: '棕色', text: '#92400e', bg: '#f2e5d5' },
  { key: 'orange', name: '橙色', text: '#c2410c', bg: '#fce4d2' },
  { key: 'yellow', name: '黄色', text: '#a16207', bg: '#fbf0c3' },
  { key: 'green', name: '绿色', text: '#15803d', bg: '#d9f2e2' },
  { key: 'blue', name: '蓝色', text: '#1d4ed8', bg: '#dee9fc' },
  { key: 'purple', name: '紫色', text: '#7e22ce', bg: '#efe1fb' },
  { key: 'red', name: '红色', text: '#b91c1c', bg: '#fbe0e0' },
]

export const NOTE_COLOR_KEYS = new Set<string>(NOTE_COLORS.map((color) => color.key))

export const colorOf = (key: NoteColorKey) => NOTE_COLORS.find((color) => color.key === key)!

/** 文本颜色标记：[c=red]文字[/c]；背景颜色标记：[bg=red]文字[/bg] */
export const colorMarker = (kind: 'text' | 'bg', key: NoteColorKey) =>
  kind === 'text' ? `[c=${key}]` : `[bg=${key}]`

export const colorMarkerClose = (kind: 'text' | 'bg') => (kind === 'text' ? '[/c]' : '[/bg]')

export type NoteBlock =
  | { type: 'blank' }
  | { type: 'hr' }
  | { type: 'heading'; level: number; text: string }
  | { type: 'ul'; indent: number; text: string }
  | { type: 'ol'; indent: number; marker: string; text: string }
  | { type: 'todo'; indent: number; checked: boolean; text: string }
  | { type: 'toggle'; indent: number; text: string }
  | { type: 'quote'; text: string }
  | { type: 'callout'; text: string }
  | { type: 'tableRow' }
  | { type: 'image'; alt: string; src: string }
  | { type: 'media'; media: MediaKind; value: string }
  | { type: 'paragraph'; text: string }

export type MediaKind = 'video' | 'audio' | 'file' | 'bookmark' | 'page'

export const MEDIA_KINDS = new Set<string>(['video', 'audio', 'file', 'bookmark', 'page'])

export const leadingSpaces = (line: string) => /^\s*/.exec(line)?.[0].length ?? 0

/** 解析单行笔记的块类型 */
export function classifyLine(line: string): NoteBlock {
  if (!line.trim()) return { type: 'blank' }
  if (/^\s*(---+|\*\*\*+|___+)\s*$/.test(line)) return { type: 'hr' }

  const heading = /^(#{1,6})\s+(.*)$/.exec(line)
  if (heading) return { type: 'heading', level: heading[1].length, text: heading[2] }

  const toggle = /^(\s*)[-*+]\s+\[>\]\s?(.*)$/.exec(line)
  if (toggle) return { type: 'toggle', indent: toggle[1].length, text: toggle[2] }

  const todo = /^(\s*)[-*+]\s+\[([ xX])\]\s?(.*)$/.exec(line)
  if (todo) return { type: 'todo', indent: todo[1].length, checked: todo[2].toLowerCase() === 'x', text: todo[3] }

  const unordered = /^(\s*)[-*+]\s+(.*)$/.exec(line)
  if (unordered) {
    if (!unordered[2].trim()) return { type: 'blank' }
    return { type: 'ul', indent: unordered[1].length, text: unordered[2] }
  }

  const ordered = /^(\s*)(\d+)\.\s+(.*)$/.exec(line)
  if (ordered) {
    if (!ordered[3].trim()) return { type: 'blank' }
    return { type: 'ol', indent: ordered[1].length, marker: ordered[2], text: ordered[3] }
  }

  const callout = /^\s*>\s*\[!note\]\s?(.*)$/i.exec(line)
  if (callout) return { type: 'callout', text: callout[1] }

  const quote = /^\s*>\s?(.*)$/.exec(line)
  if (quote) return { type: 'quote', text: quote[1] }

  const image = /^!\[([^\]]*)\]\((.+)\)\s*$/.exec(line)
  if (image) return { type: 'image', alt: image[1], src: image[2] }

  const media = /^@\[([a-z]+)\]\((.+)\)\s*$/i.exec(line)
  if (media && MEDIA_KINDS.has(media[1].toLowerCase())) {
    return { type: 'media', media: media[1].toLowerCase() as MediaKind, value: media[2] }
  }

  if (/^\s*\|.*\|\s*$/.test(line)) return { type: 'tableRow' }

  return { type: 'paragraph', text: line }
}

/** 只允许 http(s) 链接，避免 javascript: 等危险协议 */
export function safeUrl(raw: string): string | null {
  const value = raw.trim()
  return /^https?:\/\//i.test(value) ? value : null
}

/** 图片允许 http(s) 与常见位图 data URL（不执行 SVG / HTML） */
/** 账户文件预览需要令牌；只给同源 /file-api 链接附加，避免令牌流向第三方 */
function withFileToken(url: string): string {
  const token = loadAuthToken()
  if (!token || !/^\/file-api\/files\//.test(url) || url.includes('token=')) return url
  return `${url}${url.includes('?') ? '&' : '?'}token=${encodeURIComponent(token)}`
}

export function safeImageUrl(raw: string): string | null {
  const value = raw.trim()
  if (/^data:image\/(png|jpe?g|gif|webp);base64,/i.test(value)) return value
  const url = safeUrl(value)
  return url ? withFileToken(url) : null
}

export interface VideoSource {
  type: 'iframe' | 'video'
  src: string
}

/** 视频：YouTube / Vimeo 转 iframe，其余按直链 video 处理 */
export function videoSource(raw: string): VideoSource | null {
  const url = safeUrl(raw)
  if (!url) return null
  const youtube =
    /(?:youtube\.com\/(?:watch\?v=|embed\/|shorts\/)|youtu\.be\/)([\w-]{6,})/i.exec(url)
  if (youtube) return { type: 'iframe', src: `https://www.youtube.com/embed/${youtube[1]}` }
  const vimeo = /vimeo\.com\/(?:video\/)?(\d+)/i.exec(url)
  if (vimeo) return { type: 'iframe', src: `https://player.vimeo.com/video/${vimeo[1]}` }
  return { type: 'video', src: withFileToken(url) }
}

export function hostOf(raw: string): string {
  const url = safeUrl(raw)
  if (!url) return raw
  try {
    return new URL(url).host.replace(/^www\./, '')
  } catch {
    return url
  }
}

export function fileNameOf(raw: string): string {
  const url = safeUrl(raw)
  if (!url) return raw
  try {
    const path = new URL(url).pathname
    return decodeURIComponent(path.split('/').filter(Boolean).pop() ?? hostOf(url))
  } catch {
    return raw
  }
}

export interface SlashItem {
  id: string
  kind: string
  name: string
  hint: string
  group: 'basic' | 'media'
  icon: string
  keywords: string[]
  description: string
}

export const SLASH_GROUPS: { key: 'basic' | 'media'; label: string }[] = [
  { key: 'basic', label: '基本区块' },
  { key: 'media', label: '媒体' },
]

export const SLASH_ITEMS: SlashItem[] = [
  { id: 'text', kind: 'text', name: '文本', hint: '', group: 'basic', icon: 'text', keywords: ['text', 'paragraph', 'wenben'], description: '从纯文本开始撰写' },
  { id: 'h1', kind: 'h1', name: '标题 1', hint: '#', group: 'basic', icon: 'h1', keywords: ['h1', 'heading', 'biaoti'], description: '大标题，概括整篇内容' },
  { id: 'h2', kind: 'h2', name: '标题 2', hint: '##', group: 'basic', icon: 'h2', keywords: ['h2', 'heading', 'biaoti'], description: '中标题，划分主要章节' },
  { id: 'h3', kind: 'h3', name: '标题 3', hint: '###', group: 'basic', icon: 'h3', keywords: ['h3', 'heading', 'biaoti'], description: '小节标题，组织细节' },
  { id: 'h4', kind: 'h4', name: '标题 4', hint: '####', group: 'basic', icon: 'h4', keywords: ['h4', 'heading', 'biaoti'], description: '更小标题，补充层级' },
  { id: 'ul', kind: 'ul', name: '项目符号列表', hint: '-', group: 'basic', icon: 'ul', keywords: ['ul', 'bullet', 'list', 'liebiao'], description: '用项目符号整理要点' },
  { id: 'ol', kind: 'ol', name: '有序列表', hint: '1.', group: 'basic', icon: 'ol', keywords: ['ol', 'ordered', 'list', 'liebiao'], description: '用数字顺序列出步骤' },
  { id: 'todo', kind: 'todo', name: '待办事项', hint: '[]', group: 'basic', icon: 'todo', keywords: ['todo', 'task', 'check', 'daiban'], description: '跟踪需要完成的任务' },
  { id: 'toggle', kind: 'toggle', name: '折叠列表', hint: '>', group: 'basic', icon: 'toggle', keywords: ['toggle', 'collapse', 'fold', 'zhedie'], description: '把细节收进可折叠分组' },
  { id: 'page', kind: 'page', name: '页面', hint: '', group: 'basic', icon: 'page', keywords: ['page', 'yemian'], description: '创建子页面存放更多内容' },
  { id: 'callout', kind: 'callout', name: '标注', hint: '', group: 'basic', icon: 'callout', keywords: ['callout', 'note', 'biaozhu'], description: '醒目显示文字' },
  { id: 'quote', kind: 'quote', name: '引用', hint: '"', group: 'basic', icon: 'quote', keywords: ['quote', 'yinyong'], description: '引用他人的话或来源' },
  { id: 'table', kind: 'table', name: '表格', hint: '', group: 'basic', icon: 'table', keywords: ['table', 'biaoge'], description: '用行列整理结构化信息' },
  { id: 'divider', kind: 'divider', name: '分隔线', hint: '---', group: 'basic', icon: 'divider', keywords: ['divider', 'hr', 'fengexian'], description: '分隔不同段落' },
  { id: 'link-page', kind: 'page', name: '链接到页面', hint: '', group: 'basic', icon: 'link-page', keywords: ['link', 'page', 'lianjie'], description: '链接到其他页面' },
  { id: 'image', kind: 'image', name: '图片', hint: '', group: 'media', icon: 'image', keywords: ['image', 'img', 'picture', 'tupian'], description: '选择本地文件，或直接在正文粘贴' },
  { id: 'video', kind: 'video', name: '视频', hint: '', group: 'media', icon: 'video', keywords: ['video', 'shipin'], description: '从 YouTube、Vimeo 等嵌入视频' },
  { id: 'audio', kind: 'audio', name: '音频', hint: '', group: 'media', icon: 'audio', keywords: ['audio', 'yinpin'], description: '嵌入音频文件' },
  { id: 'code', kind: 'code', name: '代码', hint: '```', group: 'media', icon: 'code', keywords: ['code', 'daima'], description: '插入代码块并保留格式' },
  { id: 'file', kind: 'file', name: '文件', hint: '', group: 'media', icon: 'file', keywords: ['file', 'wenjian'], description: '附加可下载的文件' },
  { id: 'bookmark', kind: 'bookmark', name: '网页书签', hint: '', group: 'media', icon: 'bookmark', keywords: ['bookmark', 'link', 'shuqian'], description: '用卡片保存网页链接' },
]

export function filterSlashItems(query: string): SlashItem[] {
  const value = query.trim().toLowerCase()
  if (!value) return SLASH_ITEMS
  return SLASH_ITEMS.filter(
    (item) => item.name.toLowerCase().includes(value) || item.keywords.some((word) => word.includes(value)),
  )
}

/** 插入后需要用户输入链接/名称的块（图片走本地文件选择，不在此列） */
export const NEEDS_INPUT = new Set(['video', 'audio', 'file', 'bookmark', 'page'])

export interface InsertInput {
  title: string
  placeholder: string
}

export const INPUT_CONFIG: Record<string, InsertInput> = {
  video: { title: '视频链接', placeholder: 'https://www.youtube.com/watch?v=…' },
  audio: { title: '音频链接', placeholder: 'https://example.com/audio.mp3' },
  file: { title: '文件链接', placeholder: 'https://example.com/brief.pdf' },
  bookmark: { title: '网页链接', placeholder: 'https://example.com/article' },
  page: { title: '页面名称', placeholder: '输入页面名称' },
}

export interface InsertResult {
  lines: string[]
  /** 插入后继续编辑的位置；null 表示插入后直接渲染 */
  edit: { line: number; selectStart: number; selectEnd: number } | null
}

/** 文本类块：保留源码编辑态，示例文字默认选中，直接输入即可替换 */
const editable = (line: string, prefixLength: number): InsertResult => ({
  lines: [line],
  edit: { line: 0, selectStart: prefixLength, selectEnd: line.length },
})

/** 根据菜单项生成 Markdown 行 */
export function linesForItem(item: SlashItem, prefix: string): InsertResult {
  const text = prefix.trim()
  const or = (value: string) => text || value
  switch (item.kind) {
    case 'text':
      return { lines: [text], edit: { line: 0, selectStart: 0, selectEnd: text.length } }
    case 'h1':
      return editable(`# ${or('标题 1')}`, 2)
    case 'h2':
      return editable(`## ${or('标题 2')}`, 3)
    case 'h3':
      return editable(`### ${or('标题 3')}`, 4)
    case 'h4':
      return editable(`#### ${or('标题 4')}`, 5)
    case 'ul':
      return editable(`- ${or('列表项')}`, 2)
    case 'ol':
      return editable(`1. ${or('列表项')}`, 3)
    case 'todo':
      return editable(`- [ ] ${or('待办事项')}`, 6)
    case 'toggle':
      return {
        lines: [`- [>] ${or('折叠列表')}`, '  - 子项内容'],
        edit: { line: 0, selectStart: 6, selectEnd: `- [>] ${or('折叠列表')}`.length },
      }
    case 'callout':
      return editable(`> [!note] ${or('标注内容')}`, 10)
    case 'quote':
      return editable(`> ${or('引用内容')}`, 2)
    case 'table':
      return {
        lines: ['| 列 1 | 列 2 |', '| --- | --- |', '| 内容 | 内容 |'],
        edit: null,
      }
    case 'divider':
      return { lines: ['---'], edit: null }
    case 'code': {
      const sample = text || '// 在这里写代码'
      return {
        lines: ['```', sample, '```'],
        edit: { line: 1, selectStart: 0, selectEnd: sample.length },
      }
    }
    default:
      return { lines: [text], edit: { line: 0, selectStart: 0, selectEnd: text.length } }
  }
}

/** 媒体/页面类块的插入行 */
export function lineForMedia(item: SlashItem, value: string): string {
  if (item.kind === 'image') {
    const alt = safeFileName(value) || '图片'
    return `![${alt}](${value})`
  }
  if (item.kind === 'page') return `@[page](${value.replace(/[()]/g, ' ').trim()})`
  return `@[${item.kind}](${value.trim()})`
}

function safeFileName(raw: string): string {
  const url = safeUrl(raw)
  if (!url) return ''
  try {
    const name = new URL(url).pathname.split('/').filter(Boolean).pop() ?? ''
    return decodeURIComponent(name).replace(/[[\]]/g, '').slice(0, 40)
  } catch {
    return ''
  }
}
