import type { Library } from '../types'
import { parseLibrary, serializeLibrary } from './vault'
import type { VaultData } from './vault'

/**
 * 本地文件夹仓库：用 File System Access API 把仓库绑定到磁盘目录，
 * 页面写成 .md 文件，目录结构就是侧栏文件夹。
 *
 * - 读取：递归扫描目录里的 .md，交给 vault.ts 解析回块树
 * - 写入：serializeLibrary 得到的「路径 → Markdown」逐文件落盘
 * - 改名 / 删除：只清理上次同步过、这次已经不存在的文件，不碰用户自己放进来的文件
 * - 目录句柄存在 IndexedDB，刷新后还能找回；权限需要用户手势重新确认
 */

const DB_NAME = 'mindflow-local-vaults'
const STORE = 'handles'
/** 扫描时跳过的目录 */
const SKIP_DIRS = new Set(['.obsidian', '.git', '.trash', 'node_modules'])
const MAX_FILES = 5000
const MAX_FILE_BYTES = 4 * 1024 * 1024

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, 1)
    request.onupgradeneeded = () => {
      const db = request.result
      if (!db.objectStoreNames.contains(STORE)) db.createObjectStore(STORE)
    }
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
  })
}

export function localVaultSupported(): boolean {
  return typeof window !== 'undefined' && typeof (window as any).showDirectoryPicker === 'function'
}

/** 让用户选一个目录；取消返回 null */
export async function pickLocalVault(): Promise<FileSystemDirectoryHandle | null> {
  const picker = (window as any).showDirectoryPicker
  if (typeof picker !== 'function') {
    throw new Error('当前浏览器不支持直接打开本地文件夹，请用 Chrome 或 Edge')
  }
  try {
    return (await picker.call(window, { mode: 'readwrite' })) as FileSystemDirectoryHandle
  } catch (error) {
    if ((error as DOMException | null)?.name === 'AbortError') return null
    throw error
  }
}

export async function saveDirectoryHandle(id: string, handle: FileSystemDirectoryHandle) {
  const db = await openDb()
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(STORE, 'readwrite')
    tx.objectStore(STORE).put(handle, id)
    tx.oncomplete = () => resolve()
    tx.onerror = () => reject(tx.error)
  })
  db.close()
}

export async function loadDirectoryHandle(id: string): Promise<FileSystemDirectoryHandle | null> {
  try {
    const db = await openDb()
    const value = await new Promise<FileSystemDirectoryHandle | null>((resolve, reject) => {
      const tx = db.transaction(STORE, 'readonly')
      const request = tx.objectStore(STORE).get(id)
      request.onsuccess = () => resolve((request.result as FileSystemDirectoryHandle) ?? null)
      request.onerror = () => reject(request.error)
    })
    db.close()
    return value
  } catch {
    return null
  }
}

export async function removeDirectoryHandle(id: string) {
  try {
    const db = await openDb()
    const tx = db.transaction(STORE, 'readwrite')
    tx.objectStore(STORE).delete(id)
    db.close()
  } catch {
    // 忽略
  }
}

/** 校验 / 申请读写权限；返回是否可用 */
export async function ensureDirectoryPermission(
  handle: FileSystemDirectoryHandle,
  mode: 'read' | 'readwrite' = 'readwrite',
): Promise<boolean> {
  const target = handle as any
  const options = { mode }
  try {
    if (typeof target.queryPermission === 'function') {
      const state = await target.queryPermission(options)
      if (state === 'granted') return true
      if (state === 'denied') return false
    }
    if (typeof target.requestPermission === 'function') {
      return (await target.requestPermission(options)) === 'granted'
    }
    return true
  } catch {
    return false
  }
}

/** 递归扫描目录，读成 VaultData（只收 .md） */
export async function readLocalVault(handle: FileSystemDirectoryHandle): Promise<VaultData> {
  const files: Record<string, string> = {}
  const folders: string[] = []
  let count = 0

  const walk = async (dir: FileSystemDirectoryHandle, prefix: string) => {
    const iterator = (dir as any).values() as AsyncIterableIterator<any>
    for await (const entry of iterator) {
      if (entry.kind === 'directory') {
        if (SKIP_DIRS.has(entry.name) || entry.name.startsWith('.')) continue
        const path = prefix ? `${prefix}/${entry.name}` : entry.name
        folders.push(path)
        await walk(entry as FileSystemDirectoryHandle, path)
        continue
      }
      if (entry.kind !== 'file' || !/\.md$/i.test(entry.name)) continue
      if (count >= MAX_FILES) continue
      try {
        const file = (await entry.getFile()) as File
        if (file.size > MAX_FILE_BYTES) continue
        const text = await file.text()
        files[prefix ? `${prefix}/${entry.name}` : entry.name] = text
        count += 1
      } catch {
        // 单个文件读失败不影响整库
      }
    }
  }

  await walk(handle, '')

  return {
    version: 1,
    files,
    folders,
    currentPath: Object.keys(files)[0] ?? '',
    updatedAt: Date.now(),
  }
}

/** 读目录并解析成运行时库；files 是这次读到的文件路径，用作同步清单 */
export async function readLocalLibrary(
  handle: FileSystemDirectoryHandle,
): Promise<{ lib: Library; files: string[] }> {
  const data = await readLocalVault(handle)
  return { lib: parseLibrary(data), files: Object.keys(data.files) }
}

export interface WriteResult {
  written: number
  removed: number
  /** 本次写过的文件路径，用来更新同步清单 */
  files: string[]
}

/** 把库写进目录；previousFiles 是上次同步过的路径，用于清理改名 / 删除留下的旧文件 */
export async function writeLocalLibrary(
  handle: FileSystemDirectoryHandle,
  lib: Library,
  previousFiles: string[] = [],
): Promise<WriteResult> {
  const vault = serializeLibrary(lib)
  const dirCache = new Map<string, FileSystemDirectoryHandle>()

  const directoryOf = async (path: string): Promise<FileSystemDirectoryHandle> => {
    if (!path) return handle
    const cached = dirCache.get(path)
    if (cached) return cached
    let current = handle
    let acc = ''
    for (const part of path.split('/')) {
      acc = acc ? `${acc}/${part}` : part
      const known = dirCache.get(acc)
      if (known) {
        current = known
        continue
      }
      current = await current.getDirectoryHandle(part, { create: true })
      dirCache.set(acc, current)
    }
    dirCache.set(path, current)
    return current
  }

  let written = 0
  for (const [path, content] of Object.entries(vault.files)) {
    const parts = path.split('/')
    const name = parts.pop() as string
    const dir = await directoryOf(parts.join('/'))
    const fileHandle = await dir.getFileHandle(name, { create: true })
    let unchanged = false
    try {
      unchanged = (await (await fileHandle.getFile()).text()) === content
    } catch {
      unchanged = false
    }
    if (unchanged) continue
    const writable = await (fileHandle as any).createWritable()
    await writable.write(content)
    await writable.close()
    written += 1
  }

  for (const path of vault.folders) {
    if (path) await directoryOf(path)
  }

  const nextFiles = new Set(Object.keys(vault.files))
  let removed = 0
  for (const path of previousFiles) {
    if (nextFiles.has(path)) continue
    try {
      const parts = path.split('/')
      const name = parts.pop() as string
      const dir = await directoryOf(parts.join('/'))
      await dir.removeEntry(name)
      removed += 1
    } catch {
      // 文件已不存在时忽略
    }
  }

  return { written, removed, files: [...nextFiles] }
}
