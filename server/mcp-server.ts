import { promises as fs } from 'node:fs'
import { MCP_API_PREFIX, snapshotPath } from './mcp-snapshot.ts'
import type { McpSnapshot } from './mcp-snapshot.ts'

/**
 * MindFlow MCP 服务端（stdio）。
 *
 * MCP 客户端（Claude Desktop / Cursor / Trae…）通过标准输入输出发起 JSON-RPC 请求，
 * 这里把 MindFlow 导出的快照当作只读数据源，提供检索类工具。
 *
 * 数据来源优先级：
 *   1. 本地快照文件 storage/mcp/snapshot.json（前端「导出 MCP 快照」写入）
 *   2. http://localhost:8791/mcp-api/snapshot（npm run mcp-bridge）
 *
 * 运行：npm run mcp
 * 调试：MCP_SNAPSHOT_DIR=/path/to/storage/mcp node server/mcp-server.ts
 */

const SERVER_INFO = { name: 'mindflow', version: '1.0.0' }
const DEFAULT_PROTOCOL = '2024-11-05'
const BRIDGE_URL = process.env.MCP_BRIDGE_URL ?? `http://localhost:8791${MCP_API_PREFIX}/snapshot`
/** 单次工具返回的最大字符数，避免把整库正文一次性塞给模型 */
const MAX_OUTPUT = 12000

interface SnapshotCache {
  mtimeMs: number
  data: McpSnapshot
}

let cache: SnapshotCache | null = null

/* ---------------------------------------------------------------- 数据读取 */

async function fetchBridge(): Promise<McpSnapshot | null> {
  try {
    const response = await fetch(BRIDGE_URL)
    if (!response.ok) return null
    return (await response.json()) as McpSnapshot
  } catch {
    return null
  }
}

async function loadData(): Promise<McpSnapshot | null> {
  const file = snapshotPath()
  try {
    const stat = await fs.stat(file)
    if (cache && cache.mtimeMs === stat.mtimeMs) return cache.data
    const data = JSON.parse(await fs.readFile(file, 'utf8')) as McpSnapshot
    cache = { mtimeMs: stat.mtimeMs, data }
    return data
  } catch {
    return fetchBridge()
  }
}

const NO_DATA =
  '还没有可用的 MindFlow 快照。请打开 MindFlow → 左上角菜单 →「库文件导入 / 导出」→「导出 MCP 快照」，然后再试。'

function trim(text: string): string {
  if (text.length <= MAX_OUTPUT) return text
  return `${text.slice(0, MAX_OUTPUT)}\n\n…（已截断，共 ${text.length} 字符；可用更精确的查询或分片读取）`
}

function dayOf(timestamp?: number): string {
  if (!timestamp) return '未知'
  try {
    return new Date(timestamp).toISOString().slice(0, 10)
  } catch {
    return '未知'
  }
}

/* ---------------------------------------------------------------- 文本匹配 */

function tokensOf(query: string): string[] {
  return query.toLowerCase().split(/\s+/).filter(Boolean)
}

function hitAll(text: string, tokens: string[]): boolean {
  const lower = text.toLowerCase()
  return tokens.every((token) => lower.includes(token))
}

/** 取命中位置前后的上下文，最多 limit 段 */
function excerptsOf(text: string, tokens: string[], limit = 3, radius = 70): string[] {
  const lower = text.toLowerCase()
  const needle = tokens[0] ?? ''
  if (!needle) return []
  const out: string[] = []
  let from = 0
  while (out.length < limit) {
    const at = lower.indexOf(needle, from)
    if (at < 0) break
    const start = Math.max(0, at - radius)
    const end = Math.min(text.length, at + needle.length + radius)
    const head = start > 0 ? '…' : ''
    const tail = end < text.length ? '…' : ''
    out.push(`${head}${text.slice(start, end).replace(/\s+/g, ' ')}${tail}`)
    from = at + needle.length
  }
  return out
}

