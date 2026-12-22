import type { VaultData } from './vault'
import type { VaultMeta, VaultRegistry } from './library'
import { loadVaultRegistry, saveVaultRegistry, vaultKeyOf } from './library'
import type { KbChunk, KbMessage, KbMeta, KbSource } from './kb-types'
import { getKbMetas, replaceKbMetas } from './kb-meta'
import { exportAllKbData, replaceAllKbData } from './kb-store'
import { markSyncApplied, muteSyncDirty } from './sync-events'
import { loadAuthToken } from './auth'

/**
 * 服务器同步：页面（多仓库 Markdown 库）+ 知识库（元信息 / 资料 / 片段 / 会话）。
 *
 * - 服务器只保存一份最新快照，带单调递增的 revision
 * - 客户端用「上次同步基线」做三方合并：本地改、远端改、双方都改分别处理
 * - 自动同步由 App 订阅脏事件后节流触发；手动「立即同步」复用同一流程
 * - 令牌与地址只存本机 localStorage，不写进源码
 */

export interface SyncSettings {
  /** 同步接口前缀，例如 /sync-api 或 http://192.168.1.10:8790/sync-api */
  baseUrl: string
  /** 可选访问令牌，与服务器 SYNC_TOKEN 对应 */
  token: string
  /** 编辑后自动双向同步 */
  auto: boolean
  deviceId: string
  lastSyncAt?: number
  lastRevision?: number
}

export interface SyncKb {
  metas: KbMeta[]
  sources: KbSource[]
  chunks: KbChunk[]
  messages: KbMessage[]
}

export interface SyncPayload {
  version: 1
  exportedAt: number
  deviceId: string
  registry: VaultRegistry
  vaults: Record<string, VaultData>
  kb: SyncKb
}

export interface SyncStatus {
  running: boolean
  lastSyncAt?: number
  lastRevision?: number
  lastMessage?: string
  lastError?: string
}

export interface SyncResult {
  ok: boolean
  /** 本次是否有本地数据推送到服务器 */
  pushed: boolean
  /** 本次是否把服务器数据合并回了本地 */
  pulled: boolean
  skipped?: boolean
  pages: number
  sources: number
  revision?: number
  error?: string
}

const SETTINGS_KEY = 'mindflow.sync.v1'
const SYNC_DB = 'mindflow.sync.v1'
const SYNC_STORE = 'state'

const emptyVault = (): VaultData => ({
  version: 1,
  files: {},
  folders: [],
  currentPath: '',
  updatedAt: 0,
})

const byId = <T extends { id: string }>(a: T, b: T) => a.id.localeCompare(b.id)

/* ---------------------------------------------------------------- 设置 */

function randomDeviceId(): string {
  return `dev-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`
}

export function normalizeSyncBase(value: string): string {
  const raw = value.trim()
  if (!raw) return ''
  if (/^https?:\/\//i.test(raw)) {
    try {
      const url = new URL(raw)
      if (!url.pathname || url.pathname === '/') url.pathname = '/sync-api'
      return url.toString().replace(/\/+$/, '')
    } catch {
      return raw.replace(/\/+$/, '')
    }
  }
  const path = raw.startsWith('/') ? raw : `/${raw}`
  return path.replace(/\/+$/, '') || '/sync-api'
}

export function loadSyncSettings(): SyncSettings {
  const fallback: SyncSettings = {
    baseUrl: '/sync-api',
    token: '',
    auto: false,
    deviceId: randomDeviceId(),
  }
  try {
    const raw = localStorage.getItem(SETTINGS_KEY)
    if (!raw) return fallback
    const parsed = JSON.parse(raw) as Partial<SyncSettings>
    return {
      baseUrl: typeof parsed.baseUrl === 'string' ? parsed.baseUrl : fallback.baseUrl,
      token: typeof parsed.token === 'string' ? parsed.token : '',
      auto: parsed.auto === true,
      deviceId:
        typeof parsed.deviceId === 'string' && parsed.deviceId ? parsed.deviceId : fallback.deviceId,
      ...(typeof parsed.lastSyncAt === 'number' ? { lastSyncAt: parsed.lastSyncAt } : {}),
      ...(typeof parsed.lastRevision === 'number' ? { lastRevision: parsed.lastRevision } : {}),
    }
  } catch {
    return fallback
  }
}

