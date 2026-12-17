import type { Block, Folder, Library, Page } from '../types'
import { uid } from './tree'

/**
 * Markdown 库（vault）：把「页面 / 文件夹 / 引用 / 附件」统一成文件系统语义。
 *
 * - 一个页面 = 一个 .md 文件，所在目录 = 侧栏文件夹
 * - 导图页：结构是标准嵌套列表；块正文用 <!--note --> 注释块保存
 * - 文档页：正文是普通 Markdown；页面结构用 <!--outline --> 注释块保存
 * - frontmatter 保存页面 id、默认视图、折叠状态等运行时信息
 * - 引用写成 [[页面]] / [[页面#块id]]，入口写成 [页面](页面.md)
 * - 图片等附件在正文里就是链接（存文件服务），不再内嵌 base64
 *
 * 运行时仍然使用块树，Markdown 只作为唯一持久化格式，保证「能进能出」。
 */

export interface VaultData {
  version: 1
  /** 路径 → Markdown 内容，路径形如「产品/灵感.md」；带 .md 的才是页面 */
  files: Record<string, string>
  /** 空文件夹路径；有文件的目录可以从文件路径推导 */
  folders: string[]
  currentPath: string
  updatedAt: number
}

const SAFE_FALLBACK = '未命名页面'

/** 入口目标已删除时，用该前缀把原页面 id 写进链接，刷新后仍能识别为失效入口 */
const MISSING_ENTRY_PREFIX = 'mindflow-missing:'

