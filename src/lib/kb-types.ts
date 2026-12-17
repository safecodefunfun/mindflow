/** 知识库：元数据保存在 localStorage，正文 / 片段 / 会话保存在 IndexedDB */

export type KbSourceKind = 'text' | 'md' | 'txt' | 'pdf' | 'docx' | 'image' | 'url'

export type KbSourceStatus = 'queued' | 'parsing' | 'done' | 'failed'

/** 知识库元信息（体量很小，与文件树一起持久化） */
export interface KbMeta {
  id: string
  name: string
  description: string
  createdAt: number
  updatedAt: number
  /** 资料条目数，随导入 / 删除更新 */
  sourceCount: number
}

/** 一条资料：文件正文或图片数据放在 IndexedDB 里 */
export interface KbSource {
  id: string
  kbId: string
  title: string
  kind: KbSourceKind
  /** 来源说明：文件名 / 网页域名 / 「粘贴文本」/ 「画布节点」 */
  source: string
  tags: string[]
  createdAt: number
  updatedAt: number
  status: KbSourceStatus
  /** 失败原因 / 抓取警告 */
  error?: string
  warning?: string
  /** 解析出的正文（网页、PDF、docx 都归一到这里） */
  text?: string
  /** 原文件在文件服务中的 key，预览按 URL 读取 */
  fileKey?: string
  /** 图片资料的原图（data URL，旧数据兼容） */
  imageDataUrl?: string
  /** 网页链接 */
  url?: string
  /** 原始文件大小 */
  size?: number
  /** 待解析的原始文件，解析完成后可从记录中移除 */
  payload?: Blob
  /** 插入导图时复用的 Markdown 摘录文档 id */
  entryDocId?: string
  /** 从画布节点加入时的来源位置 */
  origin?: { docId: string; nodeId: string }
  parsedAt?: number
}

/** 检索片段 */
export interface KbChunk {
  id: string
  kbId: string
  sourceId: string
  index: number
  text: string
}

/** 回答中的引用 */
export interface KbCitation {
  n: number
  kbId: string
  kbName: string
  sourceId: string
  sourceTitle: string
  chunkId: string
  snippet: string
}

export interface KbMessage {
  id: string
  kbId: string
  role: 'user' | 'assistant'
  content: string
  createdAt: number
  citations?: KbCitation[]
  /** 提问时选择的检索范围，重新生成时复用 */
  scope?: string[]
  /** 该条回答对应的问题（assistant 消息用于「重新生成」） */
  question?: string
  failed?: boolean
}