export function saveSyncSettings(settings: SyncSettings): SyncSettings {
  const previous = loadSyncSettings()
  const changedServer =
    normalizeSyncBase(previous.baseUrl) !== normalizeSyncBase(settings.baseUrl)
  const next: SyncSettings = {
    baseUrl: normalizeSyncBase(settings.baseUrl),
    token: settings.token.trim(),
    auto: settings.auto,
    deviceId: settings.deviceId || randomDeviceId(),
    // 换服务器后旧的时间 / 版本号不再成立，避免界面显示上一台服务器的状态
    ...(!changedServer && settings.lastSyncAt ? { lastSyncAt: settings.lastSyncAt } : {}),
    ...(!changedServer && typeof settings.lastRevision === 'number'
      ? { lastRevision: settings.lastRevision }
      : {}),
  }
  try {
    localStorage.setItem(SETTINGS_KEY, JSON.stringify(next))
  } catch {
    // 写不进去时仍返回当前值，界面继续可用
  }
  return next
}

export function isSyncConfigured(): boolean {
  return Boolean(loadSyncSettings().baseUrl.trim())
}

export function isAutoSyncEnabled(): boolean {
  return loadSyncSettings().auto
}

/* ---------------------------------------------------------------- 连接码 */

/** 连接码前缀：部署脚本输出的一行文本，内含服务器地址与令牌 */
const SYNC_CODE_PREFIX = 'MFSYNC:'

/**
 * 解析部署脚本输出的连接码，返回可直接写入设置的地址与令牌；格式不对返回 null。
 * 兼容带不带前缀、base64 与 base64url 两种写法。
 */
export function parseSyncCode(input: string): { baseUrl: string; token: string } | null {
  const raw = input.trim()
  if (!raw) return null
  const body = raw.toUpperCase().startsWith(SYNC_CODE_PREFIX)
    ? raw.slice(SYNC_CODE_PREFIX.length).trim()
    : raw
  if (body.length < 8) return null
  let text = body.replace(/-/g, '+').replace(/_/g, '/')
  while (text.length % 4 !== 0) text += '='
  try {
    // 连接码里只有 ASCII（地址与十六进制令牌），atob 的 Latin-1 结果可直接当 JSON 用
    const parsed = JSON.parse(atob(text)) as { u?: unknown; t?: unknown }
    if (typeof parsed.u !== 'string' || typeof parsed.t !== 'string') return null
    const baseUrl = normalizeSyncBase(parsed.u)
    if (!baseUrl) return null
    return { baseUrl, token: parsed.t.trim() }
  } catch {
    return null
  }
}

/**
 * 用草稿参数试连同步服务器，不写入设置。
 * 只请求只读的 /sync-api/meta，能在保存前区分「地址错」「令牌错」「端口没放行」。
 */
export async function testSyncConnection(draft: {
  baseUrl: string
  token: string
}): Promise<{ ok: boolean; message: string }> {
  const base = normalizeSyncBase(draft.baseUrl)
  if (!base) return { ok: false, message: '请先填写同步服务器地址' }
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), 8000)
  try {
    const response = await fetch(`${base}/meta`, {
      signal: controller.signal,
      headers: { Authorization: `Bearer ${loadAuthToken() || draft.token}` },
    })
    if (response.status === 401 || response.status === 403) {
      return { ok: false, message: '登录已失效或访问令牌不正确，请重新登录或确认连接码' }
    }
    if (!response.ok) {
      return { ok: false, message: `服务器返回 HTTP ${response.status}，请确认地址指向 /sync-api` }
    }
    const meta = (await response.json()) as {
      exists?: boolean
      revision?: number
      updatedAt?: number
    }
    if (!meta.exists) {
      return { ok: true, message: '连接成功 · 服务器暂无数据，首次同步会自动创建' }
    }
    const at = meta.updatedAt ? new Date(meta.updatedAt).toLocaleString('zh-CN') : ''
    return {
      ok: true,
      message: `连接成功 · 服务器已有数据 r${meta.revision ?? 0}${at ? ` · ${at}` : ''}`,
    }
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') {
      return { ok: false, message: '连接超时，请检查云安全组与服务器防火墙是否放行该端口' }
    }
    return {
      ok: false,
      message: '无法连接，请检查地址与端口；HTTPS 页面无法直接连接 HTTP 接口',
    }
  } finally {
    window.clearTimeout(timer)
  }
}

/* ---------------------------------------------------------------- 状态订阅 */

let status: SyncStatus = { running: false }
const statusListeners = new Set<() => void>()

export function getSyncStatus(): SyncStatus {
  return status
}

export function subscribeSyncStatus(listener: () => void): () => void {
  statusListeners.add(listener)
  return () => statusListeners.delete(listener)
}

