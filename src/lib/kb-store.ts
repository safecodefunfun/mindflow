import type { KbChunk, KbMessage, KbSource } from './kb-types'
import { markSyncDirty, muteSyncDirty } from './sync-events'

/** 知识库正文存储：IndexedDB，避免占用 localStorage 的库文件配额 */
const DB_NAME = 'mindflow.kb.v1'
const DB_VERSION = 3
const SOURCES = 'sources'
const CHUNKS = 'chunks'
const MESSAGES = 'messages'
/** 旧版本用来暂存原始文件的表，现已改为云端文件服务 */
const LEGACY_BLOBS = 'sourceBlobs'

let dbPromise: Promise<IDBDatabase> | null = null

function openDb(): Promise<IDBDatabase> {
  if (dbPromise) return dbPromise
  dbPromise = new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      reject(new Error('当前浏览器不支持 IndexedDB'))
      return
    }
    const request = indexedDB.open(DB_NAME, DB_VERSION)
    request.onupgradeneeded = () => {
      const db = request.result
      if (db.objectStoreNames.contains(LEGACY_BLOBS)) {
        db.deleteObjectStore(LEGACY_BLOBS)
      }
      if (!db.objectStoreNames.contains(SOURCES)) {
        const store = db.createObjectStore(SOURCES, { keyPath: 'id' })
        store.createIndex('kbId', 'kbId', { unique: false })
      }
      if (!db.objectStoreNames.contains(CHUNKS)) {
        const store = db.createObjectStore(CHUNKS, { keyPath: 'id' })
        store.createIndex('kbId', 'kbId', { unique: false })
        store.createIndex('sourceId', 'sourceId', { unique: false })
      }
      if (!db.objectStoreNames.contains(MESSAGES)) {
        const store = db.createObjectStore(MESSAGES, { keyPath: 'id' })
        store.createIndex('kbId', 'kbId', { unique: false })
      }
    }
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error ?? new Error('打开知识库数据库失败'))
    request.onblocked = () => reject(new Error('知识库数据库被其他页面占用'))
  })
  return dbPromise
}

function requestResult<T>(request: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error ?? new Error('IndexedDB 操作失败'))
  })
}

function transactionDone(tx: IDBTransaction): Promise<void> {
  return new Promise((resolve, reject) => {
    tx.oncomplete = () => resolve()
    tx.onerror = () => reject(tx.error ?? new Error('IndexedDB 事务失败'))
    tx.onabort = () => reject(tx.error ?? new Error('IndexedDB 事务被中断'))
  })
}

async function keysBySource(sourceId: string): Promise<IDBValidKey[]> {
  const db = await openDb()
  const tx = db.transaction(CHUNKS, 'readonly')
  return requestResult(tx.objectStore(CHUNKS).index('sourceId').getAllKeys(sourceId))
}

async function keysByKb(storeName: string, kbId: string): Promise<IDBValidKey[]> {
  const db = await openDb()
  const tx = db.transaction(storeName, 'readonly')
  return requestResult(tx.objectStore(storeName).index('kbId').getAllKeys(kbId))
}

export async function putSource(source: KbSource): Promise<void> {
  const db = await openDb()
  const tx = db.transaction(SOURCES, 'readwrite')
  tx.objectStore(SOURCES).put(source)
  await transactionDone(tx)
  markSyncDirty()
}

export async function patchSource(
  id: string,
  patch: Partial<KbSource>,
): Promise<KbSource | null> {
  const current = await getSource(id)
  if (!current) return null
  const next = { ...current, ...patch, updatedAt: Date.now() }
  await putSource(next)
  return next
}

export async function getSource(id: string): Promise<KbSource | null> {
  const db = await openDb()
  const tx = db.transaction(SOURCES, 'readonly')
  return (await requestResult(tx.objectStore(SOURCES).get(id))) ?? null
}

export async function listSources(kbId: string): Promise<KbSource[]> {
  const db = await openDb()
  const tx = db.transaction(SOURCES, 'readonly')
  const result = await requestResult(tx.objectStore(SOURCES).index('kbId').getAll(kbId))
  return result.sort((a, b) => b.createdAt - a.createdAt)
}

export async function countSources(kbId: string): Promise<number> {
  const db = await openDb()
  const tx = db.transaction(SOURCES, 'readonly')
  return requestResult(tx.objectStore(SOURCES).index('kbId').count(kbId))
}

export async function deleteSource(id: string): Promise<void> {
  const chunkKeys = await keysBySource(id)
  const db = await openDb()
  const tx = db.transaction([SOURCES, CHUNKS], 'readwrite')
  tx.objectStore(SOURCES).delete(id)
  const chunkStore = tx.objectStore(CHUNKS)
  for (const key of chunkKeys) chunkStore.delete(key)
  await transactionDone(tx)
  markSyncDirty()
}

