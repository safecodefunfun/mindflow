import type { Library } from '../types'
import { collectBrokenLinks, collectLinkEdges, describeRef, findDoc, titleOfDoc } from './library'
import { walkNodes } from './tree'

/** 图谱节点类型：导图页面 / 文档页面 / 块 / 失效引用目标 */
export type GraphNodeType = 'mindmap' | 'markdown' | 'node' | 'unresolved'

export interface GraphNode {
  id: string
  kind: 'doc' | 'node' | 'unresolved'
  /** 文件类型（doc 节点有效） */
  docKind?: 'mindmap' | 'markdown'
  docId: string
  nodeId?: string
  label: string
  /** 副标题：悬停与右键菜单里展示身份信息 */
  subLabel?: string
  type: GraphNodeType
  /** 结构连线 + 链接关系的总数 */
  degree: number
  /** 仅链接关系数量，决定节点大小（与 Obsidian 一致） */
  weight: number
  /** 力仿真里的权重：局部图谱按 30/hop 衰减，让中心节点更「重」 */
  forceWeight?: number
  isolated: boolean
  /** 创建 / 修改时间，用于时光动画 */
  time: number
  /** 局部图谱中距离中心的跳数（0 为中心） */
  hop?: number

  /* ---------- 力仿真运行状态 ---------- */
  x: number
  y: number
  vx: number
  vy: number
  /** 拖拽时钉住的位置 */
  fx: number | null
  fy: number | null
}

export interface GraphEdge {
  id: string
  source: string
  target: string
  /** contain 表示文件到自身内容的结构关系，其余为链接关系 */
  type: 'ref' | 'entry' | 'contain'
  missing: boolean
}

export interface GraphData {
  nodes: GraphNode[]
  edges: GraphEdge[]
  connectedCount: number
  isolatedCount: number
  unresolvedCount: number
}

export const docNodeId = (docId: string) => `doc:${docId}`
export const mindNodeId = (docId: string, nodeId: string) => `node:${docId}:${nodeId}`

const emptyNode = (
  base: Pick<GraphNode, 'id' | 'kind' | 'docId' | 'label' | 'type' | 'time'> &
    Partial<Pick<GraphNode, 'docKind' | 'nodeId' | 'subLabel'>>,
): GraphNode => ({
  ...base,
  degree: 0,
  weight: 0,
  isolated: true,
  x: 0,
  y: 0,
  vx: 0,
  vy: 0,
  fx: null,
  fy: null,
})

/** 失效引用的展示名称：入口节点沿用自身标题，引用节点给出目标摘要 */
function unresolvedLabel(edge: {
  type: 'ref' | 'entry'
  toNodeId?: string
  fromLabel: string
}): string {
  if (edge.type === 'entry') {
    const name = edge.fromLabel.trim()
    return name && name !== '入口页面' ? name : '失效入口'
  }
  if (edge.toNodeId) return `块 #${edge.toNodeId.slice(-4)}`
  return '已删除的页面'
}

export interface BuildGraphOptions {
  /** 是否把没有链接的块也当成节点；默认 false，只保留页面与参与链接的块 */
  includeAllBlocks?: boolean
}

