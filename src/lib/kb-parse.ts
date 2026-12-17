import workerUrl from 'pdfjs-dist/legacy/build/pdf.worker.min.mjs?url'
import type { KbSourceKind } from './kb-types'

/**
 * PDF / Word 解析体积较大，按需加载，避免拖慢首屏。
 * 用 legacy 构建：pdfjs 6 正式包依赖 Map.prototype.getOrInsertComputed 等新 API，
 * 旧版 Chromium / Edge 会直接抛错，legacy 包自带兼容层。
 */
let pdfjsPromise: Promise<any> | null = null

export async function loadPdfjs(): Promise<any> {
  if (!pdfjsPromise) {
    pdfjsPromise = import('pdfjs-dist/legacy/build/pdf.mjs').then((module) => {
      module.GlobalWorkerOptions.workerSrc = workerUrl
      return module
    })
  }
  return pdfjsPromise
}

/** 允许导入的文件扩展名 */
export const FILE_ACCEPT = '.txt,.md,.markdown,.pdf,.docx,image/*'

export function kindOfFile(file: File): KbSourceKind {
  const name = file.name.toLowerCase()
  const mime = file.type.toLowerCase()
  if (mime.startsWith('image/') || /\.(png|jpe?g|gif|webp|bmp|svg)$/.test(name)) return 'image'
  if (name.endsWith('.pdf') || mime === 'application/pdf') return 'pdf'
  if (name.endsWith('.docx')) return 'docx'
  if (name.endsWith('.md') || name.endsWith('.markdown')) return 'md'
  if (name.endsWith('.txt') || mime.startsWith('text/')) return 'txt'
  return 'txt'
}

