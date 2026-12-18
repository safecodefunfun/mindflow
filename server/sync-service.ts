import { promises as fs } from 'node:fs'
import path from 'node:path'
import type { IncomingMessage, ServerResponse } from 'node:http'

/**
 * 极简同步服务：保存一份最新的 MindFlow 快照（页面 + 知识库）。
 *
 * - GET  /sync-api/meta   查看是否存在、版本号、更新时间与数量
 * - GET  /sync-api/data   读取快照（客户端拉取 / 合并用）
 * - POST /sync-api/data   写入快照；body 为 { baseRevision, payload }
 *
 * 版本号是单调递增的整数：客户端提交时带上自己看到的 baseRevision，
 * 与服务器当前版本不一致就返回 409，让客户端重新拉取合并，避免覆盖别人的修改。
 *
 * 可选访问令牌：设置环境变量 SYNC_TOKEN 后，请求必须带
 * `Authorization: Bearer <token>` 或 `X-Sync-Token: <token>`。
 *
 * 开发环境由 Vite 中间件挂载；线上随 `npm run storage` 一起提供，
 * 反向代理把 /sync-api 指到本服务即可。
 */

export const SYNC_API_PREFIX = '/sync-api'

const SYNC_DIR = path.resolve(process.env.SYNC_DIR ?? 'storage/sync')
const DATA_FILE = path.join(SYNC_DIR, 'snapshot.json')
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

let cache: SyncRecord | null = null
/** 缓存的加载状态：null 表示还没从磁盘读过，undefined 表示读过了但没有文件 */
let loaded = false

function sendJson(res: ServerResponse, status: number, body: unknown) {
  res.statusCode = status
  res.setHeader('Content-Type', 'application/json; charset=utf-8')
  res.end(JSON.stringify(body))
}

function headerText(value: string | string[] | undefined): string {
  if (Array.isArray(value)) return value[0] ?? ''
  return value ?? ''
}

function authorized(req: IncomingMessage): boolean {
  if (!TOKEN) return true
  const auth = headerText(req.headers.authorization).trim()
  if (/^Bearer\s+/i.test(auth)) return auth.replace(/^Bearer\s+/i, '').trim() === TOKEN
  return headerText(req.headers['x-sync-token']).trim() === TOKEN
}

async function readRecord(): Promise<SyncRecord | null> {
  if (loaded) return cache
  loaded = true
  try {
    const raw = await fs.readFile(DATA_FILE, 'utf8')
    const parsed = JSON.parse(raw) as SyncRecord
    if (parsed && typeof parsed === 'object' && typeof parsed.revision === 'number') {
      cache = parsed
    }
  } catch {
    cache = null
  }
  return cache
}

async function writeRecord(record: SyncRecord): Promise<void> {
  await fs.mkdir(SYNC_DIR, { recursive: true })
  const temp = `${DATA_FILE}.part`
  await fs.writeFile(temp, JSON.stringify(record), 'utf8')
  await fs.rename(temp, DATA_FILE)
  cache = record
  loaded = true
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

  if (!authorized(req)) {
    sendJson(res, 401, { error: '访问令牌不正确' })
    return
  }

  const rest = url.pathname.slice(SYNC_API_PREFIX.length).replace(/^\//, '')

  try {
    if (req.method === 'GET' && rest === 'meta') {
      const record = await readRecord()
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
      const record = await readRecord()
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

      const current = await readRecord()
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
      await writeRecord(record)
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