function setStatus(patch: Partial<SyncStatus>) {
  status = { ...status, ...patch }
  statusListeners.forEach((listener) => listener())
}

/* ---------------------------------------------------------------- 快照 */

function readVaultData(id: string): VaultData | null {
  try {
    const raw = localStorage.getItem(vaultKeyOf(id))
    if (!raw) return null
    const parsed = JSON.parse(raw) as VaultData
    if (!parsed || typeof parsed !== 'object' || typeof parsed.files !== 'object') return null
    return {
      version: 1,
      files: parsed.files ?? {},
      folders: Array.isArray(parsed.folders) ? parsed.folders : [],
      currentPath: typeof parsed.currentPath === 'string' ? parsed.currentPath : '',
      updatedAt: typeof parsed.updatedAt === 'number' ? parsed.updatedAt : 0,
    }
  } catch {
    return null
  }
}

export async function buildSyncPayload(): Promise<SyncPayload> {
  const registry = loadVaultRegistry()
  const settings = loadSyncSettings()
  const vaults: Record<string, VaultData> = {}
  for (const meta of registry.vaults) vaults[meta.id] = readVaultData(meta.id) ?? emptyVault()

  const raw = await exportAllKbData()
  const metas = getKbMetas()
  const kbIds = new Set(metas.map((meta) => meta.id))
  const sources = raw.sources
    .filter((source) => kbIds.has(source.kbId))
    // payload 是待解析的 Blob，不能 JSON 序列化，解析完成后本来就会被清掉
    .map(({ payload: _payload, ...rest }) => rest as KbSource)

  return {
    version: 1,
    exportedAt: Date.now(),
    deviceId: settings.deviceId,
    // 只同步仓库的身份信息，本地文件夹句柄 / 同步清单属于设备私有状态
    registry: {
      version: 1,
      currentId: registry.currentId,
      vaults: registry.vaults.map((meta) => ({
        id: meta.id,
        name: meta.name,
        createdAt: meta.createdAt,
      })),
    },
    vaults,
    kb: {
      metas,
      sources,
      chunks: raw.chunks.filter((chunk) => kbIds.has(chunk.kbId)),
      messages: raw.messages.filter((message) => kbIds.has(message.kbId)),
    },
  }
}

/* ---------------------------------------------------------------- 基线（上次同步的内容指纹） */

interface VaultBase {
  files: Record<string, string>
  folders: string[]
}

interface BaseManifest {
  vaults: Record<string, VaultBase>
  kb: {
    metas: Record<string, number>
    sources: Record<string, number>
    chunks: Record<string, string>
    messages: Record<string, number>
  }
}

let syncDbPromise: Promise<IDBDatabase> | null = null

function openSyncDb(): Promise<IDBDatabase> {
  if (syncDbPromise) return syncDbPromise
  syncDbPromise = new Promise((resolve, reject) => {
    const request = indexedDB.open(SYNC_DB, 1)
    request.onupgradeneeded = () => {
      const db = request.result
      if (!db.objectStoreNames.contains(SYNC_STORE)) db.createObjectStore(SYNC_STORE)
    }
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error ?? new Error('同步数据库打开失败'))
  })
  return syncDbPromise
}

interface StoredBase {
  /** 基线属于哪台同步服务器；换服务器后不能拿旧基线做合并 */
  server: string
  manifest: BaseManifest
}

async function loadBaseManifest(server: string): Promise<BaseManifest | null> {
  try {
    const db = await openSyncDb()
    return await new Promise<BaseManifest | null>((resolve, reject) => {
      const tx = db.transaction(SYNC_STORE, 'readonly')
      const request = tx.objectStore(SYNC_STORE).get('base')
      request.onsuccess = () => {
        const value = request.result as StoredBase | BaseManifest | undefined
        // 旧格式没有 server 字段，无法判断归属，直接按无基线处理
        if (!value || !('server' in value) || !('manifest' in value)) {
          resolve(null)
          return
        }
        resolve(value.server === server ? value.manifest : null)
      }
      request.onerror = () => reject(request.error ?? new Error('读取同步基线失败'))
    })
  } catch {
    return null
  }
}

async function saveBaseManifest(server: string, manifest: BaseManifest): Promise<void> {
  try {
    const db = await openSyncDb()
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(SYNC_STORE, 'readwrite')
      tx.objectStore(SYNC_STORE).put({ server, manifest } satisfies StoredBase, 'base')
      tx.oncomplete = () => resolve()
      tx.onerror = () => reject(tx.error ?? new Error('保存同步基线失败'))
    })
  } catch {
    // 基线写入失败只会让下次合并更保守，不阻断同步
  }
}

