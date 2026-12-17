import { getKbMetas } from './kb-meta'
import { listChunks, listSources } from './kb-store'
import type { KbChunk, KbSource } from './kb-types'
import { eachRef, LIBRARY_KEY, VAULTS_KEY, vaultKeyOf, VAULT_KEY } from './library'
import { parseLibrary } from './vault'
import type { VaultData } from './vault'
import type { Block, Library, Page } from '../types'
import type { McpSnapshot } from '../../server/mcp-snapshot'

/**
 * 把浏览器内的数据导出为 MCP 快照。
 * 数据来源：知识库元数据（localStorage）、资料与片段（IndexedDB）、
 * 页面库与文档树（localStorage）。
 */

function readJson<T>(key: string): T | null {
  try {
    const raw = localStorage.getItem(key)
    return raw ? (JSON.parse(raw) as T) : null
  } catch {
    return null
  }
}

/** 从库实例里取所有页面：新结构在 vault.pages，旧结构在 library.docs */
function collectPages(library: Library | null, vault: unknown): Page[] {
  if (library && Array.isArray(library.docs) && library.docs.length) return library.docs
  if (vault && typeof vault === 'object' && 'pages' in vault) {
    const pages = (vault as { pages?: unknown }).pages
    if (Array.isArray(pages)) return pages as Page[]
  }
  return []
}

/**
 * 读取当前仓库的页面。
 * 新版的库以 Markdown 形式存在 `mindflow.vault.<仓库 id>`，
 * 必须先按仓库 id 取键再解析，不能直接读旧的 LIBRARY_KEY。
 */
function currentVaultPages(): Page[] | null {
  try {
    const registry = readJson<{ currentId?: string }>(VAULTS_KEY)
    if (!registry?.currentId) return null
    const raw = readJson<VaultData>(vaultKeyOf(registry.currentId))
    if (!raw || !raw.files) return []
    return parseLibrary(raw).docs
  } catch {
    // 解析失败时回退到旧结构
    return null
  }
}

/** 把 Block 树拍平成纯文本：节点标题 + 块正文，保留换行便于检索命中 */
function blockText(root: Block): string {
  const lines: string[] = []
  const walk = (current: Block) => {
    if (current.text?.trim()) lines.push(current.text.trim())
    if (current.body?.trim()) lines.push(current.body.trim())
    for (const child of current.children ?? []) walk(child)
  }
  walk(root)
  return lines.join('\n')
}

export interface ExportResult {
  ok: boolean
  exportedAt?: number
  stats?: McpSnapshot['stats']
  path?: string
  error?: string
}

/** 生成快照对象（不发送），便于预览与排查 */
export async function buildMcpSnapshot(): Promise<McpSnapshot> {
  const kbs = getKbMetas().map((kb) => ({
    id: kb.id,
    name: kb.name,
    description: kb.description,
  }))

  const sources: McpSnapshot['sources'] = []
  const chunks: McpSnapshot['chunks'] = []
  for (const kb of kbs) {
    const kbSources: KbSource[] = await listSources(kb.id)
    for (const source of kbSources) {
      const { payload: _payload, imageDataUrl: _image, ...rest } = source
      sources.push({
        id: rest.id,
        kbId: rest.kbId,
        title: rest.title,
        kind: rest.kind,
        source: rest.source,
        tags: rest.tags ?? [],
        text: rest.text,
        url: rest.url,
        createdAt: rest.createdAt,
      })
    }
    const kbChunks: KbChunk[] = await listChunks(kb.id)
    for (const chunk of kbChunks) chunks.push({ ...chunk })
  }

  const library = readJson<Library>(LIBRARY_KEY)
  const vault = readJson<unknown>(VAULT_KEY)
  const livePages = currentVaultPages()
  const pages = (livePages ?? collectPages(library, vault)).map((page) => {
    const text = page.root ? blockText(page.root) : ''
    const refs: Array<{ docId: string; title?: string }> = []
    if (page.root) {
      eachRef(page.root, (_node, ref) => {
        refs.push({ docId: ref.docId })
      })
    }
    return {
      id: page.id,
      title: page.title,
      text,
      tags: (page as unknown as { tags?: string[] }).tags ?? [],
      createdAt: (page as unknown as { createdAt?: number }).createdAt,
      updatedAt: (page as unknown as { updatedAt?: number }).updatedAt,
      refs,
    }
  })

  return {
    version: 1,
    exportedAt: Date.now(),
    kbs,
    sources,
    chunks,
    pages,
    stats: {
      kbCount: kbs.length,
      sourceCount: sources.length,
      chunkCount: chunks.length,
      pageCount: pages.length,
    },
  }
}

/** 导出到同源 MCP 快照服务 */
export async function exportMcpSnapshot(base = ''): Promise<ExportResult> {
  try {
    const snapshot = await buildMcpSnapshot()
    const response = await fetch(`${base}/mcp-api/snapshot`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(snapshot),
    })
    const data = (await response.json()) as ExportResult & { error?: string }
    if (!response.ok) {
      return { ok: false, error: data.error ?? `导出失败（HTTP ${response.status}）` }
    }
    return {
      ok: true,
      exportedAt: data.exportedAt ?? snapshot.exportedAt,
      stats: data.stats ?? snapshot.stats,
      path: data.path,
    }
  } catch (error) {
    return {
      ok: false,
      error: error instanceof Error ? error.message : '导出失败',
    }
  }
}

/* ---------------------------------------------------------------- MCP 客户端接入 */

export interface McpInfo {
  /** node 可执行文件绝对路径 */
  node: string
  /** mcp-server.ts 绝对路径 */
  script: string
  /** 项目目录 */
  cwd: string
  /** 快照文件路径 */
  snapshot: string
  /** 可直接粘贴给客户端的配置对象 */
  config: { mcpServers: Record<string, { command: string; args: string[]; cwd?: string }> }
}

/** 向本地服务端要一份「拿来即用」的客户端配置（绝对路径） */
export async function fetchMcpInfo(base = ''): Promise<McpInfo | null> {
  try {
    const response = await fetch(`${base}/mcp-api/info`)
    if (!response.ok) return null
    return (await response.json()) as McpInfo
  } catch {
    return null
  }
}

const AUTOSYNC_KEY = 'mindflow.mcp.autosync'

/** 自动同步开关：开启后库内容变化会节流导出快照 */
export function isMcpAutoSync(): boolean {
  try {
    return localStorage.getItem(AUTOSYNC_KEY) === '1'
  } catch {
    return false
  }
}

export function setMcpAutoSync(on: boolean) {
  try {
    localStorage.setItem(AUTOSYNC_KEY, on ? '1' : '0')
  } catch {
    // 忽略配额错误
  }
}