/** 汇总库内全部文档、节点与链接关系（失效目标作为 unresolved 节点保留） */
export function buildGraph(lib: Library, options: BuildGraphOptions = {}): GraphData {
  const includeAllBlocks = options.includeAllBlocks ?? false
  const nodes: GraphNode[] = []
  const byId = new Map<string, GraphNode>()

  const add = (node: GraphNode) => {
    if (byId.has(node.id)) return
    byId.set(node.id, node)
    nodes.push(node)
  }

  const linkEdges = collectLinkEdges(lib)
  // 参与链接的块：只有它们默认出现在图谱里，避免每个块都变成一个噪点
  const linkedBlocks = new Set<string>()
  for (const edge of linkEdges) linkedBlocks.add(mindNodeId(edge.fromDocId, edge.fromNodeId))

  for (const doc of lib.docs) {
    add(
      emptyNode({
        id: docNodeId(doc.id),
        kind: 'doc',
        docKind: doc.view === 'document' ? 'markdown' : 'mindmap',
        docId: doc.id,
        label: titleOfDoc(doc),
        subLabel: doc.view === 'document' ? '文档页面' : '导图页面',
        type: doc.view === 'document' ? 'markdown' : 'mindmap',
        time: doc.updatedAt,
      }),
    )
    walkNodes(doc.root, (node) => {
      const nodeKey = mindNodeId(doc.id, node.id)
      if (!includeAllBlocks && !linkedBlocks.has(nodeKey)) return
      const label = node.ref
        ? describeRef(lib, node.ref).label
        : node.text.trim() || (node.entry ? '入口节点' : '空白节点')
      add(
        emptyNode({
          id: nodeKey,
          kind: 'node',
          docId: doc.id,
          nodeId: node.id,
          label,
          subLabel: `${titleOfDoc(doc)} · 块`,
          type: 'node',
          time: doc.updatedAt,
        }),
      )
    })
  }

  // 失效目标的补充信息（原因、目标摘要）按来源边索引
  const brokenById = new Map(collectBrokenLinks(lib).map((item) => [item.id, item]))
  const edges: GraphEdge[] = []

  for (const edge of linkEdges) {
    const source = mindNodeId(edge.fromDocId, edge.fromNodeId)
    if (!byId.has(source)) continue

    let target: string
    if (edge.missing) {
      // 断链：目标不存在时生成 unresolved 节点，同一个失效目标只保留一个
      target = edge.toNodeId
        ? `unresolved:${edge.toDocId}:${edge.toNodeId}`
        : `unresolved:${edge.toDocId}`
      if (!byId.has(target)) {
        const broken = brokenById.get(edge.id)
        const fromDoc = findDoc(lib, edge.fromDocId)
        add(
          emptyNode({
            id: target,
            kind: 'unresolved',
            docId: edge.toDocId,
            nodeId: edge.toNodeId,
            label: unresolvedLabel(edge),
            subLabel: broken?.reason ?? '目标已失效',
            type: 'unresolved',
            time: fromDoc?.updatedAt ?? 0,
          }),
        )
      }
    } else {
      target =
        edge.toKind === 'node' && edge.toNodeId
          ? mindNodeId(edge.toDocId, edge.toNodeId)
          : docNodeId(edge.toDocId)
      if (!byId.has(target)) continue
    }
    edges.push({ id: edge.id, source, target, type: edge.type, missing: edge.missing })
  }

  // 页面与根块 / 有链接的块之间的结构关系：
  // 让页面靠近自己的内容，避免只有块有链接时页面被当作孤立
  for (const doc of lib.docs) {
    const source = docNodeId(doc.id)
    if (!byId.has(source)) continue
    const targets = new Set<string>([mindNodeId(doc.id, doc.root.id)])
    const prefix = `node:${doc.id}:`
    for (const edge of edges) {
      if (edge.source.startsWith(prefix)) targets.add(edge.source)
    }
    for (const target of targets) {
      if (!byId.has(target)) continue
      edges.push({ id: `contain:${target}`, source, target, type: 'contain', missing: false })
    }
  }

  return finalizeGraph(nodes, edges)
}

/** 重新计算度数与孤立标记，并生成统计信息 */
export function finalizeGraph(nodes: GraphNode[], edges: GraphEdge[]): GraphData {
  const byId = new Map(nodes.map((node) => [node.id, node]))
  for (const node of nodes) {
    node.degree = 0
    node.weight = 0
  }
  const kept: GraphEdge[] = []
  for (const edge of edges) {
    const source = byId.get(edge.source)
    const target = byId.get(edge.target)
    if (!source || !target || source === target) continue
    kept.push(edge)
    source.degree += 1
    target.degree += 1
    if (edge.type !== 'contain') {
      source.weight += 1
      target.weight += 1
    }
  }
  for (const node of nodes) node.isolated = node.degree === 0
  return {
    nodes,
    edges: kept,
    connectedCount: nodes.filter((node) => !node.isolated).length,
    isolatedCount: nodes.filter((node) => node.isolated).length,
    unresolvedCount: nodes.filter((node) => node.type === 'unresolved').length,
  }
}

/* ---------- 过滤 / 分组 ---------- */

export interface ColorGroup {
  id: string
  query: string
  color: string
}

export interface GraphFilters {
  showIsolated: boolean
  hideUnresolved: boolean
  types: Record<GraphNodeType, boolean>
  search: string
  groups: ColorGroup[]
}

export const DEFAULT_FILTERS: GraphFilters = {
  showIsolated: true,
  hideUnresolved: false,
  types: { mindmap: true, markdown: true, node: true, unresolved: true },
  search: '',
  groups: [],
}

/** 节点是否命中搜索关键词（用于高亮：文件名、节点标题） */
export function nodeMatches(node: GraphNode, search: string): boolean {
  const query = search.trim().toLowerCase()
  if (!query) return false
  return node.label.toLowerCase().includes(query)
}

/** 节点命中的颜色分组（先匹配先生效） */
export function groupColorOf(node: GraphNode, groups: ColorGroup[]): string | null {
  const label = node.label.toLowerCase()
  for (const group of groups) {
    const query = group.query.trim().toLowerCase()
    if (query && label.includes(query)) return group.color
  }
  return null
}

