import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type {
  ChangeEvent as ReactChangeEvent,
  KeyboardEvent as ReactKeyboardEvent,
  ReactNode,
} from 'react'
import type { Block } from '../types'
import { countDocText } from '../lib/library'
import {
  classifyLine,
  colorMarker,
  colorMarkerClose,
  filterSlashItems,
  INPUT_CONFIG,
  leadingSpaces,
  lineForMedia,
  linesForItem,
  NEEDS_INPUT,
  safeUrl,
} from '../lib/note-blocks'
import type { NoteBlock, NoteColorKey, SlashItem } from '../lib/note-blocks'
import { renderInlineMarkdown } from '../lib/inline-markdown'
import { fileUrlOf, uploadKbFile } from '../lib/kb-files'
import { NoteBlockView } from './NoteBlockView'
import { NoteInsertMenu } from './NoteInsertMenu'
import { NoteColorMenu } from './NoteColorMenu'
import { CloseIcon, ChevronLeftIcon, GraphIcon, LinkIcon, ListIcon } from './icons'

interface NoteEditorProps {
  /** note：块的正文分栏；document：页面的文档视图 */
  variant?: 'note' | 'document'
  title: string
  initialBody: string
  onClose: (note: string) => void
  /** 文档模式下标题实时变化 */
  onTitleChange?: (title: string) => void
  /** 文档模式下标题失焦 / 回车时提交（用于去重） */
  onTitleCommit?: (title: string) => void
  /** 文档模式下正文实时保存 */
  onChange?: (note: string) => void
  /** 查看入链 / 出链 */
  onShowLinks?: () => void
  linkCount?: number
  /** 文档视图附在正文后的页面结构（只读大纲） */
  outline?: Block[]
  onOpenBlock?: (id: string) => void
}

interface SlashState {
  line: number
  anchor: number
  query: string
  left: number
  top: number
  maxHeight: number
  editorWidth: number
}

interface SelectionInfo {
  lineIndex: number
  start: number
  end: number
  text: string
  /** true 表示选区在正在编辑的 textarea 内，坐标是源码偏移 */
  fromActive: boolean
}

interface FormatBarState {
  left: number
  top: number
  sel: SelectionInfo
}

interface ColorMenuState {
  kind: 'text' | 'bg'
  left: number
  top: number
}

interface InputState {
  item: SlashItem
  lineIndex: number
  left: number
  top: number
  value: string
  error?: string
}

interface TableGroup {
  start: number
  indexes: number[]
  header: string[] | null
  headerLine: number | null
  body: string[][]
  bodyLines: number[]
}

let measureCtx: CanvasRenderingContext2D | null = null

/** 用 canvas 估算 textarea 中某个字符偏移的横向位置（单行编辑） */
function caretOffsetX(textarea: HTMLTextAreaElement, index: number): number {
  if (!measureCtx) measureCtx = document.createElement('canvas').getContext('2d')
  const style = window.getComputedStyle(textarea)
  const paddingLeft = parseFloat(style.paddingLeft || '0')
  if (!measureCtx) return paddingLeft
  measureCtx.font = `${style.fontStyle} ${style.fontWeight} ${style.fontSize} ${style.fontFamily}`
  return paddingLeft + measureCtx.measureText(textarea.value.slice(0, index)).width
}

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value))

const isSeparatorRow = (line: string) => /^\s*\|?[\s:|-]+\|?\s*$/.test(line) && line.includes('-')

function splitTableRow(line: string): string[] {
  return line
    .trim()
    .replace(/^\|/, '')
    .replace(/\|$/, '')
    .split('|')
    .map((cell) => cell.trim())
}

