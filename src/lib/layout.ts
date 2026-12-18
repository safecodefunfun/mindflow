import type { Block } from '../types'

export const FONT_FAMILY =
  '-apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", sans-serif'

export const EDGE_COLORS = ['#a7a49c', '#b3b0a8', '#c0bdb5', '#9c988f', '#cfccc4']
export const edgeColorForDepth = (depth: number) =>
  EDGE_COLORS[Math.min(Math.max(depth - 1, 0), EDGE_COLORS.length - 1)]

const BORDER = 1
const MAX_LINES = 6
const BADGE_SPACE = 24
const NOTE_BADGE_SPACE = 20

export interface NodeSpec {
  font: number
  lineHeight: number
  weight: number
  padX: number
  padY: number
  minWidth: number
  maxWidth: number
  radius: number
}

/** 参考图：仅根节点为白色卡片，其余层级为纯文字节点，字号随层级递减 */
export const NODE_SPECS: NodeSpec[] = [
  { font: 18, lineHeight: 26, weight: 600, padX: 20, padY: 14, minWidth: 132, maxWidth: 380, radius: 10 },
  { font: 16, lineHeight: 24, weight: 500, padX: 10, padY: 6, minWidth: 44, maxWidth: 300, radius: 8 },
  { font: 14, lineHeight: 22, weight: 400, padX: 9, padY: 5, minWidth: 40, maxWidth: 280, radius: 8 },
  { font: 13, lineHeight: 20, weight: 400, padX: 8, padY: 4, minWidth: 36, maxWidth: 260, radius: 7 },
  { font: 12, lineHeight: 19, weight: 400, padX: 8, padY: 4, minWidth: 34, maxWidth: 240, radius: 7 },
]

export const specForDepth = (depth: number) => NODE_SPECS[Math.min(depth, NODE_SPECS.length - 1)]

/** 留白宽松：根节点后最大，向深层逐步收紧 */
const gapAfter = (depth: number) => (depth === 0 ? 92 : depth === 1 ? 62 : 50)
const siblingGap = (parentDepth: number) => (parentDepth === 0 ? 22 : parentDepth === 1 ? 14 : 11)

export interface LayoutNode {
  id: string
  node: Block
  depth: number
  x: number
  y: number
  w: number
  h: number
  spec: NodeSpec
  parentId: string | null
  color: string
  hiddenCount: number
  hasChildren: boolean
  index: number
  /** 图片缩略图尺寸（有图时） */
  imageBox?: { w: number; h: number }
  /** 图片下方标题区域高度，无标题为 0 */
  captionH: number
}

export interface LayoutEdge {
  from: LayoutNode
  to: LayoutNode
}

export interface LayoutResult {
  nodes: LayoutNode[]
  edges: LayoutEdge[]
  byId: Map<string, LayoutNode>
  bounds: { x: number; y: number; w: number; h: number }
}

let ctx: CanvasRenderingContext2D | null = null
function getCtx(): CanvasRenderingContext2D | null {
  if (ctx) return ctx
  if (typeof document === 'undefined') return null
  ctx = document.createElement('canvas').getContext('2d')
  return ctx
}

function measureTextWidth(text: string, font: string): number {
  const context = getCtx()
  if (!context) return text.length * 12
  context.font = font
  return context.measureText(text).width
}

