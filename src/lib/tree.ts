import type { Block } from '../types'

let seed = 0
export const uid = () => `n${Date.now().toString(36)}${(seed++).toString(36)}${Math.random().toString(36).slice(2, 6)}`

export function createNode(text: string, children: Block[] = []): Block {
  return { id: uid(), text, collapsed: false, children }
}

export function findNode(node: Block, id: string): Block | null {
  if (node.id === id) return node
  for (const child of node.children) {
    const found = findNode(child, id)
    if (found) return found
  }
  return null
}

export function findParent(node: Block, id: string): Block | null {
  for (const child of node.children) {
    if (child.id === id) return node
    const found = findParent(child, id)
    if (found) return found
  }
  return null
}

export function updateNode(node: Block, id: string, patch: (n: Block) => Block): Block {
  if (node.id === id) return patch(node)
  let changed = false
  const children = node.children.map((child) => {
    const next = updateNode(child, id, patch)
    if (next !== child) changed = true
    return next
  })
  return changed ? { ...node, children } : node
}

export function insertChild(node: Block, parentId: string, child: Block, index?: number): Block {
  return updateNode(node, parentId, (parent) => {
    const children = [...parent.children]
    children.splice(index === undefined ? children.length : index, 0, child)
    return { ...parent, children }
  })
}

export function removeNode(node: Block, id: string): Block {
  let changed = false
  const children: Block[] = []
  for (const child of node.children) {
    if (child.id === id) {
      changed = true
      continue
    }
    const next = removeNode(child, id)
    if (next !== child) changed = true
    children.push(next)
  }
  return changed ? { ...node, children } : node
}

export function collectIds(node: Block, acc: string[] = []): string[] {
  acc.push(node.id)
  for (const child of node.children) collectIds(child, acc)
  return acc
}

export function updateText(node: Block, id: string, text: string): Block {
  return updateNode(node, id, (n) => ({ ...n, text }))
}

export function toggleCollapsed(node: Block, id: string): Block {
  return updateNode(node, id, (n) => ({ ...n, collapsed: !n.collapsed }))
}

/** 设置或移除块正文，空内容时移除字段 */
export function updateBody(node: Block, id: string, body: string | undefined): Block {
  return updateNode(node, id, (n) => {
    if (!body) {
      const next: Block = { ...n }
      delete next.body
      return next
    }
    return { ...n, body }
  })
}

/** 遍历整棵树（引用节点也作为叶子参与遍历） */
export function walkNodes(root: Block, visit: (node: Block) => void) {
  visit(root)
  for (const child of root.children) walkNodes(child, visit)
}

/** 返回从根到目标节点的标题路径（含目标）；找不到返回 null */
export function nodePath(root: Block, id: string, trail: string[] = []): string[] | null {
  const label = root.text.trim() || '空白节点'
  const nextTrail = [...trail, label]
  if (root.id === id) return nextTrail
  for (const child of root.children) {
    const path = nodePath(child, id, nextTrail)
    if (path) return path
  }
  return null
}

export function sampleRoot(): Block {
  return createNode('产品灵感地图', [
    createNode('捕捉想法', [
      createNode('双击节点即可重命名'),
      createNode('Tab 快速添加子节点'),
      createNode('Enter 添加同级节点'),
    ]),
    createNode('整理结构', [
      createNode('空格折叠 / 展开分支'),
      createNode('节点自动对齐，不会重叠'),
      createNode('新增节点自动排版'),
    ]),
    createNode('连接内容', [
      createNode('Alt+U 把节点变成引用'),
      createNode('Alt+I 新建文档页面'),
      createNode('关系图谱查看全部链接'),
    ]),
    createNode('键盘优先', [
      createNode('方向键在节点间移动'),
      createNode('⌘ / Ctrl + Z 撤销'),
    ]),
  ])
}