function NoteTable({ group, onActivate }: { group: TableGroup; onActivate: (index: number) => void }) {
  return (
    <div className="note-table-wrap">
      <table className="note-table">
        {group.header && group.headerLine !== null ? (
          <thead>
            <tr onClick={() => onActivate(group.headerLine!)}>
              {group.header.map((cell, index) => (
                <th key={index}>{renderInlineMarkdown(cell, `th-${index}`)}</th>
              ))}
            </tr>
          </thead>
        ) : null}
        <tbody>
          {group.body.map((row, rowIndex) => (
            <tr key={rowIndex} onClick={() => onActivate(group.bodyLines[rowIndex])}>
              {row.map((cell, cellIndex) => (
                <td key={cellIndex}>{renderInlineMarkdown(cell, `td-${rowIndex}-${cellIndex}`)}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

export function NoteEditor({
  variant = 'note',
  title,
  initialBody,
  onClose,
  onTitleChange,
  onTitleCommit,
  onChange,
  onShowLinks,
  linkCount = 0,
  outline,
  onOpenBlock,
}: NoteEditorProps) {
  const isDocument = variant === 'document'
  const [titleDraft, setTitleDraft] = useState(title)
  // 已有内容全部渲染，末尾额外保留一行用于继续输入
  const initialLines = useMemo(() => {
    const base = initialBody ? initialBody.split('\n') : []
    return [...base, '']
  }, [initialBody])
  const [lines, setLines] = useState<string[]>(initialLines)
  const [active, setActive] = useState(() => initialLines.length - 1)
  const [slash, setSlash] = useState<SlashState | null>(null)
  const [slashActive, setSlashActive] = useState(0)
  const [formatBar, setFormatBar] = useState<FormatBarState | null>(null)
  const [colorMenu, setColorMenu] = useState<ColorMenuState | null>(null)
  const [input, setInput] = useState<InputState | null>(null)
  const [collapsed, setCollapsed] = useState<number[]>([])
  const textareaRef = useRef<HTMLTextAreaElement>(null)
  const editorRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const fileInputRef = useRef<HTMLInputElement>(null)
  const replaceImageRef = useRef<number | null>(null)
  const caretRef = useRef<number | null>(null)
  const selectionRef = useRef<[number, number] | null>(null)
  const suppressFormatRef = useRef(false)
  const [focusNonce, setFocusNonce] = useState(0)
  const suppressActivateRef = useRef(false)
  const linesRef = useRef(lines)
  const activeRef = useRef(active)
  const closedRef = useRef(false)
  const onCloseRef = useRef(onClose)
  const slashRef = useRef(slash)
  const colorRef = useRef(colorMenu)
  const inputStateRef = useRef(input)
  linesRef.current = lines
  activeRef.current = active
  onCloseRef.current = onClose
  slashRef.current = slash
  colorRef.current = colorMenu
  inputStateRef.current = input

  // 文档模式：标题与正文实时同步到库（不进入撤销历史）
  useEffect(() => {
    setTitleDraft(title)
  }, [title])

  useEffect(() => {
    if (!isDocument) return
    onChange?.(lines.join('\n').replace(/\s+$/, ''))
  }, [isDocument, lines, onChange])

  const close = useCallback(() => {
    if (closedRef.current) return
    closedRef.current = true
    const note = linesRef.current.join('\n').replace(/\s+$/, '')
    onCloseRef.current(note)
  }, [])

  // 捕获阶段处理 Esc：优先关闭本地菜单，其次是画布内的节点编辑 / 全局菜单，最后保存并关闭
  useEffect(() => {
    const handleEscape = (event: KeyboardEvent) => {
      if (event.key !== 'Escape' || event.isComposing) return
      const target = event.target as HTMLElement | null
      if (target?.closest('.canvas-wrap') && (target.tagName === 'TEXTAREA' || target.tagName === 'INPUT')) return
      // 侧栏搜索 / 文件夹等控件内的 Esc 不关闭文档
      if (target?.closest('.sidebar, .topbar')) return
      if (document.querySelector('.modal-backdrop, .menu, .menu-backdrop')) return
      if (slashRef.current || colorRef.current || inputStateRef.current) {
        event.preventDefault()
        event.stopPropagation()
        setSlash(null)
        setColorMenu(null)
        setInput(null)
        return
      }
      event.preventDefault()
      event.stopPropagation()
      close()
    }
    window.addEventListener('keydown', handleEscape, true)
    return () => window.removeEventListener('keydown', handleEscape, true)
  }, [close])

  // 当前行随内容自动增高；面板展开时宽度变化，需要重新量一次，
  // 否则会按展开前的窄宽度算出超大高度（整块 textarea 变成空白大区域）
  useEffect(() => {
    const element = textareaRef.current
    if (!element) return
    const resize = () => {
      element.style.height = 'auto'
      element.style.height = `${Math.max(30, element.scrollHeight)}px`
    }
    resize()
    let lastWidth = editorRef.current?.clientWidth ?? 0
    const observer = new ResizeObserver(() => {
      const width = editorRef.current?.clientWidth ?? 0
      if (width === lastWidth) return
      lastWidth = width
      resize()
    })
    if (editorRef.current) observer.observe(editorRef.current)
    return () => observer.disconnect()
  }, [lines, active])

  // 切换编辑行时聚焦，并只滚动笔记正文，避免带动画中的分栏横向滚动
  useEffect(() => {
    const element = textareaRef.current
    if (!element) return
    element.focus({ preventScroll: true })
    const range = selectionRef.current
    selectionRef.current = null
    if (range) {
      // 插入块后选中示例文字，直接输入即可替换；此时不弹出颜色工具条
      suppressFormatRef.current = true
      element.setSelectionRange(range[0], range[1])
      window.setTimeout(() => {
        suppressFormatRef.current = false
      }, 150)
    } else {
      const caret = caretRef.current ?? element.value.length
      element.setSelectionRange(caret, caret)
    }
    caretRef.current = null
    const body = element.closest('.note-body') as HTMLElement | null
    if (!body) return
    const rect = element.getBoundingClientRect()
    const bodyRect = body.getBoundingClientRect()
    if (rect.top < bodyRect.top + 8) {
      body.scrollTop += rect.top - bodyRect.top - 8
    } else if (rect.bottom > bodyRect.bottom - 8) {
      body.scrollTop += rect.bottom - bodyRect.bottom + 8
    }
  }, [active, focusNonce])

  const updateActiveLine = (value: string) => {
    setLines((previous) => {
      if (previous[active] === value) return previous
      const next = [...previous]
      next[active] = value
      return next
    })
  }

  /** 工具栏：用标记包裹当前编辑行的选区（没有选区时插入占位文字并选中） */
  const wrapSelection = (before: string, after = before, placeholder = '文本') => {
    const index = activeRef.current
    const line = linesRef.current[index] ?? ''
    const element = textareaRef.current
    const start = element?.selectionStart ?? line.length
    const end = element?.selectionEnd ?? start
    const selected = line.slice(start, end) || placeholder
    const next = `${line.slice(0, start)}${before}${selected}${after}${line.slice(end)}`
    setLines((previous) => {
      const copy = [...previous]
      copy[index] = next
      return copy
    })
    selectionRef.current = [start + before.length, start + before.length + selected.length]
    setFocusNonce((value) => value + 1)
  }

  /** 工具栏：切换行首标记（标题 / 列表 / 引用） */
  const togglePrefix = (prefix: string) => {
    const index = activeRef.current
    const line = linesRef.current[index] ?? ''
    const next = line.startsWith(prefix) ? line.slice(prefix.length) : `${prefix}${line}`
    setLines((previous) => {
      const copy = [...previous]
      copy[index] = next
      return copy
    })
    const caret = next.length
    selectionRef.current = [caret, caret]
    setFocusNonce((value) => value + 1)
  }

  /** 在编辑行内计算 / 菜单弹出的位置 */
  const openSlashMenu = (element: HTMLTextAreaElement, anchor: number, query: string) => {
    const editor = editorRef.current
    if (!editor) return
    const editorRect = editor.getBoundingClientRect()
    const rect = element.getBoundingClientRect()
    const x = rect.left + caretOffsetX(element, anchor) - element.scrollLeft - editorRect.left
    const below = editorRect.height - (rect.bottom - editorRect.top) - 10
    const menuHeight = Math.min(430, Math.max(200, below >= 280 ? below : editorRect.height - 24))
    const top =
      below >= 280 ? rect.bottom - editorRect.top + 6 : Math.max(8, rect.top - editorRect.top - menuHeight - 6)
    setSlash({
      line: activeRef.current,
      anchor,
      query,
      left: clamp(x, 8, Math.max(8, editorRect.width - 258 - 8)),
      top: clamp(top, 8, Math.max(8, editorRect.height - 120)),
      maxHeight: Math.max(140, Math.min(430, editorRect.height - top - 8)),
      editorWidth: editorRect.width,
    })
    setSlashActive(0)
    setColorMenu(null)
    setFormatBar(null)
  }
  const handleChange = (event: ReactChangeEvent<HTMLTextAreaElement>) => {
    const element = event.target
    const value = element.value
    const caret = element.selectionStart ?? value.length
    updateActiveLine(value)

    const anchor = value.lastIndexOf('/', caret - 1)
    if (anchor === -1) {
      setSlash(null)
      return
    }
    const before = value.slice(0, anchor)
    const query = value.slice(anchor + 1, caret)
    const validPrefix = anchor === 0 || /\s/.test(before.slice(-1))
    const validQuery = query.length <= 24 && !/[\s]/.test(query)
    if (validPrefix && validQuery) openSlashMenu(element, anchor, query)
    else setSlash(null)
  }

  /** 从当前行移除 / 以及已输入的过滤词，返回保留的文本 */
  const lineWithoutSlash = (state: SlashState, suffixFrom?: number) => {
    const line = linesRef.current[state.line] ?? ''
    const element = textareaRef.current
    const caret = element && activeRef.current === state.line ? element.selectionStart ?? line.length : suffixFrom ?? line.length
    return line.slice(0, state.anchor) + line.slice(Math.max(caret, state.anchor))
  }

  /** 切换块类型时丢弃原行遗留的块前缀（如列表项自动续上的「- 」） */
  const normalizeBlockPrefix = (text: string) =>
    text.replace(/^\s*(?:#{1,6}\s+|>\s*(?:\[!note\]\s*)?|[-*+]\s+(?:\[[ xX>]\]\s*)?|\d+\.\s+)/, '')

  const commitInserted = (
    lineIndex: number,
    result: { lines: string[]; edit: { line: number; selectStart: number; selectEnd: number } | null },
  ) => {
    const next = [...linesRef.current]
    next.splice(lineIndex, 1, ...result.lines, '')
    setLines(next)
    if (result.edit) {
      // 文本类块保留源码编辑态，选中示例文字，回车后才渲染
      setActive(lineIndex + result.edit.line)
      selectionRef.current = [result.edit.selectStart, result.edit.selectEnd]
      caretRef.current = null
      setFocusNonce((value) => value + 1)
    } else {
      setActive(lineIndex + result.lines.length)
      caretRef.current = 0
    }
  }

  const pickItem = (item: SlashItem) => {
    if (!slash) return
    const state = slash
    const remain = normalizeBlockPrefix(lineWithoutSlash(state))
    setSlash(null)
    if (item.kind === 'image') {
      // 图片：清掉 / 指令后直接打开系统文件选择器，不再弹出链接输入框
      const next = [...linesRef.current]
      next[state.line] = remain
      setLines(next)
      setActive(state.line)
      caretRef.current = remain.length
      fileInputRef.current?.click()
      return
    }
    if (NEEDS_INPUT.has(item.kind)) {
      const next = [...linesRef.current]
      next[state.line] = remain
      setLines(next)
      const editorWidth = editorRef.current?.clientWidth ?? 640
      const editorHeight = editorRef.current?.clientHeight ?? 480
      setInput({
        item,
        lineIndex: state.line,
        left: clamp(state.left, 8, Math.max(8, editorWidth - 316)),
        top: clamp(state.top, 8, Math.max(8, editorHeight - 156)),
        value: '',
      })
      return
    }
    const result = linesForItem(item, remain)
    commitInserted(state.line, result)
  }

  /** 从文件里挑出可插入的位图（与 safeImageUrl 允许的类型保持一致） */
  const imageFilesOf = (files: File[]) =>
    files.filter((file) => /^image\/(png|jpe?g|gif|webp)$/i.test(file.type))

  /** 剪贴板里的图片：files 与 items 会重复，按名称 + 大小 + 类型去重 */
  const clipboardImages = (data: DataTransfer) => {
    const collected: File[] = [
      ...Array.from(data.files),
      ...Array.from(data.items)
        .filter((item) => item.kind === 'file')
        .map((item) => item.getAsFile())
        .filter((file): file is File => Boolean(file)),
    ]
    const seen = new Set<string>()
    return imageFilesOf(collected).filter((file) => {
      const key = `${file.name}:${file.size}:${file.type}`
      if (seen.has(key)) return false
      seen.add(key)
      return true
    })
  }

  const readImage = (file: File) =>
    new Promise<string>((resolve, reject) => {
      const reader = new FileReader()
      reader.onload = () => resolve(String(reader.result ?? ''))
      reader.onerror = () => reject(reader.error)
      reader.readAsDataURL(file)
    })

  /** 图片统一存云端文件服务，正文只保留链接；服务不可用时退回内嵌，保证还能插图 */
  const persistImage = async (file: File): Promise<string> => {
    try {
      const remote = await uploadKbFile(file)
      return fileUrlOf(remote.key)
    } catch (error) {
      console.warn('图片上传失败，已退回内嵌 data URL', error)
      return readImage(file)
    }
  }

  /** 把图片插到当前编辑行之后；当前行是空行时直接替换，光标落到新空行 */
  const insertImages = async (files: File[]) => {
    const targets = imageFilesOf(files)
    if (!targets.length) return
    const images = await Promise.all(
      targets.map(async (file) => ({
        name: file.name.replace(/[[\]]/g, '').slice(0, 40) || '图片',
        url: await persistImage(file),
      })),
    )
    const imageLines = images.map((image) => `![${image.name}](${image.url})`)
    const index = activeRef.current
    const next = [...linesRef.current]
    const blank = !(next[index] ?? '').trim()
    if (blank) next.splice(index, 1, ...imageLines, '')
    else next.splice(index + 1, 0, ...imageLines, '')
    setLines(next)
    setActive(index + imageLines.length + (blank ? 0 : 1))
    caretRef.current = 0
    setFocusNonce((value) => value + 1)
  }

  /** 用新图片替换指定图片行 */
  const replaceImages = async (index: number, files: File[]) => {
    const targets = imageFilesOf(files)
    if (!targets.length) return
    const images = await Promise.all(
      targets.map(async (file) => ({
        name: file.name.replace(/[[\]]/g, '').slice(0, 40) || '图片',
        url: await persistImage(file),
      })),
    )
    const imageLines = images.map((image) => `![${image.name}](${image.url})`)
    setLines((previous) => {
      if (index >= previous.length) return previous
      const next = [...previous]
      next.splice(index, 1, ...imageLines)
      return next
    })
  }

  /** 删除图片行，并把编辑中的行号顺移 */
  const removeImageLine = (index: number) => {
    const total = linesRef.current.length
    setLines((previous) => {
      const next = previous.filter((_, lineIndex) => lineIndex !== index)
      return next.length ? next : ['']
    })
    setActive((current) => {
      const shifted = current > index ? current - 1 : current
      return Math.min(shifted, Math.max(0, total - 2))
    })
  }

  const requestReplaceImage = (index: number) => {
    replaceImageRef.current = index
    fileInputRef.current?.click()
  }

  const confirmInput = () => {
    if (!input) return
    const value = input.value.trim()
    if (!value) {
      setInput({ ...input, error: '请输入内容' })
      return
    }
    if (input.item.kind === 'page') {
      // 页面名称无链接要求
    } else if (!safeUrl(value)) {
      setInput({ ...input, error: '请填写 http(s) 链接' })
      return
    }
    commitInserted(input.lineIndex, { lines: [lineForMedia(input.item, value)], edit: null })
    setInput(null)
  }

  const syncFormatBar = () => {
    if (suppressFormatRef.current) return
    const element = textareaRef.current
    if (!element || document.activeElement !== element) return
    const start = element.selectionStart
    const end = element.selectionEnd
    if (start === end) {
      setFormatBar(null)
      return
    }
    const editor = editorRef.current
    if (!editor) return
    const editorRect = editor.getBoundingClientRect()
    const rect = element.getBoundingClientRect()
    const left = rect.left - editorRect.left + caretOffsetX(element, start)
    setFormatBar({
      left: clamp(left, 8, Math.max(8, editorRect.width - 126)),
      top: Math.max(6, rect.top - editorRect.top - 44),
      sel: {
        lineIndex: activeRef.current,
        start,
        end,
        text: element.value.slice(start, end),
        fromActive: true,
      },
    })
  }

  // 渲染态文字被选中时同样显示格式条
  useEffect(() => {
    const onSelectionChange = () => {
      if (slash || colorMenu || input) return
      const activeElement = document.activeElement
      if (activeElement instanceof HTMLTextAreaElement && activeElement.closest('.note-body')) return
      const selection = window.getSelection()
      if (!selection || selection.isCollapsed) {
        setFormatBar(null)
        return
      }
      const text = selection.toString()
      if (!text.trim()) {
        setFormatBar(null)
        return
      }
      const range = selection.getRangeAt(0)
      const container = range.commonAncestorContainer
      const elementNode = container.nodeType === 1 ? (container as Element) : container.parentElement
      const host = elementNode?.closest('[data-line]')
      if (!host) {
        setFormatBar(null)
        return
      }
      const lineIndex = Number(host.getAttribute('data-line'))
      if (!Number.isFinite(lineIndex)) return
      const box = range.getBoundingClientRect()
      const editor = editorRef.current
      if (!editor) return
      const editorRect = editor.getBoundingClientRect()
      if (!box.width && !box.height) return
      setFormatBar({
        left: clamp(box.left - editorRect.left, 8, Math.max(8, editorRect.width - 126)),
        top: Math.max(6, box.top - editorRect.top - 44),
        sel: { lineIndex, start: 0, end: 0, text, fromActive: false },
      })
    }
    document.addEventListener('selectionchange', onSelectionChange)
    return () => document.removeEventListener('selectionchange', onSelectionChange)
  }, [slash, colorMenu, input])

  // 点击菜单/工具条以外区域时收起浮层
  useEffect(() => {
    const onPointerDown = (event: PointerEvent) => {
      const target = event.target as Element | null
      if (target?.closest('.note-format-bar, .note-color-menu, .slash-popover, .note-input-popover')) return
      setSlash(null)
      setColorMenu(null)
      if (!target?.closest('.note-body')) setFormatBar(null)
    }
    document.addEventListener('pointerdown', onPointerDown, true)
    return () => document.removeEventListener('pointerdown', onPointerDown, true)
  }, [])

  useEffect(() => {
    if (input) inputRef.current?.focus()
  }, [input])

  const openColorMenu = (kind: 'text' | 'bg') => {
    if (!formatBar) return
    const editor = editorRef.current
    if (!editor) return
    const width = 216
    const height = 372
    const left = clamp(formatBar.left, 8, Math.max(8, editor.clientWidth - width - 8))
    let top = formatBar.top + 40
    if (top + height > editor.clientHeight - 8) top = Math.max(8, editor.clientHeight - height - 8)
    setColorMenu({ kind, left, top })
  }

  const stripMarkers = (line: string, start: number, end: number, kind: 'text' | 'bg') => {
    const name = kind === 'text' ? 'c' : 'bg'
    // 先向外扩展：选中文字可能被背景色等其它标记包住，找到最近的外层同类标记
    const openTag = new RegExp(`\\[${name}=[a-z]+\\]`, 'g')
    let openPos = -1
    let openLength = 0
    let match: RegExpExecArray | null
    while ((match = openTag.exec(line)) && match.index < start) {
      openPos = match.index
      openLength = match[0].length
    }
    if (openPos !== -1) {
      const closeTag = new RegExp(`\\[\\/${name}\\]`, 'g')
      closeTag.lastIndex = openPos + openLength
      const close = closeTag.exec(line)
      if (close && close.index >= end) {
        start = openPos
        end = close.index + close[0].length
      }
    }
    const inner = line
      .slice(start, end)
      .replace(new RegExp(`\\[${name}=[a-z]+\\]|\\[\\/${name}\\]`, 'g'), '')
    return line.slice(0, start) + inner + line.slice(end)
  }

  const applyColor = (key: NoteColorKey | 'default') => {
    if (!formatBar || !colorMenu) return
    const { kind } = colorMenu
    const { lineIndex, fromActive } = formatBar.sel
    const line = linesRef.current[lineIndex] ?? ''
    let start: number
    let end: number
    if (fromActive) {
      start = formatBar.sel.start
      end = formatBar.sel.end
    } else {
      const found = line.indexOf(formatBar.sel.text)
      if (found === -1) {
        setColorMenu(null)
        return
      }
      start = found
      end = found + formatBar.sel.text.length
    }
    if (end <= start) {
      setColorMenu(null)
      return
    }
    const nextLine =
      key === 'default'
        ? stripMarkers(line, start, end, kind)
        : line.slice(0, start) +
          colorMarker(kind, key) +
          line.slice(start, end) +
          colorMarkerClose(kind) +
          line.slice(end)
    if (nextLine === line) {
      setColorMenu(null)
      return
    }
    const next = [...linesRef.current]
    next[lineIndex] = nextLine
    if (fromActive && lineIndex === activeRef.current) {
      next.splice(lineIndex + 1, 0, '')
      setActive(lineIndex + 1)
      caretRef.current = 0
    }
    setLines(next)
    setFormatBar(null)
    setColorMenu(null)
  }

  const toggleTodo = (index: number) => {
    setLines((previous) =>
      previous.map((line, lineIndex) => {
        if (lineIndex !== index) return line
        return line.replace(/^(\s*[-*+]\s+\[)([ xX])(\])/, (_, head: string, mark: string, tail: string) => {
          return `${head}${mark === ' ' ? 'x' : ' '}${tail}`
        })
      }),
    )
  }

  const toggleCollapse = (index: number) => {
    setCollapsed((previous) =>
      previous.includes(index) ? previous.filter((item) => item !== index) : [...previous, index],
    )
  }

  /** 点击渲染行时进入编辑；如果刚刚是在选中文字，则不切换编辑行 */
  const activateLine = (index: number) => {
    if (suppressActivateRef.current) {
      suppressActivateRef.current = false
      return
    }
    // 图片行保持渲染态：源码里是整段 base64，进入编辑只会刷屏
    if (classifyLine(linesRef.current[index] ?? '').type === 'image') return
    setActive(index)
  }

  const handleKeyDown = (event: ReactKeyboardEvent<HTMLTextAreaElement>) => {
    if (event.nativeEvent.isComposing) return
    const element = event.currentTarget
    const value = lines[active] ?? ''

    // / 菜单打开时接管上下键、回车与 Esc
    if (slash) {
      const items = filterSlashItems(slash.query)
      if (items.length) {
        if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
          event.preventDefault()
          const delta = event.key === 'ArrowDown' ? 1 : -1
          setSlashActive((index) => (index + delta + items.length) % items.length)
          return
        }
        if (event.key === 'Enter') {
          event.preventDefault()
          pickItem(items[Math.min(slashActive, items.length - 1)])
          return
        }
      }
      if (event.key === 'Escape') {
        event.preventDefault()
        setSlash(null)
        return
      }
    }

    if (event.key === 'Enter') {
      event.preventDefault()
      // 有选区时按行尾提交，保留整行内容（插入块后示例文字被选中时直接回车即可渲染）
      const caretEnd = Math.max(element.selectionStart, element.selectionEnd)
      const before = value.slice(0, caretEnd)
      const after = value.slice(caretEnd)
      let inserted = after
      let caret = 0
      // 空列表项回车：结束列表，去掉当前行的列表标记
      if (!after.trim() && /^\s*([-*+]|\d+\.)\s*$/.test(before)) {
        const next = [...lines]
        next.splice(active, 1, '', '')
        setLines(next)
        setActive(active + 1)
        caretRef.current = 0
        return
      }
      // 连续列表：回车后自动续上列表标记（有序列表递增）
      if (!after.trim()) {
        const list = /^(\s*)([-*+]|\d+\.)\s+/.exec(before)
        if (list && before.trim() !== list[2]) {
          const marker = /^\d+\.$/.test(list[2]) ? `${parseInt(list[2], 10) + 1}.` : list[2]
          inserted = `${list[1]}${marker} `
          caret = inserted.length
        }
      }
      const next = [...lines]
      next.splice(active, 1, before, inserted)
      setLines(next)
      setActive(active + 1)
      caretRef.current = caret
      return
    }

    // 行首 Backspace 与上一行合并，方便删除空行
    if (event.key === 'Backspace' && element.selectionStart === 0 && element.selectionEnd === 0 && active > 0) {
      event.preventDefault()
      const previousLine = lines[active - 1]
      const next = [...lines]
      next.splice(active - 1, 2, previousLine + value)
      setLines(next)
      setActive(active - 1)
      caretRef.current = previousLine.length
    }
  }

  const codeFlags = useMemo(() => {
    let inCode = false
    return lines.map((line) => {
      if (/^\s*```/.test(line)) {
        inCode = !inCode
        return 'fence' as const
      }
      return inCode ? ('code' as const) : ('text' as const)
    })
  }, [lines])

  const hasContent = useMemo(() => lines.some((line) => line.trim()), [lines])

  /** 文档模式右下角统计：与状态栏、阅读模式同一口径 */
  const docText = useMemo(() => countDocText(lines.join('\n').replace(/\s+$/, '')), [lines])

  // 折叠列表：隐藏缩进更深的后续行
  const collapsedSet = useMemo(() => new Set(collapsed), [collapsed])
  const hidden = useMemo(() => {
    const set = new Set<number>()
    lines.forEach((raw, index) => {
      if (!collapsedSet.has(index)) return
      const block = classifyLine(raw)
      if (block.type !== 'toggle') return
      for (let next = index + 1; next < lines.length; next++) {
        const line = lines[next]
        if (!line.trim()) continue
        if (leadingSpaces(line) > block.indent) set.add(next)
        else break
      }
    })
    set.delete(active)
    return set
  }, [lines, collapsedSet, active])

  // 表格分组：连续的 | … | 行渲染为表格（代码块内不参与）
  const tableData = useMemo(() => {
    const groups: TableGroup[] = []
    const owner = new Map<number, TableGroup>()
    let index = 0
    while (index < lines.length) {
      if (codeFlags[index] !== 'text' || classifyLine(lines[index]).type !== 'tableRow') {
        index += 1
        continue
      }
      const indexes: number[] = []
      let cursor = index
      while (
        cursor < lines.length &&
        codeFlags[cursor] === 'text' &&
        classifyLine(lines[cursor]).type === 'tableRow'
      ) {
        indexes.push(cursor)
        cursor += 1
      }
      const parsed = indexes.map((lineIndex) => splitTableRow(lines[lineIndex]))
      const separatorPos = indexes.findIndex((lineIndex) => isSeparatorRow(lines[lineIndex]))
      const hasHeader = separatorPos === 1
      const header = hasHeader ? parsed[0] : null
      const headerLine = hasHeader ? indexes[0] : null
      const body: string[][] = []
      const bodyLines: number[] = []
      indexes.forEach((lineIndex, position) => {
        if (position === separatorPos) return
        if (hasHeader && position === 0) return
        body.push(parsed[position])
        bodyLines.push(lineIndex)
      })
      groups.push({ start: index, indexes, header, headerLine, body, bodyLines })
      indexes.forEach((lineIndex) => owner.set(lineIndex, groups[groups.length - 1]))
      index = cursor
    }
    return { owner }
  }, [lines, codeFlags])

  const slashItems = useMemo(() => (slash ? filterSlashItems(slash.query) : []), [slash])

  /** 文档视图里的页面结构：只读大纲，点块切回导图并选中 */
  const renderOutline = (blocks: Block[], depth: number): ReactNode =>
    blocks.map((block) => (
      <div key={block.id} className="note-outline-row" style={{ paddingLeft: depth * 14 }}>
        <button
          type="button"
          className="note-outline-item"
          onClick={() => onOpenBlock?.(block.id)}
          title={block.text.trim() || '空白块'}
        >
          <span className="note-outline-dot" />
          <span className="note-outline-text">
            {block.text.trim() || (block.entry ? '入口节点' : '空白块')}
          </span>
          {block.body?.trim() ? <span className="note-outline-badge">正文</span> : null}
          {block.entry ? <span className="note-outline-badge">入口</span> : null}
          {block.ref ? <span className="note-outline-badge">引用</span> : null}
        </button>
        {block.children.length ? renderOutline(block.children, depth + 1) : null}
      </div>
    ))

  return (
    <div className="note-editor" ref={editorRef}>
      <section
        className={`note-editor-inner${isDocument ? ' is-document' : ''}`}
        aria-label={isDocument ? '文档视图' : `${title || '块'}的正文`}
      >
        <div className="note-head">
          <button type="button" className="note-back" onClick={close} title="返回（Esc）">
            <ChevronLeftIcon size={16} />
            <span>返回导图</span>
          </button>
          {isDocument ? (
            <div className="note-head-text note-doc-head">
              <span className="note-eyebrow">文档视图</span>
              <input
                className="note-doc-title"
                value={titleDraft}
                placeholder="未命名文档"
                spellCheck={false}
                onChange={(event) => {
                  setTitleDraft(event.target.value)
                  onTitleChange?.(event.target.value)
                }}
                onBlur={() => onTitleCommit?.(titleDraft)}
                onKeyDown={(event) => {
                  event.stopPropagation()
                  if (event.key === 'Enter') {
                    event.preventDefault()
                    onTitleCommit?.(titleDraft)
                    event.currentTarget.blur()
                  }
                }}
              />
            </div>
          ) : (
            <div className="note-head-text">
              <span className="note-eyebrow">节点笔记</span>
              <h2 title={title}>{title || '未命名节点'}</h2>
            </div>
          )}
          {isDocument && onShowLinks ? (
            <button type="button" className="ghost-btn note-links-btn" onClick={onShowLinks}>
              <GraphIcon size={14} />
              关系
              {linkCount > 0 ? <span className="note-links-count">{linkCount}</span> : null}
            </button>
          ) : null}
          <button
            type="button"
            className="icon-btn note-close"
            title={isDocument ? '返回（Esc）' : '保存并关闭（Esc）'}
            aria-label={isDocument ? '返回' : '关闭笔记'}
            onClick={close}
          >
            <CloseIcon size={16} />
          </button>
        </div>

        {isDocument ? (
          <div className="doc-toolbar" role="toolbar" aria-label="文字格式">
            <div className="doc-tool-group">
              <button
                type="button"
                className="doc-tool is-strong"
                title="加粗"
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => wrapSelection('**')}
              >
                B
              </button>
              <button
                type="button"
                className="doc-tool is-italic"
                title="斜体"
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => wrapSelection('*')}
              >
                I
              </button>
              <button
                type="button"
                className="doc-tool is-strike"
                title="删除线"
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => wrapSelection('~~')}
              >
                S
              </button>
              <button
                type="button"
                className="doc-tool is-code"
                title="行内代码"
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => wrapSelection('`', '`', 'code')}
              >
                {'</>'}
              </button>
            </div>
            <span className="doc-tool-sep" />
            <div className="doc-tool-group">
              <button
                type="button"
                className="doc-tool"
                title="一级标题"
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => togglePrefix('# ')}
              >
                H1
              </button>
              <button
                type="button"
                className="doc-tool"
                title="二级标题"
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => togglePrefix('## ')}
              >
                H2
              </button>
              <button
                type="button"
                className="doc-tool"
                title="无序列表"
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => togglePrefix('- ')}
              >
                <ListIcon size={15} />
              </button>
              <button
                type="button"
                className="doc-tool is-quote"
                title="引用"
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => togglePrefix('> ')}
              >
                ”
              </button>
              <button
                type="button"
                className="doc-tool"
                title="链接"
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => wrapSelection('[', '](https://)')}
              >
                <LinkIcon size={14} />
              </button>
            </div>
            <span className="doc-tool-spacer" />
            <span className="doc-tool-status">自动保存</span>
            <button type="button" className="doc-done-pill" onClick={close}>
              完成
            </button>
          </div>
        ) : null}

        <div
          className="note-body"
          onPointerDownCapture={(event) => {
            // 面板刚展开时点击可能落在渲染行或空白处：先让当前编辑行拿到焦点，
            // 保证第一次点击就有光标；点具体行仍由 activateLine 接管
            const target = event.target as HTMLElement | null
            if (target?.closest('button, input, textarea, a, select')) return
            const element = textareaRef.current
            if (element && document.activeElement !== element) {
              element.focus({ preventScroll: true })
            }
          }}
          onMouseDown={() => {
            suppressActivateRef.current = false
          }}
          onMouseUp={() => {
            const selection = window.getSelection()
            if (selection && !selection.isCollapsed && selection.toString().trim()) {
              suppressActivateRef.current = true
            }
          }}
          onScroll={() => {
            setFormatBar(null)
            setSlash(null)
            setColorMenu(null)
          }}
        >
          {lines.map((line, index) => {
            if (index === active) {
              return (
                <textarea
                  key={`active-${index}`}
                  ref={textareaRef}
                  className="note-active-line"
                  data-line={index}
                  value={line}
                  rows={1}
                  spellCheck={false}
                  placeholder={
                    hasContent
                      ? '继续写…输入 / 插入区块'
                      : isDocument
                        ? '开始写这篇文档…输入 / 插入区块，支持 Markdown（# 标题、**加粗**、- 列表、> 引用、`代码`）'
                        : '写点笔记…输入 / 插入区块，支持 Markdown（# 标题、**加粗**、- 列表、> 引用、`代码`）'
                  }
                  onChange={handleChange}
                  onKeyDown={handleKeyDown}
                  onSelect={syncFormatBar}
                  onMouseUp={syncFormatBar}
                  onPaste={(event) => {
                    // 截图 / 复制的图片直接粘贴为图片块
                    const files = clipboardImages(event.clipboardData)
                    if (!files.length) return
                    event.preventDefault()
                    void insertImages(files)
                  }}
                />
              )
            }
            if (hidden.has(index)) return null
            if (codeFlags[index] === 'fence') {
              // 已提交的代码围栏标记隐藏，保持代码块的标准渲染；点击代码行仍可编辑
              return null
            }
            if (codeFlags[index] === 'code') {
              const isFirst = codeFlags[index - 1] !== 'code'
              const isLast = codeFlags[index + 1] !== 'code'
              return (
                <div
                  key={index}
                  className={`note-code-line${isFirst ? ' is-first' : ''}${isLast ? ' is-last' : ''}`}
                  onClick={() => activateLine(index)}
                >
                  {line || ' '}
                </div>
              )
            }

            const owner = tableData.owner.get(index)
            if (owner) {
              if (!owner.indexes.includes(active)) {
                return owner.start === index ? <NoteTable key={index} group={owner} onActivate={activateLine} /> : null
              }
              return (
                <div key={index} className="note-table-src" onClick={() => activateLine(index)}>
                  {line}
                </div>
              )
            }

            const block: NoteBlock = classifyLine(line)
            return (
              <NoteBlockView
                key={index}
                block={block}
                index={index}
                collapsed={collapsedSet.has(index)}
                onActivate={() => activateLine(index)}
                onToggleTodo={() => toggleTodo(index)}
                onToggleCollapse={() => toggleCollapse(index)}
                onReplaceImage={() => requestReplaceImage(index)}
                onDeleteImage={() => removeImageLine(index)}
              />
            )
          })}
        </div>

        {isDocument && outline && outline.length ? (
          <section className="note-outline" aria-label="页面结构">
            <div className="note-outline-head">
              <span>页面结构</span>
              <span>{outline.length} 个一级块 · 点按切换到导图</span>
            </div>
            {renderOutline(outline, 0)}
          </section>
        ) : null}

        <div className="note-foot">
          <span>{isDocument ? '文档视图 · 正文实时保存' : '块正文 · 输入 / 插入区块 · 实时保存'}</span>
          <span className="note-foot-right">
            <span>
              <kbd>Enter</kbd> 渲染当前行 · <kbd>Esc</kbd> {isDocument ? '返回导图' : '保存并关闭'}
            </span>
            {isDocument ? (
              <span className="doc-words">
                {docText.words} 词 · {docText.chars} 字符
              </span>
            ) : null}
          </span>
        </div>
      </section>

      {slash ? (
        <NoteInsertMenu
          items={slashItems}
          activeIndex={Math.min(slashActive, Math.max(0, slashItems.length - 1))}
          left={slash.left}
          top={slash.top}
          maxHeight={slash.maxHeight}
          editorWidth={slash.editorWidth}
          onHover={setSlashActive}
          onPick={pickItem}
        />
      ) : null}

      {formatBar ? (
        <div
          className="note-format-bar"
          style={{ left: formatBar.left, top: formatBar.top }}
          onMouseDown={(event) => event.preventDefault()}
        >
          <button type="button" className="note-fmt-btn" title="文本颜色" onClick={() => openColorMenu('text')}>
            <span className="note-fmt-a">A</span>
            <span>文本颜色</span>
          </button>
          <span className="note-fmt-sep" />
          <button type="button" className="note-fmt-btn" title="背景颜色" onClick={() => openColorMenu('bg')}>
            <span className="note-fmt-swatch" />
            <span>背景颜色</span>
          </button>
        </div>
      ) : null}

      {colorMenu ? (
        <NoteColorMenu kind={colorMenu.kind} left={colorMenu.left} top={colorMenu.top} onPick={applyColor} />
      ) : null}

      {input ? (
        <div
          className="note-input-popover"
          style={{ left: input.left, top: input.top }}
          onMouseDown={(event) => event.stopPropagation()}
        >
          <div className="note-input-title">{INPUT_CONFIG[input.item.kind]?.title ?? '插入内容'}</div>
          <input
            ref={inputRef}
            className="note-input-field"
            value={input.value}
            placeholder={INPUT_CONFIG[input.item.kind]?.placeholder ?? ''}
            onChange={(event) =>
              setInput((previous) =>
                previous ? { ...previous, value: event.target.value, error: undefined } : previous,
              )
            }
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                event.preventDefault()
                confirmInput()
              }
            }}
          />
          {input.error ? <div className="note-input-error">{input.error}</div> : null}
          <div className="note-input-actions">
            <button
              type="button"
              className="note-input-cancel"
              onClick={() => {
                setInput(null)
                textareaRef.current?.focus()
              }}
            >
              取消
            </button>
            <button type="button" className="note-input-ok" onClick={confirmInput}>
              插入
            </button>
          </div>
        </div>
      ) : null}

      <input
        ref={fileInputRef}
        className="note-file-input"
        type="file"
        accept="image/png,image/jpeg,image/gif,image/webp"
        multiple
        onChange={(event) => {
          const files = event.target.files ? Array.from(event.target.files) : []
          event.target.value = ''
          if (!files.length) return
          const replaceIndex = replaceImageRef.current
          replaceImageRef.current = null
          if (replaceIndex !== null) {
            void replaceImages(replaceIndex, files)
            return
          }
          void insertImages(files)
        }}
      />
    </div>
  )
}
