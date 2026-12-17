import type { GraphEdge, GraphNode } from './graph'
import { nodeRadius } from './graph'

/** 力导向参数（换算后的真实力，单位为 d3-force 语义） */
export interface ForceSettings {
  /** 向心力（0-1） */
  centerStrength: number
  /** 排斥力（many-body 强度，正值表示斥力） */
  repelStrength: number
  /** 弹簧强度（0-1） */
  linkStrength: number
  /** 弹簧自然长度（px） */
  linkDistance: number
  /** 速度衰减（0.5-0.97，越接近 1 滑行越久） */
  friction: number
}

export const ALPHA_MIN = 0.001
/** 冷却节奏：约 200 步收敛（配合降频 tick，手感更「重」一些） */
export const ALPHA_DECAY = 1 - Math.pow(ALPHA_MIN, 1 / 200)

/** 拖动时节点追向指针的缓动系数：小于 1 表示有惯性、跟手变慢 */
const DRAG_EASE = 0.22
/** 单帧速度上限：压低后加速更慢，像有质量 */
const MAX_SPEED = 32
/** 未冷却时的随机扰动幅度，让收敛过程不那么「丝滑」 */
const WOBBLE = 0.8

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value))

/**
 * 对数缓动：滑块 0-1 映射为 0-1 的力。
 * 采用报告里的 Gne 形式 `1 - ln(o(1-t)+t)/ln(o)`（o = 0.01）：
 * 低区间变化敏感、高区间趋缓，避免滑块一拖动就把图压扁。
 */
export function logEase(t: number, o = 0.01): number {
  const x = clamp(t, 0, 0.9999)
  return clamp(1 - Math.log(o * (1 - x) + x) / Math.log(o), 0, 1)
}

/** 排斥力滑块映射：滑块值三次方（报告中的 r³） */
export function cubeEase(t: number): number {
  const x = clamp(t, 0, 1)
  return x * x * x
}

/** 设置面板里的滑块状态（0-100 便于展示） */
export interface ForceControls {
  center: number
  repel: number
  link: number
  distance: number
  damping: number
}

export const DEFAULT_CONTROLS: ForceControls = {
  center: 26,
  repel: 78,
  link: 60,
  distance: 220,
  damping: 88,
}

/** 滑块 → 真实力：中心 / 链接用对数缓动，排斥用三次方 */
export function controlsToSettings(controls: ForceControls): ForceSettings {
  return {
    centerStrength: 0.2 * logEase(controls.center / 100),
    repelStrength: 120 * cubeEase(controls.repel / 100),
    linkStrength: logEase(controls.link / 100),
    linkDistance: clamp(controls.distance, 40, 400),
    friction: 0.5 + clamp(controls.damping / 100, 0, 1) * 0.42,
  }
}

interface SimLink {
  edge: GraphEdge
  source: GraphNode
  target: GraphNode
}

/** 简化版 d3-force：中心力 + many-body 排斥 + 弹簧 + 碰撞，支持钉住与 alpha 冷却 */
export class ForceSimulation {
  nodes: GraphNode[] = []
  private links: SimLink[] = []
  /** 被用户拖动过的孤立节点：不再强制回到环形，允许自由摆放 */
  private free = new Set<string>()
  alpha = 1
  alphaTarget = 0
  settings: ForceSettings
  center: { x: number; y: number }

  constructor(settings: ForceSettings, center: { x: number; y: number }) {
    this.settings = { ...settings }
    this.center = { ...center }
  }

  setSettings(settings: ForceSettings) {
    this.settings = { ...settings }
  }

  setCenter(center: { x: number; y: number }) {
    this.center = { ...center }
  }

  setData(nodes: GraphNode[], edges: GraphEdge[]) {
    this.nodes = nodes
    const byId = new Map(nodes.map((node) => [node.id, node]))
    this.links = []
    for (const edge of edges) {
      const source = byId.get(edge.source)
      const target = byId.get(edge.target)
      if (source && target) this.links.push({ edge, source, target })
    }
    this.alpha = 1
    this.alphaTarget = 0
  }

  /** 拖拽开始 / 参数变化后重新加热仿真 */
  reheat(alpha = 0.5, target = 0) {
    this.alpha = Math.max(this.alpha, alpha)
    this.alphaTarget = target
  }

  pin(id: string) {
    const node = this.nodes.find((item) => item.id === id)
    if (!node) return
    node.fx = node.x
    node.fy = node.y
  }

