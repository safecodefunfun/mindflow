import { useCallback, useEffect, useRef, useState } from 'react'
import { loadPdfjs } from '../lib/kb-parse'
import { cacheFileBlob, readFileBlob } from '../lib/kb-files'
import { FitIcon, MinusIcon, PlusIcon, TrashIcon } from './icons'

/**
 * PDF 阅读器：pdfjs 按需分块加载 + 逐页懒渲染 + 文本层选词高亮。
 *
 * 之所以不用 <iframe> 内嵌浏览器阅读器：
 * - iframe 必须整份下载（12MB 的 PDF 要等很久），而且拿不到文本层，无法标注；
 * - 这里用 Range 请求只取当前页需要的对象，首屏只渲染第一页，滚动到哪渲染到哪。
 */

const MARKS_KEY = 'mindflow.pdf-marks.v1'
const MIN_SCALE = 0.25
const MAX_SCALE = 4
/** 高亮配色：低饱和，覆盖在纸面上不压字 */
const COLORS = ['#f3d27a', '#a8dda0', '#a9cdf5', '#f2b3c6']

export interface PdfMark {
  id: string
  /** 1 起始页码 */
  page: number
  /** 相对页面的比例坐标，缩放后依然对齐 */
  rects: Array<{ x: number; y: number; w: number; h: number }>
  color: string
  kind: 'highlight' | 'underline'
  text: string
  note?: string
  createdAt: number
}

type MarkStore = Record<string, PdfMark[]>
type PageInfo = { width: number; height: number }
type Pdfjs = any

interface PdfReaderProps {
  url: string
  sourceId: string
  title: string
  /** 文件服务里的 key，用来查本地缓存的原始字节 */
  fileKey?: string
}

interface PickedText {
  page: number
  text: string
  rects: PdfMark['rects']
  x: number
  y: number
  below: boolean
}

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value))

function readStore(): MarkStore {
  try {
    const raw = localStorage.getItem(MARKS_KEY)
    return raw ? (JSON.parse(raw) as MarkStore) : {}
  } catch {
    return {}
  }
}

function writeStore(store: MarkStore) {
  try {
    localStorage.setItem(MARKS_KEY, JSON.stringify(store))
  } catch {
    // 存储满时也不影响本次阅读
  }
}

/* pdfjs 体积较大，按需加载；kb-parse 与这里共用同一份 worker 配置 */
let pdfjsPromise: Promise<Pdfjs> | null = null
function loadPdfjsShared(): Promise<Pdfjs> {
  if (!pdfjsPromise) pdfjsPromise = loadPdfjs()
  return pdfjsPromise
}

/**
 * 已解析的文档按 URL 缓存：关闭弹窗再打开同一份资料时直接复用，
 * 不必重新走一遍网络与解析。最多留 3 份，超出时释放最久未用的。
 */
const docCache = new Map<string, { doc: any; pdfjs: Pdfjs }>()

function rememberDoc(url: string, doc: any, pdfjs: Pdfjs) {
  docCache.delete(url)
  docCache.set(url, { doc, pdfjs })
  while (docCache.size > 3) {
    const oldest = docCache.keys().next().value as string | undefined
    if (!oldest) break
    const entry = docCache.get(oldest)
    docCache.delete(oldest)
    void entry?.doc?.destroy?.()
  }
}

