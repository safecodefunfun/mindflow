import type { Block, Folder, Library, Page } from '../types'
import { createNode, sampleRoot, uid, walkNodes } from './tree'
import type { VaultData } from './vault'
import { parseLibrary as parseVaultLibrary, serializeLibrary as serializeVault } from './vault'

export const LIBRARY_KEY = 'mindflow.library.v3'
/** 最近一次自动备份（保存时写入上一版库） */
export const BACKUP_KEY = 'mindflow.library.v3.backup'
/** 旧版库结构，只读用于迁移，保留作为备份 */
export const V2_KEY = 'mindflow.library.v2'
/** 更早的单文档结构 */
export const LEGACY_KEY = 'mindflow.doc.v1'
/** Markdown 库：页面即 .md 文件，是当前的唯一数据源 */
export const VAULT_KEY = 'mindflow.vault.v1'
export const VAULT_BACKUP_KEY = 'mindflow.vault.v1.backup'

/** 思维导图标题始终跟随根节点文本 */
export const docTitleOf = (root: Block) => root.text.trim() || '未命名思维导图'

export function titleOfDoc(doc: Page): string {
  return doc.title.trim() || (doc.view === 'document' ? '未命名文档' : '未命名思维导图')
}

/** 生成库内唯一的文件标题（重名自动追加序号） */
export function uniqueDocTitle(docs: Page[], base: string, exceptDocId?: string): string {
  const used = new Set(
    docs
      .filter((doc) => doc.id !== exceptDocId)
      .map((doc) => titleOfDoc(doc)),
  )
  const value = base.trim() || '未命名文档'
  if (!used.has(value)) return value
  let index = 2
  while (used.has(`${value} ${index}`)) index += 1
  return `${value} ${index}`
}

/* ---------- 文件夹 ---------- */

export const ROOT_LABEL = '根目录'

/** 生成同父级下不重复的文件夹名 */
export function uniqueFolderName(
  folders: Folder[],
  base: string,
  parentId: string | null,
  exceptId?: string,
): string {
  const used = new Set(
    folders.filter((item) => item.parentId === parentId && item.id !== exceptId).map((item) => item.name),
  )
  const value = base.trim() || '新建文件夹'
  if (!used.has(value)) return value
  let index = 2
  while (used.has(`${value} ${index}`)) index += 1
  return `${value} ${index}`
}

/** 文件夹路径（用于搜索结果与移动菜单） */
export function folderPath(folders: Folder[], id: string | null | undefined): string {
  if (!id) return ROOT_LABEL
  const parts: string[] = []
  const seen = new Set<string>()
  let current = folders.find((item) => item.id === id)
  while (current && !seen.has(current.id)) {
    seen.add(current.id)
    parts.unshift(current.name)
    current = current.parentId
      ? folders.find((item) => item.id === current?.parentId)
      : undefined
  }
  return parts.length ? parts.join(' / ') : ROOT_LABEL
}

/** 文件夹自身及全部后代 id，用于阻止移动到自己的子树里 */
export function descendantFolderIds(folders: Folder[], id: string): Set<string> {
  const result = new Set<string>([id])
  let changed = true
  while (changed) {
    changed = false
    for (const folder of folders) {
      if (folder.parentId && result.has(folder.parentId) && !result.has(folder.id)) {
        result.add(folder.id)
        changed = true
      }
    }
  }
  return result
}

export function findFolder(folders: Folder[], id: string): Folder | null {
  return folders.find((item) => item.id === id) ?? null
}

export function createFolder(
  lib: Library,
  name: string,
  parentId: string | null,
): { lib: Library; folder: Folder } {
  const validParent = parentId && findFolder(lib.folders, parentId) ? parentId : null
  const folder: Folder = {
    id: uid(),
    name: uniqueFolderName(lib.folders, name, validParent),
    parentId: validParent,
    createdAt: Date.now(),
  }
  return {
    lib: { ...lib, folders: [...lib.folders, folder], updatedAt: Date.now() },
    folder,
  }
}

export function renameFolder(lib: Library, id: string, name: string): Library {
  const target = findFolder(lib.folders, id)
  if (!target) return lib
  const nextName = uniqueFolderName(lib.folders, name, target.parentId, id)
  if (nextName === target.name) return lib
  return {
    ...lib,
    folders: lib.folders.map((item) => (item.id === id ? { ...item, name: nextName } : item)),
    updatedAt: Date.now(),
  }
}

