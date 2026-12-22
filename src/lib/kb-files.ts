/**
 * 文件服务客户端：上传 / 删除 / 拼 URL
 *
 * 开发环境下由 Vite 中间件提供 /file-api（见 vite.config.ts），
 * 线上由 `npm run storage` 提供同一接口，可在部署时用 VITE_FILE_API_BASE 覆盖前缀。
 */
import { loadAuthToken } from './auth'

const FILE_BASE = import.meta.env.VITE_FILE_API_BASE || '/file-api'

export interface RemoteFile {
  key: string
  name: string
  type: string
  size: number
  createdAt: number
  url: string
}

/** 存进笔记的链接：不含令牌，避免令牌随库文件同步到服务器 */
export function fileUrlOf(key: string): string {
  return `${FILE_BASE}/files/${encodeURIComponent(key)}`
}

/** 渲染预览用的链接：已登录时附加会话令牌，服务端据此读取账户目录下的文件 */
export function filePreviewUrl(key: string): string {
  const token = loadAuthToken()
  const base = fileUrlOf(key)
  return token ? `${base}?token=${encodeURIComponent(token)}` : base
}

/**
 * 原文件本地缓存（IndexedDB）。
 *
 * 文件服务在公网，一份 12MB 的 PDF 每次预览都要重新拉一遍，既慢又费流量。
 * 上传时顺手把原始 File 存一份到本地，预览优先读本地字节，第二次打开基本瞬时。
 */
const CACHE_DB = 'mindflow-file-cache'
const CACHE_STORE = 'files'
const CACHE_LIMIT = 80 * 1024 * 1024

function openCacheDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(CACHE_DB, 1)
    request.onupgradeneeded = () => {
      const db = request.result
      if (!db.objectStoreNames.contains(CACHE_STORE)) db.createObjectStore(CACHE_STORE)
    }
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
  })
}

export async function cacheFileBlob(key: string, blob: Blob): Promise<void> {
  if (blob.size > CACHE_LIMIT) return
  try {
    const db = await openCacheDb()
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(CACHE_STORE, 'readwrite')
      tx.objectStore(CACHE_STORE).put(blob, key)
      tx.oncomplete = () => resolve()
      tx.onerror = () => reject(tx.error)
    })
    db.close()
  } catch {
    // 隐私模式 / 配额不足时静默放弃，不影响正常预览
  }
}

export async function readFileBlob(key: string): Promise<Blob | null> {
  try {
    const db = await openCacheDb()
    const value = await new Promise<Blob | null>((resolve, reject) => {
      const tx = db.transaction(CACHE_STORE, 'readonly')
      const request = tx.objectStore(CACHE_STORE).get(key)
      request.onsuccess = () => resolve((request.result as Blob | undefined) ?? null)
      request.onerror = () => reject(request.error)
    })
    db.close()
    return value
  } catch {
    return null
  }
}

export async function dropFileBlob(key: string): Promise<void> {
  try {
    const db = await openCacheDb()
    const tx = db.transaction(CACHE_STORE, 'readwrite')
    tx.objectStore(CACHE_STORE).delete(key)
    db.close()
  } catch {
    // 忽略
  }
}

export async function uploadKbFile(file: File): Promise<RemoteFile> {
  const token = loadAuthToken()
  const response = await fetch(`${FILE_BASE}/files`, {
    method: 'POST',
    headers: {
      'Content-Type': file.type || 'application/octet-stream',
      'X-File-Name': encodeURIComponent(file.name),
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: file,
  })
  if (!response.ok) {
    const detail = await response.text().catch(() => '')
    throw new Error(
      `文件上传失败（${response.status}）${detail ? `：${detail.slice(0, 120)}` : ''}`,
    )
  }
  const remote = (await response.json()) as RemoteFile
  // 原始字节留在本地：预览同一份文件时不必再从公网下载
  void cacheFileBlob(remote.key, file)
  return remote
}

export async function deleteKbFile(key: string): Promise<void> {
  const token = loadAuthToken()
  await fetch(fileUrlOf(key), {
    method: 'DELETE',
    ...(token ? { headers: { Authorization: `Bearer ${token}` } } : {}),
  })
  await dropFileBlob(key)
}
