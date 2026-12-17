import type { Page } from '../types'
import { walkNodes } from './tree'
import { makeSnippet, tokenize } from './kb-search'

/** 笔记（思维导图 / Markdown 文档）里的检索命中 */
export interface NoteHit {
  docId: string
  docTitle: string
  /** 导图节点 id；Markdown 段落没有节点 */
  nodeId?: string
  /** 导图节点文字，用于引用标题 */
  nodeLabel?: string
  text: string
  snippet: string
  score: number
}

interface NoteChunk {
  docId: string
  docTitle: string
  nodeId?: string
  nodeLabel?: string
  text: string
}

/** Markdown：按空行拆段，过长的段落再按长度切开，避免单段太大 */
function markdownChunks(doc: Page): NoteChunk[] {
  if (doc.view !== 'document') return []
  const paragraphs = (doc.root.body ?? '').split(/\n{2,}/)
  const chunks: NoteChunk[] = []
  for (const raw of paragraphs) {
    const text = raw.trim()
    if (!text) continue
    if (text.length <= 600) {
      chunks.push({ docId: doc.id, docTitle: doc.title, text })
      continue
    }
    for (let start = 0; start < text.length; start += 500) {
      chunks.push({ docId: doc.id, docTitle: doc.title, text: text.slice(start, start + 600) })
    }
  }
  return chunks
}

/** 思维导图：每个节点的文字 + 笔记各自成段，方便定位到具体节点 */
function mindmapChunks(doc: Page): NoteChunk[] {
  if (doc.view !== 'map') return []
  const chunks: NoteChunk[] = []
  walkNodes(doc.root, (node) => {
    const label = node.text.trim()
    const note = node.body?.trim() ?? ''
    if (!label && !note) return
    chunks.push({
      docId: doc.id,
      docTitle: doc.title,
      nodeId: node.id,
      nodeLabel: label || '空白节点',
      text: [label, note].filter(Boolean).join('\n'),
    })
  })
  return chunks
}

/**
 * 在笔记里做轻量 BM25 检索（复用知识库的分词与摘要工具）。
 * 数据量是本地几十到几百篇，直接线性算分即可。
 */
export function searchNotes(docs: Page[], query: string, limit = 6): NoteHit[] {
  const terms = [...new Set(tokenize(query))]
  if (!terms.length) return []

  const chunks: NoteChunk[] = []
  for (const doc of docs) {
    if (doc.view === 'document') chunks.push(...markdownChunks(doc))
    else chunks.push(...mindmapChunks(doc))
  }
  if (!chunks.length) return []

  const tokenCounts = chunks.map((chunk) => {
    const tokens = tokenize(`${chunk.docTitle}\n${chunk.nodeLabel ?? ''}\n${chunk.text}`)
    const tf = new Map<string, number>()
    for (const token of tokens) tf.set(token, (tf.get(token) ?? 0) + 1)
    return { tf, length: tokens.length }
  })

  const df = new Map<string, number>()
  for (const { tf } of tokenCounts) {
    for (const token of tf.keys()) df.set(token, (df.get(token) ?? 0) + 1)
  }
  const total = chunks.length
  const avgLength =
    tokenCounts.reduce((sum, item) => sum + item.length, 0) / Math.max(1, tokenCounts.length)
  const lowerQuery = query.trim().toLowerCase()

  const hits: NoteHit[] = []
  chunks.forEach((chunk, index) => {
    const { tf, length } = tokenCounts[index]
    let score = 0
    for (const term of terms) {
      const count = tf.get(term) ?? 0
      if (!count) continue
      const idf = Math.log(1 + (total - (df.get(term) ?? 0) + 0.5) / ((df.get(term) ?? 0) + 0.5))
      const norm = 1.2 + (length / (avgLength || 1)) * 0.75
      score += idf * ((count * 2.2) / (count + norm))
    }
    if (!score) return
    // 标题 / 节点文字命中额外加权，优先给出「这个节点就是答案」的结果
    if (lowerQuery && chunk.docTitle.toLowerCase().includes(lowerQuery)) score += 1.6
    if (lowerQuery && chunk.nodeLabel?.toLowerCase().includes(lowerQuery)) score += 1.1
    hits.push({
      docId: chunk.docId,
      docTitle: chunk.docTitle,
      nodeId: chunk.nodeId,
      nodeLabel: chunk.nodeLabel,
      text: chunk.text,
      snippet: makeSnippet(chunk.text, query, 90),
      score,
    })
  })

  return hits.sort((a, b) => b.score - a.score).slice(0, limit)
}