/** 应用显示开关、类型筛选与搜索过滤（搜索保留命中节点及其一跳邻居，命中项高亮） */
export function applyFilters(data: GraphData, filters: GraphFilters): GraphData {
  const query = filters.search.trim().toLowerCase()
  let keep: Set<string> | null = null
  if (query) {
    const matched = new Set(
      data.nodes.filter((node) => node.label.toLowerCase().includes(query)).map((node) => node.id),
    )
    keep = new Set(matched)
    for (const edge of data.edges) {
      if (matched.has(edge.source)) keep.add(edge.target)
      if (matched.has(edge.target)) keep.add(edge.source)
    }
  }

  const nodes = data.nodes
    .filter((node) => {
      if (node.type === 'unresolved' && filters.hideUnresolved) return false
      if (!filters.types[node.type]) return false
      if (node.isolated && !filters.showIsolated) return false
      if (keep && !keep.has(node.id)) return false
      return true
    })
    .map((node) => ({ ...node }))
  const ids = new Set(nodes.map((node) => node.id))
  const edges = data.edges.filter((edge) => ids.has(edge.source) && ids.has(edge.target))
  return finalizeGraph(nodes, edges)
}

/* ---------- 局部图谱 ---------- */

export interface LocalGraphOptions {
  /** 扩散跳数 1-5 */
  jumps: number
  /** 前向链接（沿出边扩散） */
  forelinks: boolean
  /** 后向链接（沿入边扩散） */
  backlinks: boolean
  /** 邻居之间的互联 */
  interlinks: boolean
}

export const DEFAULT_LOCAL_OPTIONS: LocalGraphOptions = {
  jumps: 2,
  forelinks: true,
  backlinks: true,
  interlinks: true,
}

/** 显示参数：连线、箭头与标签 */
export interface GraphDisplay {
  arrows: boolean
  lineWidth: number
  opacity: number
  labels: boolean
}

export const DEFAULT_DISPLAY: GraphDisplay = {
  arrows: true,
  lineWidth: 1,
  opacity: 0.9,
  labels: true,
}

/** 局部图谱状态：是否启用、中心文件与扩散选项 */
export interface GraphLocalState {
  enabled: boolean
  centerId: string | null
  options: LocalGraphOptions
}

export const DEFAULT_LOCAL_STATE: GraphLocalState = {
  enabled: false,
  centerId: null,
  options: DEFAULT_LOCAL_OPTIONS,
}

/**
 * 以某个文件为中心截取局部图谱：按跳数做 BFS，权重按 30/hop 衰减。
 * 前后向链接分别控制沿出边 / 入边扩散，interlinks 决定是否保留邻居之间的额外连线。
 */
export function localGraph(
  data: GraphData,
  centerDocId: string,
  options: LocalGraphOptions,
): GraphData {
  const centerId = docNodeId(centerDocId)
  if (!data.nodes.some((node) => node.id === centerId)) return data

  const hop = new Map<string, number>([[centerId, 0]])
  const traversed = new Set<string>()
  let frontier: string[] = [centerId]

  for (let depth = 1; depth <= Math.max(1, Math.min(5, options.jumps)); depth += 1) {
    if (!frontier.length) break
    const visited = new Set(frontier)
    const next: string[] = []
    for (const edge of data.edges) {
      if (options.forelinks && visited.has(edge.source) && !hop.has(edge.target)) {
        hop.set(edge.target, depth)
        traversed.add(edge.id)
        next.push(edge.target)
      }
      if (options.backlinks && visited.has(edge.target) && !hop.has(edge.source)) {
        hop.set(edge.source, depth)
        traversed.add(edge.id)
        next.push(edge.source)
      }
    }
    frontier = next
  }

  if (!hop.size) return data
  const nodes = data.nodes
    .filter((node) => hop.has(node.id))
    .map((node) => {
      const depth = hop.get(node.id) ?? 0
      // 30/hop 的跳数衰减：中心最重，越往外越轻
      return { ...node, hop: depth, forceWeight: 30 / (depth + 1) }
    })
  const ids = new Set(nodes.map((node) => node.id))
  const edges = data.edges.filter((edge) => {
    if (!ids.has(edge.source) || !ids.has(edge.target)) return false
    return options.interlinks || traversed.has(edge.id) || edge.source === centerId || edge.target === centerId
  })
  return finalizeGraph(nodes, edges)
}

/* ---------- 工具函数 ---------- */

/** 点击图谱节点后需要打开的文档 / 节点 */
export function graphNodeTarget(node: GraphNode): { docId: string; nodeId?: string } {
  return { docId: node.docId, nodeId: node.nodeId }
}

const clampRadius = (value: number, min: number, max: number) =>
  Math.min(max, Math.max(min, value))

/** 节点半径随连接数增长：普通节点更小，文件 / 失效目标更醒目 */
export function nodeRadius(node: GraphNode): number {
  if (node.type === 'node') return clampRadius(Math.sqrt(node.weight + 1) * 1.9, 4.5, 14)
  return clampRadius(Math.sqrt(node.weight + 1) * 3, 8, 30)
}

/** 供测试或调试：当前文档在库中的标题 */
export function graphLabel(lib: Library, docId: string) {
  const doc = findDoc(lib, docId)
  return doc ? titleOfDoc(doc) : ''
}