function hashOf(text: string): string {
  let hash = 2166136261
  for (let index = 0; index < text.length; index += 1) {
    hash ^= text.charCodeAt(index)
    hash = Math.imul(hash, 16777619)
  }
  return (hash >>> 0).toString(36)
}

function baseManifestOf(payload: SyncPayload): BaseManifest {
  const vaults: Record<string, VaultBase> = {}
  for (const [id, vault] of Object.entries(payload.vaults)) {
    const files: Record<string, string> = {}
    for (const [path, content] of Object.entries(vault.files)) files[path] = hashOf(content)
    vaults[id] = { files, folders: [...vault.folders] }
  }

  const kb: BaseManifest['kb'] = { metas: {}, sources: {}, chunks: {}, messages: {} }
  for (const meta of payload.kb.metas) kb.metas[meta.id] = meta.updatedAt
  for (const source of payload.kb.sources) kb.sources[source.id] = source.updatedAt
  for (const chunk of payload.kb.chunks) kb.chunks[chunk.id] = chunk.sourceId
  for (const message of payload.kb.messages) kb.messages[message.id] = message.createdAt
  return { vaults, kb }
}

/* ---------------------------------------------------------------- 合并 */

/** 从页面 frontmatter 里取 updated，用于双方同时修改时判断新旧 */
function updatedOf(markdown: string): number {
  const match = /^updated:\s*(\d+)\s*$/m.exec(markdown)
  return match ? Number(match[1]) : 0
}

function mergeFolders(local: string[], remote: string[], base: string[]): string[] {
  const localSet = new Set(local)
  const remoteSet = new Set(remote)
  const baseSet = new Set(base)
  const result = new Set<string>()
  const all = new Set([...localSet, ...remoteSet, ...baseSet])
  for (const folder of all) {
    const inLocal = localSet.has(folder)
    const inRemote = remoteSet.has(folder)
    const inBase = baseSet.has(folder)
    if (inLocal && inRemote) result.add(folder)
    // 只有一侧存在：不是删除（base 里没有）就是新增，另一方删除过的尊重删除
    else if (inLocal && !inBase) result.add(folder)
    else if (inRemote && !inBase) result.add(folder)
  }
  return [...result].sort()
}

function mergeVault(
  local: VaultData | undefined,
  remote: VaultData | undefined,
  base: VaultBase | undefined,
): VaultData {
  const left = local ?? emptyVault()
  const right = remote ?? emptyVault()
  const baseFiles = base?.files ?? {}
  const files: Record<string, string> = {}
  const paths = new Set([
    ...Object.keys(left.files),
    ...Object.keys(right.files),
    ...Object.keys(baseFiles),
  ])

  for (const path of paths) {
    const localText = left.files[path]
    const remoteText = right.files[path]
    const baseHash = baseFiles[path]
    const localChanged = (localText === undefined ? undefined : hashOf(localText)) !== baseHash
    const remoteChanged = (remoteText === undefined ? undefined : hashOf(remoteText)) !== baseHash

    let value: string | undefined
    if (localChanged && remoteChanged) {
      // 双方都改过：同一内容直接采用；删除一方、修改另一方时保留修改
      if (localText === undefined) value = remoteText
      else if (remoteText === undefined) value = localText
      else if (localText === remoteText) value = localText
      else value = updatedOf(remoteText) > updatedOf(localText) ? remoteText : localText
    } else if (localChanged) {
      value = localText
    } else if (remoteChanged) {
      value = remoteText
    } else {
      value = localText ?? remoteText
    }
    if (value !== undefined) files[path] = value
  }

  const currentPath =
    files[left.currentPath] !== undefined
      ? left.currentPath
      : files[right.currentPath] !== undefined
        ? right.currentPath
        : Object.keys(files)[0] ?? ''

  return {
    version: 1,
    files,
    folders: mergeFolders(left.folders, right.folders, base?.folders ?? []),
    currentPath,
    updatedAt: Math.max(left.updatedAt ?? 0, right.updatedAt ?? 0),
  }
}

