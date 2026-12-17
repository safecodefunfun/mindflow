/** 旧版图片节点的数据（仅用于迁移，新的图片插入在 Markdown 正文中） */
export interface NodeImage {
  /** 压缩后的内联 data URL（保存在浏览器本地） */
  src: string
  width: number
  height: number
  name?: string
}

/** 页面引用：把整篇页面作为块挂进当前树 */
export interface DocRef {
  kind: 'doc'
  docId: string
}

/** 块引用：引用某个页面里的一块 */
export interface NodeRef {
  kind: 'node'
  docId: string
  nodeId: string
}

export type Ref = DocRef | NodeRef

/**
 * 块：页面的最小内容单位。
 * - text 是块标题（导图里显示在节点上）
 * - body 是块正文（原节点笔记 / 文档页面的正文）
 */
export interface Block {
  id: string
  text: string
  collapsed: boolean
  children: Block[]
  /** 块正文（Markdown 源码） */
  body?: string
  /** 引用块：只保存引用目标，文本/内容实时取自目标；引用块为叶子 */
  ref?: Ref
  /** 入口块：指向另一个页面，点击打开该页面 */
  entry?: string
  /** 旧版图片节点数据，迁移时写入正文并从块上移除 */
  image?: NodeImage
}

/** 侧栏文件夹（只影响文件组织，不属于内容） */
export interface Folder {
  id: string
  name: string
  parentId: string | null
  createdAt: number
}

/** 页面默认视图：导图 / 文档 */
export type PageView = 'map' | 'document'

/**
 * 页面：库中唯一的内容实体。
 * 思维导图和 Markdown 文档不再是两种文件，而是同一个页面的两种视图；
 * 文档页面的正文保存在根块的 body 里。
 */
export interface Page {
  id: string
  title: string
  /** 默认打开的视图 */
  view: PageView
  root: Block
  /** 所属文件夹；null 表示根级 */
  folderId?: string | null
  /** 最近一次打开时间，用于「最近打开」 */
  lastOpenedAt?: number
  updatedAt: number
}

/** 库：页面 + 文件夹（docs 为历史字段名，含义已经统一为页面） */
export interface Library {
  version: 4
  docs: Page[]
  /** 文件夹层级；旧数据没有该字段时按空数组补齐 */
  folders: Folder[]
  currentDocId: string
  updatedAt: number
}

export interface Point {
  x: number
  y: number
}

export interface View {
  x: number
  y: number
  k: number
}