export function kindLabel(kind: KbSourceKind): string {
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

function stripExt(name: string): string {
  return name.replace(/\.[^.]+$/, '') || name
}

/** 将文件解析为纯文本（原文件已由文件服务保存，这里只负责抽正文） */
export async function parseFile(
  file: Blob,
  kind: KbSourceKind,
): Promise<{ text: string; warning?: string }> {
  if (kind === 'image') {
    return { text: '', warning: '图片已上传原图，不做文字识别' }
  }
  if (kind === 'pdf') {
    const text = await extractPdfText(await file.arrayBuffer())
    return {
      text,
      warning: text.trim()
        ? undefined
        : '未能从 PDF 提取文本（可能是扫描件或受保护的 PDF），已保留文件信息',
    }
  }
  if (kind === 'docx') {
    const buffer = await file.arrayBuffer()
    const mammoth = (await import('mammoth')).default
    const result = await mammoth.extractRawText({ arrayBuffer: buffer })
    const text = cleanText(result.value)
    return {
      text,
      warning: text.trim() ? undefined : 'Word 文档中没有可提取的正文',
    }
  }
  return { text: cleanText(await file.text()) }
}

function cleanText(value: string): string {
  return value
    .replace(/\r\n?/g, '\n')
    .replace(/\u0000/g, '')
    .replace(/[ \t]+\n/g, '\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim()
}

/** PDF 文本提取：按页取文本项，按纵坐标变化补换行 */
async function extractPdfText(buffer: ArrayBuffer): Promise<string> {
  const pdfjs = await loadPdfjs()
  const task = pdfjs.getDocument({ data: new Uint8Array(buffer) })
  const doc = await task.promise
  try {
    const pages: string[] = []
    for (let index = 1; index <= doc.numPages; index += 1) {
      const page = await doc.getPage(index)
      const content = await page.getTextContent()
      let lastY: number | null = null
      let line = ''
      const lines: string[] = []
      for (const item of content.items) {
        if (!('str' in item)) continue
        const y = item.transform[5] as number
        if (lastY !== null && Math.abs(y - lastY) > 2) {
          if (line.trim()) lines.push(line.trim())
          line = ''
        }
        line += item.str
        lastY = y
      }
      if (line.trim()) lines.push(line.trim())
      if (lines.length) pages.push(lines.join('\n'))
    }
    return cleanText(pages.join('\n\n'))
  } finally {
    await task.destroy()
  }
}

export function normalizeUrl(input: string): string {
  const value = input.trim()
  if (!value) return ''
  if (/^https?:\/\//i.test(value)) return value
  return `https://${value}`
}

export interface UrlContent {
  title: string
  text: string
  url: string
  warning?: string
}

/**
 * 抓取网页正文。浏览器直连会受 CORS 限制：抓不到时保留标题与链接并给出提示。
 */
export async function fetchUrlContent(rawUrl: string): Promise<UrlContent> {
  const url = normalizeUrl(rawUrl)
  const fallbackTitle = titleFromUrl(url)
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), 12000)
  try {
    const response = await fetch(url, { signal: controller.signal, credentials: 'omit' })
    if (!response.ok) {
      return {
        title: fallbackTitle,
        text: '',
        url,
        warning: `网页返回 ${response.status}，已保留标题与链接`,
      }
    }
    const type = response.headers.get('content-type') ?? ''
    if (!/text\/html|text\/plain|application\/xhtml/i.test(type)) {
      return {
        title: fallbackTitle,
        text: '',
        url,
        warning: '该链接不是网页正文（可能是附件或接口），已保留标题与链接',
      }
    }
    const html = await response.text()
    const parsed = extractHtml(html)
    if (!parsed.text.trim()) {
      return {
        title: parsed.title || fallbackTitle,
        text: '',
        url,
        warning: '没有抓到可读正文，已保留标题与链接',
      }
    }
    return { title: parsed.title || fallbackTitle, text: parsed.text, url }
  } catch (error) {
    const aborted = error instanceof DOMException && error.name === 'AbortError'
    return {
      title: fallbackTitle,
      text: '',
      url,
      warning: aborted
        ? '抓取超时（12 秒），已保留标题与链接'
        : '抓取失败（跨域限制或网络不可达），已保留标题与链接',
    }
  } finally {
    window.clearTimeout(timer)
  }
}

export function titleFromUrl(url: string): string {
  try {
    const parsed = new URL(url)
    const last = parsed.pathname.split('/').filter(Boolean).pop()
    return last ? decodeURIComponent(last).replace(/[-_]+/g, ' ') : parsed.hostname
  } catch {
    return url
  }
}

/** 从 HTML 提取标题与正文（去掉导航、脚本等噪声） */
export function extractHtml(html: string): { title: string; text: string } {
  const parser = new DOMParser()
  const doc = parser.parseFromString(html, 'text/html')
  const title =
    doc.querySelector('meta[property="og:title"]')?.getAttribute('content')?.trim() ||
    doc.title.trim()
  for (const node of doc.querySelectorAll(
    'script,style,noscript,svg,iframe,nav,header,footer,aside,form,button',
  )) {
    node.remove()
  }
  const root = doc.querySelector('article') ?? doc.querySelector('main') ?? doc.body
  const text = cleanText((root?.textContent ?? '').replace(/\u00a0/g, ' '))
  return { title, text }
}

/** 按段落切分为检索片段，约 700 字一段、重叠 100 字 */
export function chunkText(text: string, size = 700, overlap = 100): string[] {
  const normalized = cleanText(text)
  if (!normalized) return []
  const paragraphs = normalized.split(/\n{2,}/)
  const chunks: string[] = []
  let buffer = ''
  const flush = () => {
    if (buffer.trim()) chunks.push(buffer.trim())
    buffer = ''
  }
  for (const paragraph of paragraphs) {
    const value = paragraph.trim()
    if (!value) continue
    if (value.length > size) {
      flush()
      for (let start = 0; start < value.length; start += size - overlap) {
        chunks.push(value.slice(start, start + size).trim())
        if (start + size >= value.length) break
      }
      continue
    }
    if (buffer.length + value.length + 1 > size) flush()
    buffer = buffer ? `${buffer}\n${value}` : value
  }
  flush()
  return chunks.filter((chunk) => chunk.length > 0)
}

/** 为图片 / 无法提取正文的资料生成一个可检索的占位片段 */
export function fallbackChunk(sourceTitle: string, kind: KbSourceKind, warning?: string): string {
  return [`资料：${sourceTitle}`, `类型：${kindLabel(kind)}`, warning ?? ''].filter(Boolean).join('\n')
}

export { stripExt }