/** 删除文件夹：内容与子文件夹上移到父级，不丢数据 */
export function deleteFolder(lib: Library, id: string): Library {
  const target = findFolder(lib.folders, id)
  if (!target) return lib
  return {
    ...lib,
    folders: lib.folders
      .filter((item) => item.id !== id)
      .map((item) => (item.parentId === id ? { ...item, parentId: target.parentId } : item)),
    docs: lib.docs.map((doc) =>
      (doc.folderId ?? null) === id ? { ...doc, folderId: target.parentId } : doc,
    ),
    updatedAt: Date.now(),
  }
}

export function moveDocToFolder(lib: Library, docId: string, folderId: string | null): Library {
  const doc = findDoc(lib, docId)
  if (!doc) return lib
  const nextFolder = folderId && findFolder(lib.folders, folderId) ? folderId : null
  if ((doc.folderId ?? null) === nextFolder) return lib
  return {
    ...lib,
    docs: lib.docs.map((item) => (item.id === docId ? { ...item, folderId: nextFolder } : item)),
    updatedAt: Date.now(),
  }
}

/** 移动文件夹：不能移动到自身或后代里；同一父级下重名自动追加序号 */
export function moveFolder(lib: Library, id: string, parentId: string | null): Library {
  const target = findFolder(lib.folders, id)
  if (!target) return lib
  if (parentId && descendantFolderIds(lib.folders, id).has(parentId)) return lib
  const nextParent = parentId && findFolder(lib.folders, parentId) ? parentId : null
  const nextName = uniqueFolderName(lib.folders, target.name, nextParent, id)
  if (target.parentId === nextParent && target.name === nextName) return lib
  return {
    ...lib,
    folders: lib.folders.map((item) =>
      item.id === id ? { ...item, name: nextName, parentId: nextParent } : item,
    ),
    updatedAt: Date.now(),
  }
}

/** 校验并整理文件夹层级：丢弃无效父级与环 */
function normalizeFolders(input: unknown): Folder[] {
  if (!Array.isArray(input)) return []
  const raw = new Map<string, Folder>()
  for (const item of input) {
    const value = item as Folder | null
    if (!value || typeof value.id !== 'string' || !value.id || raw.has(value.id)) continue
    raw.set(value.id, {
      id: value.id,
      name: typeof value.name === 'string' && value.name.trim() ? value.name.trim() : '未命名文件夹',
      parentId: typeof value.parentId === 'string' ? value.parentId : null,
      createdAt: typeof value.createdAt === 'number' ? value.createdAt : Date.now(),
    })
  }
  const resolveParent = (id: string, parentId: string | null): string | null => {
    if (!parentId) return null
    const visited = new Set<string>([id])
    let cursor: string | null = parentId
    while (cursor) {
      if (!raw.has(cursor) || visited.has(cursor)) return null
      visited.add(cursor)
      cursor = raw.get(cursor)?.parentId ?? null
    }
    return parentId
  }
  return [...raw.values()].map((folder) => ({
    ...folder,
    parentId: resolveParent(folder.id, folder.parentId),
  }))
}

/** 清洗全库标题：重名自动加序号 */
export function ensureUniqueDocTitles(lib: Library): Library {
  const used = new Set<string>()
  let changed = false

  const docs = lib.docs.map((doc) => {
    const base = titleOfDoc(doc)
    let title = base
    let index = 2
    while (used.has(title)) {
      title = `${base} ${index}`
      index += 1
    }
    used.add(title)
    if (doc.view === 'document') {
      if (doc.title !== title || doc.root.text !== title) {
        changed = true
        return { ...doc, title, root: { ...doc.root, text: title } }
      }
      return doc
    }
    if (doc.root.text !== title || doc.title !== title) {
      changed = true
      return { ...doc, root: { ...doc.root, text: title }, title }
    }
    return doc
  })

  if (!changed) return lib
  return { ...lib, docs, updatedAt: Date.now() }
}

/** 页面是否以导图视图呈现 */
export const isMindmapDoc = (doc: Page): boolean => doc.view === 'map'
/** 页面是否以文档视图呈现 */
export const isMarkdownDoc = (doc: Page): boolean => doc.view === 'document'