function mergeByUpdatedAt<T extends { id: string; updatedAt: number }>(
  local: T[],
  remote: T[],
  base: Record<string, number>,
): T[] {
  const localMap = new Map(local.map((item) => [item.id, item]))
  const remoteMap = new Map(remote.map((item) => [item.id, item]))
  const ids = new Set([...localMap.keys(), ...remoteMap.keys(), ...Object.keys(base)])
  const result: T[] = []

  for (const id of ids) {
    const localItem = localMap.get(id)
    const remoteItem = remoteMap.get(id)
    const baseUpdated = base[id]
    if (!localItem && !remoteItem) continue
    if (!localItem) {
      // 本地删除：远端没改过就尊重删除，改过则接受远端
      if (remoteItem && (baseUpdated === undefined || remoteItem.updatedAt !== baseUpdated)) {
        result.push(remoteItem)
      }
      continue
    }
    if (!remoteItem) {
      if (baseUpdated === undefined || localItem.updatedAt !== baseUpdated) result.push(localItem)
      continue
    }
    result.push(localItem.updatedAt >= remoteItem.updatedAt ? localItem : remoteItem)
  }
  return result
}

function mergeMessages(
  local: KbMessage[],
  remote: KbMessage[],
  base: Record<string, number>,
): KbMessage[] {
  const localMap = new Map(local.map((item) => [item.id, item]))
  const remoteMap = new Map(remote.map((item) => [item.id, item]))
  const ids = new Set([...localMap.keys(), ...remoteMap.keys(), ...Object.keys(base)])
  const result: KbMessage[] = []
  for (const id of ids) {
    const localItem = localMap.get(id)
    const remoteItem = remoteMap.get(id)
    if (localItem && remoteItem) {
      result.push(localItem.createdAt >= remoteItem.createdAt ? localItem : remoteItem)
    } else if (localItem) {
      // 基线里有、远端没有：远端清空了会话
      if (base[id] === undefined) result.push(localItem)
    } else if (remoteItem && base[id] === undefined) {
      result.push(remoteItem)
    }
  }
  return result.sort((a, b) => a.createdAt - b.createdAt)
}

function mergeChunks(
  local: KbChunk[],
  remote: KbChunk[],
  localSources: KbSource[],
  remoteSources: KbSource[],
  mergedSources: KbSource[],
): KbChunk[] {
  const group = (chunks: KbChunk[]) => {
    const map = new Map<string, KbChunk[]>()
    for (const chunk of chunks) {
      const list = map.get(chunk.sourceId)
      if (list) list.push(chunk)
      else map.set(chunk.sourceId, [chunk])
    }
    return map
  }
  const localChunks = group(local)
  const remoteChunks = group(remote)
  const localSourceMap = new Map(localSources.map((source) => [source.id, source]))
  const remoteSourceMap = new Map(remoteSources.map((source) => [source.id, source]))

  const result: KbChunk[] = []
  for (const source of mergedSources) {
    const localSource = localSourceMap.get(source.id)
    const remoteSource = remoteSourceMap.get(source.id)
    const preferLocal = localSource
      ? remoteSource
        ? localSource.updatedAt >= remoteSource.updatedAt
        : true
      : false
    const primary = preferLocal ? localChunks.get(source.id) : remoteChunks.get(source.id)
    const fallback = preferLocal ? remoteChunks.get(source.id) : localChunks.get(source.id)
    const pieces = primary?.length ? primary : fallback
    if (pieces?.length) result.push(...pieces)
  }
  return result.sort((a, b) =>
    a.sourceId === b.sourceId ? a.index - b.index : a.sourceId.localeCompare(b.sourceId),
  )
}

function mergeRegistry(local: VaultRegistry, remote: VaultRegistry): VaultRegistry {
  const localIds = new Set(local.vaults.map((meta) => meta.id))
  const vaults: VaultMeta[] = [...local.vaults]
  for (const meta of remote.vaults) {
    if (localIds.has(meta.id)) continue
    vaults.push({
      id: meta.id,
      name: meta.name,
      createdAt: meta.createdAt,
      storage: 'browser',
    })
  }
  const currentId = vaults.some((meta) => meta.id === local.currentId)
    ? local.currentId
    : vaults[0]?.id ?? remote.currentId
  return { version: 1, currentId, vaults }
}

