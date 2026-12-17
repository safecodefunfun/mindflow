import { updateKbMeta } from './kb-meta'
import { deleteKbFile, uploadKbFile } from './kb-files'
import {
  chunkText,
  fallbackChunk,
  fetchUrlContent,
  kindOfFile,
  normalizeUrl,
  parseFile,
  titleFromUrl,
} from './kb-parse'
import {
  countSources,
  deleteSource,
  getSource,
  listSources,
  patchSource,
  putChunks,
  putSource,
} from './kb-store'
import type { KbSource, KbSourceKind } from './kb-types'

/** 上传的 Markdown 资料用文件名去掉扩展名作为标题 */
const fileTitleOf = (name: string) => name.replace(/\.(md|markdown)$/i, '').trim() || name

/** 解析队列 + 状态广播：资料状态变化时通知已打开的知识库视图 */

const listeners = new Map<string, Set<() => void>>()
const queue: string[] = []
let pumping = false

export function subscribeKbData(kbId: string, listener: () => void): () => void {
  const set = listeners.get(kbId) ?? new Set<() => void>()
  set.add(listener)
  listeners.set(kbId, set)
  return () => {
    set.delete(listener)
    if (!set.size) listeners.delete(kbId)
  }
}

function emit(kbId: string) {
  listeners.get(kbId)?.forEach((listener) => listener())
}

async function bumpMeta(kbId: string) {
  try {
    const count = await countSources(kbId)
    updateKbMeta(kbId, { sourceCount: count, updatedAt: Date.now() })
  } catch {
    // 统计失败不阻断导入
  }
}

function enqueue(sourceId: string) {
  if (!queue.includes(sourceId)) queue.push(sourceId)
  void pump()
}

async function pump() {
  if (pumping) return
  pumping = true
  try {
    while (queue.length) {
      const id = queue.shift() as string
      const source = await getSource(id)
      if (!source) continue
      if (source.status !== 'queued' && source.status !== 'parsing') continue
      await parseAndIndex(source)
    }
  } catch (error) {
    console.error('知识库解析队列异常', error)
  } finally {
    pumping = false
  }
}

async function parseAndIndex(source: KbSource): Promise<void> {
  await patchSource(source.id, { status: 'parsing', error: undefined })
  emit(source.kbId)
  try {
    let title = source.title
    let text = source.text ?? ''
    let imageDataUrl = source.imageDataUrl
    let warning = source.warning

    if (source.kind === 'url') {
      const content = await fetchUrlContent(source.url ?? '')
      title = content.title || title
      text = content.text
      warning = content.warning
    } else if (source.payload) {
      const parsed = await parseFile(source.payload, source.kind)
      text = parsed.text
      warning = parsed.warning ?? warning
    }

    const pieces = text.trim()
      ? chunkText(text)
      : [fallbackChunk(title, source.kind, warning)]
    await putChunks(
      source.id,
      pieces.map((piece, index) => ({
        id: `${source.id}:${index}`,
        kbId: source.kbId,
        sourceId: source.id,
        index,
        text: piece,
      })),
    )
    await patchSource(source.id, {
      status: 'done',
      title,
      text,
      imageDataUrl,
      warning,
      error: undefined,
      payload: undefined,
      parsedAt: Date.now(),
    })
  } catch (error) {
    const message =
      error instanceof Error ? error.message : '解析失败，请稍后重试'
    await patchSource(source.id, {
      status: 'failed',
      error: message.slice(0, 300),
    })
  } finally {
    await bumpMeta(source.kbId)
    emit(source.kbId)
  }
}

export interface AddSourceInput {
  kbId: string
  title: string
  text: string
  source: string
  kind?: KbSourceKind
  tags?: string[]
  origin?: { docId: string; nodeId: string }
}