export function makeMindmapDoc(title = '未命名思维导图'): Page {
  const root = createNode(title.trim() || '未命名思维导图')
  return { id: uid(), view: 'map', title: docTitleOf(root), root, updatedAt: Date.now() }
}

/** 文档视图的页面：正文保存在根块的 body 里 */
export function makeMarkdownDoc(title = '未命名文档', body = ''): Page {
  const value = title.trim() || '未命名文档'
  const root = createNode(value)
  return {
    id: uid(),
    view: 'document',
    title: value,
    root: { ...root, body },
    updatedAt: Date.now(),
  }
}

export function wrapRoot(root: Block, updatedAt = Date.now(), id = uid()): Page {
  return { id, view: 'map', title: docTitleOf(root), root, updatedAt }
}

const WELCOME_BODY = [
  '这是库里的第一个文档页面：页面本身是一个块，正文就保存在这个块里。',
  '',
  '## 导图与文档是同一个页面',
  '- 顶栏可以在「导图 / 文档」之间切换视图，内容始终是同一个页面',
  '- 导图视图编辑块结构，文档视图编辑页面正文',
  '- 文档视图下方的「页面结构」展示页面的块，点按可切回导图定位',
  '',
  '## 在导图中使用',
  '- 双击节点重命名，Tab 添加子节点，Enter 添加同级节点',
  '- 空格折叠 / 展开分支，方向键在节点间移动',
].join('\n')

export function sampleLibrary(): Library {
  const root = sampleRoot()
  const markdown = makeMarkdownDoc('使用指南', WELCOME_BODY)
  const map = wrapRoot(root)
  return {
    version: 4,
    docs: [map, markdown],
    folders: [],
    currentDocId: map.id,
    updatedAt: Date.now(),
  }
}

const isValidNode = (node: unknown): node is Block => {
  const value = node as Block | null
  return Boolean(value && typeof value.id === 'string' && Array.isArray(value.children))
}

/** 旧图片节点迁移：把图片嵌入节点笔记正文，节点本身保留标题 */
function embedImages(node: Block): Block {
  let changed = false
  const children = node.children.map((child) => {
    const next = embedImages(child)
    if (next !== child) changed = true
    return next
  })
  if (!node.image) {
    return changed ? { ...node, children } : node
  }
  const image = node.image
  const alt = (node.text.trim() || image.name || '图片').replace(/[[\]]/g, '')
  const embed = `![${alt}](${image.src})`
  const note = node.body ? `${node.body.replace(/\s+$/, '')}\n\n${embed}` : embed
  const next: Block = { ...node, children, body: note }
  delete next.image
  return next
}

/** 旧数据里的页面形状：v3 用 kind + 页面级 body，v4 用 view + 根块 body */
interface LegacyPage {
  id: string
  title?: string
  kind?: 'mindmap' | 'markdown'
  view?: 'map' | 'document'
  root?: Block
  body?: string
  folderId?: string | null
  lastOpenedAt?: number
  updatedAt?: number
}

/** 把 v3 的节点（note）与 v4 的块（body）统一成 Block */
function normalizeBlock(raw: unknown): Block | null {
  const value = raw as (Block & { note?: unknown }) | null
  if (!value || typeof value.id !== 'string' || !value.id) return null
  const children = Array.isArray(value.children)
    ? value.children.map(normalizeBlock).filter((item): item is Block => Boolean(item))
    : []
  const body =
    typeof value.body === 'string'
      ? value.body
      : typeof value.note === 'string'
        ? (value.note as string)
        : undefined
  return {
    id: value.id,
    text: typeof value.text === 'string' ? value.text : '',
    collapsed: Boolean(value.collapsed),
    children,
    ...(body ? { body } : {}),
    ...(typeof value.noteId === 'string' && value.noteId ? { noteId: value.noteId } : {}),
    ...(value.image ? { image: value.image } : {}),
  }
}

