import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type {
  MouseEvent as ReactMouseEvent,
  PointerEvent as ReactPointerEvent,
} from 'react'
import type { Block, Ref, View } from '../types'
import { computeLayout } from '../lib/layout'
import type { LayoutNode } from '../lib/layout'
import { updateText } from '../lib/tree'
import type { EntryDisplay, RefDisplay } from '../lib/library'
import { NodeCard } from './NodeCard'
import {
  ArrowJumpIcon,
  ChevronDownIcon,
  ChevronRightIcon,
  DatabaseIcon,
  EntryIcon,
  FitIcon,
  GraphIcon,
  LinkIcon,
  MinusIcon,
  PlusIcon,
  TrashIcon,
} from './icons'

const MIN_ZOOM = 0.25
const MAX_ZOOM = 2

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value))

/** 参考图风格：从父节点水平引出、平滑 S 形曲线汇入子节点 */
function curvePath(from: LayoutNode, to: LayoutNode): string {
  const x1 = from.x + from.w
  const y1 = from.y + from.h / 2
  const x2 = to.x
  const y2 = to.y + to.h / 2
  if (Math.abs(y2 - y1) < 1) return `M ${x1} ${y1} L ${x2} ${y2}`
  const midX = x1 + (x2 - x1) * 0.5
  return `M ${x1} ${y1} C ${midX} ${y1}, ${midX} ${y2}, ${x2} ${y2}`
}

interface MindMapCanvasProps {
  root: Block
  selectedIds: string[]
  editingId: string | null
  editingDraft: string
  fitNonce: number
  /** 请求把某个节点居中（nonce 变化时生效） */
  focusRequest: { id: string; nonce: number } | null
  describeRef: (ref: Ref) => RefDisplay
  describeEntry: (docId: string) => EntryDisplay
  onSelect: (ids: string[]) => void
  onStartEdit: (id: string) => void
  onDraftChange: (text: string) => void
  onCommitText: (id: string, text: string) => void
  onCancelEdit: () => void
  onAddChild: (id: string) => void
  onAddSibling: (id: string) => void
  onDelete: (id: string) => void
  onToggle: (id: string) => void
  onOpenNote: (id: string) => void
  onOpenRef: (ref: Ref) => void
  onOpenEntry: (docId: string) => void
  onRequestRef: (nodeId: string) => void
  onCreateEntry: (id: string, draft?: string) => void
  onShowNodeLinks: (id: string) => void
  onAddToKb: (id: string) => void
}

interface MarqueeRect {
  x1: number
  y1: number
  x2: number
  y2: number
}

