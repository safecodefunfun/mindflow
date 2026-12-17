import { listChunks, listSources } from './kb-store'
import type { KbChunk, KbSource, KbSourceKind } from './kb-types'

/** 本地检索：BM25（中文按二元词组，英文按单词） */

const STOPWORDS = new Set([
  'the', 'and', 'for', 'with', 'that', 'this', 'from', 'are', 'was', 'have', 'has',
  '的', '了', '是', '在', '和', '与', '及', '或', '也', '就', '都', '而', '吗',
  '呢', '啊', '我', '你', '他', '她', '它', '这', '那', '有', '不', '很', '会',
])

export function tokenize(text: string): string[] {
  const lower = text.toLowerCase()
  const result: string[] = []
  const latin = lower.match(/[a-z0-9_]+/g) ?? []
  for (const word of latin) {
    if (word.length >= 2 && !STOPWORDS.has(word)) result.push(word)
  }
  const cjkRuns = lower.match(/[\u4e00-\u9fff]+/g) ?? []
  for (const run of cjkRuns) {
    if (run.length === 1) {
      result.push(run)
      continue
    }
    for (let index = 0; index < run.length - 1; index += 1) {
      const bigram = run.slice(index, index + 2)
      if (!STOPWORDS.has(bigram)) result.push(bigram)
    }
  }
  return result
}

export interface SearchableChunk {
  chunk: KbChunk
  source: KbSource
}

export interface KbHit extends SearchableChunk {
  score: number
  snippet: string
}

interface CorpusDoc extends SearchableChunk {
  /** 词 -> 出现次数 */
  tf: Map<string, number>
  length: number
}

interface Corpus {
  docs: CorpusDoc[]
  df: Map<string, number>
  avgLength: number
}

function buildCorpus(items: SearchableChunk[]): Corpus {
  const df = new Map<string, number>()
  let totalLength = 0
  const docs = items.map((item) => {
    const tokens = tokenize(`${item.source.title}\n${item.chunk.text}`)
    const tf = new Map<string, number>()
    for (const token of tokens) tf.set(token, (tf.get(token) ?? 0) + 1)
    for (const token of tf.keys()) df.set(token, (df.get(token) ?? 0) + 1)
    totalLength += tokens.length
    return { ...item, tf, length: tokens.length }
  })
  return { docs, df, avgLength: docs.length ? totalLength / docs.length : 0 }
}

function rank(corpus: Corpus, query: string): { doc: CorpusDoc; score: number }[] {
  const terms = [...new Set(tokenize(query))]
  if (!terms.length) return []
  const total = corpus.docs.length
  const k1 = 1.2
  const b = 0.75
  return corpus.docs
    .map((doc) => {
      let score = 0
      for (const term of terms) {
        const tf = doc.tf.get(term) ?? 0
        if (!tf) continue
        const df = corpus.df.get(term) ?? 0
        const idf = Math.log(1 + (total - df + 0.5) / (df + 0.5))
        const norm = 1 - b + (b * doc.length) / (corpus.avgLength || 1)
        score += idf * ((tf * (k1 + 1)) / (tf + k1 * norm))
      }
      return { doc, score }
    })
    .filter((item) => item.score > 0)
    .sort((a, b2) => b2.score - a.score)
}

/** 截取命中片段，尽量把关键词放在中间 */
export function makeSnippet(text: string, query: string, pad = 70): string {
  const value = text.replace(/\s+/g, ' ').trim()
  const terms = [...new Set([query.trim(), ...tokenize(query)])]
    .filter((term) => term.length > 1)
    .sort((a, b) => b.length - a.length)
  const lower = value.toLowerCase()
  let index = -1
  for (const term of terms) {
    const found = lower.indexOf(term.toLowerCase())
    if (found >= 0 && (index < 0 || found < index)) index = found
  }
  if (index < 0) return value.slice(0, pad * 2) + (value.length > pad * 2 ? '…' : '')
  const start = Math.max(0, index - pad)
  const end = Math.min(value.length, index + pad + 40)
  return `${start > 0 ? '…' : ''}${value.slice(start, end)}${end < value.length ? '…' : ''}`
}

