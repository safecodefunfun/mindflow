import { promises as fs } from 'node:fs'
import path from 'node:path'
import type { IncomingMessage, ServerResponse } from 'node:http'
import { resolveAuth, type AuthIdentity } from './auth-service.ts'

/**
 * 极简同步服务：每个用户保存一份最新的 MindFlow 快照（页面 + 知识库）。
 *
 * - GET  /sync-api/meta   查看是否存在、版本号、更新时间与数量
 * - GET  /sync-api/data   读取快照（客户端拉取 / 合并用）
 * - POST /sync-api/data   写入快照；body 为 { baseRevision, payload }
 *
 * 版本号是单调递增的整数：客户端提交时带上自己看到的 baseRevision，
 * 与服务器当前版本不一致就返回 409，让客户端重新拉取合并，避免覆盖别人的修改。
 *
 * 鉴权两种方式：
 * - 账户体系：Authorization: Bearer <session token>，数据按用户隔离在
 *   SYNC_DIR/users/<userId>/snapshot.json
 * - 旧版兼容：SYNC_TOKEN 环境变量设置后，带 Bearer 或 X-Sync-Token 的请求
 *   读写旧路径 SYNC_DIR/snapshot.json（单人共享快照），不设令牌则不鉴权
 *
 * 开发环境由 Vite 中间件挂载；线上随 `npm run storage` 一起提供，
 * 反向代理把 /sync-api 指到本服务即可。
 */

export const SYNC_API_PREFIX = '/sync-api'

const SYNC_DIR = path.resolve(process.env.SYNC_DIR ?? 'storage/sync')
const LEGACY_DATA_FILE = path.join(SYNC_DIR, 'snapshot.json')
const MAX_BODY_BYTES = 100 * 1024 * 1024
const TOKEN = (process.env.SYNC_TOKEN ?? '').trim()

interface SyncRecord {
  revision: number
  updatedAt: number
  payload: unknown
}

interface SyncPayloadLike {
  vaults?: Record<string, { files?: Record<string, unknown> }>
  kb?: { metas?: unknown[]; sources?: unknown[]; chunks?: unknown[]; messages?: unknown[] }
}

type Next = (error?: unknown) => void

/** 一条快照记录 + 它落盘的文件路径；账户用户与旧版共享快照分开缓存 */
interface SyncSlot {
  file: string
  record: SyncRecord | null
  loaded: boolean
}

const slots = new Map<string, SyncSlot>()

function sendJson(res: ServerResponse, status: number, body: unknown) {
  res.statusCode = status
  res.setHeader('Content-Type', 'application/json; charset=utf-8')
  res.end(JSON.stringify(body))
}

function headerText(value: string | string[] | undefined): string {
  if (Array.isArray(value)) return value[0] ?? ''
  return value ?? ''
}

/** 解析请求身份：账户会话优先，其次旧版 SYNC_TOKEN，最后未认证 */
async function identityOf(req: IncomingMessage): Promise<AuthIdentity | 'legacy' | null> {
  const session = await resolveAuth(req)
  if (session) return session
  if (!TOKEN) return null
  const auth = headerText(req.headers.authorization).trim()
  if (/^Bearer\s+/i.test(auth) && auth.replace(/^Bearer\s+/i, '').trim() === TOKEN) return 'legacy'
  if (headerText(req.headers['x-sync-token']).trim() === TOKEN) return 'legacy'
  return null
}

async function readSlot(slot: SyncSlot): Promise<SyncRecord | null> {
  if (slot.loaded) return slot.record
  slot.loaded = true
  try {
    const raw = await fs.readFile(slot.file, 'utf8')
    const parsed = JSON.parse(raw) as SyncRecord
    if (parsed && typeof parsed === 'object' && typeof parsed.revision === 'number') {
      slot.record = parsed
    }
  } catch {
    slot.record = null
  }
  return slot.record
}

async function writeSlot(slot: SyncSlot, record: SyncRecord): Promise<void> {
  await fs.mkdir(path.dirname(slot.file), { recursive: true })
  const temp = `${slot.file}.part`
  await fs.writeFile(temp, JSON.stringify(record), 'utf8')
  await fs.rename(temp, slot.file)
  slot.record = record
  slot.loaded = true
}

function slotFor(identity: AuthIdentity | 'legacy'): SyncSlot {
  if (identity === 'legacy') return slotForFile(LEGACY_DATA_FILE)
  return slotForFile(path.join(SYNC_DIR, 'users', identity.userId, 'snapshot.json'))
}