export function MindMapCanvas({
  root,
  selectedIds,
  editingId,
  editingDraft,
  fitNonce,
  focusRequest,
  describeRef,
  describeEntry,
  onSelect,
  onStartEdit,
  onDraftChange,
  onCommitText,
  onCancelEdit,
  onAddChild,
  onAddSibling,
  onDelete,
  onToggle,
  onOpenNote,
  onOpenRef,
  onOpenEntry,
  onRequestRef,
  onCreateEntry,
  onShowNodeLinks,
  onAddToKb,
}: MindMapCanvasProps) {
  // 引用节点的文本/子节点实时取自目标文档；这里生成用于布局与渲染的副本
  const { displayRoot, refInfoById, entryInfoById } = useMemo(() => {
    const refs = new Map<string, RefDisplay>()
    const entries = new Map<string, EntryDisplay>()
    const walk = (node: Block): Block => {
      if (node.entry) entries.set(node.id, describeEntry(node.entry))
      if (node.ref) {
        const display = describeRef(node.ref)
        refs.set(node.id, display)
        return { ...node, text: `${display.label}\n${display.subLabel}`, children: [] }
      }
      const children = node.children.map(walk)
      if (children.some((child, index) => child !== node.children[index])) {
        return { ...node, children }
      }
      return node
    }
    const displayRoot = walk(root)
    return { displayRoot, refInfoById: refs, entryInfoById: entries }
  }, [root, describeRef, describeEntry])

  // 编辑时把草稿文本并入布局，节点宽度与子树位置随输入实时变化
  const layoutRoot = useMemo(
    () => (editingId ? updateText(displayRoot, editingId, editingDraft) : displayRoot),
    [displayRoot, editingId, editingDraft],
  )
  const layout = useMemo(() => computeLayout(layoutRoot, editingId), [layoutRoot, editingId])
  const containerRef = useRef<HTMLDivElement>(null)
  const [size, setSize] = useState({ w: 0, h: 0 })
  const [view, setView] = useState<View>({ x: 0, y: 0, k: 1 })
  const [panning, setPanning] = useState(false)
  const [marquee, setMarquee] = useState<MarqueeRect | null>(null)
  const didFit = useRef(false)
  const previousWidth = useRef(0)
  const panRef = useRef<{ sx: number; sy: number; x: number; y: number } | null>(null)
  const marqueeRef = useRef<{
    x1: number
    y1: number
    sx: number
    sy: number
    active: boolean
    last: string
  } | null>(null)

  // 工具栏与「跟随选中」只针对单选场景
  const singleSelectedId = selectedIds.length === 1 ? selectedIds[0] : null

  useEffect(() => {
    const element = containerRef.current
    if (!element) return
    const update = () => setSize({ w: element.clientWidth, h: element.clientHeight })
    update()
    const observer = new ResizeObserver(update)
    observer.observe(element)
    return () => observer.disconnect()
  }, [])

  const fit = useCallback(() => {
    if (!size.w || !size.h) return
    const { bounds } = layout
    const padding = 88
    const k = clamp(
      Math.min((size.w - padding * 2) / Math.max(bounds.w, 1), (size.h - padding * 2) / Math.max(bounds.h, 1)),
      MIN_ZOOM,
      1,
    )
    setView({
      k,
      x: size.w / 2 - (bounds.x + bounds.w / 2) * k,
      y: size.h / 2 - (bounds.y + bounds.h / 2) * k,
    })
  }, [layout, size])

  const fitRef = useRef(fit)
  fitRef.current = fit

  useEffect(() => {
    if (!size.w || didFit.current) return
    didFit.current = true
    fit()
  }, [fit, size.w])

  // 画布宽度变化（分栏推开/收回、窗口缩放）时按宽度差的一半平移内容，让导图跟随可视区域居中
  useEffect(() => {
    const previous = previousWidth.current
    previousWidth.current = size.w
    if (!previous || !size.w) return
    const delta = size.w - previous
    if (Math.abs(delta) < 0.5) return
    setView((current) => ({ ...current, x: current.x + delta / 2 }))
  }, [size.w])

  useEffect(() => {
    if (fitNonce > 0) fitRef.current()
  }, [fitNonce])

  // 跨文档跳转后把目标节点居中显示
  const focusApplied = useRef(0)
  useEffect(() => {
    if (!focusRequest || focusRequest.nonce === focusApplied.current) return
    if (!size.w || !size.h) return
    const node = layout.byId.get(focusRequest.id)
    if (!node) return
    focusApplied.current = focusRequest.nonce
    setView((current) => ({
      ...current,
      x: size.w / 2 - (node.x + node.w / 2) * current.k,
      y: size.h / 2 - (node.y + node.h / 2) * current.k,
    }))
  }, [focusRequest, layout, size])

  // 选中节点不在可视区域内时，平滑移动画布（编辑时不跟随，避免输入抖动）
  useEffect(() => {
    if (editingId) return
    if (!singleSelectedId || !size.w) return
    const node = layout.byId.get(singleSelectedId)
    if (!node) return
    const pad = 56
    const left = node.x * view.k + view.x
    const top = node.y * view.k + view.y
    const right = (node.x + node.w) * view.k + view.x
    const bottom = (node.y + node.h) * view.k + view.y
    let dx = 0
    let dy = 0
    if (left < pad) dx = pad - left
    else if (right > size.w - pad) dx = size.w - pad - right
    if (top < pad + 48) dy = pad + 48 - top
    else if (bottom > size.h - pad) dy = size.h - pad - bottom
    if (dx || dy) setView((current) => ({ ...current, x: current.x + dx, y: current.y + dy }))
  }, [editingId, singleSelectedId, layout, size, view])

  useEffect(() => {
    const element = containerRef.current
    if (!element) return
    const onWheel = (event: WheelEvent) => {
      event.preventDefault()
      const unit = event.deltaMode === 1 ? 16 : 1
      const deltaX = event.deltaX * unit
      const deltaY = event.deltaY * unit
      if (event.ctrlKey || event.metaKey) {
        const rect = element.getBoundingClientRect()
        const mx = event.clientX - rect.left
        const my = event.clientY - rect.top
        setView((current) => {
          const k = clamp(current.k * Math.exp(-deltaY * 0.0024), MIN_ZOOM, MAX_ZOOM)
          const ratio = k / current.k
          return { k, x: mx - (mx - current.x) * ratio, y: my - (my - current.y) * ratio }
        })
      } else {
        setView((current) => ({ ...current, x: current.x - deltaX, y: current.y - deltaY }))
      }
    }
    element.addEventListener('wheel', onWheel, { passive: false })
    return () => element.removeEventListener('wheel', onWheel)
  }, [])

  const zoomBy = (factor: number) => {
    setView((current) => {
      const k = clamp(current.k * factor, MIN_ZOOM, MAX_ZOOM)
      const ratio = k / current.k
      const cx = size.w / 2
      const cy = size.h / 2
      return { k, x: cx - (cx - current.x) * ratio, y: cy - (cy - current.y) * ratio }
    })
  }

  /** 客户端坐标转画布本地坐标，并限制在画布范围内 */
  const localPoint = (clientX: number, clientY: number) => {
    const rect = containerRef.current?.getBoundingClientRect()
    if (!rect) return { x: 0, y: 0 }
    return {
      x: clamp(clientX - rect.left, 0, rect.width),
      y: clamp(clientY - rect.top, 0, rect.height),
    }
  }

  /** 与框选矩形相交（含包含）的可见节点 */
  const idsInMarquee = useCallback(
    (rect: MarqueeRect) => {
      const left = Math.min(rect.x1, rect.x2)
      const right = Math.max(rect.x1, rect.x2)
      const top = Math.min(rect.y1, rect.y2)
      const bottom = Math.max(rect.y1, rect.y2)
      const ids: string[] = []
      for (const node of layout.nodes) {
        const nx = node.x * view.k + view.x
        const ny = node.y * view.k + view.y
        if (
          nx < right &&
          nx + node.w * view.k > left &&
          ny < bottom &&
          ny + node.h * view.k > top
        ) {
          ids.push(node.id)
        }
      }
      return ids
    },
    [layout, view],
  )

  /** 中键平移画布；左键在空白处开始框选 */
  const handleBackgroundPointerDown = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (event.button === 1) {
      // 阻止浏览器中键自动滚动 / 粘贴等默认行为
      event.preventDefault()
      panRef.current = { sx: event.clientX, sy: event.clientY, x: view.x, y: view.y }
      setPanning(true)
      event.currentTarget.setPointerCapture(event.pointerId)
      return
    }
    if (event.button !== 0) return
    if (event.target !== event.currentTarget) return
    onSelect([])
    const point = localPoint(event.clientX, event.clientY)
    marqueeRef.current = {
      x1: point.x,
      y1: point.y,
      sx: event.clientX,
      sy: event.clientY,
      active: false,
      last: '',
    }
    setMarquee(null)
    event.currentTarget.setPointerCapture(event.pointerId)
  }

  // 中键在部分浏览器会触发自动滚动，需拦截 mousedown 默认行为
  const handleCanvasMouseDown = (event: ReactMouseEvent<HTMLDivElement>) => {
    if (event.button === 1) event.preventDefault()
  }

  const handlePointerMove = (event: ReactPointerEvent<HTMLDivElement>) => {
    const pan = panRef.current
    if (pan) {
      setView((current) => ({
        ...current,
        x: pan.x + (event.clientX - pan.sx),
        y: pan.y + (event.clientY - pan.sy),
      }))
      return
    }
    const start = marqueeRef.current
    if (!start) return
    if (!start.active) {
      if (Math.hypot(event.clientX - start.sx, event.clientY - start.sy) < 3) return
      start.active = true
    }
    const point = localPoint(event.clientX, event.clientY)
    const rect: MarqueeRect = { x1: start.x1, y1: start.y1, x2: point.x, y2: point.y }
    setMarquee(rect)
    const ids = idsInMarquee(rect)
    const key = ids.join('|')
    if (key !== start.last) {
      start.last = key
      onSelect(ids)
    }
  }

  const handlePointerUp = () => {
    if (panRef.current) {
      panRef.current = null
      setPanning(false)
      return
    }
    if (marqueeRef.current) {
      marqueeRef.current = null
      setMarquee(null)
    }
  }

  const handleNodePointerDown = (event: ReactPointerEvent<HTMLDivElement>, item: LayoutNode) => {
    if (event.button !== 0) return
    if (editingId === item.id) return
    // 引用节点：点击直接跳转到被引用的文档 / 节点
    if (item.node.ref) {
      event.preventDefault()
      event.stopPropagation()
      onOpenRef(item.node.ref)
      return
    }
    // 入口节点：点击打开对应的 Markdown 文档
    if (item.node.entry) {
      event.preventDefault()
      event.stopPropagation()
      if (event.ctrlKey || event.metaKey) onOpenNote(item.id)
      else onOpenEntry(item.node.entry)
      return
    }
    // Ctrl / Cmd + 点击：打开节点笔记，不触发选中、拖拽或双击重命名
    if (event.ctrlKey || event.metaKey) {
      event.preventDefault()
      event.stopPropagation()
      onOpenNote(item.id)
      return
    }
    event.stopPropagation()
    // 固定布局：点击只做选中，不支持自由拖拽改位置
    if (!selectedIds.includes(item.id)) onSelect([item.id])
  }

  const shownNodes = layout.nodes
  const shownById = layout.byId
  const edges = layout.edges

  const selectedNode = singleSelectedId ? shownById.get(singleSelectedId) : undefined
  const toolbarVisible = Boolean(selectedNode) && !editingId && !panning && !marquee

  return (
    <div
      ref={containerRef}
      className={`canvas${panning ? ' is-panning' : ''}${marquee ? ' is-selecting' : ''}`}
      onPointerDown={handleBackgroundPointerDown}
      onMouseDown={handleCanvasMouseDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onPointerCancel={handlePointerUp}
    >
      <div
        className="world"
        style={{ transform: `translate(${view.x}px, ${view.y}px) scale(${view.k})` }}
      >
        <svg className="edges" width="1" height="1" aria-hidden="true">
          {edges.map(({ from, to }) => (
            <path
              key={to.id}
              d={curvePath(from, to)}
              stroke={to.color}
              strokeWidth={1.6}
              fill="none"
              strokeLinecap="round"
              opacity={0.9}
            />
          ))}
        </svg>

        {shownNodes.map((item) => (
          <NodeCard
            key={item.id}
            item={item}
            selected={selectedIds.includes(item.id)}
            editing={editingId === item.id}
            draft={editingDraft}
            refInfo={refInfoById.get(item.id)}
            entryInfo={entryInfoById.get(item.id)}
            onDraftChange={onDraftChange}
            onPointerDown={handleNodePointerDown}
            onDoubleClick={(node) => onStartEdit(node.id)}
            onCommitText={onCommitText}
            onCancelEdit={onCancelEdit}
            onToggle={onToggle}
            onDelete={onDelete}
            onRequestRef={onRequestRef}
            onCreateEntry={onCreateEntry}
          />
        ))}
      </div>

      {marquee ? (
        <div
          className="marquee"
          style={{
            left: Math.min(marquee.x1, marquee.x2),
            top: Math.min(marquee.y1, marquee.y2),
            width: Math.abs(marquee.x2 - marquee.x1),
            height: Math.abs(marquee.y2 - marquee.y1),
          }}
        />
      ) : null}

      {toolbarVisible && selectedNode ? (
        <div
          className="node-toolbar"
          style={{
            left: clamp((selectedNode.x + selectedNode.w / 2) * view.k + view.x, 132, Math.max(132, size.w - 132)),
            top: Math.max(52, selectedNode.y * view.k + view.y - 12),
          }}
          onPointerDown={(event) => {
            // 左键在工具栏上不触发空白框选；中键仍可正常平移画布
            if (event.button === 0) event.stopPropagation()
          }}
        >
          {selectedNode.node.ref ? (
            <>
              <button
                type="button"
                className="tool-btn"
                title="跳转到被引用的位置"
                onClick={() => onOpenRef(selectedNode.node.ref!)}
              >
                <ArrowJumpIcon size={13} />
                <span>跳转</span>
              </button>
              <button
                type="button"
                className="tool-icon"
                title="查看入链 / 出链"
                onClick={() => onShowNodeLinks(selectedNode.id)}
              >
                <GraphIcon size={15} />
              </button>
              <span className="tool-sep" />
              <button
                type="button"
                className="tool-icon danger"
                title="删除引用（不影响被引用内容）"
                onClick={() => onDelete(selectedNode.id)}
              >
                <TrashIcon size={15} />
              </button>
            </>
          ) : selectedNode.node.entry ? (
            <>
              <button
                type="button"
                className="tool-btn"
                title="打开入口页面"
                onClick={() => onOpenEntry(selectedNode.node.entry!)}
              >
                <ArrowJumpIcon size={13} />
                <span>打开页面</span>
              </button>
              <button
                type="button"
                className="tool-icon"
                title="查看入链 / 出链"
                onClick={() => onShowNodeLinks(selectedNode.id)}
              >
                <GraphIcon size={15} />
              </button>
              <span className="tool-sep" />
              <button
                type="button"
                className="tool-icon danger"
                title="删除节点（文档仍保留）"
                disabled={!selectedNode.parentId}
                onClick={() => onDelete(selectedNode.id)}
              >
                <TrashIcon size={15} />
              </button>
            </>
          ) : (
            <>
              <button type="button" className="tool-btn" title="添加子节点（Tab）" onClick={() => onAddChild(selectedNode.id)}>
                <PlusIcon size={13} />
                <span>子节点</span>
              </button>
              <button type="button" className="tool-btn" title="添加同级节点（Enter）" onClick={() => onAddSibling(selectedNode.id)}>
                <PlusIcon size={13} />
                <span>同级</span>
              </button>
              <button
                type="button"
                className="tool-btn"
                title="从已有节点中选择（Alt+U）"
                onClick={() => onRequestRef(selectedNode.id)}
              >
                <LinkIcon size={13} />
                <span>引用</span>
              </button>
              <button
                type="button"
                className="tool-btn"
                title="以节点名新建文档页面（Alt+I）"
                onClick={() => onCreateEntry(selectedNode.id)}
              >
                <EntryIcon size={13} />
                <span>文档</span>
              </button>
              <button
                type="button"
                className="tool-icon"
                title="把节点及子节点加入知识库"
                onClick={() => onAddToKb(selectedNode.id)}
              >
                <DatabaseIcon size={15} />
              </button>
              <span className="tool-sep" />
              <button
                type="button"
                className="tool-icon"
                title={selectedNode.node.collapsed ? '展开分支（空格）' : '折叠分支（空格）'}
                disabled={!selectedNode.hasChildren}
                onClick={() => onToggle(selectedNode.id)}
              >
                {selectedNode.node.collapsed ? <ChevronRightIcon size={15} /> : <ChevronDownIcon size={15} />}
              </button>
              <button
                type="button"
                className="tool-icon"
                title="查看入链 / 出链"
                onClick={() => onShowNodeLinks(selectedNode.id)}
              >
                <GraphIcon size={15} />
              </button>
              <span className="tool-sep" />
              <button
                type="button"
                className="tool-icon danger"
                title="删除节点（Delete）"
                disabled={!selectedNode.parentId}
                onClick={() => onDelete(selectedNode.id)}
              >
                <TrashIcon size={15} />
              </button>
            </>
          )}
        </div>
      ) : null}

      <p className="canvas-hint">
        <kbd>Alt</kbd>+<kbd>U</kbd> 引用 · <kbd>Alt</kbd>+<kbd>I</kbd> 新建文档 · 普通 U / I 直接输入
      </p>

      <div className="zoom-bar">
        <button type="button" className="zoom-btn" title="缩小" onClick={() => zoomBy(1 / 1.2)}>
          <MinusIcon size={14} />
        </button>
        <button
          type="button"
          className="zoom-value"
          title="重置为 100%"
          onClick={() => setView((current) => ({ ...current, k: 1 }))}
        >
          {Math.round(view.k * 100)}%
        </button>
        <button type="button" className="zoom-btn" title="放大" onClick={() => zoomBy(1.2)}>
          <PlusIcon size={14} />
        </button>
        <span className="zoom-sep" />
        <button type="button" className="zoom-btn" title="适应画布" onClick={() => fit()}>
          <FitIcon size={14} />
        </button>
      </div>
    </div>
  )
}