function wrapLines(text: string, maxWidth: number, font: string): string[] {
  const context = getCtx()
  const lines: string[] = []
  let truncated = false

  const widthOf = (value: string) => {
    if (!context) return value.length * 12
    context.font = font
    return context.measureText(value).width
  }

  const pushLine = (line: string) => {
    if (lines.length >= MAX_LINES) {
      truncated = true
      return
    }
    lines.push(line)
  }

  const tokensOf = (line: string) => line.match(/[A-Za-z0-9_@#./:%+-]+|\s+|[\s\S]/g) ?? []

  for (const paragraph of text.split('\n')) {
    if (lines.length >= MAX_LINES) {
      truncated = true
      break
    }
    if (!paragraph.trim()) {
      pushLine(' ')
      continue
    }

    let current = ''
    for (const token of tokensOf(paragraph)) {
      if (/^\s+$/.test(token)) {
        if (current) current += ' '
        continue
      }
      const candidate = current + token
      if (!current || widthOf(candidate) <= maxWidth) {
        if (!current && widthOf(token) > maxWidth) {
          // 超长英文单词按字符拆分
          for (const char of Array.from(token)) {
            if (current && widthOf(current + char) > maxWidth) {
              pushLine(current)
              current = char
            } else {
              current += char
            }
          }
        } else {
          current = candidate
        }
      } else {
        pushLine(current)
        current = token
      }
    }
    if (current) pushLine(current)
  }

  if (truncated && lines.length) {
    lines[lines.length - 1] = `${lines[lines.length - 1].replace(/\s+$/, '').slice(0, -1)}…`
  }

  return lines.length ? lines : [' ']
}

export const CAPTION_GAP = 8

/** 各层级图片缩略图的最大显示尺寸 */
const IMAGE_LIMITS = [
  { w: 280, h: 220 },
  { w: 200, h: 160 },
  { w: 180, h: 150 },
  { w: 160, h: 140 },
  { w: 150, h: 130 },
]

interface MeasuredNode {
  w: number
  h: number
  imageBox?: { w: number; h: number }
  captionH: number
}

function measureByDepth(node: Block, depth: number, editingId?: string | null): MeasuredNode {
  const spec = specForDepth(depth)
  const font = `${spec.weight} ${spec.font}px ${FONT_FAMILY}`
  // 折叠徽标与关联笔记徽标都会占用右侧空间
  const badgeSpace =
    (node.collapsed && node.children.length ? BADGE_SPACE : 0) +
    (node.noteId ? NOTE_BADGE_SPACE : 0)

  if (node.image) {
    const limit = IMAGE_LIMITS[Math.min(depth, IMAGE_LIMITS.length - 1)]
    const fit = Math.min(limit.w / node.image.width, limit.h / node.image.height)
    // 小图允许适度放大，避免出现难以点击的迷你节点
    const upscale = Math.min(56 / node.image.width, 44 / node.image.height)
    const scale = Math.max(fit, upscale)
    const imageW = Math.max(2, Math.round(node.image.width * scale))
    const imageH = Math.max(2, Math.round(node.image.height * scale))

    const caption = node.text.trim()
    const editing = node.id === editingId
    const showCaption = Boolean(caption) || editing
    const captionProbe = caption || '标题'

    let width = Math.max(spec.minWidth, imageW + spec.padX * 2 + BORDER * 2 + badgeSpace)
    if (caption) {
      const singleLine = measureTextWidth(caption.replace(/\n/g, ' '), font)
      width = Math.max(
        width,
        Math.min(spec.maxWidth + badgeSpace, Math.ceil(singleLine) + spec.padX * 2 + BORDER * 2 + badgeSpace),
      )
    }
    if (editing) {
      width = Math.max(width, depth === 0 ? 200 : 150)
    }
    const contentWidth = Math.max(48, width - spec.padX * 2 - BORDER * 2 - badgeSpace)
    const captionLines = showCaption ? wrapLines(captionProbe, contentWidth, font) : []
    const captionH = showCaption ? Math.max(spec.lineHeight, captionLines.length * spec.lineHeight) : 0
    const height = spec.padY * 2 + imageH + (showCaption ? CAPTION_GAP + captionH : 0) + BORDER * 2

    return { w: width, h: height, imageBox: { w: imageW, h: imageH }, captionH }
  }

  // 空节点会保留并显示占位文字，测量时同样按占位文字计算宽度
  const placeholder = depth === 0 ? '中心主题' : '空白节点'
  const text = node.text.trim() ? node.text : placeholder
  const singleLineWidth = measureTextWidth(text.replace(/\n/g, ' '), font)
  const width = Math.min(
    spec.maxWidth + badgeSpace,
    Math.max(spec.minWidth, Math.ceil(singleLineWidth) + spec.padX * 2 + BORDER * 2 + badgeSpace),
  )
  const contentWidth = Math.max(48, width - spec.padX * 2 - BORDER * 2 - badgeSpace)
  const lines = wrapLines(text, contentWidth, font)
  const height = Math.max(
    spec.lineHeight + spec.padY * 2 + BORDER * 2,
    lines.length * spec.lineHeight + spec.padY * 2 + BORDER * 2,
  )
  return { w: width, h: height, captionH: 0 }
}

export function computeLayout(root: Block, editingId?: string | null): LayoutResult {
  const nodes: LayoutNode[] = []
  const byId = new Map<string, LayoutNode>()
  const sizes = new Map<string, MeasuredNode>()

  const size = (node: Block, depth: number) => {
    const key = `${depth}:${node.id}:${node.id === editingId ? 'edit' : ''}`
    let cached = sizes.get(key)
    if (!cached) {
      cached = measureByDepth(node, depth, editingId)
      sizes.set(key, cached)
    }
    return cached
  }

  const blockHeights = new Map<string, number>()
  const blockHeight = (node: Block, depth: number): number => {
    const cached = blockHeights.get(node.id)
    if (cached !== undefined) return cached
    const own = size(node, depth).h
    let result = own
    if (!node.collapsed && node.children.length) {
      const total = node.children.reduce(
        (sum, child, index) => sum + blockHeight(child, depth + 1) + (index ? siblingGap(depth) : 0),
        0,
      )
      result = Math.max(own, total)
    }
    blockHeights.set(node.id, result)
    return result
  }

  const childrenBlockHeight = (node: Block, depth: number) =>
    node.children.reduce(
      (sum, child, index) => sum + blockHeight(child, depth + 1) + (index ? siblingGap(depth) : 0),
      0,
    )

  const place = (
    node: Block,
    depth: number,
    left: number,
    top: number,
    parentId: string | null,
    index: number,
  ) => {
    const measured = size(node, depth)
    const { w, h } = measured
    const block = blockHeight(node, depth)
    // 固定布局：节点位置完全由层级与兄弟顺序决定，不保留任何手动位移；
    // 坐标取整，避免半像素定位导致文字发虚
    const x = Math.round(left)
    const y = Math.round(top + block / 2 - h / 2)
    const layoutNode: LayoutNode = {
      id: node.id,
      node,
      depth,
      x,
      y,
      w,
      h,
      spec: specForDepth(depth),
      parentId,
      color: edgeColorForDepth(depth),
      hiddenCount: node.collapsed ? node.children.length : 0,
      hasChildren: node.children.length > 0,
      index,
      imageBox: measured.imageBox,
      captionH: measured.captionH,
    }
    nodes.push(layoutNode)
    byId.set(node.id, layoutNode)

    if (!node.collapsed && node.children.length) {
      // 子节点紧跟父节点宽度排布，形成紧凑、自然的缩进
      const childLeft = left + w + gapAfter(depth)
      let cursor = top + (block - childrenBlockHeight(node, depth)) / 2
      node.children.forEach((child, childIndex) => {
        place(child, depth + 1, childLeft, cursor, node.id, childIndex)
        cursor += blockHeight(child, depth + 1) + siblingGap(depth)
      })
    }
  }

  place(root, 0, 0, 0, null, 0)

  const edges: LayoutEdge[] = []
  for (const node of nodes) {
    if (!node.parentId) continue
    const parent = byId.get(node.parentId)
    if (parent) edges.push({ from: parent, to: node })
  }

  let minX = Infinity
  let minY = Infinity
  let maxX = -Infinity
  let maxY = -Infinity
  for (const node of nodes) {
    minX = Math.min(minX, node.x)
    minY = Math.min(minY, node.y)
    maxX = Math.max(maxX, node.x + node.w)
    maxY = Math.max(maxY, node.y + node.h)
  }

  return {
    nodes,
    edges,
    byId,
    bounds: { x: minX, y: minY, w: maxX - minX, h: maxY - minY },
  }
}