export function PdfReader({ url, sourceId, title, fileKey }: PdfReaderProps) {
  const [pages, setPages] = useState<PageInfo[]>([])
  const [scale, setScale] = useState(1)
  const [currentPage, setCurrentPage] = useState(1)
  const [progress, setProgress] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [marks, setMarks] = useState<PdfMark[]>([])
  const [picked, setPicked] = useState<PickedText | null>(null)
  const [noteOpen, setNoteOpen] = useState(false)
  const [noteDraft, setNoteDraft] = useState('')
  const [sideOpen, setSideOpen] = useState(true)
  const [flashId, setFlashId] = useState<string | null>(null)

  const stageRef = useRef<HTMLDivElement>(null)
  const pagesRef = useRef<HTMLDivElement>(null)
  const pageEls = useRef(new Map<number, HTMLDivElement>())
  const docRef = useRef<any>(null)
  const pdfjsRef = useRef<Pdfjs | null>(null)
  const renderedRef = useRef(new Map<number, { scale: number; task: any; done: boolean }>())
  const fitRef = useRef(true)
  const syncTimer = useRef<number | null>(null)

  const numPages = pages.length

  /* ---------- 加载文档：只取第一页尺寸撑出占位，其余按需渲染 ---------- */
  useEffect(() => {
    let alive = true
    let keepDoc = false
    let task: any = null
    renderedRef.current.forEach((entry) => entry.task?.cancel?.())
    renderedRef.current.clear()
    pageEls.current.clear()
    docRef.current = null
    setPages([])
    setMarks(readStore()[sourceId] ?? [])
    setLoading(true)
    setError(null)
    setProgress(0)
    setCurrentPage(1)
    fitRef.current = true

    void (async () => {
      try {
        const cached = docCache.get(url)
        if (cached) {
          docRef.current = cached.doc
          pdfjsRef.current = cached.pdfjs
          const first = await cached.doc.getPage(1)
          if (!alive) return
          const base = first.getViewport({ scale: 1 })
          setPages(
            Array.from({ length: cached.doc.numPages }, () => ({
              width: base.width,
              height: base.height,
            })),
          )
          setLoading(false)
          return
        }

        const pdfjs = await loadPdfjsShared()
        if (!alive) return
        pdfjsRef.current = pdfjs

        // 1) 本地缓存优先：上传时已把原始字节存在 IndexedDB，打开即读
        let bytes: Uint8Array | null = null
        if (fileKey) {
          const blob = await readFileBlob(fileKey)
          if (blob) bytes = new Uint8Array(await blob.arrayBuffer())
          if (!alive) return
        }

        // 2) 没有本地副本才走网络：边下边报进度，下完整份存入本地
        if (!bytes) {
          const response = await fetch(url)
          if (!response.ok) throw new Error(`文件服务返回 ${response.status}`)
          const total = Number(response.headers.get('content-length') || 0)
          if (response.body) {
            const reader = response.body.getReader()
            const chunks: Uint8Array[] = []
            let loaded = 0
            for (;;) {
              const { done, value } = await reader.read()
              if (!alive) {
                void reader.cancel()
                return
              }
              if (done) break
              if (!value) continue
              chunks.push(value)
              loaded += value.length
              if (total) setProgress(Math.min(99, Math.round((loaded / total) * 100)))
            }
            const merged = new Uint8Array(loaded)
            let offset = 0
            for (const chunk of chunks) {
              merged.set(chunk, offset)
              offset += chunk.length
            }
            bytes = merged
          } else {
            bytes = new Uint8Array(await response.arrayBuffer())
          }
          if (!alive) return
          setProgress(100)
          if (fileKey) {
            void cacheFileBlob(fileKey, new Blob([bytes.buffer as ArrayBuffer], { type: 'application/pdf' }))
          }
        }

        task = pdfjs.getDocument({ data: bytes, isEvalSupported: false })
        const doc = await task.promise
        if (!alive) return
        docRef.current = doc
        const first = await doc.getPage(1)
        const base = first.getViewport({ scale: 1 })
        if (!alive) return
        rememberDoc(url, doc, pdfjs)
        keepDoc = true
        setPages(
          Array.from({ length: doc.numPages }, () => ({ width: base.width, height: base.height })),
        )
        setLoading(false)
      } catch (err) {
        if (alive) {
          setError(err instanceof Error ? err.message : 'PDF 加载失败')
          setLoading(false)
        }
      }
    })()

    return () => {
      alive = false
      // 加载完成时文档留在缓存里复用；半途关闭才销毁，避免占着下载任务
      if (!keepDoc) void task?.destroy?.()
      docRef.current = null
    }
  }, [url, sourceId, fileKey])

  /* ---------- 适应宽度 ---------- */
  useEffect(() => {
    if (!pages.length) return
    const stage = stageRef.current
    if (!stage) return
    stage.scrollTop = 0
    const apply = () => {
      if (!fitRef.current) return
      const next = clamp((stage.clientWidth - 56) / pages[0].width, MIN_SCALE, MAX_SCALE)
      setScale(Number(next.toFixed(3)))
    }
    apply()
    const observer = new ResizeObserver(apply)
    observer.observe(stage)
    return () => observer.disconnect()
  }, [pages])

  /* ---------- 单页渲染 ---------- */
  const renderPage = useCallback(
    async (index: number) => {
      const doc = docRef.current
      const pdfjs = pdfjsRef.current
      const host = pageEls.current.get(index)
      if (!doc || !pdfjs || !host) return
      const canvas = host.querySelector('canvas')
      const layer = host.querySelector('.pdf-text-layer') as HTMLElement | null
      if (!canvas || !layer) return

      const existing = renderedRef.current.get(index)
      if (existing && existing.scale === scale) return
      existing?.task?.cancel?.()

      try {
        const page = await doc.getPage(index + 1)
        const viewport = page.getViewport({ scale })
        const dpr = Math.min(window.devicePixelRatio || 1, 2)
        canvas.width = Math.max(1, Math.floor(viewport.width * dpr))
        canvas.height = Math.max(1, Math.floor(viewport.height * dpr))
        canvas.style.width = `${Math.floor(viewport.width)}px`
        canvas.style.height = `${Math.floor(viewport.height)}px`
        const task = page.render({
          canvas,
          viewport,
          transform: dpr === 1 ? undefined : [dpr, 0, 0, dpr, 0, 0],
        })
        renderedRef.current.set(index, { scale, task, done: false })
        await task.promise
        const entry = renderedRef.current.get(index)
        if (!entry || entry.scale !== scale) return
        entry.done = true

        // 文本层：让鼠标能选中文字，标注才有的可选
        layer.replaceChildren()
        layer.style.setProperty('--scale-factor', String(viewport.scale))
        try {
          const textLayer = new pdfjs.TextLayer({
            textContentSource: page.streamTextContent({ includeMarkedContent: false }),
            container: layer,
            viewport,
          })
          await textLayer.render()
        } catch {
          // 扫描件没有文本层，保持纯图片阅读
        }

        const base = page.getViewport({ scale: 1 })
        setPages((prev) => {
          const current = prev[index]
          if (!current) return prev
          if (
            Math.abs(current.width - base.width) < 1 &&
            Math.abs(current.height - base.height) < 1
          ) {
            return prev
          }
          const next = prev.slice()
          next[index] = { width: base.width, height: base.height }
          return next
        })
      } catch (err) {
        const name = (err as { name?: string } | null)?.name
        if (name !== 'RenderingCancelledException') console.error('PDF 页面渲染失败', err)
      }
    },
    [scale],
  )

  const releasePage = useCallback((index: number) => {
    const host = pageEls.current.get(index)
    if (!host) return
    const canvas = host.querySelector('canvas')
    const layer = host.querySelector('.pdf-text-layer')
    if (canvas) {
      canvas.width = 1
      canvas.height = 1
    }
    layer?.replaceChildren()
    renderedRef.current.delete(index)
  }, [])

  /* 滚动 / 缩放后同步：可视范围附近的页渲染，太远的页释放位图 */
  const sync = useCallback(() => {
    const stage = stageRef.current
    if (!stage) return
    const view = stage.getBoundingClientRect()
    let active = 1
    pageEls.current.forEach((host, index) => {
      const rect = host.getBoundingClientRect()
      if (rect.top - view.top < view.height * 0.45) active = index + 1
      const near = rect.bottom > view.top - 900 && rect.top < view.bottom + 900
      if (near) void renderPage(index)
      else if (numPages > 8) {
        const far = rect.bottom < view.top - 3200 || rect.top > view.bottom + 3200
        if (far) releasePage(index)
      }
    })
    setCurrentPage(active)
  }, [numPages, releasePage, renderPage])

  const scheduleSync = useCallback(() => {
    if (syncTimer.current) window.clearTimeout(syncTimer.current)
    syncTimer.current = window.setTimeout(() => {
      syncTimer.current = null
      sync()
    }, 90)
  }, [sync])

  useEffect(() => {
    if (!pages.length) return
    sync()
    return () => {
      if (syncTimer.current) window.clearTimeout(syncTimer.current)
    }
  }, [pages.length, sync])

  /* ---------- 缩放 ---------- */
  const zoomBy = (factor: number) => {
    fitRef.current = false
    setScale((value) => Number(clamp(value * factor, MIN_SCALE, MAX_SCALE).toFixed(3)))
  }

  const fitWidth = () => {
    fitRef.current = true
    const stage = stageRef.current
    if (!stage || !pages.length) return
    setScale(Number(clamp((stage.clientWidth - 56) / pages[0].width, MIN_SCALE, MAX_SCALE).toFixed(3)))
  }

  const goToPage = (page: number) => {
    const index = clamp(Math.round(page), 1, Math.max(1, numPages)) - 1
    pageEls.current.get(index)?.scrollIntoView({ block: 'start', behavior: 'smooth' })
    setCurrentPage(index + 1)
  }

  /* ---------- 选词 → 标注 ---------- */
  useEffect(() => {
    if (!picked) return
    const onDown = (event: MouseEvent) => {
      const bar = document.querySelector('.pdf-mark-bar')
      if (bar && bar.contains(event.target as Node)) return
      setPicked(null)
      setNoteOpen(false)
    }
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setPicked(null)
        setNoteOpen(false)
      }
    }
    document.addEventListener('mousedown', onDown)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('mousedown', onDown)
      document.removeEventListener('keydown', onKey)
    }
  }, [picked])

  const handleMouseUp = () => {
    window.setTimeout(() => {
      const selection = window.getSelection()
      if (!selection || selection.isCollapsed) {
        setPicked(null)
        return
      }
      const text = selection.toString().trim()
      if (!text) {
        setPicked(null)
        return
      }
      const range = selection.getRangeAt(0)
      const node = range.commonAncestorContainer
      const element = (node.nodeType === 1 ? node : node.parentElement) as HTMLElement | null
      const host = element?.closest('.pdf-page') as HTMLElement | null
      const pagesHost = pagesRef.current
      if (!host || !pagesHost) return
      const index = Number(host.dataset.page)
      const pageRect = host.getBoundingClientRect()

      /*
       * 逐个文本项取矩形：pdfjs 把每个文本项渲染成独立绝对定位的 span，
       * 直接对整段 Range 调 getClientRects() 时，行首那一个文本项在部分
       * Chromium 版本里会被漏掉（表现为「有的字选上了、有的没选上」）。
       * 这里按 span 求交集，最后再把同一行相邻的矩形合并。
       */
      const raw: { left: number; right: number; top: number; height: number }[] = []
      const spans = host.querySelectorAll('.pdf-text-layer span')
      for (const span of spans) {
        if (!range.intersectsNode(span)) continue
        const part = document.createRange()
        part.selectNodeContents(span)
        if (span.contains(range.startContainer)) {
          part.setStart(range.startContainer, range.startOffset)
        }
        if (span.contains(range.endContainer)) {
          part.setEnd(range.endContainer, range.endOffset)
        }
        if (part.collapsed) continue
        for (const rect of Array.from(part.getClientRects())) {
          if (rect.width > 1 && rect.height > 1) {
            raw.push({ left: rect.left, right: rect.right, top: rect.top, height: rect.height })
          }
        }
      }

      const merged: typeof raw = []
      for (const rect of raw.sort((a, b) => a.top - b.top || a.left - b.left)) {
        const sameLine = merged.find(
          (item) => Math.abs(item.top - rect.top) < 2 && Math.abs(item.height - rect.height) < 3,
        )
        if (sameLine && rect.left <= sameLine.right + 3) {
          sameLine.right = Math.max(sameLine.right, rect.right)
          continue
        }
        merged.push({ ...rect })
      }

      const rects = merged.map((rect) => ({
        x: (rect.left - pageRect.left) / pageRect.width,
        y: (rect.top - pageRect.top) / pageRect.height,
        w: (rect.right - rect.left) / pageRect.width,
        h: rect.height / pageRect.height,
      }))
      if (!rects.length) return
      const pagesRect = pagesHost.getBoundingClientRect()
      const box = range.getBoundingClientRect()
      setPicked({
        page: index + 1,
        text: text.slice(0, 600),
        rects,
        x: box.left + box.width / 2 - pagesRect.left,
        y: box.top - pagesRect.top - 10,
        below: box.top - pagesRect.top < 64,
      })
      setNoteOpen(false)
      setNoteDraft('')
    }, 10)
  }

  const persist = (next: PdfMark[]) => {
    setMarks(next)
    const store = readStore()
    store[sourceId] = next
    writeStore(store)
  }

  const addMark = (color: string, kind: PdfMark['kind'], note?: string) => {
    if (!picked) return
    const mark: PdfMark = {
      id: `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`,
      page: picked.page,
      rects: picked.rects,
      color,
      kind,
      text: picked.text,
      note: note?.trim() || undefined,
      createdAt: Date.now(),
    }
    const next = [...marks, mark]
    persist(next)
    setPicked(null)
    setNoteOpen(false)
    setNoteDraft('')
    window.getSelection()?.removeAllRanges()
    setFlashId(mark.id)
    window.setTimeout(() => setFlashId(null), 1600)
  }

  const removeMark = (id: string) => {
    persist(marks.filter((mark) => mark.id !== id))
  }

  const jumpToMark = (mark: PdfMark) => {
    goToPage(mark.page)
    setFlashId(mark.id)
    window.setTimeout(() => setFlashId(null), 1800)
  }

  const percent = Math.round(scale * 100)
  const sortedMarks = [...marks].sort((a, b) => a.page - b.page || a.createdAt - b.createdAt)

  return (
    <div className="pdf-reader">
      <div className="pdf-toolbar">
        <div className="pdf-pager">
          <input
            className="pdf-page-input"
            value={currentPage}
            aria-label="页码"
            onChange={(event) => {
              const value = Number(event.target.value.replace(/\D/g, ''))
              if (value) goToPage(value)
            }}
          />
          <span className="pdf-page-total">/ {numPages || '—'}</span>
        </div>
        <span className="pdf-toolbar-sep" />
        <button type="button" className="pdf-tool-btn" title="缩小" onClick={() => zoomBy(1 / 1.15)}>
          <MinusIcon size={14} />
        </button>
        <span className="pdf-zoom-label">{percent}%</span>
        <button type="button" className="pdf-tool-btn" title="放大" onClick={() => zoomBy(1.15)}>
          <PlusIcon size={14} />
        </button>
        <button type="button" className="pdf-tool-btn" title="适应宽度" onClick={fitWidth}>
          <FitIcon size={14} />
        </button>
        <span className="pdf-toolbar-sep" />
        <button
          type="button"
          className={`pdf-tool-btn${sideOpen ? ' is-on' : ''}`}
          title="标注列表"
          onClick={() => setSideOpen((value) => !value)}
        >
          标注 {marks.length}
        </button>
        {loading ? (
          <span className="pdf-loading">
            正在打开… {progress ? `${progress}%` : ''}
          </span>
        ) : null}
      </div>

      <div className="pdf-main">
        <div className="pdf-stage" ref={stageRef} onScroll={scheduleSync} onMouseUp={handleMouseUp}>
          {error ? (
            <div className="pdf-error">
              <p>PDF 打不开：{error}</p>
              <p className="pdf-error-hint">
                文件服务不可达或原文件已被删除时会出现这种情况。可以切到「提取文本」阅读正文。
              </p>
            </div>
          ) : null}

          <div className="pdf-pages" ref={pagesRef} aria-label={title}>
            {pages.map((info, index) => (
              <div
                key={index}
                className="pdf-page"
                data-page={index}
                style={{
                  width: Math.floor(info.width * scale),
                  height: Math.floor(info.height * scale),
                }}
                ref={(element) => {
                  if (element) pageEls.current.set(index, element)
                  else pageEls.current.delete(index)
                }}
              >
                <canvas className="pdf-canvas" />
                <div className="pdf-text-layer" />
                <div className="pdf-marks">
                  {marks
                    .filter((mark) => mark.page === index + 1)
                    .map((mark) =>
                      mark.rects.map((rect, rectIndex) => (
                        <span
                          key={`${mark.id}-${rectIndex}`}
                          className={`pdf-mark is-${mark.kind}${flashId === mark.id ? ' is-flash' : ''}`}
                          style={{
                            left: `${rect.x * 100}%`,
                            top: `${rect.y * 100}%`,
                            width: `${rect.w * 100}%`,
                            height: `${rect.h * 100}%`,
                            ['--mark-color' as string]: mark.color,
                          }}
                        />
                      )),
                    )}
                </div>
              </div>
            ))}
            {loading && !pages.length ? (
              <div className="pdf-skeleton">
                <span style={{ width: `${Math.max(6, progress)}%` }} />
              </div>
            ) : null}
          </div>

          {picked ? (
            <div
              className={`pdf-mark-bar${picked.below ? ' is-below' : ''}`}
              style={{ left: picked.x, top: picked.y }}
              onMouseDown={(event) => event.preventDefault()}
            >
              {noteOpen ? (
                <div className="pdf-note-input">
                  <input
                    autoFocus
                    value={noteDraft}
                    placeholder="写一句批注，回车保存"
                    onChange={(event) => setNoteDraft(event.target.value)}
                    onKeyDown={(event) => {
                      if (event.key === 'Enter') addMark(COLORS[0], 'highlight', noteDraft)
                    }}
                  />
                  <button type="button" onClick={() => addMark(COLORS[0], 'highlight', noteDraft)}>
                    保存
                  </button>
                </div>
              ) : (
                <>
                  {COLORS.map((color) => (
                    <button
                      key={color}
                      type="button"
                      className="pdf-color"
                      style={{ background: color }}
                      title="高亮选中文字"
                      onClick={() => addMark(color, 'highlight')}
                    />
                  ))}
                  <button
                    type="button"
                    className="pdf-underline"
                    title="给选中文字加下划线"
                    onClick={() => addMark(COLORS[0], 'underline')}
                  >
                    U
                  </button>
                  <button type="button" className="pdf-note-btn" onClick={() => setNoteOpen(true)}>
                    批注
                  </button>
                </>
              )}
            </div>
          ) : null}
        </div>

        {sideOpen ? (
          <aside className="pdf-side">
            <div className="pdf-side-head">
              <strong>标注</strong>
              <span>{marks.length}</span>
            </div>
            {sortedMarks.length ? (
              <div className="pdf-side-list">
                {sortedMarks.map((mark) => (
                  <div key={mark.id} className="pdf-side-item">
                    <button
                      type="button"
                      className="pdf-side-jump"
                      onClick={() => jumpToMark(mark)}
                      title="定位到这一页"
                    >
                      <span className="pdf-side-page" style={{ background: mark.color }}>
                        {mark.page}
                      </span>
                      <span className="pdf-side-text">
                        {mark.note ? <em>{mark.note}</em> : null}
                        {mark.text}
                      </span>
                    </button>
                    <button
                      type="button"
                      className="pdf-side-del"
                      title="删除标注"
                      onClick={() => removeMark(mark.id)}
                    >
                      <TrashIcon size={12} />
                    </button>
                  </div>
                ))}
              </div>
            ) : (
              <p className="pdf-side-empty">在页面上选中文字，就能高亮、加下划线或写批注。</p>
            )}
          </aside>
        ) : null}
      </div>
    </div>
  )
}