function findPage(data: McpSnapshot, args: { id?: string; title?: string }) {
  if (args.id) {
    const byId = data.pages.find((page) => page.id === args.id)
    if (byId) return byId
  }
  if (args.title) {
    const needle = args.title.trim().toLowerCase()
    return (
      data.pages.find((page) => page.title.toLowerCase() === needle) ??
      data.pages.find((page) => page.title.toLowerCase().includes(needle))
    )
  }
  return undefined
}

function titleOfId(data: McpSnapshot, docId: string): string {
  return data.pages.find((page) => page.id === docId)?.title ?? docId
}

/* ---------------------------------------------------------------- 工具实现 */

function toolStatus(data: McpSnapshot): string {
  return [
    '# MindFlow 快照状态',
    `- 导出时间：${new Date(data.exportedAt).toLocaleString('zh-CN')}`,
    `- 知识库：${data.stats?.kbCount ?? data.kbs.length}`,
    `- 资料：${data.stats?.sourceCount ?? data.sources.length}`,
    `- 片段：${data.stats?.chunkCount ?? data.chunks.length}`,
    `- 页面：${data.stats?.pageCount ?? data.pages.length}`,
    `- 快照文件：${snapshotPath()}`,
  ].join('\n')
}

function toolListPages(data: McpSnapshot, args: { query?: string; limit?: number }): string {
  const limit = Math.min(Math.max(args.limit ?? 40, 1), 200)
  const tokens = tokensOf(args.query ?? '')
  const pages = data.pages
    .filter((page) => (tokens.length ? hitAll(`${page.title}\n${page.text}`, tokens) : true))
    .sort((a, b) => (b.updatedAt ?? 0) - (a.updatedAt ?? 0))
    .slice(0, limit)

  if (!pages.length) return args.query ? `没有匹配「${args.query}」的页面。` : '库里还没有页面。'

  const lines = pages.map((page, index) => {
    const tags = page.tags.length ? ` · 标签 ${page.tags.join('/')}` : ''
    return `${index + 1}. 《${page.title}》 id=${page.id} · 更新 ${dayOf(page.updatedAt)} · 引用 ${page.refs.length}${tags}`
  })
  return trim([`# 页面（${pages.length} / ${data.pages.length}）`, ...lines].join('\n'))
}

function toolReadPage(data: McpSnapshot, args: { id?: string; title?: string }): string {
  const page = findPage(data, args)
  if (!page) return `没有找到页面：${args.title ?? args.id ?? '（未提供标题或 id）'}`

  const outgoing = page.refs.map((ref) => `《${titleOfId(data, ref.docId)}》`)
  const incoming = data.pages
    .filter((other) => other.id !== page.id && other.refs.some((ref) => ref.docId === page.id))
    .map((other) => `《${other.title}》`)

  const head = [
    `# ${page.title}`,
    `- id：${page.id}`,
    `- 更新时间：${dayOf(page.updatedAt)}`,
    page.tags.length ? `- 标签：${page.tags.join('、')}` : null,
    `- 出链：${outgoing.length ? outgoing.join('、') : '无'}`,
    `- 入链：${incoming.length ? incoming.join('、') : '无'}`,
    '',
    '## 正文',
  ].filter((line) => line !== null)

  return trim([...head, page.text || '（这一页没有正文内容）'].join('\n'))
}

