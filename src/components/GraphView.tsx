import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { MouseEvent as ReactMouseEvent, PointerEvent as ReactPointerEvent } from 'react'
import type { Library } from '../types'
import { findDoc, titleOfDoc } from '../lib/library'
import {
  DEFAULT_FILTERS,
  DEFAULT_LOCAL_OPTIONS,
  applyFilters,
  buildGraph,
  groupColorOf,
  localGraph,
  nodeMatches,
  nodeRadius,
} from '../lib/graph'
import type {
  GraphData,
  GraphDisplay,
  GraphFilters,
  GraphNode,
} from '../lib/graph'
import {
  ForceSimulation,
  controlsToSettings,
  seedPositions,
} from '../lib/force'
import type { ForceControls } from '../lib/force'
import { GraphFilterPanel } from './GraphFilterPanel'
import {
  ChevronLeftIcon,
  ClockIcon,
  CloseIcon,
  FilterIcon,
  FitIcon,
  GraphIcon,
  MinusIcon,
  PlusIcon,
  SearchIcon,
} from './icons'

interface GraphViewProps {
  lib: Library
  currentDocId: string
  onOpenDoc: (docId: string) => void
  onOpenNode: (docId: string, nodeId: string) => void
  onClose: () => void
}

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value))
/** 缩放范围与报告一致：1/128 ~ 8（这里下限略放宽，兼顾小图） */
const MIN_ZOOM = 0.08
const MAX_ZOOM = 4
const TAU = Math.PI * 2
const FONT = '"Inter", system-ui, -apple-system, "PingFang SC", "Microsoft YaHei", sans-serif'

/**
 * 图谱固定参数：沿用原「图谱设置」面板保存的默认值，现写死为唯一配置。
 * 中心 26 / 排斥 78 / 链接 60 / 距离 220px / 阻尼 88%，箭头与标签开启、线宽 1px、透明度 90%。
 */
const FORCE_CONTROLS: ForceControls = {
  center: 26,
  repel: 78,
  link: 60,
  distance: 220,
  damping: 88,
}
const FORCE_SETTINGS = controlsToSettings(FORCE_CONTROLS)
/** 显示参数对齐 Obsidian：默认不画箭头、连线更淡，标签常显 */
const DISPLAY: GraphDisplay = { arrows: false, lineWidth: 1, opacity: 0.55, labels: true }

/** 孤立节点与失效引用固定为显示；搜索 / 类型筛选 / 颜色分组 / 局部图谱仍可调整 */
const FIXED_FILTERS = { showIsolated: true, hideUnresolved: false } as const
type GraphFilterState = Pick<GraphFilters, 'types' | 'search' | 'groups'> & {
  /** 是否把未链接的块也画出来（默认关闭，贴近 Obsidian 只显示文件） */
  showAllBlocks: boolean
}

const INITIAL_FILTERS: GraphFilterState = {
  types: { ...DEFAULT_FILTERS.types },
  search: '',
  groups: [],
  // 默认展示全部块：页面数量少时也能有接近 Obsidian 的信息密度
  showAllBlocks: true,
}

const clipLabel = (text: string, limit: number) =>
  text.length > limit ? `${text.slice(0, limit)}…` : text

