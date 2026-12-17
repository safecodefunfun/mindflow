import { promises as fs } from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import type { IncomingMessage, ServerResponse } from 'node:http'

/**
 * MCP 快照服务：浏览器把 IndexedDB + localStorage 的数据导出到这里，
 * MCP 进程再从这里读取。快照落盘为 JSON，零依赖、可被任意进程读取。
 *
 * - GET  /mcp-api/snapshot       读取当前快照（MCP 进程用）
 * - POST /mcp-api/snapshot       写入快照（前端导出用）
 * - GET  /mcp-api/snapshot/meta  仅看状态（数量、时间），不拉正文
 *
 * 开发环境由 Vite 中间件挂载；独立进程 npm run mcp-bridge 提供同样接口。
 */

export const MCP_API_PREFIX = '/mcp-api'

const SNAPSHOT_DIR = path.resolve(process.env.MCP_SNAPSHOT_DIR ?? 'storage/mcp')
const SNAPSHOT_FILE = path.join(SNAPSHOT_DIR, 'snapshot.json')

/** 服务端文件位置：用来给客户端生成「拿来即用」的 MCP 配置 */
const SERVER_DIR = path.dirname(fileURLToPath(import.meta.url))
const SCRIPT_FILE = path.join(SERVER_DIR, 'mcp-server.ts')
const PROJECT_DIR = path.resolve(SERVER_DIR, '..')

/** MCP 客户端配置：node 与脚本都用绝对路径，避免用户去配 PATH */
function mcpConfig() {
  return {
    mcpServers: {
      mindflow: {
        command: process.execPath,
        args: [SCRIPT_FILE],
        cwd: PROJECT_DIR,
      },
    },
  }
}

/** 快照结构：与前端导出保持一致 */
export interface McpSnapshot {
  version: number
  exportedAt: number
  kbs: Array<{ id: string; name: string; description: string }>
  sources: Array<{
    id: string
    kbId: string
    title: string
    kind: string
    source: string
    tags: string[]
    text?: string
    url?: string
    createdAt: number
  }>
  chunks: Array<{ id: string; kbId: string; sourceId: string; index: number; text: string }>
  pages: Array<{
    id: string
    title: string
    text: string
    tags: string[]
    createdAt?: number
    updatedAt?: number
    refs: Array<{ docId: string; title?: string }>
  }>
  stats: {
    kbCount: number
    sourceCount: number
    chunkCount: number
    pageCount: number
  }
}

function sendJson(res: ServerResponse, status: number, body: unknown) {
  res.statusCode = status
  res.setHeader('Content-Type', 'application/json; charset=utf-8')
  res.end(JSON.stringify(body))
}

async function readSnapshot(): Promise<McpSnapshot | null> {
  try {
    const raw = await fs.readFile(SNAPSHOT_FILE, 'utf8')
    return JSON.parse(raw) as McpSnapshot
  } catch {
    return null
  }
}

async function readBody(req: IncomingMessage, limitBytes = 200 * 1024 * 1024): Promise<string> {
  const chunks: Buffer[] = []
  let size = 0
  return new Promise<string>((resolve, reject) => {
    req.on('data', (chunk: Buffer) => {
      size += chunk.length
      if (size > limitBytes) {
        reject(new Error('快照超过 200MB 上限'))
        req.destroy()
        return
      }
      chunks.push(chunk)
    })
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')))
    req.on('error', reject)
  })
}

/** 供 MCP 服务端直接调用：读快照文件 */
export async function loadSnapshot(): Promise<McpSnapshot | null> {
  return readSnapshot()
}

/** 供 MCP 服务端直接调用：快照文件路径（便于诊断） */
export function snapshotPath(): string {
  return SNAPSHOT_FILE
}

/** 同时兼容 Vite 中间件与独立 http 服务 */
export async function mcpSnapshotHandler(
  req: IncomingMessage,
  res: ServerResponse,
  next: Next,
): Promise<void> {
  const url = new URL(req.url ?? '/', 'http://localhost')
  if (!url.pathname.startsWith(MCP_API_PREFIX)) {
    next()
    return
  }

  res.setHeader('Access-Control-Allow-Origin', '*')
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS')
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type')

  if (req.method === 'OPTIONS') {
    res.statusCode = 204
    res.end()
    return
  }

  const rest = url.pathname.slice(MCP_API_PREFIX.length).replace(/^\//, '')
  try {
    if (req.method === 'GET' && rest === 'snapshot') {
      const snapshot = await readSnapshot()
      if (!snapshot) {
        sendJson(res, 404, {
          error: '尚无快照。请在 MindFlow 设置面板点击「导出 MCP 快照」。',
        })
        return
      }
      sendJson(res, 200, snapshot)
      return
    }

    if (req.method === 'GET' && rest === 'info') {
      sendJson(res, 200, {
        node: process.execPath,
        script: SCRIPT_FILE,
        cwd: PROJECT_DIR,
        snapshot: SNAPSHOT_FILE,
        config: mcpConfig(),
      })
      return
    }

    if (req.method === 'GET' && rest === 'mcp.json') {
      res.statusCode = 200
      res.setHeader('Content-Type', 'application/json; charset=utf-8')
      res.setHeader('Content-Disposition', 'attachment; filename="mindflow-mcp.json"')
      res.end(JSON.stringify(mcpConfig(), null, 2))
      return
    }

    if (req.method === 'GET' && rest === 'snapshot/meta') {      const snapshot = await readSnapshot()
      if (!snapshot) {
        sendJson(res, 200, { exists: false })
        return
      }
      sendJson(res, 200, {
        exists: true,
        version: snapshot.version,
        exportedAt: snapshot.exportedAt,
        stats: snapshot.stats,
        path: SNAPSHOT_FILE,
      })
      return
    }

    if (req.method === 'POST' && rest === 'snapshot') {
      const raw = await readBody(req)
      const parsed = JSON.parse(raw) as McpSnapshot
      if (!parsed || typeof parsed !== 'object' || !Array.isArray(parsed.sources) || !Array.isArray(parsed.chunks)) {
        sendJson(res, 400, { error: '快照格式不正确' })
        return
      }
      parsed.version = parsed.version ?? 1
      parsed.exportedAt = parsed.exportedAt ?? Date.now()
      await fs.mkdir(SNAPSHOT_DIR, { recursive: true })
      await fs.writeFile(SNAPSHOT_FILE, JSON.stringify(parsed), 'utf8')
      sendJson(res, 200, {
        ok: true,
        exportedAt: parsed.exportedAt,
        stats: parsed.stats ?? {
          kbCount: parsed.kbs?.length ?? 0,
          sourceCount: parsed.sources.length,
          chunkCount: parsed.chunks.length,
          pageCount: parsed.pages?.length ?? 0,
        },
        path: SNAPSHOT_FILE,
      })
      return
    }

    sendJson(res, 404, { error: '接口不存在' })
  } catch (error) {
    console.error('MCP 快照服务异常', error)
    sendJson(res, 500, { error: 'MCP 快照服务内部错误' })
  }
}

type Next = (error?: unknown) => void