function toolSearch(
  data: McpSnapshot,
  args: { query: string; scope?: 'all' | 'pages' | 'sources'; limit?: number },
): string {
  const query = args.query.trim()
  if (!query) return '请提供搜索关键词。'
  const tokens = tokensOf(query)
  const limit = Math.min(Math.max(args.limit ?? 6, 1), 20)
  const scope = args.scope ?? 'all'
  const sections: string[] = [`# 搜索「${query}」`]

  if (scope === 'all' || scope === 'pages') {
    const hits = data.pages
      .filter((page) => hitAll(`${page.title}\n${page.text}`, tokens))
      .sort((a, b) => (b.updatedAt ?? 0) - (a.updatedAt ?? 0))
      .slice(0, limit)
    if (hits.length) {
      sections.push('', `## 页面（${hits.length}）`)
      for (const page of hits) {
        sections.push(`### 《${page.title}》 id=${page.id}`)
        for (const line of excerptsOf(page.text, tokens, 2)) sections.push(`- ${line}`)
      }
    }
  }

  if (scope === 'all' || scope === 'sources') {
    const hits = data.sources
      .filter((source) => hitAll(`${source.title}\n${source.text ?? ''}`, tokens))
      .slice(0, limit)
    if (hits.length) {
      sections.push('', `## 资料（${hits.length}）`)
      for (const source of hits) {
        const kb = data.kbs.find((item) => item.id === source.kbId)?.name ?? source.kbId
        sections.push(`### 《${source.title}》 id=${source.id} · ${kb} · ${source.kind}`)
        for (const line of excerptsOf(source.text ?? '', tokens, 2)) sections.push(`- ${line}`)
      }
    }
  }

  if (sections.length === 1) sections.push('', '没有命中内容。可以换一个更短的关键词，或缩小到 pages / sources 范围。')
  return trim(sections.join('\n'))
}

function toolListSources(
  data: McpSnapshot,
  args: { kb?: string; query?: string; limit?: number },
): string {
  const limit = Math.min(Math.max(args.limit ?? 40, 1), 200)
  const tokens = tokensOf(args.query ?? '')
  const kbFilter = args.kb?.trim().toLowerCase()

  const sources = data.sources
    .filter((source) => {
      if (kbFilter) {
        const kb = data.kbs.find((item) => item.id === source.kbId)
        const name = `${kb?.name ?? ''} ${source.kbId}`.toLowerCase()
        if (!name.includes(kbFilter)) return false
      }
      if (tokens.length && !hitAll(`${source.title}\n${source.text ?? ''}`, tokens)) return false
      return true
    })
    .slice(0, limit)

  if (!sources.length) return '没有匹配的资料。'

  const lines = sources.map((source, index) => {
    const kb = data.kbs.find((item) => item.id === source.kbId)?.name ?? source.kbId
    const tags = source.tags.length ? ` · 标签 ${source.tags.join('/')}` : ''
    const size = source.text ? ` · ${source.text.length} 字` : ''
    return `${index + 1}. 《${source.title}》 id=${source.id} · ${kb} · ${source.kind}${size}${tags}`
  })
  return trim([`# 资料（${sources.length} / ${data.sources.length}）`, ...lines].join('\n'))
}

function toolReadSource(data: McpSnapshot, args: { id?: string; title?: string; chunkIndex?: number }): string {
  let source = args.id ? data.sources.find((item) => item.id === args.id) : undefined
  if (!source && args.title) {
    const needle = args.title.trim().toLowerCase()
    source =
      data.sources.find((item) => item.title.toLowerCase() === needle) ??
      data.sources.find((item) => item.title.toLowerCase().includes(needle))
  }
  if (!source) return `没有找到资料：${args.title ?? args.id ?? '（未提供标题或 id）'}`

  const kb = data.kbs.find((item) => item.id === source.kbId)?.name ?? source.kbId
  const head = [
    `# ${source.title}`,
    `- id：${source.id}`,
    `- 知识库：${kb}`,
    `- 类型：${source.kind}`,
    `- 来源：${source.source}`,
    source.url ? `- 链接：${source.url}` : null,
    source.tags.length ? `- 标签：${source.tags.join('、')}` : null,
  ].filter((line) => line !== null)

  if (typeof args.chunkIndex === 'number') {
    const chunks = data.chunks
      .filter((chunk) => chunk.sourceId === source.id)
      .sort((a, b) => a.index - b.index)
    const chunk = chunks.find((item) => item.index === args.chunkIndex)
    if (!chunk) {
      return `${head.join('\n')}\n\n没有第 ${args.chunkIndex} 段；这份资料共 ${chunks.length} 段。`
    }
    return trim([...head, '', `## 第 ${chunk.index} 段（共 ${chunks.length} 段）`, chunk.text].join('\n'))
  }

  return trim([...head, '', '## 正文', source.text || '（这份资料没有提取到正文）'].join('\n'))
}