/** 修复缺失标题 / 当前页面指向，并把 v3 数据迁移成 v4 页面模型 */
function normalize(parsed: Library): Library {
  const seen = new Set<string>()
  const docs: Page[] = []
  // 旧数据没有 folders：补空数组，所有文件自然归入根级
  const folders = normalizeFolders((parsed as { folders?: unknown } | null)?.folders)
  const folderIds = new Set(folders.map((folder) => folder.id))
  for (const raw of parsed.docs ?? []) {
    const value = raw as unknown as LegacyPage | null
    if (!value || typeof value.id !== 'string' || seen.has(value.id)) continue
    const folderId =
      value.folderId && folderIds.has(value.folderId) ? value.folderId : null
    const lastOpenedAt =
      typeof value.lastOpenedAt === 'number' ? value.lastOpenedAt : (value.updatedAt ?? Date.now())
    const view: 'map' | 'document' =
      value.view === 'document' || value.kind === 'markdown' ? 'document' : 'map'
    const fallbackTitle = view === 'document' ? '未命名文档' : '未命名思维导图'
    const title = (typeof value.title === 'string' ? value.title : '').trim() || fallbackTitle

    if (view === 'document') {
      const base = normalizeBlock(value.root) ?? createNode(title)
      // v3 的文档正文存在页面级 body，优先级高于根块上的旧 note 字段
      const body =
        typeof value.body === 'string'
          ? value.body
          : typeof base.body === 'string'
            ? base.body
            : ''
      seen.add(value.id)
      docs.push({
        id: value.id,
        view: 'document',
        title,
        root: { ...base, text: title, body },
        folderId,
        lastOpenedAt,
        updatedAt: value.updatedAt ?? Date.now(),
      })
      continue
    }

    const root = normalizeBlock(value.root) ?? createNode(title)
    seen.add(value.id)
    const cleaned = embedImages(root)
    docs.push({
      id: value.id,
      view: 'map',
      title: docTitleOf(cleaned) || title,
      root: { ...cleaned, text: cleaned.text.trim() || title },
      folderId,
      lastOpenedAt,
      updatedAt: value.updatedAt ?? Date.now(),
    })
  }
  if (!docs.length) return sampleLibrary()
  const currentDocId = docs.some((doc) => doc.id === parsed.currentDocId)
    ? parsed.currentDocId
    : docs[0].id
  return ensureUniqueDocTitles({
    version: 4,
    docs,
    folders,
    currentDocId,
    updatedAt: parsed.updatedAt ?? Date.now(),
  })
}

/** v2（库 + 多文档）迁移到 v3：补 kind，图片节点写入 note */
function migrateV2(parsed: {
  docs?: Array<{ id: string; title?: string; root: Block; updatedAt?: number }>
  currentDocId?: string
  updatedAt?: number
}): Library | null {
  if (!Array.isArray(parsed.docs)) return null
  const docs: Page[] = []
  for (const item of parsed.docs) {
    if (!item || typeof item.id !== 'string' || !isValidNode(item.root)) continue
    const root = embedImages(item.root)
    docs.push({
      id: item.id,
      view: 'map',
      title: docTitleOf(root),
      root,
      updatedAt: item.updatedAt ?? Date.now(),
    })
  }
  if (!docs.length) return null
  return normalize({
    version: 4,
    docs,
    folders: [],
    currentDocId: parsed.currentDocId ?? docs[0].id,
    updatedAt: parsed.updatedAt ?? Date.now(),
  })
}

function persistTo(key: string, lib: Library) {
  try {
    localStorage.setItem(key, JSON.stringify(serializeVault(lib)))
  } catch {
    // 空间不足时仍以内存中的迁移结果继续
  }
}

/* ---------------------------------------------------------------- 仓库（Vault） */

/**
 * 仓库：一套独立的页面与文件夹，对应 Obsidian 的 vault。
 * 每个仓库单独占一个存储键，互不影响；知识库与 Ray 是全局的，不随仓库切换。
 *
 * 默认仓库沿用旧的存储键，升级后原有库直接当作「我的笔记」仓库，无需迁移。
 */
export const DEFAULT_VAULT_ID = 'default'
export const VAULTS_KEY = 'mindflow.vaults.v1'

export interface VaultMeta {
  id: string
  name: string
  createdAt: number
  /** browser：数据只存在浏览器；dir：绑定本地文件夹，页面写成 .md */
  storage?: 'browser' | 'dir'
  /** 本地文件夹名，用于列表展示 */
  dirName?: string
  /** 上次同步到磁盘的文件清单，用于清理改名 / 删除后残留的旧文件 */
  syncedFiles?: string[]
}