export interface KbScopeRef {
  id: string
  name: string
}

/** 跨知识库检索，供 AI 问答挑选上下文 */
export async function searchForChat(
  scopes: KbScopeRef[],
  query: string,
  limit = 8,
): Promise<(KbHit & { kbName: string })[]> {
  const hits: (KbHit & { kbName: string })[] = []
  for (const scope of scopes) {
    const [chunks, sources] = await Promise.all([listChunks(scope.id), listSources(scope.id)])
    const sourceMap = new Map(sources.map((source) => [source.id, source]))
    const items: SearchableChunk[] = chunks
      .map((chunk) => {
        const source = sourceMap.get(chunk.sourceId)
        return source ? { chunk, source } : null
      })
      .filter((item): item is SearchableChunk => Boolean(item))
    if (!items.length) continue
    const corpus = buildCorpus(items)
    for (const { doc, score } of rank(corpus, query).slice(0, limit)) {
      hits.push({
        ...doc,
        score,
        snippet: makeSnippet(doc.chunk.text, query),
        kbName: scope.name,
      })
    }
  }
  return hits.sort((a, b) => b.score - a.score).slice(0, limit)
}

export type SourceTypeFilter = 'all' | KbSourceKind

export interface SourceSearchResult {
  source: KbSource
  snippet: string
  score: number
}

/** 资料库全文检索：按类型 / 标签过滤，跨片段命中 */
export async function searchSources(
  kbId: string,
  query: string,
  type: SourceTypeFilter,
  tag: string | null,
): Promise<SourceSearchResult[]> {
  const [sources, chunks] = await Promise.all([listSources(kbId), listChunks(kbId)])
  const allowed = sources.filter(
    (source) =>
      (type === 'all' || source.kind === type) &&
      (!tag || source.tags.includes(tag)),
  )
  const allowedIds = new Set(allowed.map((source) => source.id))
  const items: SearchableChunk[] = chunks
    .filter((chunk) => allowedIds.has(chunk.sourceId))
    .map((chunk) => {
      const source = allowed.find((item) => item.id === chunk.sourceId) as KbSource
      return { chunk, source }
    })
  const trimmed = query.trim()
  if (!trimmed) {
    return allowed.map((source) => ({
      source,
      score: 0,
      snippet: makeSnippet(source.text ?? source.warning ?? source.source, '', 80),
    }))
  }

  const corpus = buildCorpus(items)
  const best = new Map<string, { score: number; snippet: string }>()
  for (const { doc, score } of rank(corpus, trimmed)) {
    const current = best.get(doc.source.id)
    if (!current || score > current.score) {
      best.set(doc.source.id, { score, snippet: makeSnippet(doc.chunk.text, trimmed) })
    }
  }
  const lower = trimmed.toLowerCase()
  const results: SourceSearchResult[] = []
  for (const source of allowed) {
    const titleHit = source.title.toLowerCase().includes(lower)
    const chunkHit = best.get(source.id)
    if (!titleHit && !chunkHit) continue
    results.push({
      source,
      score: (chunkHit?.score ?? 0) + (titleHit ? 1 : 0),
      snippet:
        chunkHit?.snippet ??
        makeSnippet(source.text ?? source.warning ?? source.source, trimmed),
    })
  }
  return results.sort((a, b) => b.score - a.score || b.source.createdAt - a.source.createdAt)
}

/** 资料中出现的所有标签 */
export function collectTags(sources: KbSource[]): string[] {
  const set = new Set<string>()
  for (const source of sources) for (const tag of source.tags) set.add(tag)
  return [...set].sort((a, b) => a.localeCompare(b, 'zh'))
}