  release(id: string) {
    const node = this.nodes.find((item) => item.id === id)
    if (!node) return
    node.fx = null
    node.fy = null
  }

  /** 拖拽结束后解除环形约束，让节点停在用户放置的位置 */
  freeNode(id: string) {
    this.free.add(id)
  }

  isPinned(id: string) {
    const node = this.nodes.find((item) => item.id === id)
    return Boolean(node && node.fx != null)
  }

  /** 推进一帧；返回 false 表示已经冷却到静止 */
  tick(): boolean {
    const { nodes, links, settings } = this
    if (!nodes.length) return false

    this.alpha += (this.alphaTarget - this.alpha) * ALPHA_DECAY
    if (this.alpha < ALPHA_MIN && this.alphaTarget < ALPHA_MIN) {
      this.alpha = ALPHA_MIN
      return false
    }
    const alpha = this.alpha

    /* 弹簧：链接力 = 强度 × alpha × 与自然长度的差 */
    for (const link of links) {
      const { source, target } = link
      let dx = target.x - source.x
      let dy = target.y - source.y
      let dist = Math.hypot(dx, dy)
      if (dist < 0.001) {
        dx = (hashJitter(source.id).x - hashJitter(target.id).x) || 0.1
        dy = (hashJitter(source.id).y - hashJitter(target.id).y) || 0.1
        dist = Math.hypot(dx, dy) || 0.001
      }
      // 连接数越多的一侧越「重」，位移更少（d3 的 bias 思路）；
      // 局部图谱用 forceWeight 按跳数衰减，越靠外的节点越容易被拉动
      const sourceWeight = source.forceWeight ?? source.weight
      const targetWeight = target.forceWeight ?? target.weight
      const total = sourceWeight + targetWeight + 2
      const biasSource = (targetWeight + 1) / total
      const biasTarget = (sourceWeight + 1) / total
      const delta = ((dist - settings.linkDistance) / dist) * settings.linkStrength * alpha
      source.vx += dx * delta * biasSource
      source.vy += dy * delta * biasSource
      target.vx -= dx * delta * biasTarget
      target.vy -= dy * delta * biasTarget
    }

    /* 排斥力 + 碰撞：O(n²)，几百节点规模下单帧仍在预算内 */
    for (let i = 0; i < nodes.length; i += 1) {
      const a = nodes[i]
      const ra = nodeRadius(a)
      for (let j = i + 1; j < nodes.length; j += 1) {
        const b = nodes[j]
        let dx = a.x - b.x
        let dy = a.y - b.y
        let dist2 = dx * dx + dy * dy
        if (dist2 < 1) {
          const jitter = hashJitter(a.id + b.id)
          dx = jitter.x || 0.4
          dy = jitter.y || 0.4
          dist2 = dx * dx + dy * dy
        }
        const weight = (settings.repelStrength * alpha) / dist2
        a.vx += dx * weight
        a.vy += dy * weight
        b.vx -= dx * weight
        b.vy -= dy * weight

        const minDist =
          ra +
          nodeRadius(b) +
          (a.kind === 'doc' || b.kind === 'doc' ? 120 : a.isolated || b.isolated ? 34 : 16)
        if (dist2 < minDist * minDist) {
          const dist = Math.sqrt(dist2) || 0.001
          const push = ((minDist - dist) / dist) * 0.35 * alpha
          a.vx += dx * push
          a.vy += dy * push
          b.vx -= dx * push
          b.vy -= dy * push
        }
      }
    }

    /* 中心力 + 速度积分 */
    const cx = this.center.x
    const cy = this.center.y
    // 孤立节点按环形分布：用一个软约束把它们稳定在椭圆环上，避免挤在中心
    const isolated = nodes.filter((node) => node.isolated)
    const ringRadius = isolated.length
      ? Math.sqrt((isolated.length * 30000) / Math.PI)
      : 0
    for (const node of nodes) {
      if (node.fx != null) {
        // 钉住 / 拖动：不瞬移，按压住的坐标慢慢追过去，产生延迟与重量感
        node.x += (node.fx - node.x) * DRAG_EASE
        node.y += ((node.fy ?? node.y) - node.y) * DRAG_EASE
        node.vx = 0
        node.vy = 0
        continue
      }
      if (node.isolated && isolated.length > 1 && !this.free.has(node.id)) {
        // 椭圆环（横向更宽），给横向标签留出空间；约束放软，避免看起来像圆规画的
        const dx = node.x - cx
        const dy = (node.y - cy) / 0.72
        const distance = Math.hypot(dx, dy) || 1
        const pull = (ringRadius - distance) * 0.012
        node.vx += (dx / distance) * pull
        node.vy += (dy / distance) * pull * 0.72
      } else {
        node.vx += (cx - node.x) * settings.centerStrength * alpha
        node.vy += (cy - node.y) * settings.centerStrength * alpha
      }
      node.vx *= settings.friction
      node.vy *= settings.friction
      // 收敛阶段加入微小随机扰动，避免轨迹过于光滑
      if (alpha > 0.06) {
        node.vx += (Math.random() - 0.5) * WOBBLE
        node.vy += (Math.random() - 0.5) * WOBBLE
      }
      // 限制单帧速度，避免初始重叠时爆开
      const speed = Math.hypot(node.vx, node.vy)
      if (speed > MAX_SPEED) {
        node.vx = (node.vx / speed) * MAX_SPEED
        node.vy = (node.vy / speed) * MAX_SPEED
      }
      node.x += node.vx
      node.y += node.vy
    }

    return true
  }
}