export interface VaultRegistry {
  version: 1
  currentId: string
  vaults: VaultMeta[]
}

export function vaultKeyOf(id: string): string {
  return id === DEFAULT_VAULT_ID ? VAULT_KEY : `mindflow.vault.${id}`
}

export function vaultBackupKeyOf(id: string): string {
  return id === DEFAULT_VAULT_ID ? VAULT_BACKUP_KEY : `mindflow.vault.${id}.backup`
}

/** 是否已有仓库索引：没有说明是安装后的第一次启动，需要先建立本地目录 */
export function hasVaultRegistry(): boolean {
  try {
    return localStorage.getItem(VAULTS_KEY) !== null
  } catch {
    return true
  }
}

export function loadVaultRegistry(): VaultRegistry {  try {
    const raw = localStorage.getItem(VAULTS_KEY)
    if (raw) {
      const parsed = JSON.parse(raw) as VaultRegistry
      if (parsed && Array.isArray(parsed.vaults) && parsed.vaults.length) {
        const currentId = parsed.vaults.some((vault) => vault.id === parsed.currentId)
          ? parsed.currentId
          : parsed.vaults[0].id
        return { version: 1, currentId, vaults: parsed.vaults }
      }
    }
  } catch {
    // 索引损坏时重建
  }
  const registry: VaultRegistry = {
    version: 1,
    currentId: DEFAULT_VAULT_ID,
    vaults: [{ id: DEFAULT_VAULT_ID, name: '我的笔记', createdAt: Date.now() }],
  }
  saveVaultRegistry(registry)
  return registry
}

export function saveVaultRegistry(registry: VaultRegistry) {
  try {
    localStorage.setItem(VAULTS_KEY, JSON.stringify(registry))
  } catch {
    // 忽略配额错误
  }
}

/** 新仓库的初始内容：一页说明，避免空库时没有可打开的页面 */
export function emptyVaultLibrary(name: string): Library {
  const doc = makeMarkdownDoc(
    '开始记录',
    `这是「${name}」仓库的第一页。\n\n- 左侧可以新建文件夹来整理页面\n- 顶栏可以在「导图 / 文档」之间切换视图\n- 换仓库不会影响其他仓库里的内容\n`,
  )
  return {
    version: 4,
    docs: [doc],
    folders: [],
    currentDocId: doc.id,
    updatedAt: Date.now(),
  }
}

export function clearVaultStorage(id: string) {
  try {
    localStorage.removeItem(vaultKeyOf(id))
    localStorage.removeItem(vaultBackupKeyOf(id))
  } catch {
    // 忽略
  }
}

/** 读取库：Markdown 库 → 备份 → 旧 JSON 库逐级迁移，旧键保留作为备份 */
export function loadLibrary(vaultId: string = DEFAULT_VAULT_ID): Library {
  const key = vaultKeyOf(vaultId)
  const backupKey = vaultBackupKeyOf(vaultId)

  try {
    const raw = localStorage.getItem(key)
    if (raw) {
      const lib = parseVaultLibrary(JSON.parse(raw) as VaultData)
      if (lib.docs.length) return lib
    }
  } catch {
    // 库损坏时继续尝试备份 / 旧版 / 示例
  }

  try {
    const raw = localStorage.getItem(backupKey)
    if (raw) {
      const lib = parseVaultLibrary(JSON.parse(raw) as VaultData)
      if (lib.docs.length) {
        persistTo(key, lib)
        return lib
      }
    }
  } catch {
    // 忽略备份解析错误
  }

  // 旧版单库数据只迁移到默认仓库，避免同一份旧库被灌进每个新仓库
  if (vaultId === DEFAULT_VAULT_ID) {
    try {
      const raw = localStorage.getItem(LIBRARY_KEY)
      if (raw) {
        const parsed = JSON.parse(raw) as Library
        if (parsed && Array.isArray(parsed.docs) && parsed.docs.length) {
          const lib = normalize(parsed)
          // 第一次启动新版：把旧 JSON 库迁移成 Markdown 库
          persistTo(key, lib)
          return lib
        }
      }
    } catch {
      // 数据损坏时继续尝试备份 / 旧版 / 示例
    }

    try {
      const raw = localStorage.getItem(BACKUP_KEY)
      if (raw) {
        const parsed = JSON.parse(raw) as Library
        if (parsed && Array.isArray(parsed.docs) && parsed.docs.length) {
          const lib = normalize(parsed)
          persistTo(key, lib)
          return lib
        }
      }
    } catch {
      // 忽略备份解析错误
    }

    try {
      const raw = localStorage.getItem(V2_KEY)
      if (raw) {
        const migrated = migrateV2(JSON.parse(raw))
        if (migrated) {
          persistTo(key, migrated)
          return migrated
        }
      }
    } catch {
      // 忽略 v2 数据解析错误
    }

    try {
      const raw = localStorage.getItem(LEGACY_KEY)
      if (raw) {
        const parsed = JSON.parse(raw) as { root?: unknown; updatedAt?: number }
        if (parsed?.root && isValidNode(parsed.root)) {
          const doc = wrapRoot(embedImages(parsed.root), parsed.updatedAt)
          const lib: Library = {
            version: 4,
            docs: [doc],
            folders: [],
            currentDocId: doc.id,
            updatedAt: Date.now(),
          }
          persistTo(key, lib)
          return lib
        }
      }
    } catch {
      // 忽略旧数据解析错误
    }
  }

  const lib = vaultId === DEFAULT_VAULT_ID ? sampleLibrary() : emptyVaultLibrary('新仓库')
  persistTo(key, lib)
  return lib
}