export async function addTextSource(input: AddSourceInput): Promise<KbSource> {
  const now = Date.now()
  const source: KbSource = {
    id: `src${now.toString(36)}${Math.random().toString(36).slice(2, 7)}`,
    kbId: input.kbId,
    title: input.title.trim() || '未命名资料',
    kind: input.kind ?? 'text',
    source: input.source,
    tags: input.tags ?? [],
    createdAt: now,
    updatedAt: now,
    status: 'queued',
    text: input.text,
    origin: input.origin,
  }
  await putSource(source)
  await bumpMeta(input.kbId)
  emit(input.kbId)
  enqueue(source.id)
  return source
}

export async function addFiles(kbId: string, files: File[]): Promise<KbSource[]> {
  const created: KbSource[] = []
  const now = Date.now()
  for (const [index, file] of files.entries()) {
    const kind = kindOfFile(file)
    const source: KbSource = {
      id: `src${now.toString(36)}${index}${Math.random().toString(36).slice(2, 7)}`,
      kbId,
      title: fileTitleOf(file.name),
      kind,
      source: `本地文件 · ${file.name}`,
      tags: [],
      createdAt: now + index,
      updatedAt: now + index,
      status: 'queued',
      size: file.size,
      payload: file,
    }
    // 原文件先传到文件服务，预览时按 URL 展示；上传失败不阻断正文解析
    try {
      const remote = await uploadKbFile(file)
      source.fileKey = remote.key
    } catch (error) {
      source.warning =
        error instanceof Error ? `原文件未上传：${error.message}` : '原文件未上传'
    }
    await putSource(source)
    created.push(source)
    enqueue(source.id)
  }
  await bumpMeta(kbId)
  emit(kbId)
  return created
}

export async function addUrlSource(kbId: string, rawUrl: string): Promise<KbSource> {
  const url = normalizeUrl(rawUrl)
  const now = Date.now()
  const source: KbSource = {
    id: `src${now.toString(36)}${Math.random().toString(36).slice(2, 7)}`,
    kbId,
    title: titleFromUrl(url),
    kind: 'url',
    source: `网页 · ${url}`,
    tags: [],
    createdAt: now,
    updatedAt: now,
    status: 'queued',
    url,
  }
  await putSource(source)
  await bumpMeta(kbId)
  emit(kbId)
  enqueue(source.id)
  return source
}

/** 失败重试：保留原始文件 / 链接，重新进入队列 */
export async function retrySource(source: KbSource): Promise<void> {
  await patchSource(source.id, { status: 'queued', error: undefined, warning: undefined })
  emit(source.kbId)
  enqueue(source.id)
}

export async function removeSource(source: KbSource): Promise<void> {
  await deleteSource(source.id)
  if (source.fileKey) {
    try {
      await deleteKbFile(source.fileKey)
    } catch {
      // 远端清理失败不影响本地删除
    }
  }
  await bumpMeta(source.kbId)
  emit(source.kbId)
}

export async function setSourceTags(sourceId: string, tags: string[]): Promise<void> {
  const source = await getSource(sourceId)
  if (!source) return
  const next = [...new Set(tags.map((tag) => tag.trim()).filter(Boolean))].slice(0, 12)
  await patchSource(sourceId, { tags: next })
  await bumpMeta(source.kbId)
  emit(source.kbId)
}

export async function setSourceEntryDoc(sourceId: string, docId: string): Promise<void> {
  const source = await getSource(sourceId)
  if (!source) return
  await patchSource(sourceId, { entryDocId: docId })
  emit(source.kbId)
}

/** 打开知识库时恢复上次未完成的队列 */
export async function resumePending(kbId: string, onResume?: () => void): Promise<void> {
  const sources = await listSources(kbId)
  const pending = sources.filter(
    (source) => source.status === 'queued' || source.status === 'parsing',
  )
  if (!pending.length) return
  for (const source of pending) {
    if (source.status === 'parsing') {
      await patchSource(source.id, { status: 'queued' })
    }
    enqueue(source.id)
  }
  onResume?.()
}