/** Obsidian 风格关系图谱：Canvas 力导向画布 + 可交互命中层 */
export function GraphView({ lib, currentDocId, onOpenDoc, onOpenNode, onClose }: GraphViewProps) {
  const [filters, setFilters] = useState<GraphFilterState>(INITIAL_FILTERS)
  const [local, setLocal] = useState<{ enabled: boolean; centerId: string | null }>({
    enabled: false,
    centerId: null,
  })
  const [jumps, setJumps] = useState(DEFAULT_LOCAL_OPTIONS.jumps)
  const [searchOpen, setSearchOpen] = useState(false)
  const [filterOpen, setFilterOpen] = useState(false)
  const [animate, setAnimate] = useState(false)
  const [zoom, setZoom] = useState(1)
  const [hovered, setHovered] = useState<string | null>(null)
  const [menu, setMenu] = useState<{ nodeId: string; x: number; y: number } | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const containerRef = useRef<HTMLDivElement>(null)
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const searchRef = useRef<HTMLInputElement>(null)
  const nodeEls = useRef(new Map<string, HTMLButtonElement>())
  const simRef = useRef<ForceSimulation | null>(null)
  const posRef = useRef(new Map<string, { x: number; y: number }>())
  const pinnedRef = useRef(new Set<string>())
  const viewRef = useRef({ x: 0, y: 0, k: 1 })
  /** 缩放目标：指数缓动趋近，手感与 Obsidian 的 updateZoom 一致 */
  const zoomTargetRef = useRef<{ k: number; ax: number; ay: number } | null>(null)
  const zoomUiRef = useRef(1)
  /** 平移惯性：松手后继续滑行并缓慢衰减 */
  const inertiaRef = useRef<{ vx: number; vy: number } | null>(null)
  const sizeRef = useRef({ w: 0, h: 0 })
  const dirtyRef = useRef(true)
  const pendingFitRef = useRef(true)
  const panRef = useRef<{
    sx: number
    sy: number
    vx: number
    vy: number
    lastX: number
    lastY: number
    lastT: number
    velX: number
    velY: number
  } | null>(null)
  const syncNowRef = useRef(true)

  /* 时光动画 */
  const animateRef = useRef(false)
  const revealIndexRef = useRef(new Map<string, number>())
  const revealStartRef = useRef(0)
  const revealRateRef = useRef(30)
  const revealEndRef = useRef(0)

  const full = useMemo(
    () => buildGraph(lib, { includeAllBlocks: filters.showAllBlocks }),
    [lib, filters.showAllBlocks],
  )
  const centerId =
    local.centerId && findDoc(lib, local.centerId) ? local.centerId : currentDocId
  const localOptions = useMemo(() => ({ ...DEFAULT_LOCAL_OPTIONS, jumps }), [jumps])
  const base = useMemo(
    () => (local.enabled ? localGraph(full, centerId, localOptions) : full),
    [full, local.enabled, centerId, localOptions],
  )
  const data = useMemo(
    () => applyFilters(base, { ...filters, ...FIXED_FILTERS }),
    [base, filters],
  )

  /* 供 Canvas 绘制循环读取的最新状态 */
  const dataRef = useRef<GraphData>(data)
  dataRef.current = data
  const filtersRef = useRef(filters)
  filtersRef.current = filters
  const hoveredRef = useRef<string | null>(hovered)
  hoveredRef.current = hovered
  const currentDocIdRef = useRef(currentDocId)
  currentDocIdRef.current = currentDocId

  const linkCount = data.edges.filter((edge) => edge.type !== 'contain').length
  const centerLabel = titleOfDoc(findDoc(lib, centerId) ?? lib.docs[0])

  const notify = useCallback((text: string) => setNotice(text), [])

  /* ---------- 尺寸自适应 ---------- */
  useEffect(() => {
    const element = containerRef.current
    if (!element) return
    const update = () => {
      sizeRef.current = { w: element.clientWidth, h: element.clientHeight }
      simRef.current?.setCenter({
        x: sizeRef.current.w / 2,
        y: sizeRef.current.h / 2,
      })
      pendingFitRef.current = true
      dirtyRef.current = true
    }
    update()
    const observer = new ResizeObserver(update)
    observer.observe(element)
    return () => observer.disconnect()
  }, [])

  /* ---------- 数据 → 仿真 ---------- */
  useEffect(() => {
    const center = {
      x: (sizeRef.current.w || 900) / 2,
      y: (sizeRef.current.h || 600) / 2,
    }
    let sim = simRef.current
    if (!sim) {
      sim = new ForceSimulation(FORCE_SETTINGS, center)
      seedPositions(data.nodes, data.edges, posRef.current, center)
      sim.setData(data.nodes, data.edges)
      // 预热：首屏直接呈现稳定布局，避免看到散点
      for (let i = 0; i < 140; i += 1) sim.tick()
      for (const node of data.nodes) posRef.current.set(node.id, { x: node.x, y: node.y })
      simRef.current = sim
      pendingFitRef.current = true
    } else {
      seedPositions(data.nodes, data.edges, posRef.current, center)
      sim.setCenter(center)
      sim.setData(data.nodes, data.edges)
      // 筛选 / 局部图谱切换后温和重排，不丢失已有位置
      sim.reheat(0.35)
    }
    for (const node of data.nodes) {
      if (pinnedRef.current.has(node.id) && node.fx == null) {
        node.fx = node.x
        node.fy = node.y
      }
    }
    dirtyRef.current = true
    syncNowRef.current = true
  }, [data])

  /* ---------- 布局取景 ---------- */
  const fitNow = useCallback(() => {
    const nodes = dataRef.current.nodes
    const { w, h } = sizeRef.current
    pendingFitRef.current = false
    if (!nodes.length || !w || !h) return
    let minX = Infinity
    let minY = Infinity
    let maxX = -Infinity
    let maxY = -Infinity
    for (const node of nodes) {
      const radius = nodeRadius(node) + 14
      minX = Math.min(minX, node.x - radius)
      minY = Math.min(minY, node.y - radius)
      maxX = Math.max(maxX, node.x + radius)
      maxY = Math.max(maxY, node.y + radius)
    }
    // 标签画在节点右侧，取景时预留标签宽度，避免贴边被裁掉
    maxX += 150
    minX -= 40
    const padding = 80
    const k = clamp(
      Math.min(
        (w - padding) / Math.max(maxX - minX, 40),
        (h - padding) / Math.max(maxY - minY, 40),
      ),
      MIN_ZOOM,
      1.6,
    )
    viewRef.current = {
      k,
      x: w / 2 - ((minX + maxX) / 2) * k,
      y: h / 2 - ((minY + maxY) / 2) * k,
    }
    zoomTargetRef.current = null
    zoomUiRef.current = k
    setZoom(k)
    dirtyRef.current = true
    syncNowRef.current = true
  }, [])

  /* ---------- 局部图谱变化后重新取景 ---------- */
  useEffect(() => {
    pendingFitRef.current = true
    dirtyRef.current = true
  }, [local.enabled, local.centerId, jumps, centerId])

  /* ---------- 时光动画 ---------- */
  const startReveal = useCallback(() => {
    const nodes = [...dataRef.current.nodes].sort((a, b) => a.time - b.time)
    revealIndexRef.current = new Map(nodes.map((node, index) => [node.id, index]))
    const rate = clamp(0.5 * Math.sqrt(dataRef.current.edges.length), 5, 100)
    revealRateRef.current = Math.max(1, rate)
    revealStartRef.current = performance.now()
    revealEndRef.current =
      revealStartRef.current + (nodes.length / Math.max(1, rate) + 0.8) * 1000
    dirtyRef.current = true
  }, [])

  const toggleAnimate = () => {
    if (animateRef.current) {
      animateRef.current = false
      setAnimate(false)
    } else {
      animateRef.current = true
      startReveal()
      setAnimate(true)
    }
    dirtyRef.current = true
  }

  useEffect(() => {
    if (animateRef.current) startReveal()
  }, [data, startReveal])

  const toggleSearch = () => {
    if (searchOpen) {
      setSearchOpen(false)
      setFilters((value) => ({ ...value, search: '' }))
    } else {
      setFilterOpen(false)
      setSearchOpen(true)
    }
  }

  const toggleFilter = () => {
    const next = !filterOpen
    setFilterOpen(next)
    // 搜索条与筛选浮层同一位置，互斥展开，避免叠在一起
    if (next) {
      setSearchOpen(false)
      setFilters((value) => ({ ...value, search: '' }))
    }
  }

  useEffect(() => {
    if (!searchOpen) return
    const frame = requestAnimationFrame(() => searchRef.current?.focus())
    return () => cancelAnimationFrame(frame)
  }, [searchOpen])

  useEffect(() => {
    if (!filterOpen) return
    const onDown = (event: PointerEvent) => {
      const target = event.target as HTMLElement | null
      if (target?.closest?.('.graph-filter-popover, .graph-toolbar')) return
      setFilterOpen(false)
    }
    window.addEventListener('pointerdown', onDown, true)
    return () => window.removeEventListener('pointerdown', onDown, true)
  }, [filterOpen])

  const toggleLocal = () => {
    setLocal((value) => ({ ...value, enabled: !value.enabled }))
  }

  useEffect(() => {
    dirtyRef.current = true
  }, [filters, hovered, animate, lib])

  useEffect(() => {
    if (!notice) return
    const timer = window.setTimeout(() => setNotice(null), 2600)
    return () => window.clearTimeout(timer)
  }, [notice])

  /* ---------- 绘制 ---------- */
  const draw = useCallback(() => {
    const canvas = canvasRef.current
    if (!canvas) return
    const { w, h } = sizeRef.current
    if (!w || !h) return
    const ctx = canvas.getContext('2d')
    if (!ctx) return
    const dpr = Math.min(window.devicePixelRatio || 1, 2)
    if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
      canvas.width = Math.round(w * dpr)
      canvas.height = Math.round(h * dpr)
    }
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
    ctx.clearRect(0, 0, w, h)

    const graph = dataRef.current
    if (!graph.nodes.length) return
    const { x: tx, y: ty, k } = viewRef.current
    const displayNow = DISPLAY
    const filtersNow = filtersRef.current
    const hoveredId = hoveredRef.current
    const current = currentDocIdRef.current

    const byId = new Map(graph.nodes.map((node) => [node.id, node]))
    const neighbors = new Set<string>()
    if (hoveredId) {
      for (const edge of graph.edges) {
        if (edge.source === hoveredId) neighbors.add(edge.target)
        else if (edge.target === hoveredId) neighbors.add(edge.source)
      }
    }
    const query = filtersNow.search.trim().toLowerCase()
    const matched = query
      ? new Set(graph.nodes.filter((node) => nodeMatches(node, query)).map((node) => node.id))
      : null

    const animateOn = animateRef.current
    const elapsed = animateOn
      ? (performance.now() - revealStartRef.current) / 1000
      : Number.POSITIVE_INFINITY
    const rate = Math.max(1, revealRateRef.current)
    const revealOf = (id: string) => {
      if (!animateOn) return 1
      const index = revealIndexRef.current.get(id) ?? 0
      return clamp((elapsed - index / rate) / 0.35, 0, 1)
    }
    const textAlpha = displayNow.labels ? clamp(Math.log2(k) + 1.35, 0, 1) : 0
    // 缩得较小时截短普通节点标签，避免环形上的标签互相压住
    const labelLimit = k < 0.8 ? 9 : k < 1.2 ? 13 : 18

    const pad = 140 / k
    const left = -tx / k - pad
    const top = -ty / k - pad
    const right = (w - tx) / k + pad
    const bottom = (h - ty) / k + pad
    const inView = (x: number, y: number) => x >= left && x <= right && y >= top && y <= bottom

    let visible = 0
    for (const node of graph.nodes) if (inView(node.x, node.y)) visible += 1
    const budgetLabels = visible <= 260

    ctx.save()
    ctx.translate(tx, ty)
    ctx.scale(k, k)
    ctx.lineJoin = 'round'
    ctx.lineCap = 'round'

    /* ---------- 连线 ---------- */
    // 双向边只保留一个箭头，按无向对去重
    const arrowSeen = new Set<string>()
    for (const edge of graph.edges) {
      const a = byId.get(edge.source)
      const b = byId.get(edge.target)
      if (!a || !b) continue
      if (!inView(a.x, a.y) && !inView(b.x, b.y)) continue
      const reveal = Math.min(revealOf(a.id), revealOf(b.id))
      if (reveal <= 0.02) continue
      const adjacent = Boolean(hoveredId) && (edge.source === hoveredId || edge.target === hoveredId)
      const dim = Boolean(hoveredId) && !adjacent
      const queryDim = matched ? !(matched.has(edge.source) || matched.has(edge.target)) : false

      let stroke = '#cfccc6'
      if (edge.missing) stroke = '#c4a29c'
      else if (edge.type === 'entry') stroke = adjacent ? '#a9a6a0' : '#c4c1bb'
      else if (edge.type === 'contain') stroke = adjacent ? '#c9c6c0' : '#ece9e4'
      else if (adjacent) stroke = '#a9a6a0'
      if (queryDim) stroke = '#f1efec'

      ctx.strokeStyle = stroke
      ctx.globalAlpha = reveal * displayNow.opacity * (dim ? 0.15 : queryDim ? 0.3 : 1)
      ctx.lineWidth =
        (displayNow.lineWidth * (edge.type === 'contain' ? 0.7 : 1) * (adjacent ? 1.6 : 1)) / k
      if (edge.type === 'entry') ctx.setLineDash([5 / k, 4 / k])
      else if (edge.type === 'contain') ctx.setLineDash([2 / k, 5 / k])
      else if (edge.missing) ctx.setLineDash([3 / k, 3 / k])
      else ctx.setLineDash([])
      ctx.beginPath()
      ctx.moveTo(a.x, a.y)
      ctx.lineTo(b.x, b.y)
      ctx.stroke()

      if (displayNow.arrows && edge.type !== 'contain' && k > 0.32 && !dim) {
        const pair =
          edge.source < edge.target
            ? `${edge.source}>${edge.target}`
            : `${edge.target}>${edge.source}`
        if (!arrowSeen.has(pair)) {
          arrowSeen.add(pair)
          const angle = Math.atan2(b.y - a.y, b.x - a.x)
          const targetR = nodeRadius(b) / Math.sqrt(k) + 4 / k
          const ax = b.x - Math.cos(angle) * targetR
          const ay = b.y - Math.sin(angle) * targetR
          const size = 6 / k
          ctx.setLineDash([])
          ctx.globalAlpha = reveal * displayNow.opacity * (queryDim ? 0.35 : 1)
          ctx.fillStyle = stroke
          ctx.beginPath()
          ctx.moveTo(ax, ay)
          ctx.lineTo(ax - Math.cos(angle - 0.42) * size, ay - Math.sin(angle - 0.42) * size)
          ctx.lineTo(ax - Math.cos(angle + 0.42) * size, ay - Math.sin(angle + 0.42) * size)
          ctx.closePath()
          ctx.fill()
        }
      }
    }

    ctx.setLineDash([])
    ctx.globalAlpha = 1

    /* ---------- 节点 ---------- */
    for (const node of graph.nodes) {
      if (!inView(node.x, node.y)) continue
      const reveal = revealOf(node.id)
      if (reveal <= 0.02) continue
      const radius = nodeRadius(node)
      const worldR = radius / Math.sqrt(k)
      const isHover = node.id === hoveredId
      const isNear = neighbors.has(node.id)
      const isCurrent = node.kind === 'doc' && node.docId === current
      const dim = Boolean(hoveredId) && !isHover && !isNear
      const queryDim = matched ? !matched.has(node.id) : false
      const base = reveal * (dim ? 0.22 : queryDim ? 0.4 : 1)
      const groupColor = groupColorOf(node, filtersNow.groups)
      const isDoc = node.kind === 'doc'

      ctx.globalAlpha = base
      ctx.beginPath()
      ctx.arc(node.x, node.y, worldR, 0, TAU)

      if (node.type === 'unresolved') {
        // 断链：空心圆，不再画虚线环与叉号
        ctx.fillStyle = groupColor ?? 'rgba(196, 162, 156, 0.08)'
        ctx.fill()
        ctx.lineWidth = (isHover ? 1.8 : 1.2) / k
        ctx.strokeStyle = groupColor ?? (isHover ? '#8f625b' : '#c4a29c')
        ctx.stroke()
      } else {
        // 统一圆点：页面更深、块更浅，大小由连接数决定（与 Obsidian 一致）
        const fill =
          groupColor ??
          (isDoc
            ? isHover || isCurrent
              ? '#4f4d49'
              : '#6f6d68'
            : isHover
              ? '#6f6d68'
              : '#a5a39d')
        ctx.fillStyle = fill
        if (isCurrent) {
          ctx.shadowColor = 'rgba(79, 77, 73, 0.28)'
          ctx.shadowBlur = 18 / k
        }
        ctx.fill()
        ctx.shadowBlur = 0
        ctx.shadowColor = 'transparent'
        if (isHover) {
          ctx.lineWidth = 1.5 / k
          ctx.strokeStyle = 'rgba(255, 255, 255, 0.9)'
          ctx.stroke()
        }
      }

      // 标签：浅灰小字，页面比块略重；当前页面即使缩小也保留标签
      const alphaNow = isCurrent ? Math.max(textAlpha, 0.92) : textAlpha
      const showLabel = alphaNow > 0.02 && (budgetLabels || isHover || isNear || isDoc || isCurrent)
      if (showLabel) {
        const fontWorld = ((isDoc ? 12.5 : 11) + radius / (isDoc ? 8 : 6)) / Math.sqrt(k)
        ctx.font = `${isDoc ? 500 : 400} ${fontWorld}px ${FONT}`
        ctx.globalAlpha = base * alphaNow * (isHover || isCurrent ? 0.95 : 0.78)
        ctx.fillStyle = groupColor
          ? '#2f2f2f'
          : node.type === 'unresolved'
            ? '#a07a75'
            : isHover || isCurrent
              ? '#4f4d49'
              : isDoc
                ? '#5b5953'
                : '#8b8881'
        ctx.textAlign = 'left'
        ctx.textBaseline = 'middle'
        ctx.fillText(
          clipLabel(node.label, isDoc ? 18 : labelLimit),
          node.x + worldR + 5 / k,
          node.y + fontWorld * 0.36,
        )
      }
    }

    ctx.globalAlpha = 1
    ctx.restore()
  }, [])

  /* ---------- 命中层位置同步 ---------- */
  const syncHitLayer = useCallback(() => {
    const { x: tx, y: ty, k } = viewRef.current
    const { w, h } = sizeRef.current
    const scale = clamp(k, 0.75, 2.4)
    const animateOn = animateRef.current
    const elapsed = animateOn
      ? (performance.now() - revealStartRef.current) / 1000
      : Number.POSITIVE_INFINITY
    const rate = Math.max(1, revealRateRef.current)
    for (const node of dataRef.current.nodes) {
      const element = nodeEls.current.get(node.id)
      if (!element) continue
      const sx = node.x * k + tx
      const sy = node.y * k + ty
      // 时光动画里尚未点亮的节点不参与命中
      const revealed =
        !animateOn ||
        (elapsed - (revealIndexRef.current.get(node.id) ?? 0) / rate) / 0.35 > 0.08
      // 视口外的节点不参与合成，降低大图时的布局开销
      if (!revealed || sx < -80 || sy < -80 || sx > w + 80 || sy > h + 80) {
        if (element.style.display !== 'none') element.style.display = 'none'
        continue
      }
      if (element.style.display === 'none') element.style.display = ''
      element.style.transform = `translate3d(${sx}px, ${sy}px, 0) scale(${scale})`
    }
  }, [])

  /* ---------- 主循环：仿真 + 重绘 ---------- */
  useEffect(() => {
    let frame = 0
    let frames = 0
    const step = () => {
      frames += 1
      const sim = simRef.current
      let moved = false
      // 仿真每两帧推进一步（约 30Hz）：运动带一点顿感，更像真实的物理收敛
      if (sim && frames % 2 === 0) {
        moved = sim.tick()
        if (moved) {
          for (const node of sim.nodes) posRef.current.set(node.id, { x: node.x, y: node.y })
        }
      }
      // 缩放缓动：保持锚点不动，指数趋近目标比例
      const zt = zoomTargetRef.current
      if (zt) {
        const current = viewRef.current
        const diff = zt.k - current.k
        if (Math.abs(diff) <= Math.max(0.0004, zt.k * 0.0012)) {
          const ratio = zt.k / current.k
          viewRef.current = {
            k: zt.k,
            x: zt.ax - (zt.ax - current.x) * ratio,
            y: zt.ay - (zt.ay - current.y) * ratio,
          }
          zoomTargetRef.current = null
          zoomUiRef.current = zt.k
          setZoom(zt.k)
        } else {
          const k = current.k + diff * 0.22
          const ratio = k / current.k
          viewRef.current = {
            k,
            x: zt.ax - (zt.ax - current.x) * ratio,
            y: zt.ay - (zt.ay - current.y) * ratio,
          }
          if (Math.abs(k - zoomUiRef.current) > 0.02) {
            zoomUiRef.current = k
            setZoom(k)
          }
        }
        dirtyRef.current = true
        syncNowRef.current = true
      }
      // 平移惯性：松手后继续滑行，速度逐帧衰减
      const inertia = inertiaRef.current
      if (inertia) {
        const current = viewRef.current
        viewRef.current = { ...current, x: current.x + inertia.vx, y: current.y + inertia.vy }
        inertia.vx *= 0.9
        inertia.vy *= 0.9
        if (Math.hypot(inertia.vx, inertia.vy) < 0.12) inertiaRef.current = null
        dirtyRef.current = true
        syncNowRef.current = true
      }
      if (pendingFitRef.current && sizeRef.current.w) fitNow()
      const animating = animateRef.current && performance.now() < revealEndRef.current
      if (moved || dirtyRef.current || animating) {
        draw()
        const nodeCount = sim?.nodes.length ?? 0
        // 大图时命中层降频同步，避免每帧写几百个 transform 拖慢合成
        if (syncNowRef.current || nodeCount <= 220 || frames % 3 === 0) {
          syncHitLayer()
          syncNowRef.current = false
        }
        dirtyRef.current = false
      }
      frame = requestAnimationFrame(step)
    }
    frame = requestAnimationFrame(step)
    return () => cancelAnimationFrame(frame)
  }, [draw, fitNow, syncHitLayer])

  /* ---------- 缩放 ---------- */
  useEffect(() => {
    const element = containerRef.current
    if (!element) return
    const onWheel = (event: WheelEvent) => {
      const target = event.target as HTMLElement | null
      // 设置面板与菜单内部允许正常滚动
      if (target?.closest?.('.graph-panel, .graph-menu')) return
      event.preventDefault()
      const rect = element.getBoundingClientRect()
      const mx = event.clientX - rect.left
      const my = event.clientY - rect.top
      const unit = event.deltaMode === 1 ? 16 : event.deltaMode === 2 ? 100 : 1
      const current = viewRef.current
      // 只设置缩放目标，由主循环做指数缓动，锚点保持在指针位置
      const base = zoomTargetRef.current?.k ?? current.k
      const k = clamp(base * Math.exp(-event.deltaY * unit * 0.0015), MIN_ZOOM, MAX_ZOOM)
      zoomTargetRef.current = { k, ax: mx, ay: my }
      inertiaRef.current = null
      dirtyRef.current = true
      syncNowRef.current = true
    }
    element.addEventListener('wheel', onWheel, { passive: false })
    return () => element.removeEventListener('wheel', onWheel)
  }, [])

  const zoomBy = (factor: number) => {
    const { w, h } = sizeRef.current
    const base = zoomTargetRef.current?.k ?? viewRef.current.k
    const k = clamp(base * factor, MIN_ZOOM, MAX_ZOOM)
    zoomTargetRef.current = { k, ax: w / 2, ay: h / 2 }
    dirtyRef.current = true
    syncNowRef.current = true
  }

  const resetZoom = () => {
    const { w, h } = sizeRef.current
    zoomTargetRef.current = { k: 1, ax: w / 2, ay: h / 2 }
    dirtyRef.current = true
    syncNowRef.current = true
  }

  /* ---------- 平移 ---------- */
  const handleCanvasDown = (event: ReactPointerEvent<HTMLCanvasElement>) => {
    if (event.button !== 0 && event.button !== 1) return
    setMenu(null)
    inertiaRef.current = null
    panRef.current = {
      sx: event.clientX,
      sy: event.clientY,
      vx: viewRef.current.x,
      vy: viewRef.current.y,
      lastX: event.clientX,
      lastY: event.clientY,
      lastT: performance.now(),
      velX: 0,
      velY: 0,
    }
    event.currentTarget.setPointerCapture(event.pointerId)
  }

  const handleCanvasMove = (event: ReactPointerEvent<HTMLCanvasElement>) => {
    const pan = panRef.current
    if (!pan) return
    const now = performance.now()
    const dt = Math.max(1, now - pan.lastT)
    const dx = event.clientX - pan.lastX
    const dy = event.clientY - pan.lastY
    pan.lastX = event.clientX
    pan.lastY = event.clientY
    pan.lastT = now
    // 速度按「每 16ms 的像素」平滑，松手后用它做惯性滑行
    pan.velX = pan.velX * 0.7 + (dx / dt) * 16 * 0.3
    pan.velY = pan.velY * 0.7 + (dy / dt) * 16 * 0.3
    viewRef.current = {
      ...viewRef.current,
      x: pan.vx + (event.clientX - pan.sx),
      y: pan.vy + (event.clientY - pan.sy),
    }
    dirtyRef.current = true
    syncNowRef.current = true
  }

  const handleCanvasUp = () => {
    const pan = panRef.current
    panRef.current = null
    if (!pan) return
    const speed = Math.hypot(pan.velX, pan.velY)
    if (speed < 0.6) return
    const cap = 48
    const scale = speed > cap ? cap / speed : 1
    inertiaRef.current = { vx: pan.velX * scale, vy: pan.velY * scale }
    dirtyRef.current = true
    syncNowRef.current = true
  }

  /* ---------- 节点交互 ---------- */
  const activateNode = useCallback(
    (node: GraphNode) => {
      if (node.type === 'unresolved') {
        notify('该引用目标已失效，可在侧栏「失效引用」里重新指定或删除')
        return
      }
      if (node.kind === 'doc') onOpenDoc(node.docId)
      else if (node.nodeId) onOpenNode(node.docId, node.nodeId)
    },
    [notify, onOpenDoc, onOpenNode],
  )

  const handleNodePointerDown = (
    event: ReactPointerEvent<HTMLButtonElement>,
    node: GraphNode,
  ) => {
    if (event.button !== 0) return
    event.preventDefault()
    event.stopPropagation()
    setMenu(null)
    const startX = event.clientX
    const startY = event.clientY
    const k = viewRef.current.k
    const originX = node.x
    const originY = node.y
    const sim = simRef.current
    let dragging = false
    // 按下即小幅度加热，拖拽时进一步加速
    sim?.reheat(0.22, 0.22)

    const onMove = (nativeEvent: PointerEvent) => {
      const dx = nativeEvent.clientX - startX
      const dy = nativeEvent.clientY - startY
      if (!dragging && Math.hypot(dx, dy) < 4) return
      if (!dragging) {
        dragging = true
        sim?.reheat(0.45, 0.22)
      }
      // 只更新目标点，节点由仿真逐步追过去，产生跟手延迟
      node.fx = originX + dx / k
      node.fy = originY + dy / k
      dirtyRef.current = true
      syncNowRef.current = true
    }

    const onUp = () => {
      window.removeEventListener('pointermove', onMove)
      window.removeEventListener('pointerup', onUp)
      window.removeEventListener('pointercancel', onUp)
      // 无论点击还是拖拽，松手都要收回加热目标，避免一直抖
      if (sim) sim.alphaTarget = 0
      if (dragging) {
        // 松手取消钉住，让仿真自然冷却
        node.fx = null
        node.fy = null
        if (sim) {
          sim.freeNode(node.id)
          sim.reheat(Math.max(sim.alpha, 0.12))
        }
      } else {
        activateNode(node)
      }
      dirtyRef.current = true
    }

    window.addEventListener('pointermove', onMove)
    window.addEventListener('pointerup', onUp)
    window.addEventListener('pointercancel', onUp)
  }

  const openMenu = (event: ReactMouseEvent<HTMLButtonElement>, node: GraphNode) => {
    event.preventDefault()
    event.stopPropagation()
    const rect = containerRef.current?.getBoundingClientRect()
    if (!rect) return
    setMenu({
      nodeId: node.id,
      x: clamp(event.clientX - rect.left, 8, Math.max(8, rect.width - 208)),
      y: clamp(event.clientY - rect.top, 8, Math.max(8, rect.height - 190)),
    })
  }

  const menuNode = menu ? data.nodes.find((node) => node.id === menu.nodeId) ?? null : null

  useEffect(() => {
    if (menu && !data.nodes.some((node) => node.id === menu.nodeId)) setMenu(null)
  }, [data, menu])

  useEffect(() => {
    if (!menu) return
    const onDown = (event: PointerEvent) => {
      const target = event.target as HTMLElement | null
      if (target?.closest?.('.graph-menu')) return
      setMenu(null)
    }
    window.addEventListener('pointerdown', onDown, true)
    return () => window.removeEventListener('pointerdown', onDown, true)
  }, [menu])

  const centerOnNode = (node: GraphNode) => {
    setLocal((value) => ({ ...value, enabled: true, centerId: node.docId }))
    setMenu(null)
    pendingFitRef.current = true
    dirtyRef.current = true
  }

  const togglePin = () => {
    if (!menuNode) return
    if (pinnedRef.current.has(menuNode.id)) {
      pinnedRef.current.delete(menuNode.id)
      menuNode.fx = null
      menuNode.fy = null
      simRef.current?.reheat(0.25)
      notify('已取消固定')
    } else {
      pinnedRef.current.add(menuNode.id)
      menuNode.fx = menuNode.x
      menuNode.fy = menuNode.y
      notify('已固定节点位置')
    }
    setMenu(null)
    dirtyRef.current = true
  }

  const copyName = async () => {
    if (!menuNode) return
    try {
      await navigator.clipboard.writeText(menuNode.label)
      notify('已复制节点名称')
    } catch {
      notify('复制失败，请手动选择文字')
    }
    setMenu(null)
  }

  const renderHitNode = (node: GraphNode) => {
    const box = Math.max(26, nodeRadius(node) * 2 + 12)
    const height = box
    const current = node.kind === 'doc' && node.docId === currentDocId
    const cls =
      node.type === 'mindmap'
        ? 'is-map'
        : node.type === 'markdown'
          ? 'is-md'
          : node.type === 'node'
            ? 'is-node'
            : 'is-unresolved'
    return (
      <button
        key={node.id}
        type="button"
        ref={(element) => {
          if (element) nodeEls.current.set(node.id, element)
          else nodeEls.current.delete(node.id)
        }}
        className={`graph-node graph-hit-node ${cls}${current ? ' is-current' : ''}${
          hovered === node.id ? ' is-hovered' : ''
        }`}
        style={{ width: box, height, marginLeft: -box / 2, marginTop: -height / 2 }}
        data-node-id={node.id}
        data-node-type={node.type}
        aria-label={`${node.label}${node.subLabel ? ` · ${node.subLabel}` : ''}`}
        title={`${node.label}${node.subLabel ? ` · ${node.subLabel}` : ''}`}
        onPointerDown={(event) => handleNodePointerDown(event, node)}
        onPointerEnter={() => setHovered(node.id)}
        onPointerLeave={() => setHovered((value) => (value === node.id ? null : value))}
        onFocus={() => setHovered(node.id)}
        onBlur={() => setHovered((value) => (value === node.id ? null : value))}
        onContextMenu={(event) => openMenu(event, node)}
        onKeyDown={(event) => {
          if (event.key === 'Enter' || event.key === ' ') {
            event.preventDefault()
            activateNode(node)
          }
        }}
      />
    )
  }

  return (
    <div
      className="graph-view"
      ref={containerRef}
      data-node-count={data.nodes.length}
      data-edge-count={data.edges.length}
    >
      <canvas
        ref={canvasRef}
        className="graph-canvas"
        onPointerDown={handleCanvasDown}
        onPointerMove={handleCanvasMove}
        onPointerUp={handleCanvasUp}
        onPointerCancel={handleCanvasUp}
        onContextMenu={(event) => event.preventDefault()}
      />

      {/* 连线由 Canvas 绘制；这里保留同构的边索引，供测试与调试统计边数与类型 */}
      <svg className="graph-edge-layer" aria-hidden="true" focusable="false">
        {data.edges.map((edge) => (
          <line
            key={edge.id}
            className={`graph-edge${edge.type === 'entry' ? ' is-entry' : ''}${
              edge.type === 'contain' ? ' is-contain' : ''
            }${edge.missing ? ' is-missing' : ''}`}
          />
        ))}
      </svg>

      <div className="graph-hit-layer">{data.nodes.map(renderHitNode)}</div>

      {data.nodes.length === 0 ? (
        <div className="graph-empty">
          <p>没有符合条件的节点</p>
          <span>试试清空搜索、调整筛选条件，或至少保留一种节点类型。</span>
        </div>
      ) : null}

      <div className="graph-head">
        <button type="button" className="graph-back" onClick={onClose}>
          <ChevronLeftIcon size={15} />
          返回
        </button>
        <div className="graph-title">
          <strong>{local.enabled ? '局部图谱' : '关系图谱'}</strong>
          <span>
            {data.nodes.length} 个节点 · {linkCount} 条链接
            {data.isolatedCount ? ` · ${data.isolatedCount} 个孤立` : ''}
            {data.unresolvedCount ? ` · ${data.unresolvedCount} 个失效` : ''}
          </span>
        </div>
      </div>

      <div className="graph-toolbar">
        <button
          type="button"
          className={`graph-tool${searchOpen ? ' is-active' : ''}`}
          aria-pressed={searchOpen}
          title="搜索节点"
          onClick={toggleSearch}
        >
          <SearchIcon size={14} />
          <span>搜索</span>
        </button>
        <button
          type="button"
          className={`graph-tool${filterOpen ? ' is-active' : ''}`}
          aria-pressed={filterOpen}
          title="节点类型与颜色分组"
          onClick={toggleFilter}
        >
          <FilterIcon size={14} />
          <span>筛选</span>
        </button>
        <button
          type="button"
          className={`graph-tool${local.enabled ? ' is-active' : ''}`}
          aria-pressed={local.enabled}
          title={`局部图谱：以「${centerLabel}」为中心扩散 / 恢复全局`}
          onClick={toggleLocal}
        >
          <GraphIcon size={14} />
          <span>局部图谱</span>
        </button>
        {local.enabled ? (
          <label className="graph-jump" title="局部图谱扩散跳数">
            <select
              value={jumps}
              aria-label="局部图谱扩散跳数"
              onChange={(event) => setJumps(Number(event.target.value))}
            >
              {[1, 2, 3, 4, 5].map((value) => (
                <option key={value} value={value}>
                  {value} 跳
                </option>
              ))}
            </select>
          </label>
        ) : null}
        <button
          type="button"
          className={`graph-tool${animate ? ' is-active' : ''}`}
          aria-pressed={animate}
          title="按创建 / 修改时间依次点亮节点"
          onClick={toggleAnimate}
        >
          <ClockIcon size={14} />
          <span>时光动画</span>
        </button>
      </div>

      {searchOpen ? (
        <div className="graph-search-bar" role="search">
          <SearchIcon size={13} />
          <input
            ref={searchRef}
            type="text"
            value={filters.search}
            placeholder="搜索节点名称"
            spellCheck={false}
            aria-label="搜索节点名称"
            onChange={(event) => setFilters({ ...filters, search: event.target.value })}
          />
          {filters.search ? (
            <button
              type="button"
              className="graph-icon-btn"
              title="清空搜索"
              onClick={() => setFilters({ ...filters, search: '' })}
            >
              <CloseIcon size={12} />
            </button>
          ) : null}
          <button type="button" className="graph-icon-btn" title="关闭搜索" onClick={toggleSearch}>
            <CloseIcon size={12} />
          </button>
        </div>
      ) : null}

      {filterOpen ? (
        <GraphFilterPanel
          filters={filters}
          onChange={setFilters}
          onClose={() => setFilterOpen(false)}
        />
      ) : null}

      <div className="graph-legend">
        <span>
          <i className="legend-shape legend-map" />
          导图页面
        </span>
        <span>
          <i className="legend-shape legend-md" />
          文档页面
        </span>
        <span>
          <i className="legend-shape legend-node" />
          块
        </span>
        <span>
          <i className="legend-shape legend-unresolved" />
          失效引用
        </span>
        <span>
          <i className="legend-shape legend-isolated" />
          孤立
        </span>
        <span>
          <i className="legend-line" />
          引用
        </span>
        <span>
          <i className="legend-line is-entry" />
          入口
        </span>
        <span>
          <i className="legend-line is-contain" />
          文件结构
        </span>
      </div>

      <div className="graph-controls">
        <button type="button" title="缩小" onClick={() => zoomBy(1 / 1.2)}>
          <MinusIcon size={14} />
        </button>
        <button type="button" title="重置为 100%" onClick={resetZoom}>
          {Math.round(zoom * 100)}%
        </button>
        <button type="button" title="放大" onClick={() => zoomBy(1.2)}>
          <PlusIcon size={14} />
        </button>
        <span />
        <button type="button" title="适应画布" onClick={() => fitNow()}>
          <FitIcon size={14} />
        </button>
      </div>

      <p className="graph-hint">滚轮缩放 · 拖动空白平移 · 拖动节点固定 · 点击跳转 · 右键更多</p>

      {menuNode ? (
        <div
          className="graph-menu"
          style={{ left: menu?.x, top: menu?.y }}
          role="menu"
          aria-label={`${menuNode.label} 操作`}
        >
          <button
            type="button"
            role="menuitem"
            disabled={menuNode.type === 'unresolved'}
            onClick={() => {
              activateNode(menuNode)
              setMenu(null)
            }}
          >
            {menuNode.kind === 'doc' ? '打开文件' : '打开节点'}
          </button>
          <button type="button" role="menuitem" onClick={() => centerOnNode(menuNode)}>
            以此为中心查看
          </button>
          <button type="button" role="menuitem" onClick={togglePin}>
            {pinnedRef.current.has(menuNode.id) ? '取消固定' : '固定位置'}
          </button>
          <button type="button" role="menuitem" onClick={copyName}>
            复制名称
          </button>
          <p className="graph-menu-sub">{menuNode.subLabel ?? menuNode.type}</p>
        </div>
      ) : null}

      {notice ? (
        <div className="graph-toast" role="status">
          {notice}
        </div>
      ) : null}
    </div>
  )
}