export function saveLibrary(lib: Library, vaultId: string = DEFAULT_VAULT_ID) {
  const key = vaultKeyOf(vaultId)
  const backupKey = vaultBackupKeyOf(vaultId)
  const payload = JSON.stringify(serializeVault(lib))
  try {
    // 先把上一版 Markdown 库写入备份，迁移 / 结构升级出问题时可回退
    const previous = localStorage.getItem(key)
    if (previous) localStorage.setItem(backupKey, previous)
  } catch {
    // 备份失败不阻断正常保存
  }
  localStorage.setItem(key, payload)
}

/** 显式写入备份（导入前调用） */
export function saveBackup(lib: Library, vaultId: string = DEFAULT_VAULT_ID) {
  try {
    localStorage.setItem(vaultBackupKeyOf(vaultId), JSON.stringify(serializeVault(lib)))
  } catch {
    // 忽略备份失败
  }
}

export const findDoc = (lib: Library, id: string): Page | null =>
  lib.docs.find((doc) => doc.id === id) ?? null

export const currentDocOf = (lib: Library): Page => findDoc(lib, lib.currentDocId) ?? lib.docs[0]

export interface FlatNode {
  node: Block
  depth: number
}

/** 按先序展开整棵树 */
export function flattenNodes(root: Block): FlatNode[] {
  const result: FlatNode[] = []
  const walk = (node: Block, depth: number) => {
    result.push({ node, depth })
    for (const child of node.children) walk(child, depth + 1)
  }
  walk(root, 0)
  return result
}

/** 返回从根到目标节点的祖先 id 路径（含根，不含目标）；找不到返回 null */
export function revealPath(root: Block, id: string): string[] | null {
  if (root.id === id) return []
  for (const child of root.children) {
    const path = revealPath(child, id)
    if (path) return [root.id, ...path]
  }
  return null
}

/** 把全库中关联到 docId 的节点标题同步为页面标题 */
function syncLinkedNoteTitles(docs: Page[], docId: string, title: string): Page[] {
  let changed = false
  const next = docs.map((doc) => {
    let touched = false
    const walk = (node: Block): Block => {
      const children = node.children.map(walk)
      const text = node.noteId === docId ? title : node.text
      if (text === node.text && children.every((child, index) => child === node.children[index])) {
        return node
      }
      touched = true
      return { ...node, text, children }
    }
    const root = walk(doc.root)
    if (!touched) return doc
    changed = true
    return {
      ...doc,
      root,
      title: doc.view === 'map' ? docTitleOf(root) : doc.title,
      updatedAt: Date.now(),
    }
  })
  return changed ? next : docs
}

/** 删除页面后清理其他节点上指向它的关联，节点保留为普通节点 */
export function unlinkNoteReferences(docs: Page[], noteId: string): Page[] {
  let changed = false
  const clean = (node: Block): Block => {
    const children = node.children.map(clean)
    if (node.noteId !== noteId) {
      return children.every((child, index) => child === node.children[index])
        ? node
        : { ...node, children }
    }
    changed = true
    const next = { ...node, children }
    delete next.noteId
    return next
  }
  const next = docs.map((doc) => {
    const root = clean(doc.root)
    return root === doc.root ? doc : { ...doc, root, updatedAt: Date.now() }
  })
  return changed ? next : docs
}