function mergePayload(
  local: SyncPayload,
  remote: SyncPayload,
  base: BaseManifest | null,
): SyncPayload {
  const registry = mergeRegistry(local.registry, remote.registry)
  const vaultIds = new Set([
    ...registry.vaults.map((meta) => meta.id),
    ...Object.keys(local.vaults),
    ...Object.keys(remote.vaults),
  ])
  const vaults: Record<string, VaultData> = {}
  for (const id of vaultIds) {
    vaults[id] = mergeVault(local.vaults[id], remote.vaults[id], base?.vaults[id])
  }

  const metas = mergeByUpdatedAt(local.kb.metas, remote.kb.metas, base?.kb.metas ?? {})
  const kbIds = new Set(metas.map((meta) => meta.id))
  const sources = mergeByUpdatedAt(
    local.kb.sources,
    remote.kb.sources,
    base?.kb.sources ?? {},
  ).filter((source) => kbIds.has(source.kbId))
  const chunks = mergeChunks(
    local.kb.chunks,
    remote.kb.chunks,
    local.kb.sources,
    remote.kb.sources,
    sources,
  )
  const messages = mergeMessages(local.kb.messages, remote.kb.messages, base?.kb.messages ?? {})
    .filter((message) => kbIds.has(message.kbId))

  return {
    version: 1,
    exportedAt: Date.now(),
    deviceId: local.deviceId,
    registry,
    vaults,
    kb: { metas, sources, chunks, messages },
  }
}

/** 判断两份快照内容是否一致；页码 / 仓库当前项这类本地状态不参与比较 */
function kbSignatureOf(kb: SyncKb): string {
  return hashOf(
    JSON.stringify({
      metas: [...kb.metas].sort(byId),
      sources: [...kb.sources].sort(byId),
      chunks: [...kb.chunks].sort(byId),
      messages: [...kb.messages].sort(byId),
    }),
  )
}

function signatureOf(payload: SyncPayload): string {
  const vaults = Object.keys(payload.vaults)
    .sort()
    .map((id) => {
      const vault = payload.vaults[id]
      return [
        id,
        Object.entries(vault.files).sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0)),
        [...vault.folders].sort(),
      ]
    })
  return hashOf(
    JSON.stringify({
      registry: payload.registry.vaults.map((meta) => [meta.id, meta.name]).sort(),
      vaults,
      kb: kbSignatureOf(payload.kb),
    }),
  )
}

function vaultSignature(vault: VaultData): string {
  return hashOf(
    JSON.stringify([
      Object.entries(vault.files).sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0)),
      [...vault.folders].sort(),
    ]),
  )
}

function localRegistryOf(merged: VaultRegistry): VaultRegistry {
  const current = loadVaultRegistry()
  const existing = new Map(current.vaults.map((meta) => [meta.id, meta]))
  const vaults: VaultMeta[] = []
  for (const meta of merged.vaults) {
    const local = existing.get(meta.id)
    // 同一仓库在本地可能存在文件夹绑定、同步清单等私有字段，保留本地版本
    vaults.push(local ?? { id: meta.id, name: meta.name, createdAt: meta.createdAt, storage: 'browser' })
  }
  for (const meta of current.vaults) {
    if (!vaults.some((item) => item.id === meta.id)) vaults.push(meta)
  }
  const currentId = vaults.some((meta) => meta.id === current.currentId)
    ? current.currentId
    : vaults[0]?.id ?? merged.currentId
  return { version: 1, currentId, vaults }
}

/* ---------------------------------------------------------------- 应用到本地 */

async function applyPayload(merged: SyncPayload, local: SyncPayload): Promise<boolean> {
  const vaultWrites: Array<[string, string]> = []
  for (const [id, vault] of Object.entries(merged.vaults)) {
    if (vaultSignature(vault) === vaultSignature(local.vaults[id] ?? emptyVault())) continue
    vaultWrites.push([id, JSON.stringify(vault)])
  }

  const kbChanged = kbSignatureOf(local.kb) !== kbSignatureOf(merged.kb)

  const nextRegistry = localRegistryOf(merged.registry)
  const registryChanged =
    JSON.stringify(nextRegistry.vaults.map((meta) => [meta.id, meta.name])) !==
    JSON.stringify(loadVaultRegistry().vaults.map((meta) => [meta.id, meta.name]))

  if (!vaultWrites.length && !kbChanged && !registryChanged) return false

  await muteSyncDirty(async () => {
    for (const [id, text] of vaultWrites) {
      try {
        localStorage.setItem(vaultKeyOf(id), text)
      } catch {
        throw new Error('本地存储空间不足，无法写入同步结果')
      }
    }
    if (registryChanged) saveVaultRegistry(nextRegistry)
    if (kbChanged) {
      // 未解析完成的资料依赖本地 Blob payload，合并结果里没有它，需要保留
      const localSources = new Map(local.kb.sources.map((source) => [source.id, source]))
      const sources = merged.kb.sources.map((source) => {
        const mine = localSources.get(source.id)
        if (mine?.payload && (source.status === 'queued' || source.status === 'failed')) {
          return { ...source, payload: mine.payload }
        }
        return source
      })
      await replaceKbMetas(merged.kb.metas)
      await replaceAllKbData({
        sources,
        chunks: merged.kb.chunks,
        messages: merged.kb.messages,
      })
    }
  })

  markSyncApplied()
  return true
}