function toolPageLinks(data: McpSnapshot, args: { id?: string; title?: string }): string {
  const page = findPage(data, args)
  if (!page) return `没有找到页面：${args.title ?? args.id ?? '（未提供标题或 id）'}`

  const outgoing = page.refs.map((ref) => `- 《${titleOfId(data, ref.docId)}》 (${ref.docId})`)
  const incoming = data.pages
    .filter((other) => other.id !== page.id && other.refs.some((ref) => ref.docId === page.id))
    .map((other) => `- 《${other.title}》 (${other.id})`)

  return trim(
    [
      `# 《${page.title}》的关系`,
      '',
      `## 出链（${outgoing.length}）`,
      ...(outgoing.length ? outgoing : ['- 无']),
      '',
      `## 入链（${incoming.length}）`,
      ...(incoming.length ? incoming : ['- 无']),
    ].join('\n'),
  )
}

/* ---------------------------------------------------------------- 工具清单 */

const TOOLS = [
  {
    name: 'mindflow_status',
    description: '查看 MindFlow 快照是否可用、导出时间与数据量。排查「读不到数据」时先调用它。',
    inputSchema: { type: 'object', properties: {}, additionalProperties: false },
  },
  {
    name: 'list_pages',
    description: '列出 MindFlow 的页面（导图 / 文档），可按关键词过滤，按最近更新排序。',
    inputSchema: {
      type: 'object',
      properties: {
        query: { type: 'string', description: '可选：标题或正文关键词，多个词用空格分隔' },
        limit: { type: 'number', description: '返回条数，默认 40，最大 200' },
      },
      additionalProperties: false,
    },
  },
  {
    name: 'read_page',
    description: '按 id 或标题读取一页的完整正文，并给出出链 / 入链。',
    inputSchema: {
      type: 'object',
      properties: {
        id: { type: 'string', description: '页面 id，优先于标题' },
        title: { type: 'string', description: '页面标题，支持唯一前缀/片段匹配' },
      },
      additionalProperties: false,
    },
  },
  {
    name: 'search',
    description:
      '跨页面与知识库资料做关键词检索，返回命中位置前后的上下文。多个关键词用空格分隔，按「全部命中」过滤。',
    inputSchema: {
      type: 'object',
      properties: {
        query: { type: 'string', description: '关键词，必填' },
        scope: {
          type: 'string',
          enum: ['all', 'pages', 'sources'],
          description: '检索范围，默认 all',
        },
        limit: { type: 'number', description: '每类最多返回几条，默认 6，最大 20' },
      },
      required: ['query'],
      additionalProperties: false,
    },
  },
  {
    name: 'list_sources',
    description: '列出知识库里的资料（PDF / Word / 网页 / 文本），可按知识库名或关键词过滤。',
    inputSchema: {
      type: 'object',
      properties: {
        kb: { type: 'string', description: '可选：知识库名称或 id 片段' },
        query: { type: 'string', description: '可选：标题或正文关键词' },
        limit: { type: 'number', description: '返回条数，默认 40，最大 200' },
      },
      additionalProperties: false,
    },
  },
  {
    name: 'read_source',
    description:
      '按 id 或标题读取资料正文。正文很长时可以传 chunkIndex 只读其中一段（分段索引从 0 开始）。',
    inputSchema: {
      type: 'object',
      properties: {
        id: { type: 'string', description: '资料 id' },
        title: { type: 'string', description: '资料标题，支持片段匹配' },
        chunkIndex: { type: 'number', description: '可选：只读第几段（从 0 开始）' },
      },
      additionalProperties: false,
    },
  },
  {
    name: 'page_links',
    description: '查看某一页的出链与入链，用于沿关系图谱扩展阅读。',
    inputSchema: {
      type: 'object',
      properties: {
        id: { type: 'string', description: '页面 id' },
        title: { type: 'string', description: '页面标题，支持片段匹配' },
      },
      additionalProperties: false,
    },
  },
] as const