/** 文件名不能带路径分隔符等特殊字符 */
const safeName = (value: string) =>
  value
    .replace(/[\\/:*?"<>|]/g, '／')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 80) || SAFE_FALLBACK

/** HTML 注释里不能出现 -->，转义后再写 */
const escapeComment = (text: string) => text.replace(/-->/g, '--\\>')
const unescapeComment = (text: string) => text.replace(/--\\>/g, '-->')

/** 块标题里的换行在列表行里用 <br> 表示 */
const inlineText = (text: string) => text.replace(/\n/g, '<br>')
const blockText = (text: string) => text.replace(/<br\s*\/?>/gi, '\n')

function folderPathOf(folderId: string, folders: Folder[]): string {
  const parts: string[] = []
  const seen = new Set<string>()
  let current = folders.find((folder) => folder.id === folderId)
  while (current && !seen.has(current.id)) {
    seen.add(current.id)
    parts.unshift(safeName(current.name))
    current = current.parentId ? folders.find((folder) => folder.id === current!.parentId) : undefined
  }
  return parts.join('/')
}

function serializeBlock(node: Block, depth: number, titleById: Map<string, string>, lines: string[]) {
  const pad = '  '.repeat(depth)
  const meta = [`b:${node.id}`]
  if (node.collapsed && node.children.length) meta.push('c')
  let content: string
  if (node.ref) {
    const title = titleById.get(node.ref.docId) ?? '?'
    content = node.ref.kind === 'node' ? `[[${title}#${node.ref.nodeId}]]` : `[[${title}]]`
  } else if (node.entry) {
    const title = titleById.get(node.entry)
    // 目标页面已删除：保留占位 id，刷新后仍是「入口已失效」，不会退化成普通文本
    content = title
      ? `[${title}](${title}.md)`
      : `[${inlineText(node.text.trim() || '已删除页面')}](${MISSING_ENTRY_PREFIX}${node.entry}.md)`
  } else {
    content = inlineText(node.text.trim())
  }
  lines.push(`${pad}- ${content} <!--${meta.join(' ')}-->`)

  const body = node.body?.replace(/\s+$/, '')
  if (body) {
    lines.push(`${pad}  <!--note`)
    for (const line of body.split('\n')) lines.push(`${pad}  ${escapeComment(line)}`)
    lines.push(`${pad}  -->`)
  }
  for (const child of node.children) serializeBlock(child, depth + 1, titleById, lines)
}

function serializePage(page: Page, titleById: Map<string, string>): string {
  const root = page.root
  const collapsed: string[] = []
  const walk = (node: Block) => {
    if (node.collapsed && node.children.length) collapsed.push(node.id)
    node.children.forEach(walk)
  }
  walk(root)

  const lines: string[] = ['---', `id: ${page.id}`, `view: ${page.view}`]
  if (page.updatedAt) lines.push(`updated: ${page.updatedAt}`)
  if (page.lastOpenedAt) lines.push(`opened: ${page.lastOpenedAt}`)
  if (collapsed.length) lines.push(`collapsed: ${collapsed.join(' ')}`)
  lines.push('---', '')
  lines.push(`# ${inlineText((root.text.trim() || page.title || SAFE_FALLBACK).replace(/\n/g, ' '))}`)
  lines.push('')

  const body = root.body?.replace(/\s+$/, '')
  const outline: string[] = []
  for (const child of root.children) serializeBlock(child, 0, titleById, outline)

  if (page.view === 'document') {
    // 文档页：正文就是标准 Markdown，结构放进注释块
    if (body) lines.push(body, '')
    if (outline.length) lines.push('<!--outline', ...outline, '-->', '')
  } else {
    // 导图页：结构就是标准嵌套列表，根正文放进注释块
    if (body) {
      lines.push('<!--body')
      for (const line of body.split('\n')) lines.push(escapeComment(line))
      lines.push('-->', '')
    }
    lines.push(...outline)
  }
  return `${lines.join('\n').replace(/\s+$/, '')}\n`
}

export function serializeLibrary(lib: Library): VaultData {
  const titleById = new Map(lib.docs.map((doc) => [doc.id, doc.title || SAFE_FALLBACK]))
  const folderPaths = new Map<string, string>()
  for (const folder of lib.folders) folderPaths.set(folder.id, folderPathOf(folder.id, lib.folders))

  const files: Record<string, string> = {}
  const docPaths = new Map<string, string>()
  const used = new Set<string>()
  for (const doc of lib.docs) {
    const dir = doc.folderId ? folderPaths.get(doc.folderId) ?? '' : ''
    const base = safeName(doc.title || doc.root.text || SAFE_FALLBACK)
    let name = base
    let suffix = 2
    while (used.has(`${dir}/${name}.md`)) name = `${base} ${suffix++}`
    used.add(`${dir}/${name}.md`)
    const path = dir ? `${dir}/${name}.md` : `${name}.md`
    docPaths.set(doc.id, path)
    files[path] = serializePage(doc, titleById)
  }

  const folders = new Set<string>()
  for (const path of Object.keys(files)) {
    const parts = path.split('/')
    parts.pop()
    let acc = ''
    for (const part of parts) {
      acc = acc ? `${acc}/${part}` : part
      folders.add(acc)
    }
  }
  for (const path of folderPaths.values()) if (path) folders.add(path)

  return {
    version: 1,
    files,
    folders: [...folders],
    currentPath: docPaths.get(lib.currentDocId) ?? Object.keys(files)[0] ?? '',
    updatedAt: Date.now(),
  }
}

interface ParsedPage {
  id: string
  title: string
  view: 'map' | 'document'
  updatedAt?: number
  lastOpenedAt?: number
  body: string
  blocks: Block[]
  collapsed: Set<string>
}

function parseItem(raw: string): Block {
  let content = raw
  let id: string | null = null
  let collapsed = false
  const meta = /<!--([^>]*?)-->\s*$/.exec(raw)
  if (meta && /(^|\s)b:/.test(meta[1])) {
    content = raw.slice(0, meta.index).trimEnd()
    for (const token of meta[1].trim().split(/\s+/)) {
      if (token.startsWith('b:')) id = token.slice(2)
      else if (token === 'c') collapsed = true
    }
  }

  const node: Block = { id: id || uid(), text: '', collapsed, children: [] }
  const ref = /^\[\[([^\]]+?)(?:#([^\]\s]+))?\]\]$/.exec(content)
  if (ref) {
    const title = ref[1].trim()
    node.ref = ref[2]
      ? { kind: 'node', docId: `@${title}`, nodeId: ref[2] }
      : { kind: 'doc', docId: `@${title}` }
    return node
  }
  // 路径用贪婪匹配：标题里可能带括号（如「会议纪要(1)」），不能在第一处 ) 就截断
  const entry = /^\[([^\]]*)\]\((.+\.md)\)$/.exec(content)
  if (entry) {
    node.text = entry[1]
    node.entry = `@${entry[2]}`
    return node
  }
  node.text = blockText(content.trim())
  return node
}

function parseOutline(lines: string[]): Block[] {
  const result: Block[] = []
  const stack: { indent: number; block: Block }[] = []
  let last: Block | null = null
  let index = 0

  while (index < lines.length) {
    const raw = lines[index]
    const trimmed = raw.trim()
    if (!trimmed) {
      index += 1
      continue
    }
    if (trimmed.startsWith('<!--note')) {
      const indent = raw.length - raw.trimStart().length
      const note: string[] = []
      index += 1
      while (index < lines.length && lines[index].trim() !== '-->') {
        note.push(unescapeComment(lines[index].slice(indent)))
        index += 1
      }
      index += 1
      if (last) {
        const body = note.join('\n').replace(/\s+$/, '')
        if (body) last.body = body
      }
      continue
    }
    const item = /^(\s*)[-*+] (.*)$/.exec(raw)
    if (!item) {
      index += 1
      continue
    }
    const indent = item[1].length
    const block = parseItem(item[2])
    while (stack.length && stack[stack.length - 1].indent >= indent) stack.pop()
    const parent = stack[stack.length - 1]?.block
    if (parent) parent.children.push(block)
    else result.push(block)
    stack.push({ indent, block })
    last = block
    index += 1
  }
  return result
}

function parsePage(md: string, path: string): ParsedPage {
  const lines = md.replace(/\r\n?/g, '\n').split('\n')
  let index = 0
  const front: Record<string, string> = {}
  if (lines[0]?.trim() === '---') {
    index = 1
    while (index < lines.length && lines[index].trim() !== '---') {
      const line = lines[index]
      const at = line.indexOf(':')
      if (at > 0) front[line.slice(0, at).trim()] = line.slice(at + 1).trim()
      index += 1
    }
    index += 1
  }

  const fileTitle = path.split('/').pop()?.replace(/\.md$/, '') ?? SAFE_FALLBACK
  let title = fileTitle
  while (index < lines.length && !lines[index].trim()) index += 1
  if (lines[index]?.startsWith('# ')) {
    title = blockText(lines[index].slice(2).trim()) || fileTitle
    index += 1
  }

  const view: 'map' | 'document' = front.view === 'document' ? 'document' : 'map'
  const collapsed = new Set((front.collapsed ?? '').split(/\s+/).filter(Boolean))
  const rest = lines.slice(index)

  const bodyLines: string[] = []
  let bodyComment: string[] | null = null
  let outlineLines: string[] | null = null
  for (let i = 0; i < rest.length; i += 1) {
    const trimmed = rest[i].trim()
    if (trimmed === '<!--outline') {
      outlineLines = []
      i += 1
      // 只认行首的闭合标记：块笔记的 --> 是缩进的，不能提前结束 outline
      while (i < rest.length && rest[i] !== '-->') {
        outlineLines.push(rest[i])
        i += 1
      }
      continue
    }
    if (trimmed === '<!--body') {
      bodyComment = []
      i += 1
      while (i < rest.length && rest[i] !== '-->') {
        bodyComment.push(unescapeComment(rest[i]))
        i += 1
      }
      continue
    }
    bodyLines.push(rest[i])
  }

  const blocks = outlineLines ? parseOutline(outlineLines) : view === 'map' ? parseOutline(bodyLines) : []
  const body = (view === 'document' ? bodyLines.join('\n') : (bodyComment?.join('\n') ?? '')).trim()

  return {
    id: front.id || uid(),
    title: title.trim() || SAFE_FALLBACK,
    view,
    updatedAt: front.updated ? Number(front.updated) : undefined,
    lastOpenedAt: front.opened ? Number(front.opened) : undefined,
    body,
    blocks,
    collapsed,
  }
}

export function parseLibrary(vault: VaultData): Library {
  const entries = Object.keys(vault.files ?? {}).map((path) => ({
    path,
    page: parsePage(vault.files[path] ?? '', path),
  }))

  const pathToId = new Map<string, string>()
  const titleToId = new Map<string, string>()
  for (const { path, page } of entries) {
    pathToId.set(path, page.id)
    if (!titleToId.has(page.title)) titleToId.set(page.title, page.id)
  }

  // 文件夹：文件所在目录 + 显式的空目录
  const dirs = new Set<string>(vault.folders ?? [])
  for (const path of Object.keys(vault.files ?? {})) {
    const parts = path.split('/')
    parts.pop()
    let acc = ''
    for (const part of parts) {
      acc = acc ? `${acc}/${part}` : part
      dirs.add(acc)
    }
  }
  const folderIdByPath = new Map<string, string>()
  const folders: Folder[] = []
  for (const dir of [...dirs].sort((a, b) => a.split('/').length - b.split('/').length)) {
    const parts = dir.split('/')
    const id = uid()
    folderIdByPath.set(dir, id)
    const parentPath = parts.slice(0, -1).join('/')
    folders.push({
      id,
      name: parts[parts.length - 1],
      parentId: parentPath ? folderIdByPath.get(parentPath) ?? null : null,
      createdAt: Date.now(),
    })
  }

  const docs: Page[] = entries.map(({ path, page }) => {
    const parts = path.split('/')
    parts.pop()
    const dir = parts.join('/')
    const root: Block = {
      id: page.id,
      text: page.title,
      collapsed: false,
      children: page.blocks,
      ...(page.body ? { body: page.body } : {}),
    }
    const applyCollapsed = (node: Block) => {
      if (page.collapsed.has(node.id)) node.collapsed = true
      node.children.forEach(applyCollapsed)
    }
    page.blocks.forEach(applyCollapsed)
    return {
      id: page.id,
      title: page.title,
      view: page.view,
      root,
      folderId: dir ? folderIdByPath.get(dir) ?? null : null,
      lastOpenedAt: page.lastOpenedAt,
      updatedAt: page.updatedAt ?? Date.now(),
    }
  })

  // 解析引用 / 入口：先按标题占位写入，再统一替换成页面 id
  for (const doc of docs) {
    const walk = (node: Block) => {
      if (node.ref && node.ref.docId.startsWith('@')) {
        const title = node.ref.docId.slice(1)
        const docId = titleToId.get(title) ?? ''
        node.ref =
          node.ref.kind === 'node'
            ? { kind: 'node', docId, nodeId: node.ref.nodeId }
            : { kind: 'doc', docId }
      }
      if (node.entry?.startsWith('@')) {
        const raw = node.entry.slice(1).replace(/\.md$/, '')
        if (raw.startsWith(MISSING_ENTRY_PREFIX)) {
          // 目标已删除的入口：把占位 id 还原成页面 id，继续按「失效入口」展示
          node.entry = raw.slice(MISSING_ENTRY_PREFIX.length)
        } else {
          // 标题里可能出现 % 等字符，decodeURIComponent 会抛 URIError；解码失败时按原样匹配，
          // 否则一处标题异常会让整库解析失败、刷新后回退到备份
          let title = raw
          try {
            title = decodeURIComponent(raw)
          } catch {
            title = raw
          }
          node.entry = titleToId.get(title) ?? titleToId.get(raw) ?? ''
        }
      }
      node.children.forEach(walk)
    }
    walk(doc.root)
  }

  return {
    version: 4,
    docs,
    folders,
    currentDocId: pathToId.get(vault.currentPath) ?? docs[0]?.id ?? '',
    updatedAt: vault.updatedAt ?? Date.now(),
  }
}
