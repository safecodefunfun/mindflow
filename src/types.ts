/** 旧版图片节点的数据（仅用于迁移，新的图片插入在 Markdown 正文中） */
export interface NodeImage {
  /** 压缩后的内联 data URL（保存在浏览器本地） */
  src: string
  width: number
  height: number
  name?: string
}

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
  /** 节点关联的笔记页面：点击节点打开该页面，节点标题跟随页面标题 */
  noteId?: string
  /** 旧版图片节点的数据，迁移时写入正文并从块上移除 */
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