/* ---------------------------------------------------------------- JSON-RPC */

type RpcRequest = {
  jsonrpc?: string
  id?: string | number | null
  method?: string
  params?: Record<string, unknown>
}

function send(message: unknown) {
  process.stdout.write(`${JSON.stringify(message)}\n`)
}

function reply(id: RpcRequest['id'], result: unknown) {
  send({ jsonrpc: '2.0', id, result })
}

function replyError(id: RpcRequest['id'], code: number, message: string) {
  send({ jsonrpc: '2.0', id, error: { code, message } })
}

function textResult(text: string, isError = false) {
  return { content: [{ type: 'text', text }], ...(isError ? { isError: true } : {}) }
}

async function callTool(name: string, args: Record<string, unknown>) {
  const data = await loadData()
  if (!data) return textResult(NO_DATA, true)

  switch (name) {
    case 'mindflow_status':
      return textResult(toolStatus(data))
    case 'list_pages':
      return textResult(toolListPages(data, args as { query?: string; limit?: number }))
    case 'read_page':
      return textResult(toolReadPage(data, args as { id?: string; title?: string }))
    case 'search':
      return textResult(
        toolSearch(data, args as { query: string; scope?: 'all' | 'pages' | 'sources'; limit?: number }),
      )
    case 'list_sources':
      return textResult(
        toolListSources(data, args as { kb?: string; query?: string; limit?: number }),
      )
    case 'read_source':
      return textResult(
        toolReadSource(data, args as { id?: string; title?: string; chunkIndex?: number }),
      )
    case 'page_links':
      return textResult(toolPageLinks(data, args as { id?: string; title?: string }))
    default:
      return textResult(`未知工具：${name}`, true)
  }
}

async function handleRequest(message: RpcRequest) {
  const { id, method, params } = message
  if (!method) return

  switch (method) {
    case 'initialize':
      reply(id, {
        protocolVersion:
          typeof params?.protocolVersion === 'string' ? params.protocolVersion : DEFAULT_PROTOCOL,
        capabilities: { tools: { listChanged: false } },
        serverInfo: SERVER_INFO,
        instructions:
          'MindFlow 是本地优先的页面 / 块知识库。数据来自前端导出的快照，是只读的；内容变化后需要在 MindFlow 里重新导出快照。',
      })
      return
    case 'notifications/initialized':
    case 'notifications/cancelled':
      return
    case 'ping':
      reply(id, {})
      return
    case 'tools/list':
      reply(id, { tools: TOOLS })
      return
    case 'tools/call': {
      const name = String(params?.name ?? '')
      const args = (params?.arguments ?? {}) as Record<string, unknown>
      try {
        reply(id, await callTool(name, args))
      } catch (error) {
        reply(id, textResult(error instanceof Error ? error.message : '工具执行失败', true))
      }
      return
    }
    default:
      if (id !== undefined) replyError(id, -32601, `未实现的方法：${method}`)
  }
}

function main() {
  process.stdin.setEncoding('utf8')
  let buffer = ''
  let queue = Promise.resolve()

  process.stdin.on('data', (chunk: string) => {
    buffer += chunk
    let index = buffer.indexOf('\n')
    while (index >= 0) {
      const line = buffer.slice(0, index).trim()
      buffer = buffer.slice(index + 1)
      if (line) {
        queue = queue.then(async () => {
          let message: RpcRequest
          try {
            message = JSON.parse(line) as RpcRequest
          } catch {
            replyError(null, -32700, 'JSON 解析失败')
            return
          }
          try {
            await handleRequest(message)
          } catch (error) {
            console.error('MCP 请求处理异常', error)
            if (message.id !== undefined) replyError(message.id, -32603, '内部错误')
          }
        })
      }
      index = buffer.indexOf('\n')
    }
  })

  process.stdin.on('end', () => {
    void queue.finally(() => process.exit(0))
  })

  console.error(`MindFlow MCP 服务已就绪（快照：${snapshotPath()}）`)
}

main()