export async function putChunks(sourceId: string, chunks: KbChunk[]): Promise<void> {
  const oldKeys = await keysBySource(sourceId)
  const db = await openDb()
  const tx = db.transaction(CHUNKS, 'readwrite')
  const store = tx.objectStore(CHUNKS)
  for (const key of oldKeys) store.delete(key)
  for (const chunk of chunks) store.put(chunk)
  await transactionDone(tx)
  markSyncDirty()
}

export async function deleteChunksOfSource(sourceId: string): Promise<void> {
  const keys = await keysBySource(sourceId)
  const db = await openDb()
  const tx = db.transaction(CHUNKS, 'readwrite')
  const store = tx.objectStore(CHUNKS)
  for (const key of keys) store.delete(key)
  await transactionDone(tx)
  markSyncDirty()
}

export async function listChunks(kbId: string): Promise<KbChunk[]> {
  const db = await openDb()
  const tx = db.transaction(CHUNKS, 'readonly')
  const result = await requestResult(tx.objectStore(CHUNKS).index('kbId').getAll(kbId))
  return result.sort((a, b) => a.index - b.index)
}

export async function countChunks(kbId: string): Promise<number> {
  const db = await openDb()
  const tx = db.transaction(CHUNKS, 'readonly')
  return requestResult(tx.objectStore(CHUNKS).index('kbId').count(kbId))
}

export async function deleteKbData(kbId: string): Promise<void> {
  const sourceKeys = await keysByKb(SOURCES, kbId)
  const chunkKeys = await keysByKb(CHUNKS, kbId)
  const messageKeys = await keysByKb(MESSAGES, kbId)
  const db = await openDb()
  const tx = db.transaction([SOURCES, CHUNKS, MESSAGES], 'readwrite')
  const sources = tx.objectStore(SOURCES)
  const chunks = tx.objectStore(CHUNKS)
  const messages = tx.objectStore(MESSAGES)
  for (const key of sourceKeys) sources.delete(key)
  for (const key of chunkKeys) chunks.delete(key)
  for (const key of messageKeys) messages.delete(key)
  await transactionDone(tx)
  markSyncDirty()
}

export async function listMessages(kbId: string): Promise<KbMessage[]> {
  const db = await openDb()
  const tx = db.transaction(MESSAGES, 'readonly')
  const result = await requestResult(tx.objectStore(MESSAGES).index('kbId').getAll(kbId))
  return result.sort((a, b) => a.createdAt - b.createdAt)
}

export async function putMessage(message: KbMessage): Promise<void> {
  const db = await openDb()
  const tx = db.transaction(MESSAGES, 'readwrite')
  tx.objectStore(MESSAGES).put(message)
  await transactionDone(tx)
  markSyncDirty()
}

export async function deleteMessage(id: string): Promise<void> {
  const db = await openDb()
  const tx = db.transaction(MESSAGES, 'readwrite')
  tx.objectStore(MESSAGES).delete(id)
  await transactionDone(tx)
  markSyncDirty()
}

export async function clearMessages(kbId: string): Promise<void> {
  const keys = await keysByKb(MESSAGES, kbId)
  const db = await openDb()
  const tx = db.transaction(MESSAGES, 'readwrite')
  const store = tx.objectStore(MESSAGES)
  for (const key of keys) store.delete(key)
  await transactionDone(tx)
  markSyncDirty()
}

/* ---------------------------------------------------------------- 服务器同步 */

export interface KbSnapshotData {
  sources: KbSource[]
  chunks: KbChunk[]
  messages: KbMessage[]
}

/** 同步用：读取全部知识库数据（调用方按知识库元信息过滤孤儿记录） */
export async function exportAllKbData(): Promise<KbSnapshotData> {
  const db = await openDb()
  const tx = db.transaction([SOURCES, CHUNKS, MESSAGES], 'readonly')
  const [sources, chunks, messages] = await Promise.all([
    requestResult(tx.objectStore(SOURCES).getAll() as IDBRequest<KbSource[]>),
    requestResult(tx.objectStore(CHUNKS).getAll() as IDBRequest<KbChunk[]>),
    requestResult(tx.objectStore(MESSAGES).getAll() as IDBRequest<KbMessage[]>),
  ])
  return { sources, chunks, messages }
}

/** 同步用：用合并结果整体替换知识库数据，写入期间不触发脏事件 */
export async function replaceAllKbData(data: KbSnapshotData): Promise<void> {
  await muteSyncDirty(async () => {
    const db = await openDb()
    const tx = db.transaction([SOURCES, CHUNKS, MESSAGES], 'readwrite')
    const sources = tx.objectStore(SOURCES)
    const chunks = tx.objectStore(CHUNKS)
    const messages = tx.objectStore(MESSAGES)
    sources.clear()
    chunks.clear()
    messages.clear()
    for (const source of data.sources) sources.put(source)
    for (const chunk of data.chunks) chunks.put(chunk)
    for (const message of data.messages) messages.put(message)
    await transactionDone(tx)
  })
}
