import { uid } from './tree'
import type { KbMeta } from './kb-types'
import { markSyncDirty, muteSyncDirty } from './sync-events'

/** 知识库元数据：体积很小，放 localStorage；正文 / 片段在 IndexedDB */
export const KB_META_KEY = 'mindflow.kb.v1'

let cache: KbMeta[] | null = null
const listeners = new Set<() => void>()

function normalize(input: unknown): KbMeta[] {
  if (!Array.isArray(input)) return []
  const seen = new Set<string>()
  const result: KbMeta[] = []
  for (const item of input) {
    const value = item as KbMeta | null
    if (!value || typeof value.id !== 'string' || !value.id || seen.has(value.id)) continue
    seen.add(value.id)
    result.push({
      id: value.id,
      name: typeof value.name === 'string' && value.name.trim() ? value.name.trim() : '未命名知识库',
      description: typeof value.description === 'string' ? value.description : '',
      ...(typeof value.cover === 'string' && value.cover ? { cover: value.cover } : {}),
      createdAt: typeof value.createdAt === 'number' ? value.createdAt : Date.now(),
      updatedAt: typeof value.updatedAt === 'number' ? value.updatedAt : Date.now(),
      sourceCount: typeof value.sourceCount === 'number' ? value.sourceCount : 0,
    })
  }
  return result
}

export function getKbMetas(): KbMeta[] {
  if (cache) return cache
  try {
    const raw = localStorage.getItem(KB_META_KEY)
    if (raw) {
      const parsed = JSON.parse(raw) as { kbs?: unknown }
      cache = normalize(parsed?.kbs)
      return cache
    }
  } catch {
    // 损坏时按空列表处理
  }
  cache = []
  return cache
}

function persist(next: KbMeta[]) {
  cache = next
  try {
    localStorage.setItem(KB_META_KEY, JSON.stringify({ kbs: next }))
  } catch {
    // 写入失败不影响当前会话
  }
  listeners.forEach((listener) => listener())
  markSyncDirty()
}

/** 同步用：整体替换知识库元信息；应用远端数据期间不触发脏事件 */
export async function replaceKbMetas(metas: KbMeta[]): Promise<void> {
  await muteSyncDirty(async () => {
    persist(normalize(metas))
  })
}

export function subscribeKbMetas(listener: () => void): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export function findKbMeta(id: string | null | undefined): KbMeta | null {
  if (!id) return null
  return getKbMetas().find((kb) => kb.id === id) ?? null
}

export function uniqueKbName(base: string, exceptId?: string): string {
  const used = new Set(
    getKbMetas()
      .filter((kb) => kb.id !== exceptId)
      .map((kb) => kb.name),
  )
  const value = base.trim() || '新建知识库'
  if (!used.has(value)) return value
  let index = 2
  while (used.has(`${value} ${index}`)) index += 1
  return `${value} ${index}`
}

export function createKbMeta(name: string, description = '', cover?: string): KbMeta {
  const now = Date.now()
  const meta: KbMeta = {
    id: `kb${now.toString(36)}${Math.random().toString(36).slice(2, 7)}`,
    name: uniqueKbName(name),
    description,
    ...(cover ? { cover } : {}),
    createdAt: now,
    updatedAt: now,
    sourceCount: 0,
  }
  persist([...getKbMetas(), meta])
  return meta
}

export function updateKbMeta(id: string, patch: Partial<Omit<KbMeta, 'id'>>): KbMeta | null {
  let updated: KbMeta | null = null
  const next = getKbMetas().map((kb) => {
    if (kb.id !== id) return kb
    updated = { ...kb, ...patch, updatedAt: patch.updatedAt ?? Date.now() }
    return updated
  })
  if (updated) persist(next)
  return updated
}

export function renameKbMeta(id: string, name: string): KbMeta | null {
  const value = name.trim()
  if (!value) return null
  return updateKbMeta(id, { name: uniqueKbName(value, id) })
}

export function deleteKbMeta(id: string): void {
  persist(getKbMetas().filter((kb) => kb.id !== id))
}

/** 生成不与现有 id 冲突的短 id（导入 / 测试数据用） */
export const kbUid = (prefix = 'kb') => `${prefix}-${uid()}`