/** 稳定哈希 → 抖动向量（±18px），保证同一节点每次初始位置一致 */
export function hashJitter(key: string): { x: number; y: number } {
  let hash = 2166136261
  for (let i = 0; i < key.length; i += 1) {
    hash ^= key.charCodeAt(i)
    hash = Math.imul(hash, 16777619)
  }
  const a = ((hash >>> 0) % 1000) / 1000
  const b = ((hash >>> 10) % 1000) / 1000
  return { x: (a - 0.5) * 36, y: (b - 0.5) * 36 }
}

/**
 * 初始布点：
 * 1. 已有关联节点位置的，放在关联节点质心 + 抖动；
 * 2. 没有任何关联的节点按「每节点 60×60 px²」的面积均匀环形分布。
 */
export function seedPositions(
  nodes: GraphNode[],
  edges: GraphEdge[],
  known: Map<string, { x: number; y: number }>,
  center: { x: number; y: number },
) {
  const adjacency = new Map<string, Set<string>>()
  for (const edge of edges) {
    if (!adjacency.has(edge.source)) adjacency.set(edge.source, new Set())
    if (!adjacency.has(edge.target)) adjacency.set(edge.target, new Set())
    adjacency.get(edge.source)?.add(edge.target)
    adjacency.get(edge.target)?.add(edge.source)
  }

  for (const node of nodes) {
    const position = known.get(node.id)
    if (position) {
      node.x = position.x
      node.y = position.y
    }
  }

  const pending = nodes.filter((node) => !known.has(node.id))
  const ring: GraphNode[] = []
  for (const node of pending) {
    const neighbors = adjacency.get(node.id)
    const points = Array.from(neighbors ?? [])
      .map((id) => known.get(id))
      .filter((point): point is { x: number; y: number } => Boolean(point))
    if (points.length) {
      // 关联节点已经落位：放在它们的质心附近
      const jitter = hashJitter(node.id)
      node.x = points.reduce((sum, point) => sum + point.x, 0) / points.length + jitter.x
      node.y = points.reduce((sum, point) => sum + point.y, 0) / points.length + jitter.y
      known.set(node.id, { x: node.x, y: node.y })
      continue
    }
    if (neighbors && neighbors.size) {
      // 有关联但都还没落位：先从画布中心附近起步，交给力仿真展开
      const jitter = hashJitter(node.id)
      node.x = center.x + jitter.x
      node.y = center.y + jitter.y
      known.set(node.id, { x: node.x, y: node.y })
      continue
    }
    ring.push(node)
  }

  const area = Math.max(1, ring.length) * 120 * 80
  const radius = Math.sqrt(area / Math.PI)
  ring.forEach((node, index) => {
    const hash = hashJitter(node.id)
    // 角度与半径都带稳定抖动：避免孤立节点排成一个过于规则的圆环
    const angleJitter = (hash.x / 36) * (Math.PI / Math.max(6, ring.length))
    const angle = (index / Math.max(1, ring.length)) * Math.PI * 2 - Math.PI / 2 + angleJitter
    const radial = 0.82 + ((hash.y + 18) / 36) * 0.36
    node.x = center.x + Math.cos(angle) * radius * radial + hash.x * 0.4
    node.y = center.y + Math.sin(angle) * radius * radial + hash.y * 0.4
    known.set(node.id, { x: node.x, y: node.y })
  })
}