/* ---------------------------------------------------------------- 服务器请求 */

class SyncError extends Error {}

async function request(path: string, init: RequestInit = {}, timeoutMs = 45000): Promise<Response> {
  const settings = loadSyncSettings()
  const base = normalizeSyncBase(settings.baseUrl)
  if (!base) throw new SyncError('请先填写同步服务器地址')
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), timeoutMs)
  try {
    return await fetch(`${base}${path}`, {
      ...init,
      signal: controller.signal,
      headers: {
        ...(init.body ? { 'Content-Type': 'application/json' } : {}),
        ...(loadAuthToken() ? { Authorization: `Bearer ${loadAuthToken()}` } : settings.token ? { Authorization: `Bearer ${settings.token}` } : {}),
        ...(init.headers ?? {}),
      },
    })
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw new SyncError('连接同步服务器超时')
    }
    throw new SyncError('无法连接同步服务器，请检查地址、网络或跨域设置')
  } finally {
    window.clearTimeout(timer)
  }
}

async function errorOf(response: Response): Promise<string> {
  if (response.status === 401 || response.status === 403) {
    return '访问令牌不正确，请检查设置中的同步令牌'
  }
  try {
    const data = (await response.json()) as { error?: string }
    if (data?.error) return data.error
  } catch {
    // 非 JSON 响应按状态码提示
  }
  return `同步请求失败（HTTP ${response.status}）`
}

function sanitizeRemote(input: unknown): SyncPayload | null {
  if (!input || typeof input !== 'object') return null
  const value = input as Partial<SyncPayload>
  if (!value.vaults || typeof value.vaults !== 'object') return null
  if (!value.kb || typeof value.kb !== 'object') return null

  const vaults: Record<string, VaultData> = {}
  for (const [id, raw] of Object.entries(value.vaults)) {
    if (!raw || typeof raw !== 'object') continue
    const vault = raw as Partial<VaultData>
    vaults[id] = {
      version: 1,
      files:
        vault.files && typeof vault.files === 'object'
          ? (vault.files as Record<string, string>)
          : {},
      folders: Array.isArray(vault.folders)
        ? vault.folders.filter((item): item is string => typeof item === 'string')
        : [],
      currentPath: typeof vault.currentPath === 'string' ? vault.currentPath : '',
      updatedAt: typeof vault.updatedAt === 'number' ? vault.updatedAt : 0,
    }
  }

  const records = <T extends { id: string }>(items: unknown): T[] =>
    Array.isArray(items)
      ? (items.filter(
          (item) => item && typeof item === 'object' && typeof (item as T).id === 'string',
        ) as T[])
      : []

  return {
    version: 1,
    exportedAt: typeof value.exportedAt === 'number' ? value.exportedAt : Date.now(),
    deviceId: typeof value.deviceId === 'string' ? value.deviceId : 'remote',
    registry: {
      version: 1,
      currentId: typeof value.registry?.currentId === 'string' ? value.registry.currentId : '',
      vaults: Array.isArray(value.registry?.vaults)
        ? value.registry.vaults.filter(
            (meta) => meta && typeof meta.id === 'string' && typeof meta.name === 'string',
          )
        : [],
    },
    vaults,
    kb: {
      metas: records<KbMeta>(value.kb.metas),
      sources: records<KbSource>(value.kb.sources),
      chunks: records<KbChunk>(value.kb.chunks),
      messages: records<KbMessage>(value.kb.messages),
    },
  }
}

function emptyPayload(deviceId: string): SyncPayload {
  return {
    version: 1,
    exportedAt: Date.now(),
    deviceId,
    registry: { version: 1, currentId: '', vaults: [] },
    vaults: {},
    kb: { metas: [], sources: [], chunks: [], messages: [] },
  }
}

function rememberSync(revision: number, at: number) {
  const settings = loadSyncSettings()
  saveSyncSettings({ ...settings, lastSyncAt: at, lastRevision: revision })
}

function failed(message: string): SyncResult {
  setStatus({ running: false, lastError: message, lastMessage: undefined })
  return { ok: false, pushed: false, pulled: false, pages: 0, sources: 0, error: message }
}