/** 替换某个页面的根块；标题跟随根块文字，并同步关联节点的标题 */
export function updateMindmapRoot(lib: Library, docId: string, root: Block): Library {
  const active = findDoc(lib, docId)
  if (!active) return lib
  const title = docTitleOf(root)
  const docs = lib.docs.map((doc) =>
    doc.id === docId
      ? { ...doc, root, title, updatedAt: Date.now() }
      : doc,
  )
  return { ...lib, docs: syncLinkedNoteTitles(docs, docId, title), updatedAt: Date.now() }
}

/**
 * 重命名页面：页面标题是唯一来源，根块文字跟随标题。
 * unique=false 用于标题输入过程中的实时保存，失焦时再统一去重。
 */
export function renameDoc(
  lib: Library,
  docId: string,
  nextTitle: string,
  options?: { unique?: boolean },
): Library {
  const target = findDoc(lib, docId)
  if (!target) return lib
  const raw = nextTitle.trim()
  if (!raw) return lib
  const title =
    options?.unique === false ? raw : uniqueDocTitle(lib.docs, raw, docId)
  const titleChanged = target.title !== title || target.root.text !== title

  let changed = false
  const renamed = lib.docs.map((doc) => {
    if (doc.id !== docId || !titleChanged) return doc
    changed = true
    return {
      ...doc,
      title,
      root: { ...doc.root, text: title },
      updatedAt: Date.now(),
    }
  })
  if (titleChanged) {
    return { ...lib, docs: syncLinkedNoteTitles(renamed, docId, title), updatedAt: Date.now() }
  }
  return changed ? { ...lib, docs: renamed, updatedAt: Date.now() } : lib
}

/** 写入页面正文（文档视图的正文保存在根块 body 里） */
export function updatePageBody(lib: Library, docId: string, body: string): Library {
  const target = findDoc(lib, docId)
  if (!target || target.root.body === body) return lib
  return {
    ...lib,
    docs: lib.docs.map((doc) =>
      doc.id === docId
        ? { ...doc, root: { ...doc.root, body }, updatedAt: Date.now() }
        : doc,
    ),
    updatedAt: Date.now(),
  }
}

export interface LibraryStats {
  docs: number
  mindmaps: number
  markdowns: number
  nodes: number
  notes: number
  images: number
}