function slotForFile(file: string): SyncSlot {
  let slot = slots.get(file)
  if (!slot) {
    slot = { file, record: null, loaded: false }
    slots.set(file, slot)
  }
  return slot
}

function readBody(req: IncomingMessage): Promise<string> {
  const chunks: Buffer[] = []
  let size = 0
  return new Promise<string>((resolve, reject) => {
    req.on('data', (chunk: Buffer) => {
      size += chunk.length
      if (size > MAX_BODY_BYTES) {
        reject(new Error('同步数据超过 100MB 上限'))
        req.destroy()
        return
      }
      chunks.push(chunk)
    })
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')))
    req.on('error', reject)
  })
}

function statsOf(record: SyncRecord | null) {
  const payload = (record?.payload ?? {}) as SyncPayloadLike
  const vaults = payload.vaults ?? {}
  const pages = Object.values(vaults).reduce(
    (total, vault) => total + Object.keys(vault?.files ?? {}).length,
    0,
  )
  const kb = payload.kb ?? {}
  return {
    vaultCount: Object.keys(vaults).length,
    pageCount: pages,
    kbCount: Array.isArray(kb.metas) ? kb.metas.length : 0,
    sourceCount: Array.isArray(kb.sources) ? kb.sources.length : 0,
    chunkCount: Array.isArray(kb.chunks) ? kb.chunks.length : 0,
  }
}

/** 同时兼容 Vite 中间件与独立 http 服务 */
export async function syncServiceHandler(
  req: IncomingMessage,
  res: ServerResponse,
  next: Next,
): Promise<void> {
  const url = new URL(req.url ?? '/', 'http://localhost')
  if (!url.pathname.startsWith(SYNC_API_PREFIX)) {
    next()
    return
  }

  res.setHeader('Access-Control-Allow-Origin', '*')
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS')
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization, X-Sync-Token')
  res.setHeader('Access-Control-Max-Age', '86400')

  if (req.method === 'OPTIONS') {
    res.statusCode = 204
    res.end()
    return
  }

  const identity = await identityOf(req)
  if (!identity) {
    sendJson(res, 401, { error: '请先登录账户，或携带有效的访问令牌' })
    return
  }
  const slot = slotFor(identity)

  const rest = url.pathname.slice(SYNC_API_PREFIX.length).replace(/^\//, '')

  try {
    if (req.method === 'GET' && rest === 'meta') {
      const record = await readSlot(slot)
      if (!record) {
        sendJson(res, 200, { exists: false, revision: 0, stats: statsOf(null) })
        return
      }
      sendJson(res, 200, {
        exists: true,
        revision: record.revision,
        updatedAt: record.updatedAt,
        stats: statsOf(record),
      })
      return
    }

    if (req.method === 'GET' && rest === 'data') {
      const record = await readSlot(slot)
      if (!record) {
        sendJson(res, 404, { error: '服务器上还没有同步数据' })
        return
      }
      sendJson(res, 200, record)
      return
    }

    if (req.method === 'POST' && rest === 'data') {
      const raw = await readBody(req)
      let body: { baseRevision?: unknown; payload?: unknown }
      try {
        body = JSON.parse(raw) as { baseRevision?: unknown; payload?: unknown }
      } catch {
        sendJson(res, 400, { error: '请求体不是合法的 JSON' })
        return
      }
      const payload = body.payload as SyncPayloadLike | null
      if (
        !payload ||
        typeof payload !== 'object' ||
        typeof payload.vaults !== 'object' ||
        !payload.vaults ||
        typeof payload.kb !== 'object' ||
        !payload.kb
      ) {
        sendJson(res, 400, { error: '同步数据格式不正确' })
        return
      }

      const current = await readSlot(slot)
      const currentRevision = current?.revision ?? 0
      const baseRevision =
        typeof body.baseRevision === 'number' && Number.isFinite(body.baseRevision)
          ? body.baseRevision
          : 0
      if (baseRevision !== currentRevision) {
        sendJson(res, 409, {
          error: '服务器数据已被其他设备更新，请重新同步',
          revision: currentRevision,
        })
        return
      }

      const record: SyncRecord = {
        revision: currentRevision + 1,
        updatedAt: Date.now(),
        payload,
      }
      await writeSlot(slot, record)
      sendJson(res, 200, {
        ok: true,
        revision: record.revision,
        updatedAt: record.updatedAt,
        stats: statsOf(record),
      })
      return
    }

    sendJson(res, 404, { error: '接口不存在' })
  } catch (error) {
    console.error('同步服务异常', error)
    sendJson(res, 500, {
      error: error instanceof Error ? error.message : '同步服务内部错误',
    })
  }
}