/* ---------------------------------------------------------------- 主流程 */

let inFlight: Promise<SyncResult> | null = null

/** 立即执行一次双向同步；并发调用会复用在途任务 */
export function runSync(): Promise<SyncResult> {
  if (inFlight) return inFlight
  inFlight = doSync().finally(() => {
    inFlight = null
  })
  return inFlight
}

async function doSync(): Promise<SyncResult> {
  if (!isSyncConfigured()) return failed('请先填写同步服务器地址')
  setStatus({ running: true, lastError: undefined, lastMessage: '正在同步…' })

  try {
    const local = await buildSyncPayload()
    const pending = local.kb.sources.some(
      (source) => source.status === 'queued' || source.status === 'parsing',
    )
    if (pending) {
      const message = '有资料正在解析，完成后会自动同步'
      setStatus({ running: false, lastMessage: message })
      return {
        ok: false,
        skipped: true,
        pushed: false,
        pulled: false,
        pages: countPages(local),
        sources: local.kb.sources.length,
        error: message,
      }
    }

    const settings = loadSyncSettings()
    const serverKey = normalizeSyncBase(settings.baseUrl)
    const base = await loadBaseManifest(serverKey)
    let currentLocal = local
    let revision = 0
    let pushed = false
    let pulled = false

    for (let attempt = 0; attempt < 2; attempt += 1) {
      const metaResponse = await request('/meta')
      if (!metaResponse.ok) throw new SyncError(await errorOf(metaResponse))
      const meta = (await metaResponse.json()) as { exists?: boolean; revision?: number }
      let remote: SyncPayload | null = null
      revision = 0
      if (meta.exists) {
        const dataResponse = await request('/data')
        if (!dataResponse.ok) throw new SyncError(await errorOf(dataResponse))
        const record = (await dataResponse.json()) as { revision?: number; payload?: unknown }
        remote = sanitizeRemote(record.payload)
        if (!remote) throw new SyncError('服务器返回的数据格式不正确')
        revision = typeof record.revision === 'number' ? record.revision : 0
      }

      const merged = mergePayload(
        currentLocal,
        remote ?? emptyPayload(settings.deviceId),
        // 服务器还没有数据（首次使用 / 被清空）时按首次同步合并，不能拿旧基线判定删除
        remote ? base : null,
      )
      const applied = await applyPayload(merged, currentLocal)
      if (applied && remote) pulled = true

      const mergedSignature = signatureOf(merged)
      if (remote && signatureOf(remote) === mergedSignature) {
        const at = Date.now()
        await saveBaseManifest(serverKey, baseManifestOf(merged))
        rememberSync(revision, at)
        const pages = countPages(merged)
        setStatus({
          running: false,
          lastSyncAt: at,
          lastRevision: revision,
          lastMessage: `${pulled ? '已合并服务器更新' : '已是最新'} · ${pages} 页 · ${merged.kb.sources.length} 条资料`,
          lastError: undefined,
        })
        return {
          ok: true,
          pushed,
          pulled,
          pages,
          sources: merged.kb.sources.length,
          revision,
        }
      }

      const post = await request('/data', {
        method: 'POST',
        body: JSON.stringify({ baseRevision: revision, payload: merged }),
      })
      if (post.status === 409) {
        // 其他设备刚好写入：带着合并结果重新拉取一次，再尝试推送
        currentLocal = merged
        continue
      }
      if (!post.ok) throw new SyncError(await errorOf(post))
      const saved = (await post.json()) as { revision?: number }
      revision = typeof saved.revision === 'number' ? saved.revision : revision + 1
      pushed = true
      const at = Date.now()
      await saveBaseManifest(serverKey, baseManifestOf(merged))
      rememberSync(revision, at)
      const pages = countPages(merged)
      setStatus({
        running: false,
        lastSyncAt: at,
        lastRevision: revision,
        lastMessage: `已同步 · ${pages} 页 · ${merged.kb.sources.length} 条资料`,
        lastError: undefined,
      })
      return {
        ok: true,
        pushed,
        pulled,
        pages,
        sources: merged.kb.sources.length,
        revision,
      }
    }

    throw new SyncError('服务器数据持续变化，请稍后重试')
  } catch (error) {
    const message =
      error instanceof SyncError
        ? error.message
        : error instanceof Error
          ? error.message
          : '同步失败'
    return failed(message)
  }
}

function countPages(payload: SyncPayload): number {
  return Object.values(payload.vaults).reduce(
    (total, vault) => total + Object.keys(vault.files).length,
    0,
  )
}