export function libraryStats(lib: Library): LibraryStats {
  let nodes = 0
  let notes = 0
  let images = 0
  const countImages = (text: string) => {
    images += (text.match(/!\[[^\]]*\]\(data:image\//g) ?? []).length
  }
  for (const doc of lib.docs) {
    walkNodes(doc.root, (node) => {
      nodes += 1
      if (node.body?.trim()) {
        notes += 1
        countImages(node.body)
      }
    })
  }
  return {
    docs: lib.docs.length,
    mindmaps: lib.docs.filter((doc) => doc.view === 'map').length,
    markdowns: lib.docs.filter((doc) => doc.view === 'document').length,
    nodes,
    notes,
    images,
  }
}

const isValidNodeShape = (node: unknown): node is Block => {
  if (!node || typeof node !== 'object') return false
  const value = node as Block & { note?: unknown }
  if (typeof value.id !== 'string' || !value.id) return false
  if (typeof value.text !== 'string' || !Array.isArray(value.children)) return false
  if (value.body !== undefined && typeof value.body !== 'string') return false
  // 兼容 v3 的节点笔记字段
  if (value.note !== undefined && typeof value.note !== 'string') return false
  if (value.noteId !== undefined && typeof value.noteId !== 'string') return false
  return value.children.every(isValidNodeShape)
}

function validateLibraryValue(lib: unknown): string | null {
  if (!lib || typeof lib !== 'object') return '库内容为空或格式不正确'
  const value = lib as Library
  if (!Array.isArray(value.docs) || !value.docs.length) return '库文件中没有可导入的页面'
  const docIds = new Set<string>()
  for (const raw of value.docs) {
    const doc = raw as unknown as LegacyPage
    if (!doc || typeof doc.id !== 'string' || !doc.id) return '存在缺少 id 的页面'
    if (docIds.has(doc.id)) return `页面 id 重复：${doc.id}`
    docIds.add(doc.id)
    const view = doc.view === 'document' || doc.kind === 'markdown' ? 'document' : 'map'
    if (view === 'document') {
      const hasBody =
        typeof doc.body === 'string' ||
        (doc.root && typeof doc.root.body === 'string')
      if (typeof doc.title !== 'string' || !hasBody) {
        return '文档页面缺少标题或正文'
      }
      continue
    }
    if (!isValidNodeShape(doc.root)) {
      return '页面块结构不正确'
    }
  }
  return null
}

export interface LibraryFilePayload {
  app: 'MindFlow'
  format: 'mindflow-library'
  version: 3 | 4
  exportedAt: string
  library: Library
}

export function makeLibraryFile(lib: Library): LibraryFilePayload {
  return {
    app: 'MindFlow',
    format: 'mindflow-library',
    version: 4,
    exportedAt: new Date().toISOString(),
    library: lib,
  }
}

/** 解析库文件：校验版本与结构，返回规范化后的库 */
export function parseLibraryFile(
  text: string,
): { library: Library } | { error: string } {
  let parsed: unknown
  try {
    parsed = JSON.parse(text)
  } catch {
    return { error: '文件不是有效的 JSON' }
  }
  const payload = parsed as { library?: unknown; version?: unknown }
  const rawLibrary =
    payload && typeof payload.library === 'object' && payload.library
      ? payload.library
      : parsed
  const version =
    (rawLibrary as { version?: unknown } | null)?.version ?? payload?.version
  if (version !== 3 && version !== 4) {
    return { error: `不支持的文件版本：${String(version ?? '未知')}，当前支持 v3 / v4` }
  }
  const error = validateLibraryValue(rawLibrary)
  if (error) return { error }
  return { library: normalize(rawLibrary as Library) }
}

/** 合并导入：为导入内容重新分配文件与节点 id，避免与当前库冲突 */
export function mergeLibraries(base: Library, incoming: Library): Library {
  const docIdMap = new Map<string, string>()
  const nodeIdMaps = new Map<string, Map<string, string>>()
  for (const doc of incoming.docs) {
    docIdMap.set(doc.id, uid())
    // 页面不论哪种视图都可能有块（文档视图的页面结构），引用目标同样要换 id
    const map = new Map<string, string>()
    walkNodes(doc.root, (node) => map.set(node.id, uid()))
    nodeIdMaps.set(doc.id, map)
  }

  // 导入的文件夹也分配新 id，避免与当前库冲突
  const folderIdMap = new Map<string, string>()
  for (const folder of incoming.folders ?? []) folderIdMap.set(folder.id, uid())
  const folders: Folder[] = (incoming.folders ?? []).map((folder) => ({
    ...folder,
    id: folderIdMap.get(folder.id) as string,
    parentId: folder.parentId ? (folderIdMap.get(folder.parentId) ?? null) : null,
  }))

  const cloneNode = (node: Block, oldDocId: string): Block => {
    const idMap = nodeIdMaps.get(oldDocId)
    const next: Block = {
      ...node,
      id: idMap?.get(node.id) ?? uid(),
      children: node.children.map((child) => cloneNode(child, oldDocId)),
    }
    if (node.noteId) {
      const mapped = docIdMap.get(node.noteId)
      if (mapped) next.noteId = mapped
      else delete next.noteId
    }
    return next
  }

  const clones: Page[] = incoming.docs.map((doc) => {
    const id = docIdMap.get(doc.id) as string
    const folderId = doc.folderId ? (folderIdMap.get(doc.folderId) ?? null) : null
    return {
      ...doc,
      id,
      folderId,
      root: cloneNode(doc.root, doc.id),
      updatedAt: Date.now(),
    }
  })

  const currentDocId = base.docs.some((doc) => doc.id === base.currentDocId)
    ? base.currentDocId
    : base.docs[0].id
  return ensureUniqueDocTitles({
    version: 4,
    docs: [...base.docs, ...clones],
    folders: [...base.folders, ...folders],
    currentDocId,
    updatedAt: Date.now(),
  })
}
