import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { Library, Block, Page } from './types'
import {
  collectIds,
  createNode,
  findNode,
  findParent,
  insertChild,
  removeNode,
  toggleCollapsed,
  updateNode,
  updateBody,
  updateText,
} from './lib/tree'
import {
  createFolder,
  currentDocOf,
  deleteFolder,
  descendantFolderIds,
  ensureUniqueDocTitles,
  findDoc,
  clearVaultStorage,
  emptyVaultLibrary,
  folderPath,
  hasVaultRegistry,
  loadLibrary,
  loadVaultRegistry,
  makeMarkdownDoc,
  makeMindmapDoc,
  makeLibraryFile,
  mergeLibraries,
  moveDocToFolder,
  moveFolder,
  renameDoc,
  renameFolder,
  revealPath,
  saveBackup,
  saveLibrary,
  saveVaultRegistry,
  titleOfDoc,
  uniqueDocTitle,
  unlinkNoteReferences,
  updatePageBody,
  updateMindmapRoot,
} from './lib/library'
import type { VaultMeta, VaultRegistry } from './lib/library'
import {
  ensureDirectoryPermission,
  loadDirectoryHandle,
  localVaultSupported,
  pickLocalVault,
  readLocalLibrary,
  removeDirectoryHandle,
  saveDirectoryHandle,
  writeLocalLibrary,
} from './lib/local-vault'
import { MindMapCanvas } from './components/MindMapCanvas'
import { NoteEditor } from './components/NoteEditor'
import { DocSidebar } from './components/DocSidebar'
import { NoteLinkPicker } from './components/NoteLinkPicker'
import { LibraryFileModal } from './components/LibraryFileModal'
import { TabBar } from './components/TabBar'
import type { TabItem } from './components/TabBar'
import { Ribbon } from './components/Ribbon'
import type { RailSection } from './components/Ribbon'
import { KbSidebar } from './components/KbSidebar'
import { CreateKbModal } from './components/CreateKbModal'
import { StatusBar } from './components/StatusBar'
import { SyncBadge } from './components/SyncBadge'
import { MarkdownReadingView } from './components/MarkdownReadingView'
import { KnowledgeBaseView } from './components/KnowledgeBaseView'
import { SettingsModal } from './components/SettingsModal'
import { SettingsView } from './components/SettingsView'
import { VaultModal } from './components/VaultModal'
import { VaultSetup } from './components/VaultSetup'
import { KbPickerModal } from './components/KbPickerModal'
import { RAY_NOTES_SCOPE, RayView } from './components/RayView'
import type { KbMeta } from './lib/kb-types'
import {
  createKbMeta,
  deleteKbMeta,
  findKbMeta,
  getKbMetas,
  renameKbMeta,
  subscribeKbMetas,
} from './lib/kb-meta'
import { addTextSource } from './lib/kb-ingest'
import { listSources, deleteKbData } from './lib/kb-store'
import { deleteKbFile } from './lib/kb-files'
import { exportMcpSnapshot, isMcpAutoSync } from './lib/mcp-export'
import { makeVaultZip } from './lib/vault-zip'
import { loadNoteMode, saveNoteMode } from './lib/note-mode'
import type { NoteMode } from './lib/note-mode'
import { isAutoSyncEnabled, isSyncConfigured, runSync } from './lib/sync'
import { markSyncDirty, subscribeSyncApplied, subscribeSyncDirty } from './lib/sync-events'
import {
  BookOpenIcon,
  CheckIcon,
  CloseIcon,
  ColumnsIcon,
  DatabaseIcon,
  FilePlusIcon,
  MindMapIcon,
  RedoIcon,
  UndoIcon,
} from './components/icons'

interface HistoryEntry {
  lib: Library
  /** 历史项所属范围：具体文档 id，或 library（结构 / 文件夹 / 导入等全局操作） */
  scope: string
}

interface NavEntry {
  docId: string
  nodeId?: string
  pane: 'main' | 'split'
}

/**
 * 安装后第一次启动：仓库索引还不存在，先引导选择本地笔记目录。
 * 在模块加载时判断一次，避免 StrictMode 重复执行初始化时误判。
 */
const FIRST_RUN = !hasVaultRegistry()

const TABS_KEY = 'mindflow.tabs.v1'

function readTabIds(lib: Library, kbIds: Set<string>): string[] {
  try {
    const raw = localStorage.getItem(TABS_KEY)
    if (raw === null) return [lib.currentDocId]
    const parsed = JSON.parse(raw) as { tabs?: unknown }
    const ids = Array.isArray(parsed.tabs) ? parsed.tabs : []
    const seen = new Set<string>()
    const valid = ids.filter((id): id is string => {
      if (typeof id !== 'string' || !(findDoc(lib, id) || kbIds.has(id)) || seen.has(id)) return false
      seen.add(id)
      return true
    })
    // 存过标签但全部失效（如删除后又导入）时，回到当前文档
    if (ids.length && !valid.length) return [lib.currentDocId]
    return valid
  } catch {
    return [lib.currentDocId]
  }
}

const kbIdSet = () => new Set(getKbMetas().map((kb) => kb.id))

/** 节点及其子节点、笔记 → 知识库资料正文 */
function nodeToKbText(root: Block): string {
  const lines: string[] = []
  const walk = (node: Block, depth: number) => {
    const indent = '  '.repeat(depth)
    lines.push(`${indent}- ${node.text.trim() || '空白节点'}`)
    if (node.body?.trim()) {
      for (const line of node.body.split('\n')) lines.push(`${indent}  ${line}`)
    }
    for (const child of node.children) walk(child, depth + 1)  }
  walk(root, 0)
  return lines.join('\n')
}

function App() {
  // 仓库索引要先于库内容初始化：每个仓库是一套独立的页面与文件夹
  const [vaults, setVaults] = useState<VaultRegistry>(() => loadVaultRegistry())
  const vaultsRef = useRef(vaults)
  vaultsRef.current = vaults
  const vaultIdRef = useRef(vaults.currentId)
  /** 本地文件夹仓库的目录句柄缓存 */
  const localHandles = useRef(new Map<string, FileSystemDirectoryHandle>())
  /** 写盘串行队列，避免并发写同一个文件 */
  const fsQueue = useRef<Promise<void>>(Promise.resolve())
  const [vaultOpen, setVaultOpen] = useState(false)
  /** 首次启动的本地目录引导 */
  const [setupOpen, setSetupOpen] = useState(FIRST_RUN)
  const [setupBusy, setSetupBusy] = useState(false)
  const [setupError, setSetupError] = useState<string | null>(null)

  const [lib, setLib] = useState<Library>(() => {
    const loaded = loadLibrary(vaults.currentId)
    // 刷新后恢复标签：如果保存的标签里没有当前文档，把当前文档切到第一个文档标签
    const stored = readTabIds(loaded, kbIdSet())
    const firstDoc = stored.find((id) => Boolean(findDoc(loaded, id)))
    if (firstDoc && !stored.includes(loaded.currentDocId)) {
      return { ...loaded, currentDocId: firstDoc }
    }
    return loaded
  })
  const libRef = useRef(lib)
  libRef.current = lib

  const [kbMetas, setKbMetas] = useState<KbMeta[]>(() => getKbMetas())
  const [tabs, setTabs] = useState<string[]>(() => readTabIds(lib, kbIdSet()))
  const tabsRef = useRef(tabs)
  tabsRef.current = tabs
  const [splitDocId, setSplitDocId] = useState<string | null>(null)
  const splitDocIdRef = useRef<string | null>(splitDocId)
  splitDocIdRef.current = splitDocId
  const [activePane, setActivePane] = useState<'main' | 'split'>('main')
  const activePaneRef = useRef(activePane)
  activePaneRef.current = activePane
  const [readingDocs, setReadingDocs] = useState<string[]>([])
  const [navPast, setNavPast] = useState<NavEntry[]>([])
  const [navFuture, setNavFuture] = useState<NavEntry[]>([])
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false)
  // 三个一级入口：Ray 问答 / 知识库 / 笔记（思维导图与文档）
  const [section, setSection] = useState<RailSection>('ray')
  const sectionRef = useRef(section)
  sectionRef.current = section
  const rayOpen = section === 'ray'
  const [activeKbId, setActiveKbId] = useState<string | null>(() => {
    const first = readTabIds(lib, kbIdSet())[0]
    return first && findKbMeta(first) ? first : null
  })
  const activeKbIdRef = useRef(activeKbId)
  activeKbIdRef.current = activeKbId
  const [settingsOpen, setSettingsOpen] = useState(false)
  const [settingsPageOpen, setSettingsPageOpen] = useState(false)
  const [modelVersion, setModelVersion] = useState(0)
  const [kbPickNode, setKbPickNode] = useState<{ docId: string; nodeId: string } | null>(null)

  const mainDoc = currentDocOf(lib)
  const currentVaultName =
    vaults.vaults.find((vault) => vault.id === vaults.currentId)?.name ?? '我的笔记'
  const splitDoc = splitDocId ? findDoc(lib, splitDocId) ?? null : null
  const doc = activePane === 'split' && splitDoc ? splitDoc : mainDoc
  const activeDocIdRef = useRef(doc.id)
  activeDocIdRef.current = doc.id

  const activeKb = useMemo(
    () => kbMetas.find((kb) => kb.id === activeKbId) ?? null,
    [kbMetas, activeKbId],
  )

  useEffect(() => subscribeKbMetas(() => setKbMetas(getKbMetas())), [])

  useEffect(() => {
    if (activeKbId && !activeKb) {
      setActiveKbId(null)
      activeKbIdRef.current = null
    }
  }, [activeKbId, activeKb])

  const [past, setPast] = useState<HistoryEntry[]>([])
  const [future, setFuture] = useState<HistoryEntry[]>([])
  const pastRef = useRef(past)
  const futureRef = useRef(future)
  pastRef.current = past
  futureRef.current = future
  /** 连续输入合并：同 key / 同范围且间隔小于阈值时只更新当前步 */
  const lastCoalesceRef = useRef<{ key: string; scope: string; time: number } | null>(null)
  /** 撤销 / 重做后递增，Markdown 编辑器据此重新挂载以显示历史内容 */
  const [editorEpoch, setEditorEpoch] = useState(0)

  const [selectedIds, setSelectedIds] = useState<string[]>([])
  const selectedId = selectedIds.length ? selectedIds[selectedIds.length - 1] : null
  const [editingId, setEditingId] = useState<string | null>(null)
  const [editingDraft, setEditingDraft] = useState('')
  const [fitNonce, setFitNonce] = useState(0)
  const [focusRequest, setFocusRequest] = useState<{ id: string; nonce: number } | null>(null)
  const focusCounter = useRef(0)
  const [helpOpen, setHelpOpen] = useState(false)
  const [libraryFileOpen, setLibraryFileOpen] = useState(false)
  const [createKbOpen, setCreateKbOpen] = useState(false)
  const [noteMode, setNoteMode] = useState<NoteMode>(() => loadNoteMode())
  /** 添加子节点时的选择弹层：链接已有笔记或改为新建笔记 */
  const [notePick, setNotePick] = useState<{
    target: { kind: 'child'; parentId: string } | { kind: 'sibling'; siblingId: string }
    variant: Exclude<NoteMode, 'creation'>
  } | null>(null)
  /** 本次新建、等待输入标题后再创建笔记页面的节点 */
  const pendingNoteNodes = useRef<Set<string>>(new Set())
  // Ray 会话：检索范围 / 消息保存在 Ray 自己的线程里
  const [rayScope, setRayScope] = useState<string[] | null>(null)
  const [markdownOrigin, setMarkdownOrigin] = useState<string | null>(null)
  const [noteNodeId, setNoteNodeId] = useState<string | null>(null)
  const [notePaneOpen, setNotePaneOpen] = useState(false)
  const noteCloseTimer = useRef<number | null>(null)
  const noteOpenFrame = useRef<number | null>(null)
  const [toast, setToast] = useState<string | null>(null)
  const toastTimer = useRef<number | null>(null)
  const storageWarned = useRef(false)

  const showToast = useCallback((message: string) => {
    setToast(message)
    if (toastTimer.current) window.clearTimeout(toastTimer.current)
    toastTimer.current = window.setTimeout(() => setToast(null), 2400)
  }, [])

  useEffect(
    () => () => {
      if (toastTimer.current) window.clearTimeout(toastTimer.current)
    },
    [],
  )

  const rootNow = useCallback(() => {
    const active = findDoc(libRef.current, activeDocIdRef.current) ?? currentDocOf(libRef.current)
    return active.view === 'map' ? active.root : null
  }, [])

  /**
   * 写入库并记录历史。
   * scope 默认是当前文档；结构 / 文件夹 / 导入等全局操作传 'library'。
   * coalesceKey 相同且间隔小于 700ms 的连续输入合并为一步。
   */
  const commit = useCallback(
    (next: Library, options?: { scope?: string; coalesceKey?: string }) => {
      const previous = libRef.current
      if (next === previous) return
      const scope = options?.scope ?? activeDocIdRef.current
      const key = options?.coalesceKey ?? null
      const now = Date.now()
      const last = lastCoalesceRef.current
      const merge = Boolean(
        key && last && last.key === key && last.scope === scope && now - last.time < 700,
      )
      if (merge) {
        lastCoalesceRef.current = { key: key as string, scope, time: now }
        if (futureRef.current.length) {
          futureRef.current = []
          setFuture([])
        }
      } else {
        const nextPast = [...pastRef.current, { lib: previous, scope }].slice(-80)
        pastRef.current = nextPast
        futureRef.current = []
        setPast(nextPast)
        setFuture([])
        lastCoalesceRef.current = key ? { key, scope, time: now } : null
      }
      libRef.current = next
      setLib(next)
    },
    [],
  )

  /** 只替换当前思维导图的根节点，并同步入口文档标题 */
  const commitRoot = useCallback(
    (root: Block) => {
      const current = libRef.current
      const active =
        findDoc(current, activeDocIdRef.current) ?? currentDocOf(current)
      if (active.view !== 'map' || root === active.root) return
      commit(updateMindmapRoot(current, active.id, root))
    },
    [commit],
  )

  const undo = useCallback(() => {
    const items = pastRef.current
    if (!items.length) return
    const entry = items[items.length - 1]
    const activeId = activeDocIdRef.current
    // 撤销范围：只能撤销全局操作或当前文件的历史，避免误撤其他文件
    if (entry.scope !== 'library' && entry.scope !== activeId) return
    lastCoalesceRef.current = null
    const nextPast = items.slice(0, -1)
    const nextFuture = [{ lib: libRef.current, scope: entry.scope }, ...futureRef.current].slice(0, 80)
    pastRef.current = nextPast
    futureRef.current = nextFuture
    libRef.current = entry.lib
    setPast(nextPast)
    setFuture(nextFuture)
    setLib(entry.lib)
    setEditorEpoch((value) => value + 1)
    setEditingId(null)
    setEditingDraft('')
    setSelectedIds([])
  }, [])

  const redo = useCallback(() => {
    const items = futureRef.current
    if (!items.length) return
    const entry = items[0]
    const activeId = activeDocIdRef.current
    if (entry.scope !== 'library' && entry.scope !== activeId) return
    lastCoalesceRef.current = null
    const nextFuture = items.slice(1)
    const nextPast = [...pastRef.current, { lib: libRef.current, scope: entry.scope }].slice(-80)
    pastRef.current = nextPast
    futureRef.current = nextFuture
    libRef.current = entry.lib
    setPast(nextPast)
    setFuture(nextFuture)
    setLib(entry.lib)
    setEditorEpoch((value) => value + 1)
    setEditingId(null)
    setEditingDraft('')
    setSelectedIds([])
  }, [])

  const canUndo = Boolean(
    past.length &&
      (past[past.length - 1].scope === 'library' || past[past.length - 1].scope === doc.id),
  )
  const canRedo = Boolean(
    future.length &&
      (future[0].scope === 'library' || future[0].scope === doc.id),
  )

  // 自动保存整个库；绑定本地文件夹的仓库同时把页面写回磁盘
  useEffect(() => {
    const timer = window.setTimeout(() => {
      const vaultId = vaultIdRef.current
      try {
        saveLibrary(lib, vaultId)
        storageWarned.current = false
        markSyncDirty()
      } catch {
        if (!storageWarned.current) {
          storageWarned.current = true
          showToast('本地存储空间不足，内容可能未保存')
        }
      }

      const meta = vaultsRef.current.vaults.find((vault) => vault.id === vaultId)
      if (meta?.storage !== 'dir') return
      const snapshot = lib
      const previous = meta.syncedFiles ?? []
      fsQueue.current = fsQueue.current
        .then(async () => {
          let handle = localHandles.current.get(vaultId)
          if (!handle) {
            handle = (await loadDirectoryHandle(vaultId)) ?? undefined
            if (handle) localHandles.current.set(vaultId, handle)
          }
          if (!handle) return
          if (!(await ensureDirectoryPermission(handle))) return
          const result = await writeLocalLibrary(handle, snapshot, previous)
          if (!result.written && !result.removed) return
          const registry = vaultsRef.current
          const next: VaultRegistry = {
            ...registry,
            vaults: registry.vaults.map((vault) =>
              vault.id === vaultId ? { ...vault, syncedFiles: result.files } : vault,
            ),
          }
          saveVaultRegistry(next)
          vaultsRef.current = next
          setVaults(next)
        })
        .catch((error) => {
          console.error('写入本地仓库失败', error)
        })
    }, 240)
    return () => window.clearTimeout(timer)
  }, [lib, showToast])

  // MCP 自动同步：开启后，停止编辑约 4 秒把最新快照写到本地服务端
  useEffect(() => {
    if (!isMcpAutoSync()) return
    const timer = window.setTimeout(() => {
      void exportMcpSnapshot()
    }, 4000)
    return () => window.clearTimeout(timer)
  }, [lib])

  // 服务器自动双向同步：编辑停止后节流一次，启动 / 回到前台时各补一次拉取
  useEffect(() => {
    let timer: number | null = null
    const schedule = (delay = 6000) => {
      if (!isAutoSyncEnabled() || !isSyncConfigured()) return
      if (timer) window.clearTimeout(timer)
      timer = window.setTimeout(() => {
        timer = null
        void runSync().then((result) => {
          if (!result.ok && !result.skipped) console.warn('自动同步失败：', result.error)
        })
      }, delay)
    }
    const offDirty = subscribeSyncDirty(() => schedule())
    const onSettings = () => schedule(1200)
    const onVisible = () => {
      if (!document.hidden) schedule(800)
    }
    window.addEventListener('mindflow:sync-settings', onSettings)
    document.addEventListener('visibilitychange', onVisible)
    // 前台定时拉取：另一端（手机）改完后，即使本端一直开着不动也能在 60 秒内看到。
    // 之前只有切回前台 / 编辑 / 启动才触发 —— 两端同时开着时，一端的改动在另一端
    // 不会自动出现（用户反馈：「桌面有 ZYNQ，Android 没有」，反向同理）。
    const poll = window.setInterval(() => {
      if (document.hidden) return
      if (!isAutoSyncEnabled() || !isSyncConfigured()) return
      void runSync().then((result) => {
        if (!result.ok && !result.skipped) console.warn('自动同步失败：', result.error)
      })
    }, 60_000)
    schedule(2500)
    return () => {
      if (timer) window.clearTimeout(timer)
      window.clearInterval(poll)
      offDirty()
      window.removeEventListener('mindflow:sync-settings', onSettings)
      document.removeEventListener('visibilitychange', onVisible)
    }
  }, [])

  // 同步把远端数据合并回本地后，重新加载当前仓库与知识库元信息
  useEffect(
    () =>
      subscribeSyncApplied(() => {
        const registry = loadVaultRegistry()
        vaultsRef.current = registry
        vaultIdRef.current = registry.currentId
        setVaults(registry)
        const loaded = loadLibrary(registry.currentId)
        libRef.current = loaded
        setLib(loaded)
        setKbMetas(getKbMetas())
        setEditorEpoch((value) => value + 1)
        setEditingId(null)
        setEditingDraft('')
        setSelectedIds([])
        const alive = tabsRef.current.filter(
          (id) => Boolean(findDoc(loaded, id)) || kbIdSet().has(id),
        )
        setTabs(alive.length ? alive : [loaded.currentDocId])
      }),
    [],
  )

  /* ---------- 仓库（Vault）：新建 / 切换 / 重命名 / 删除 ---------- */
  /** 切仓库后清掉只属于旧仓库的界面状态 */
  const resetVaultSession = useCallback((nextLib: Library, keepSection = false) => {
    libRef.current = nextLib
    setLib(nextLib)
    setTabs([])
    setSplitDocId(null)
    setActivePane('main')
    setReadingDocs([])
    setNavPast([])
    setNavFuture([])
    pastRef.current = []
    futureRef.current = []
    setPast([])
    setFuture([])
    setSelectedIds([])
    setEditingId(null)
    setEditingDraft('')
    setEditorEpoch((value) => value + 1)
    setNoteNodeId(null)
    setNotePaneOpen(false)
    if (!keepSection) setSection('notes')
  }, [])

  const switchVault = useCallback(
    (id: string) => {
      const registry = vaultsRef.current
      if (id === registry.currentId) {
        setVaultOpen(false)
        return
      }
      const meta = registry.vaults.find((vault) => vault.id === id)
      saveLibrary(libRef.current, registry.currentId)
      const next: VaultRegistry = { ...registry, currentId: id }
      saveVaultRegistry(next)
      vaultsRef.current = next
      vaultIdRef.current = id
      setVaults(next)

      const applyFromCache = () => {
        resetVaultSession(loadLibrary(id))
        setVaultOpen(false)
      }

      if (meta?.storage !== 'dir') {
        applyFromCache()
        return
      }

      void (async () => {
        try {
          let handle = localHandles.current.get(id)
          if (!handle) {
            handle = (await loadDirectoryHandle(id)) ?? undefined
            if (handle) localHandles.current.set(id, handle)
          }
          if (handle && (await ensureDirectoryPermission(handle, 'read'))) {
            const { lib: loaded } = await readLocalLibrary(handle)
            if (loaded.docs.length) {
              saveLibrary(loaded, id)
              resetVaultSession(loaded)
              setVaultOpen(false)
              return
            }
          }
        } catch (error) {
          console.error('读取本地仓库失败', error)
        }
        applyFromCache()
      })()
    },
    [resetVaultSession],
  )

  /** 把某个目录注册成新仓库并切过去 */
  const openLocalVault = useCallback(async () => {
    if (!localVaultSupported()) {
      showToast('当前浏览器不支持打开本地文件夹，请用 Chrome 或 Edge')
      return
    }
    let handle: FileSystemDirectoryHandle | null = null
    try {
      handle = await pickLocalVault()
    } catch (error) {
      showToast(error instanceof Error ? error.message : '打开文件夹失败')
      return
    }
    if (!handle) return
    try {
      const { lib: loaded, files } = await readLocalLibrary(handle)
      if (!loaded.docs.length) {
        showToast('这个文件夹里没有 .md 文件')
        return
      }
      const id = `d${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`
      await saveDirectoryHandle(id, handle)
      localHandles.current.set(id, handle)
      saveLibrary(loaded, id)
      const registry = vaultsRef.current
      saveLibrary(libRef.current, registry.currentId)
      const meta: VaultMeta = {
        id,
        name: handle.name,
        createdAt: Date.now(),
        storage: 'dir',
        dirName: handle.name,
        syncedFiles: files,
      }
      const next: VaultRegistry = {
        ...registry,
        vaults: [...registry.vaults, meta],
        currentId: id,
      }
      saveVaultRegistry(next)
      vaultsRef.current = next
      vaultIdRef.current = id
      setVaults(next)
      resetVaultSession(loaded)
      setVaultOpen(false)
      showToast(`已打开本地仓库「${handle.name}」`)
    } catch (error) {
      console.error('打开本地仓库失败', error)
      showToast(error instanceof Error ? error.message : '打开本地仓库失败')
    }
  }, [resetVaultSession, showToast])

  /** 首次启动：把用户选的文件夹注册成笔记仓库并进入笔记 */
  const setupLocalVault = useCallback(async () => {
    if (!localVaultSupported()) {
      setSetupError('当前环境不支持打开本地文件夹，请使用桌面版或 Chrome / Edge')
      return
    }
    let handle: FileSystemDirectoryHandle | null = null
    try {
      handle = await pickLocalVault()
    } catch (error) {
      setSetupError(error instanceof Error ? error.message : '打开文件夹失败')
      return
    }
    if (!handle) return

    setSetupBusy(true)
    setSetupError(null)
    try {
      const { lib: loaded, files } = await readLocalLibrary(handle)
      // 空文件夹直接用一页「开始记录」起步；已有 .md 则全部导入
      const initial = loaded.docs.length ? loaded : emptyVaultLibrary(handle.name)
      const id = `d${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`
      await saveDirectoryHandle(id, handle)
      localHandles.current.set(id, handle)
      saveLibrary(initial, id)

      const meta: VaultMeta = {
        id,
        name: handle.name,
        createdAt: Date.now(),
        storage: 'dir',
        dirName: handle.name,
        syncedFiles: files,
      }
      const registry = vaultsRef.current
      // 全新安装只有默认的浏览器仓库：直接替换，避免空仓库干扰
      const next: VaultRegistry = FIRST_RUN
        ? { version: 1, currentId: id, vaults: [meta] }
        : { ...registry, currentId: id, vaults: [...registry.vaults, meta] }
      saveVaultRegistry(next)
      vaultsRef.current = next
      vaultIdRef.current = id
      setVaults(next)
      resetVaultSession(initial)
      // 直接打开第一页，进入笔记就能开始写
      setActiveKbId(null)
      activeKbIdRef.current = null
      setTabs(initial.docs.length ? [initial.currentDocId] : [])
      setSetupOpen(false)
      showToast(`笔记将保存到「${handle.name}」`)
    } catch (error) {
      console.error('设置本地笔记目录失败', error)
      setSetupError(error instanceof Error ? error.message : '设置本地笔记目录失败')
    } finally {
      setSetupBusy(false)
    }
  }, [resetVaultSession, showToast])

  /** 从磁盘重新读取当前仓库（外部编辑器改过文件时用） */
  const reloadLocalVault = useCallback(
    async (id: string) => {
      try {
        let handle = localHandles.current.get(id)
        if (!handle) {
          handle = (await loadDirectoryHandle(id)) ?? undefined
          if (handle) localHandles.current.set(id, handle)
        }
        if (!handle) {
          showToast('找不到这个文件夹的访问权限，请重新打开')
          return
        }
        if (!(await ensureDirectoryPermission(handle, 'read'))) {
          showToast('没有读取权限')
          return
        }
        const { lib: loaded, files } = await readLocalLibrary(handle)
        if (!loaded.docs.length) {
          showToast('文件夹里没有 .md 文件')
          return
        }
        saveLibrary(loaded, id)
        const registry = vaultsRef.current
        const next: VaultRegistry = {
          ...registry,
          vaults: registry.vaults.map((vault) =>
            vault.id === id ? { ...vault, syncedFiles: files } : vault,
          ),
        }
        saveVaultRegistry(next)
        vaultsRef.current = next
        setVaults(next)
        if (registry.currentId === id) resetVaultSession(loaded)
        showToast(`已从磁盘重新读取「${loaded.docs.length} 页」`)
      } catch (error) {
        console.error('重新读取本地仓库失败', error)
        showToast('重新读取失败')
      }
    },
    [resetVaultSession, showToast],
  )

  const createVault = useCallback(
    (name: string) => {
      const trimmed = name.trim() || '新仓库'
      const meta: VaultMeta = {
        id: `v${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`,
        name: trimmed,
        createdAt: Date.now(),
        storage: 'browser',
      }
      saveLibrary(emptyVaultLibrary(trimmed), meta.id)
      const registry = vaultsRef.current
      saveLibrary(libRef.current, registry.currentId)
      const next: VaultRegistry = { ...registry, vaults: [...registry.vaults, meta] }
      saveVaultRegistry(next)
      vaultsRef.current = next
      setVaults(next)
      switchVault(meta.id)
    },
    [switchVault],
  )

  const renameVault = useCallback((id: string, name: string) => {
    const trimmed = name.trim()
    if (!trimmed) return
    const registry = vaultsRef.current
    const next: VaultRegistry = {
      ...registry,
      vaults: registry.vaults.map((vault) =>
        vault.id === id ? { ...vault, name: trimmed } : vault,
      ),
    }
    saveVaultRegistry(next)
    vaultsRef.current = next
    setVaults(next)
  }, [])

  const deleteVault = useCallback(
    (id: string) => {
      const registry = vaultsRef.current
      if (registry.vaults.length <= 1) return
      const meta = registry.vaults.find((vault) => vault.id === id)
      if (meta?.storage === 'dir') {
        localHandles.current.delete(id)
        void removeDirectoryHandle(id)
      }
      const remaining = registry.vaults.filter((vault) => vault.id !== id)
      const next: VaultRegistry = {
        ...registry,
        vaults: remaining,
        currentId: registry.currentId === id ? remaining[0].id : registry.currentId,
      }
      clearVaultStorage(id)
      saveVaultRegistry(next)
      vaultsRef.current = next
      setVaults(next)
      if (registry.currentId === id) {
        vaultIdRef.current = next.currentId
        resetVaultSession(loadLibrary(next.currentId))
      }
    },
    [resetVaultSession],
  )

  // 启动时如果当前仓库绑定了本地文件夹，异步从磁盘同步一次
  useEffect(() => {
    const registry = vaultsRef.current
    const meta = registry.vaults.find((vault) => vault.id === registry.currentId)
    if (meta?.storage !== 'dir') return
    let alive = true
    void (async () => {
      try {
        const handle = await loadDirectoryHandle(meta.id)
        if (!handle || !alive) return
        localHandles.current.set(meta.id, handle)
        const permission = await (handle as any).queryPermission?.({ mode: 'read' })
        if (permission !== 'granted' || !alive) return
        const { lib: loaded, files } = await readLocalLibrary(handle)
        if (!alive || !loaded.docs.length) return
        saveLibrary(loaded, meta.id)
        resetVaultSession(loaded, true)
        const current = vaultsRef.current
        const next: VaultRegistry = {
          ...current,
          vaults: current.vaults.map((vault) =>
            vault.id === meta.id ? { ...vault, syncedFiles: files } : vault,
          ),
        }
        saveVaultRegistry(next)
        vaultsRef.current = next
        setVaults(next)
      } catch (error) {
        console.error('恢复本地仓库失败', error)
      }
    })()
    return () => {
      alive = false
    }
  }, [resetVaultSession])

  useEffect(() => {
    document.title = `${titleOfDoc(doc)} · MindFlow`
  }, [doc])

  // 切换文件时兜底去重：标题输入过程中允许临时编辑，离开时保证库内唯一
  useEffect(() => {
    const current = libRef.current
    const next = ensureUniqueDocTitles(current)
    if (next === current) return
    libRef.current = next
    setLib(next)
  }, [doc.id])

  const resetNotePane = useCallback(() => {
    if (noteCloseTimer.current) {
      window.clearTimeout(noteCloseTimer.current)
      noteCloseTimer.current = null
    }
    if (noteOpenFrame.current) {
      window.cancelAnimationFrame(noteOpenFrame.current)
      noteOpenFrame.current = null
    }
    setNoteNodeId(null)
    setNotePaneOpen(false)
  }, [])

  /** 打开某篇内容；节点引用会展开祖先链并居中 */
  const openDoc = useCallback(
    (
      docId: string,
      options?: {
        fit?: boolean
        nodeId?: string
        edit?: boolean
        pane?: 'main' | 'split'
        record?: boolean
      },
    ) => {
      const current = libRef.current
      let target = findDoc(current, docId)
      if (!target) {
        showToast('目标不存在')
        return
      }
      setSection('notes')
      if (activeKbIdRef.current) {
        setActiveKbId(null)
        activeKbIdRef.current = null
      }
      const pane = options?.pane ?? (activePaneRef.current === 'split' ? 'split' : 'main')
      const previous = findDoc(current, activeDocIdRef.current) ?? currentDocOf(current)
      if (target.view === 'document' && previous.view === 'map') {
        setMarkdownOrigin(previous.id)
      }
      // 记录前进 / 后退导航（标签切换与节点跳转都算一次位置变化）
      if (options?.record !== false) {
        const entry: NavEntry = {
          docId: previous.id,
          nodeId: selectedId ?? undefined,
          pane: activePaneRef.current,
        }
        setNavPast((items) => {
          const last = items[items.length - 1]
          if (last && last.docId === entry.docId && last.nodeId === entry.nodeId && last.pane === entry.pane) {
            return items
          }
          return [...items.slice(-49), entry]
        })
        setNavFuture([])
      }

      let docs = current.docs
      // 定位到块时，文档视图的页面切回导图视图再选中
      if (target.view === 'document' && options?.nodeId) {
        target = { ...target, view: 'map' }
        docs = docs.map((item) => (item.id === docId ? (target as Page) : item))
      }
      let targetNode: Block | null = null
      if (options?.nodeId) {
        targetNode = findNode(target.root, options.nodeId)
        if (!targetNode) {
          showToast('目标块不存在')
          return
        }
        let root = target.root
        for (const id of revealPath(target.root, targetNode.id) ?? []) {
          root = updateNode(root, id, (node) => (node.collapsed ? { ...node, collapsed: false } : node))
        }
        if (root !== target.root) {
          docs = current.docs.map((item) =>
            item.id === target.id ? { ...item, root, updatedAt: Date.now() } : item,
          )
        }
      }

      if (activeDocIdRef.current !== docId) {
        // 切换文件时结束连续输入，撤销范围按文件重新计算
        lastCoalesceRef.current = null
      }
      // 记录最近打开时间（视图行为，不进入撤销栈）
      docs = docs.map((item) =>
        item.id === docId ? { ...item, lastOpenedAt: Date.now() } : item,
      )

      const nextDocId = pane === 'split' ? current.currentDocId : docId
      if (current.currentDocId !== nextDocId || docs !== current.docs) {
        const next: Library = { ...current, docs, currentDocId: nextDocId, updatedAt: Date.now() }
        libRef.current = next
        setLib(next)
      }

      setTabs((items) => (items.includes(docId) ? items : [...items, docId]))
      if (pane === 'split') {
        setSplitDocId(docId)
        setActivePane('split')
        activePaneRef.current = 'split'
      } else {
        setActivePane('main')
        activePaneRef.current = 'main'
      }
      activeDocIdRef.current = docId

      resetNotePane()
      setEditingId(null)
      setEditingDraft('')

      if (target.view === 'document') {
        setSelectedIds([])
        return
      }

      if (targetNode) {
        setSelectedIds([targetNode.id])
        focusCounter.current += 1
        setFocusRequest({ id: targetNode.id, nonce: focusCounter.current })
        if (options?.edit) {
          setEditingId(targetNode.id)
          setEditingDraft(targetNode.text)
        }
      } else {
        setSelectedIds([target.root.id])
        if (options?.fit !== false) setFitNonce((value) => value + 1)
      }
    },
    [resetNotePane, selectedId, showToast],
  )

  /** 切换页面的默认视图：导图 / 文档 */
  const switchPageView = useCallback(
    (pageId: string, view: 'map' | 'document') => {
      const current = libRef.current
      const target = findDoc(current, pageId)
      if (!target || target.view === view) return
      commit(
        {
          ...current,
          docs: current.docs.map((doc) => (doc.id === pageId ? { ...doc, view } : doc)),
          updatedAt: Date.now(),
        },
        { scope: pageId },
      )
      resetNotePane()
      setFitNonce((value) => value + 1)
    },
    [commit, resetNotePane],
  )

  /** 文档视图里点结构大纲：切回导图并选中对应块 */
  const openBlockInMap = useCallback(
    (pageId: string, blockId: string) => {
      const current = libRef.current
      const target = findDoc(current, pageId)
      if (!target) return
      if (target.view !== 'map') {
        commit(
          {
            ...current,
            docs: current.docs.map((doc) => (doc.id === pageId ? { ...doc, view: 'map' } : doc)),
            updatedAt: Date.now(),
          },
          { scope: pageId },
        )
      }
      openDoc(pageId, { nodeId: blockId, fit: false })
    },
    [commit, openDoc],
  )

  /** 打开知识库：关闭分屏，在当前主区域显示详情页 */
  const openKb = useCallback(
    (kbId: string) => {
      if (!findKbMeta(kbId)) {
        showToast('知识库不存在')
        return
      }
      setSection('kb')
      setActiveKbId(kbId)
      activeKbIdRef.current = kbId
      setSplitDocId(null)
      splitDocIdRef.current = null
      setActivePane('main')
      activePaneRef.current = 'main'
      setTabs((items) => (items.includes(kbId) ? items : [...items, kbId]))
      resetNotePane()
      setEditingId(null)
      setEditingDraft('')
      setSelectedIds([])
      setHelpOpen(false)
    },
    [resetNotePane, showToast],
  )

  /** 切换标签：若标签已在分屏中则激活分屏，否则在当前栏打开 */
  const activateTab = useCallback(
    (docId: string) => {
      if (findKbMeta(docId)) {
        openKb(docId)
        return
      }
      if (!findDoc(libRef.current, docId)) return
      if (splitDocIdRef.current === docId) {
        setActivePane('split')
        activePaneRef.current = 'split'
        activeDocIdRef.current = docId
        return
      }
      if (activePaneRef.current === 'split' && splitDocIdRef.current) {
        // 分屏中点到主栏正在显示的文档时，只激活主栏，避免两栏重复
        if (docId === libRef.current.currentDocId) {
          setActivePane('main')
          activePaneRef.current = 'main'
          activeDocIdRef.current = docId
          return
        }
        setSplitDocId(docId)
        splitDocIdRef.current = docId
        activeDocIdRef.current = docId
        setTabs((items) => (items.includes(docId) ? items : [...items, docId]))
        return
      }
      openDoc(docId, { pane: 'main' })
    },
    [openDoc, openKb],
  )

  /** 关闭标签：当前标签关闭后激活相邻标签；全部关闭则进入空状态 */
  const closeTab = useCallback(
    (docId: string) => {
      const list = tabsRef.current
      if (!list.includes(docId)) return
      const remaining = list.filter((id) => id !== docId)
      setTabs(remaining)

      const index = list.indexOf(docId)
      const closingKb = Boolean(findKbMeta(docId))
      const wasActive = closingKb
        ? activeKbIdRef.current === docId
        : activeDocIdRef.current === docId || libRef.current.currentDocId === docId

      // 关掉分屏里的文档时先退出分屏，避免分屏继续指向不存在的标签
      if (splitDocIdRef.current === docId) {
        splitDocIdRef.current = null
        setSplitDocId(null)
        setActivePane('main')
        activePaneRef.current = 'main'
        activeDocIdRef.current = libRef.current.currentDocId
      }

      // 关的不是当前内容：只收起标签即可
      if (!wasActive) return

      const nextId = remaining[Math.min(index, remaining.length - 1)]
      if (!nextId) {
        // 没有剩余标签：知识库标签关完后回到笔记空状态，currentDocId 保持不变
        if (closingKb) {
          setActiveKbId(null)
          activeKbIdRef.current = null
          setSection('notes')
        }
        return
      }

      // 相邻标签是知识库：激活知识库，避免把知识库 id 写进 currentDocId
      if (findKbMeta(nextId)) {
        setActiveKbId(nextId)
        activeKbIdRef.current = nextId
        setSection('kb')
        return
      }
      if (findDoc(libRef.current, nextId)) {
        setActiveKbId(null)
        activeKbIdRef.current = null
        setSection('notes')
        setLib((current) => {
          if (current.currentDocId === nextId) return current
          const next = { ...current, currentDocId: nextId }
          libRef.current = next
          return next
        })
        activeDocIdRef.current = nextId
        setActivePane('main')
        activePaneRef.current = 'main'
      }
    },
    [],
  )

  /** 前进 / 后退：在最近打开的文档与节点之间跳转 */
  const goBack = useCallback(() => {
    if (!navPast.length) return
    const entry = navPast[navPast.length - 1]
    setNavPast((items) => items.slice(0, -1))
    setNavFuture((items) => [
      { docId: doc.id, nodeId: selectedId ?? undefined, pane: activePaneRef.current },
      ...items,
    ].slice(0, 50))
    openDoc(entry.docId, {
      nodeId: entry.nodeId,
      pane: entry.pane,
      record: false,
      fit: !entry.nodeId,
    })
  }, [doc.id, navPast, openDoc, selectedId])

  const goForward = useCallback(() => {
    if (!navFuture.length) return
    const entry = navFuture[0]
    setNavFuture((items) => items.slice(1))
    setNavPast((items) => [
      ...items.slice(-49),
      { docId: doc.id, nodeId: selectedId ?? undefined, pane: activePaneRef.current },
    ])
    openDoc(entry.docId, {
      nodeId: entry.nodeId,
      pane: entry.pane,
      record: false,
      fit: !entry.nodeId,
    })
  }, [doc.id, navFuture, openDoc, selectedId])

  /** 左右分屏 */
  const toggleSplit = useCallback(() => {
    if (splitDocIdRef.current) {
      setSplitDocId(null)
      splitDocIdRef.current = null
      setActivePane('main')
      activePaneRef.current = 'main'
      return
    }
    setSplitDocId(doc.id)
    splitDocIdRef.current = doc.id
    setActivePane('split')
    activePaneRef.current = 'split'
  }, [doc.id])

  const activatePane = useCallback((pane: 'main' | 'split', docId: string) => {
    setActivePane(pane)
    activePaneRef.current = pane
    activeDocIdRef.current = docId
  }, [])


  const changeNoteMode = useCallback((mode: NoteMode) => {
    setNoteMode(mode)
    saveNoteMode(mode)
  }, [])

  /** 在指定位置插入节点；noteId 存在时节点即为关联笔记 */
  const insertNode = useCallback(
    (
      target: { kind: 'child'; parentId: string } | { kind: 'sibling'; siblingId: string },
      text: string,
      noteId?: string,
    ) => {
      const root = rootNow()
      if (!root) return null
      let parentId: string
      let index: number | undefined
      if (target.kind === 'child') {
        if (!findNode(root, target.parentId)) return null
        parentId = target.parentId
      } else {
        const parent = findParent(root, target.siblingId)
        if (!parent) return null
        parentId = parent.id
        const at = parent.children.findIndex((child) => child.id === target.siblingId)
        index = at >= 0 ? at + 1 : undefined
      }
      const node = createNode(text)
      if (noteId) node.noteId = noteId
      let next = updateNode(root, parentId, (item) =>
        item.collapsed ? { ...item, collapsed: false } : item,
      )
      next = insertChild(next, parentId, node, index)
      commitRoot(next)
      setSelectedIds([node.id])
      return node
    },
    [commitRoot, rootNow],
  )

  /** 新建笔记节点：先进入编辑，标题确认后再创建笔记页面 */
  const startNewNoteNode = useCallback(
    (target: { kind: 'child'; parentId: string } | { kind: 'sibling'; siblingId: string }) => {
      const node = insertNode(target, '')
      if (!node) return
      pendingNoteNodes.current.add(node.id)
      setEditingId(node.id)
      setEditingDraft('')
    },
    [insertNode],
  )

  const startEdit = useCallback(
    (id: string) => {
      const root = rootNow()
      if (!root) return
      const node = findNode(root, id)
      if (!node) return
      if (node.noteId) {
        showToast(
          findDoc(libRef.current, node.noteId)
            ? '该节点已关联笔记，标题跟随笔记'
            : '关联的笔记已删除',
        )
        return
      }
      setSelectedIds([id])
      setEditingId(id)
      setEditingDraft(node.text)
    },
    [rootNow, showToast],
  )

  /** 添加子节点：按节点模式决定直接新建笔记，还是先弹出链接选择 */
  const addChild = useCallback(
    (parentId: string) => {
      const root = rootNow()
      if (!root || !findNode(root, parentId)) return
      const target = { kind: 'child' as const, parentId }
      if (noteMode === 'creation') startNewNoteNode(target)
      else setNotePick({ target, variant: noteMode })
    },
    [noteMode, rootNow, startNewNoteNode],
  )

  const addSibling = useCallback(
    (id: string) => {
      const root = rootNow()
      if (!root) return
      const parent = findParent(root, id)
      if (!parent) {
        addChild(id)
        return
      }
      const target = { kind: 'sibling' as const, siblingId: id }
      if (noteMode === 'creation') startNewNoteNode(target)
      else setNotePick({ target, variant: noteMode })
    },
    [addChild, noteMode, rootNow, startNewNoteNode],
  )

  const createNoteFromPicker = useCallback(() => {
    const pick = notePick
    if (!pick) return
    setNotePick(null)
    startNewNoteNode(pick.target)
  }, [notePick, startNewNoteNode])

  const linkNoteFromPicker = useCallback(
    (docId: string) => {
      const pick = notePick
      if (!pick) return
      const targetDoc = findDoc(libRef.current, docId)
      if (!targetDoc) {
        showToast('笔记不存在')
        return
      }
      setNotePick(null)
      insertNode(pick.target, titleOfDoc(targetDoc), docId)
    },
    [insertNode, notePick, showToast],
  )

  const removeNodeById = useCallback(
    (id: string) => {
      const root = rootNow()
      if (!root) return
      if (id === root.id) {
        showToast('根节点不可删除')
        return
      }
      if (!findNode(root, id)) return
      const parent = findParent(root, id)
      const siblingIds = parent?.children.map((child) => child.id) ?? []
      const index = siblingIds.indexOf(id)
      const nextId = parent ? (siblingIds[index + 1] ?? siblingIds[index - 1] ?? parent.id) : null
      commitRoot(removeNode(root, id))
      setEditingId(null)
      setEditingDraft('')
      setSelectedIds(nextId ? [nextId] : [])
    },
    [commitRoot, rootNow, showToast],
  )

  /** 批量删除：根节点保留，其余按顺序移除 */
  const removeNodesByIds = useCallback(
    (ids: string[]) => {
      const root = rootNow()
      if (!root) return
      const removable = ids.filter((id) => id !== root.id)
      if (!removable.length) {
        showToast('根节点不可删除')
        return
      }
      let next = root
      for (const id of removable) next = removeNode(next, id)
      if (next === root) return
      commitRoot(next)
      setEditingId(null)
      setEditingDraft('')
      setSelectedIds([])
    },
    [commitRoot, rootNow, showToast],
  )

  const commitText = useCallback(
    (id: string, text: string) => {
      const root = rootNow()
      if (!root) return
      const node = findNode(root, id)
      setEditingId(null)
      setEditingDraft('')
      if (!node) return
      if (node.noteId) return
      const value = text.trim()
      if (!value) {
        // 空节点保留，仅显式删除（Delete / 删除按钮）才移除
        if (id === root.id) {
          if (root.text !== '中心主题') commitRoot(updateText(root, id, '中心主题'))
        } else if (node.text !== '') {
          commitRoot(updateText(root, id, ''))
        }
        return
      }
      if (pendingNoteNodes.current.has(id)) {
        // 新节点标题确认后创建笔记页面，并把节点变成该笔记的关联节点
        pendingNoteNodes.current.delete(id)
        const current = libRef.current
        const noteTitle = uniqueDocTitle(current.docs, value)
        const note = makeMarkdownDoc(noteTitle)
        const nextRoot = updateNode(root, id, (item) => ({
          ...item,
          text: noteTitle,
          noteId: note.id,
        }))
        const withNote: Library = {
          ...current,
          docs: [...current.docs, note],
          updatedAt: Date.now(),
        }
        commit(updateMindmapRoot(withNote, activeDocIdRef.current, nextRoot), {
          scope: 'library',
        })
        showToast(`已新建笔记「${noteTitle}」`)
        return
      }
      if (node.text === value) return
      commitRoot(updateText(root, id, value))
    },
    [commit, commitRoot, rootNow, showToast],
  )

  const cancelEdit = useCallback(() => {
    // Esc 仅取消本次输入，新建的空节点同样保留
    setEditingId(null)
    setEditingDraft('')
  }, [])

  const toggleNode = useCallback(
    (id: string) => {
      const root = rootNow()
      if (!root) return
      const node = findNode(root, id)
      if (!node) return
      commitRoot(toggleCollapsed(root, id))
    },
    [commitRoot, rootNow],
  )

  const openNote = useCallback(
    (id: string) => {
      if (noteNodeId) {
        if (noteNodeId !== id) showToast('请先关闭当前笔记，再打开其他节点')
        return
      }
      if (noteCloseTimer.current) {
        window.clearTimeout(noteCloseTimer.current)
        noteCloseTimer.current = null
      }
      setNoteNodeId(id)
      setNotePaneOpen(false)
      if (noteOpenFrame.current) window.cancelAnimationFrame(noteOpenFrame.current)
      // 分栏先以收起态挂载，再在下一帧打开，保证宽度与位移动画都能触发
      noteOpenFrame.current = window.requestAnimationFrame(() => {
        noteOpenFrame.current = window.requestAnimationFrame(() => setNotePaneOpen(true))
      })
      setHelpOpen(false)
    },
    [noteNodeId, showToast],
  )

  const closeNote = useCallback(
    (note: string) => {
      const id = noteNodeId
      if (!id) return
      const root = rootNow()
      const node = root ? findNode(root, id) : null
      if (node) {
        const nextNote = note.trim() ? note : undefined
        if ((node.body ?? '') !== (nextNote ?? '')) {
          commitRoot(updateBody(root as Block, id, nextNote))
        }
      }
      if (noteOpenFrame.current) {
        window.cancelAnimationFrame(noteOpenFrame.current)
        noteOpenFrame.current = null
      }
      setNotePaneOpen(false)
      if (noteCloseTimer.current) window.clearTimeout(noteCloseTimer.current)
      // 等分栏滑出、导图恢复宽度后再卸载笔记内容
      noteCloseTimer.current = window.setTimeout(() => {
        setNoteNodeId(null)
        noteCloseTimer.current = null
      }, 460)
    },
    [commitRoot, noteNodeId, rootNow],
  )

  // 节点被删除（或切换文件）时，避免笔记分栏悬空
  useEffect(() => {
    if (!noteNodeId) return
    if (doc.view === 'map' && findNode(doc.root, noteNodeId)) return
    if (noteCloseTimer.current) {
      window.clearTimeout(noteCloseTimer.current)
      noteCloseTimer.current = null
    }
    setNoteNodeId(null)
    setNotePaneOpen(false)
  }, [doc, noteNodeId])

  /** 新建思维导图文件 */
  const createMindmap = useCallback(() => {
    const current = libRef.current
    const title = uniqueDocTitle(current.docs, '未命名思维导图')
    const nextDoc = makeMindmapDoc(title)
    commit(
      {
        ...current,
        docs: [...current.docs, nextDoc],
        currentDocId: nextDoc.id,
        updatedAt: Date.now(),
      },
      { scope: 'library' },
    )
    setSection('notes')
    setMarkdownOrigin(null)
    setTabs((items) => (items.includes(nextDoc.id) ? items : [...items, nextDoc.id]))
    setActivePane('main')
    activePaneRef.current = 'main'
    activeDocIdRef.current = nextDoc.id
    setActiveKbId(null)
    activeKbIdRef.current = null
    setSelectedIds([nextDoc.root.id])
    setEditingId(null)
    setEditingDraft('')
    resetNotePane()
    setFitNonce((value) => value + 1)
  }, [commit, resetNotePane])

  /** 新建 Markdown 文档（独立内容） */
  const createMarkdown = useCallback(
    (baseTitle = '未命名文档') => {
      const current = libRef.current
      const active =
        findDoc(current, activeDocIdRef.current) ?? currentDocOf(current)
      if (active.view === 'map') setMarkdownOrigin(active.id)
      const title = uniqueDocTitle(current.docs, baseTitle)
      const nextDoc = makeMarkdownDoc(title)
      commit(
        {
          ...current,
          docs: [...current.docs, nextDoc],
          currentDocId: nextDoc.id,
          updatedAt: Date.now(),
        },
        { scope: 'library' },
      )
      setSection('notes')
      setTabs((items) => (items.includes(nextDoc.id) ? items : [...items, nextDoc.id]))
      setActivePane('main')
      activePaneRef.current = 'main'
      activeDocIdRef.current = nextDoc.id
      setActiveKbId(null)
      activeKbIdRef.current = null
      setSelectedIds([])
      setEditingId(null)
      setEditingDraft('')
      resetNotePane()
    },
    [commit, resetNotePane],
  )

  const backToMindmap = useCallback(() => {
    const current = libRef.current
    const origin = markdownOrigin ? findDoc(current, markdownOrigin) : null
    if (origin && origin.view === 'map') {
      openDoc(origin.id, { fit: true })
      return
    }
    const fallback = current.docs.find((item) => item.view === 'map')
    if (fallback) {
      openDoc(fallback.id, { fit: true })
      return
    }
    createMindmap()
  }, [createMindmap, markdownOrigin, openDoc])

  const renameDocument = useCallback(
    (docId: string, title: string) => {
      const current = libRef.current
      const next = renameDoc(current, docId, title)
      // 文件重命名属于库级结构调整，切换文件后仍可撤销
      if (next !== current) commit(next, { scope: 'library' })
    },
    [commit],
  )

  /** Markdown 正文 / 标题实时写入，与画布共用同一个撤销栈 */
  const updateMarkdownDirect = useCallback(
    (docId: string, patch: { title?: string; body?: string }, coalesceKey?: string) => {
      const current = libRef.current
      let next = current
      if (patch.title !== undefined) {
        next = renameDoc(next, docId, patch.title, { unique: false })
      }
      if (patch.body !== undefined) next = updatePageBody(next, docId, patch.body)
      if (next === current) return
      commit(next, { scope: docId, coalesceKey })
    },
    [commit],
  )

  /** 标题失焦 / 回车时统一去重 */
  const commitMarkdownTitle = useCallback(
    (docId: string, title: string) => {
      lastCoalesceRef.current = null
      const current = libRef.current
      const value = title.trim() || '未命名文档'
      const next = renameDoc(current, docId, value)
      if (next === current) return
      commit(next, { scope: docId })
    },
    [commit],
  )

  const deleteDocument = useCallback(
    (docId: string) => {
      const current = libRef.current
      if (current.docs.length <= 1) {
        showToast('至少保留一个页面')
        return
      }
      if (!findDoc(current, docId)) return
      // 删除笔记页面时，其他页面上指向它的节点退化为普通节点
      const docs = unlinkNoteReferences(
        current.docs.filter((item) => item.id !== docId),
        docId,
      )
      const remainingTabs = tabsRef.current.filter((id) => id !== docId)
      // 只在文档标签里挑下一篇，避免把知识库 id 写进 currentDocId
      const docTabs = remainingTabs.filter((id) => docs.some((item) => item.id === id))
      let nextCurrent = current.currentDocId
      if (docId === nextCurrent || !docTabs.includes(nextCurrent)) {
        nextCurrent = docTabs[0] ?? docs[0].id
      }
      commit({ ...current, docs, currentDocId: nextCurrent, updatedAt: Date.now() }, { scope: 'library' })
      // 文档标签被删空时补回下一篇，避免删完文件后主区域变成空状态
      setTabs(docTabs.length ? remainingTabs : [...remainingTabs, nextCurrent])
      if (splitDocIdRef.current === docId) {
        setSplitDocId(null)
        splitDocIdRef.current = null
        setActivePane('main')
        activePaneRef.current = 'main'
      }
      if (activeDocIdRef.current === docId) {
        activeDocIdRef.current = nextCurrent
        setActivePane('main')
        activePaneRef.current = 'main'
      }
      if (markdownOrigin === docId) setMarkdownOrigin(null)
      setSelectedIds([])
      setEditingId(null)
      setEditingDraft('')
      resetNotePane()
      setFitNonce((value) => value + 1)
    },
    [commit, markdownOrigin, resetNotePane, showToast],
  )

  /* ---------- 知识库 ---------- */
  const createKnowledgeBase = useCallback(
    (name = '新建知识库', description = '', cover?: string) => {
      const meta = createKbMeta(name, description, cover)
      setKbMetas(getKbMetas())
      openKb(meta.id)
      return meta
    },
    [openKb],
  )

  const renameKnowledgeBase = useCallback((id: string, name: string) => {
    renameKbMeta(id, name)
    setKbMetas(getKbMetas())
  }, [])

  const deleteKnowledgeBase = useCallback(
    async (id: string) => {
      const meta = findKbMeta(id)
      if (!meta) return
      const ok = window.confirm(
        `删除知识库「${meta.name}」？其中的资料、检索片段与问答记录都会删除。`,
      )
      if (!ok) return
      try {
        // 先清理该知识库在文件服务里的原文件，再删本地数据
        const sources = await listSources(id)
        await Promise.allSettled(
          sources.map((source) => (source.fileKey ? deleteKbFile(source.fileKey) : Promise.resolve())),
        )
        await deleteKbData(id)
      } catch {
        showToast('删除本地知识库数据失败，请重试')
        return
      }
      deleteKbMeta(id)
      setKbMetas(getKbMetas())
      const remaining = tabsRef.current.filter((item) => item !== id)
      setTabs(remaining)
      if (activeKbIdRef.current !== id) return
      setActiveKbId(null)
      activeKbIdRef.current = null
      setSelectedIds([])
      resetNotePane()
      const nextId = remaining[0]
      const nextKb = nextId ? findKbMeta(nextId) : null
      if (nextKb) {
        setActiveKbId(nextKb.id)
        activeKbIdRef.current = nextKb.id
        return
      }
      if (nextId && findDoc(libRef.current, nextId)) {
        setLib((current) => {
          const next = { ...current, currentDocId: nextId }
          libRef.current = next
          return next
        })
        activeDocIdRef.current = nextId
        setActivePane('main')
        activePaneRef.current = 'main'
      }
      showToast('知识库已删除')
    },
    [resetNotePane, showToast],
  )

  /** 把 AI 回答保存为独立文档页面 */
  const createNoteFromAnswer = useCallback(
    (title: string, body: string) => {
      const current = libRef.current
      const doc = makeMarkdownDoc(uniqueDocTitle(current.docs, title), body)
      commit(
        { ...current, docs: [...current.docs, doc], updatedAt: Date.now() },
        { scope: 'library' },
      )
      showToast(`已保存为文档页面「${titleOfDoc(doc)}」，可在侧栏打开`)
    },
    [commit, showToast],
  )


  const startAddNodeToKb = useCallback(
    (nodeId: string) => {
      const targetDoc = findDoc(libRef.current, activeDocIdRef.current)
      if (!targetDoc || targetDoc.view !== 'map') {
        showToast('请先打开一篇思维导图')
        return
      }
      setKbPickNode({ docId: targetDoc.id, nodeId })
    },
    [showToast],
  )

  const addNodeToKnowledgeBase = useCallback(
    async (kbId: string) => {
      const pick = kbPickNode
      if (!pick) return
      const targetDoc = findDoc(libRef.current, pick.docId)
      const node = targetDoc?.view === 'map' ? findNode(targetDoc.root, pick.nodeId) : null
      setKbPickNode(null)
      if (!targetDoc || !node) {
        showToast('节点已不存在')
        return
      }
      try {
        await addTextSource({
          kbId,
          title: node.text.trim() || '画布节点',
          text: nodeToKbText(node),
          source: `画布节点 · ${titleOfDoc(targetDoc)}`,
          tags: ['画布节点'],
          origin: { docId: targetDoc.id, nodeId: node.id },
        })
        showToast(`已加入知识库「${findKbMeta(kbId)?.name ?? ''}」，正在解析`)
      } catch {
        showToast('加入知识库失败')
      }
    },
    [kbPickNode, showToast],
  )

  const createKbAndAddNode = useCallback(
    (name: string) => {
      const meta = createKbMeta(name)
      setKbMetas(getKbMetas())
      void addNodeToKnowledgeBase(meta.id)
    },
    [addNodeToKnowledgeBase],
  )

  /* ---------- 文件夹 ---------- */
  const createLibraryFolder = useCallback(
    (name: string, parentId: string | null) => {
      const current = libRef.current
      const { lib: next } = createFolder(current, name, parentId)
      commit(next, { scope: 'library' })
    },
    [commit],
  )

  const renameLibraryFolder = useCallback(
    (id: string, name: string) => {
      const current = libRef.current
      const next = renameFolder(current, id, name)
      if (next !== current) commit(next, { scope: 'library' })
    },
    [commit],
  )

  const removeLibraryFolder = useCallback(
    (id: string) => {
      const current = libRef.current
      const folder = current.folders.find((item) => item.id === id)
      if (!folder) return
      const docCount = current.docs.filter((item) => (item.folderId ?? null) === id).length
      const subCount = current.folders.filter((item) => item.parentId === id).length
      const message =
        docCount || subCount
          ? `文件夹「${folder.name}」内有 ${docCount} 个页面、${subCount} 个子文件夹。删除后内容会上移到上一级，不会删除。继续？`
          : `删除文件夹「${folder.name}」？`
      if (!window.confirm(message)) return
      const next = deleteFolder(current, id)
      if (next === current) return
      commit(next, { scope: 'library' })
      showToast('文件夹已删除，内容已上移')
    },
    [commit, showToast],
  )

  const moveDocumentToFolder = useCallback(
    (docId: string, folderId: string | null) => {
      const current = libRef.current
      const next = moveDocToFolder(current, docId, folderId)
      if (next === current) return
      commit(next, { scope: 'library' })
      const target = folderId ? folderPath(current.folders, folderId) : '根目录'
      showToast(`已移动到${target}`)
    },
    [commit, showToast],
  )

  const moveLibraryFolder = useCallback(
    (folderId: string, parentId: string | null) => {
      const current = libRef.current
      if (parentId && descendantFolderIds(current.folders, folderId).has(parentId)) {
        showToast('不能把文件夹移动到自身或子文件夹里')
        return
      }
      const next = moveFolder(current, folderId, parentId)
      if (next === current) return
      commit(next, { scope: 'library' })
      showToast(parentId ? '文件夹已移动' : '文件夹已移到根目录')
    },
    [commit, showToast],
  )


  const exportLibraryFile = useCallback(() => {
    const payload = makeLibraryFile(libRef.current)
    const blob = new Blob([JSON.stringify(payload, null, 2)], {
      type: 'application/json;charset=utf-8',
    })
    const url = URL.createObjectURL(blob)
    const stamp = new Date()
      .toISOString()
      .slice(0, 16)
      .replace(/[:T]/g, '-')
    const link = document.createElement('a')
    link.href = url
    link.download = `MindFlow-v3-${stamp}.mindflow.json`
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    showToast('库文件已导出')
  }, [showToast])

  /** 导出 Markdown 库：每页一个 .md，目录即文件夹，解压可直接用外部编辑器打开 */
  const exportMarkdownVault = useCallback(async () => {
    try {
      const blob = await makeVaultZip(libRef.current)
      const url = URL.createObjectURL(blob)
      const stamp = new Date()
        .toISOString()
        .slice(0, 16)
        .replace(/[:T]/g, '-')
      const link = document.createElement('a')
      link.href = url
      link.download = `MindFlow-md-${stamp}.zip`
      document.body.appendChild(link)
      link.click()
      link.remove()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
      showToast('Markdown 库已导出')
    } catch {
      showToast('Markdown 库导出失败，请重试')
    }
  }, [showToast])

  /** 导入库文件：覆盖或合并，导入前写入备份并保留撤销记录 */
  const importLibraryFile = useCallback(
    (incoming: Library, mode: 'merge' | 'overwrite') => {
      const current = libRef.current
      saveBackup(current, vaultIdRef.current)
      let next = mode === 'merge' ? mergeLibraries(current, incoming) : incoming
      if (!next.docs.some((item) => item.id === next.currentDocId)) {
        next = { ...next, currentDocId: next.docs[0].id }
      }
      commit({ ...next, updatedAt: Date.now() }, { scope: 'library' })
      setLibraryFileOpen(false)
      setMarkdownOrigin(null)
      setSelectedIds([])
      setEditingId(null)
      setEditingDraft('')
      resetNotePane()
      setFitNonce((value) => value + 1)
      showToast(mode === 'merge' ? '库文件已合并，可用撤销恢复' : '库文件已覆盖，可用撤销恢复')
    },
    [commit, resetNotePane, showToast],
  )

  useEffect(() => {
    const onEscape = (event: KeyboardEvent) => {
      if (event.key !== 'Escape' || event.isComposing) return
      if (helpOpen) {
        event.preventDefault()
        event.stopImmediatePropagation()
        setHelpOpen(false)
      }
    }
    window.addEventListener('keydown', onEscape, true)
    return () => window.removeEventListener('keydown', onEscape, true)
  }, [helpOpen])

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement | null
      const inDocEditor = Boolean(target?.closest?.('.doc-editor-wrap'))
      if (
        target &&
        !inDocEditor &&
        (target.tagName === 'INPUT' ||
          target.tagName === 'TEXTAREA' ||
          target.isContentEditable ||
          target.closest?.('.note-pane') ||
          target.closest?.('.sidebar'))
      ) {
        return
      }
      // 只有笔记（导图 / 文档）视图响应画布快捷键，Ray 与知识库页面不响应
      if (sectionRef.current !== 'notes') return
      // 知识库详情页不响应画布 / 文档快捷键
      if (activeKbIdRef.current) return
      if (editingId) return

      const mod = event.metaKey || event.ctrlKey
      if (mod && event.key.toLowerCase() === 'z') {
        event.preventDefault()
        if (event.shiftKey) redo()
        else undo()
        return
      }
      if (mod && event.key.toLowerCase() === 'y') {
        event.preventDefault()
        redo()
        return
      }
      if (mod || event.altKey) return
      if (doc.view !== 'map') return

      const root = doc.root
      let selected = selectedId ? findNode(root, selectedId) : null

      if (event.key === '?') {
        setHelpOpen((open) => !open)
        return
      }
      if (event.key === 'Escape') {
        setHelpOpen(false)
        setSelectedIds([])
        return
      }
      if (!selected) {
        // 无选中节点时，让根节点直接响应导航与编辑快捷键
        if (
          event.key.startsWith('Arrow') ||
          ['Tab', 'Enter', 'F2', ' '].includes(event.key)
        ) {
          event.preventDefault()
          selected = root
          setSelectedIds([root.id])
        } else {
          return
        }
      }

      switch (event.key) {
        case 'Tab':
          event.preventDefault()
          addChild(selected.id)
          break
        case 'Enter':
          event.preventDefault()
          addSibling(selected.id)
          break
        case 'Delete':
        case 'Backspace':
          event.preventDefault()
          if (selectedIds.length > 1) removeNodesByIds(selectedIds)
          else removeNodeById(selected.id)
          break
        case ' ':
          event.preventDefault()
          if (selected.children.length) toggleNode(selected.id)
          break
        case 'F2':
          event.preventDefault()
          startEdit(selected.id)
          break
        case 'ArrowRight':
          event.preventDefault()
          if (selected.children.length) {
            if (selected.collapsed) toggleNode(selected.id)
            else setSelectedIds([selected.children[0].id])
          }
          break
        case 'ArrowLeft': {
          event.preventDefault()
          if (selected.children.length && !selected.collapsed) {
            toggleNode(selected.id)
          } else {
            const parent = findParent(root, selected.id)
            if (parent) setSelectedIds([parent.id])
          }
          break
        }
        case 'ArrowUp':
        case 'ArrowDown': {
          event.preventDefault()
          const parent = findParent(root, selected.id)
          const siblings: Block[] = parent ? parent.children : [root]
          const index = siblings.findIndex((node) => node.id === selected.id)
          const nextIndex = event.key === 'ArrowUp' ? index - 1 : index + 1
          const targetNode = siblings[nextIndex]
          if (targetNode) setSelectedIds([targetNode.id])
          break
        }
        default:
          break
      }
    }

    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [
    addChild,
    addSibling,
    doc,
    editingId,
    redo,
    removeNodeById,
    removeNodesByIds,
    selectedId,
    selectedIds,
    startEdit,
    toggleNode,
    undo,
  ])

  const noteNode =
    doc.view === 'map' && noteNodeId ? findNode(doc.root, noteNodeId) : null

  /* ---------- 标签页 / 状态栏 ---------- */
  const tabItems: TabItem[] = useMemo(
    () =>
      tabs
        .map((id) => {
          const item = findDoc(lib, id)
          if (item) {
            return {
              id,
              title: titleOfDoc(item),
              view: item.view === 'document' ? 'document' : 'map',
            } as TabItem
          }
          const kb = kbMetas.find((entry) => entry.id === id)
          if (kb) return { id, title: kb.name, view: 'kb' } as TabItem
          return null
        })
        .filter((item): item is TabItem => Boolean(item)),
    [kbMetas, lib, tabs],
  )

  const docStats = useMemo(() => {
    if (doc.view === 'document') {
      const body = doc.root.body ?? ''
      const chars = [...body].length
      const cjk = body.match(/[\u4e00-\u9fa5]/g)?.length ?? 0
      const latin = body
        .replace(/[\u4e00-\u9fa5]/g, ' ')
        .split(/\s+/)
        .filter((word) => /[A-Za-z0-9]/.test(word)).length
      return { chars, words: cjk + latin, nodes: 0 }
    }
    return { chars: 0, words: 0, nodes: collectIds(doc.root).length }
  }, [doc])

  const reading = readingDocs.includes(doc.id)
  const recentDocs = useMemo(
    () =>
      [...lib.docs]
        .sort((a, b) => (b.lastOpenedAt ?? 0) - (a.lastOpenedAt ?? 0))
        .slice(0, 4),
    [lib.docs],
  )

  useEffect(() => {
    try {
      localStorage.setItem(TABS_KEY, JSON.stringify({ tabs }))
    } catch {
      // 存储失败不影响当前会话
    }
  }, [tabs])

  // 导入 / 删除导致文档或知识库消失时，清理无效标签与分屏
  useEffect(() => {
    setTabs((items) => {
      const next = items.filter(
        (id) => Boolean(findDoc(lib, id)) || Boolean(findKbMeta(id)),
      )
      return next.length === items.length ? items : next
    })
    if (splitDocId && !findDoc(lib, splitDocId)) {
      setSplitDocId(null)
      setActivePane('main')
    }
  }, [kbMetas, lib, splitDocId])

  const toggleReading = useCallback(() => {
    setReadingDocs((items) =>
      items.includes(doc.id) ? items.filter((id) => id !== doc.id) : [...items, doc.id],
    )
  }, [doc.id])

  /** 左侧栏入口：Ray / 知识库 / 笔记，切换时展开列表栏并收起浮层 */
  const pickSection = (next: RailSection) => {
    setSettingsPageOpen(false)
    setSidebarCollapsed(false)
    setHelpOpen(false)
    if (next === 'ray') {
      setSection('ray')
      return
    }
    if (next === 'kb') {
      setSection('kb')
      const first = kbMetas[0]
      if (!activeKbIdRef.current && first) openKb(first.id)
      return
    }
    setSection('notes')
    if (activeKbIdRef.current) {
      setActiveKbId(null)
      activeKbIdRef.current = null
    }
    // 标签里只剩知识库时，自动打开最近编辑的一篇笔记
    if (!tabsRef.current.some((id) => Boolean(findDoc(libRef.current, id)))) {
      const current = libRef.current
      const fallback = [...current.docs].sort(
        (a, b) => (b.lastOpenedAt ?? b.updatedAt) - (a.lastOpenedAt ?? a.updatedAt),
      )[0]
      if (fallback) openDoc(fallback.id, { fit: true })
    }
  }

  // Ray 检索范围：默认全选知识库 + 笔记；取消到空时不允许直接提问
  const rayScopeIds = useMemo(
    () =>
      (rayScope ?? [...kbMetas.map((kb) => kb.id), RAY_NOTES_SCOPE]).filter(
        (id) => id === RAY_NOTES_SCOPE || kbMetas.some((kb) => kb.id === id),
      ),
    [rayScope, kbMetas],
  )

  const toggleRayScope = (id: string) => {
    setRayScope((previous) => {
      const base = previous ?? [...kbMetas.map((kb) => kb.id), RAY_NOTES_SCOPE]
      return base.includes(id) ? base.filter((item) => item !== id) : [...base, id]
    })
  }

  const renderPane = (paneDoc: typeof doc) => {
    if (paneDoc.view === 'document') {
      const body = paneDoc.root.body ?? ''
      return (
        <main className="doc-editor-wrap">
          {readingDocs.includes(paneDoc.id) ? (
            <MarkdownReadingView title={titleOfDoc(paneDoc)} body={body} />
          ) : (
            <NoteEditor
              key={`${paneDoc.id}:${editorEpoch}`}
              variant="document"
              title={titleOfDoc(paneDoc)}
              initialBody={body}
              onClose={(note) => {
                updateMarkdownDirect(paneDoc.id, { body: note }, `body:${paneDoc.id}`)
                backToMindmap()
              }}
              onTitleChange={(title) =>
                updateMarkdownDirect(paneDoc.id, { title }, `title:${paneDoc.id}`)
              }
              onTitleCommit={(title) => commitMarkdownTitle(paneDoc.id, title)}
              onChange={(body) => updateMarkdownDirect(paneDoc.id, { body }, `body:${paneDoc.id}`)}
              outline={paneDoc.root.children}
              onOpenBlock={(blockId) => openBlockInMap(paneDoc.id, blockId)}
            />
          )}
        </main>
      )
    }
    return (
      <main className="canvas-wrap">
        <MindMapCanvas
          root={paneDoc.root}
          selectedIds={activeDocIdRef.current === paneDoc.id ? selectedIds : []}
          editingId={activeDocIdRef.current === paneDoc.id ? editingId : null}
          editingDraft={editingDraft}
          fitNonce={fitNonce}
          focusRequest={focusRequest}
          onSelect={setSelectedIds}
          onStartEdit={startEdit}
          onDraftChange={setEditingDraft}
          onCommitText={commitText}
          onCancelEdit={cancelEdit}
          onAddChild={addChild}
          onAddSibling={addSibling}
          onDelete={removeNodeById}
          onToggle={toggleNode}
          onOpenNote={openNote}
          onOpenLinkedNote={(noteId) => openDoc(noteId, { fit: true })}
          onAddToKb={(nodeId) => startAddNodeToKb(nodeId)}
        />
      </main>
    )
  }

  // 首次启动：先建立本地笔记目录，再进入主界面
  if (setupOpen) {
    return (
      <VaultSetup
        supported={localVaultSupported()}
        busy={setupBusy}
        error={setupError}
        onPick={() => void setupLocalVault()}
        onSkip={() => setSetupOpen(false)}
      />
    )
  }

  return (
    <div className="app">
      <Ribbon
        section={section}
        sidebarCollapsed={sidebarCollapsed}
        vaultName={currentVaultName}
        onSection={pickSection}
        onHelp={() => setHelpOpen(true)}
        onSettings={() => setSettingsPageOpen(true)}
        onLibraryFile={() => setLibraryFileOpen(true)}
        onVaults={() => setVaultOpen(true)}
        onToggleSidebar={() => setSidebarCollapsed((value) => !value)}
      />

      <div className="app-body">
      {section === 'notes' ? (
      <header className="topbar">
        <div className="topbar-lead">
          <img className="topbar-mark" src="/brand/logo/svg/mark-glyph.svg" width={16} height={16} alt="" />
          <span className="topbar-doc" title={tabs.length ? titleOfDoc(doc) : '还没有打开的内容'}>
            {tabs.length ? titleOfDoc(doc) : '笔记'}
          </span>
        </div>
        <div className="topbar-actions">
          {tabs.length > 0 ? (
            <div className="view-switch" role="group" aria-label="页面视图">
              <button
                type="button"
                className={doc.view === 'map' ? 'is-active' : ''}
                aria-pressed={doc.view === 'map'}
                title="以导图视图打开"
                onClick={() => switchPageView(doc.id, 'map')}
              >
                导图
              </button>
              <button
                type="button"
                className={doc.view === 'document' ? 'is-active' : ''}
                aria-pressed={doc.view === 'document'}
                title="以文档视图打开"
                onClick={() => switchPageView(doc.id, 'document')}
              >
                文档
              </button>
            </div>
          ) : null}
          {!activeKb ? (
            <div className="btn-group">
              <button
                type="button"
                className="icon-btn"
                title={canUndo ? '撤销（⌘/Ctrl + Z）' : '当前页面没有可撤销的操作（不会撤销其他页面）'}
                disabled={!canUndo}
                onClick={undo}
              >
                <UndoIcon size={18} />
              </button>
              <button
                type="button"
                className="icon-btn"
                title={canRedo ? '重做（⇧ + ⌘/Ctrl + Z）' : '当前页面没有可重做的操作'}
                disabled={!canRedo}
                onClick={redo}
              >
                <RedoIcon size={18} />
              </button>
            </div>
          ) : null}
          <button type="button" className="ghost-btn hide-sm" onClick={createMindmap} title="新建思维导图">
            <MindMapIcon size={18} />
            新建导图
          </button>
          <button type="button" className="ghost-btn hide-sm" onClick={() => createMarkdown()} title="新建文档页面">
            <FilePlusIcon size={18} />
            新建文档
          </button>
          {!activeKb && tabs.length > 0 && doc.view === 'document' ? (
            <button
              type="button"
              className={`ghost-btn${reading ? ' is-active' : ''}`}
              title={reading ? '切换到编辑模式' : '切换到阅读模式'}
              onClick={toggleReading}
            >
              <BookOpenIcon size={18} />
              {reading ? '编辑' : '阅读'}
            </button>
          ) : null}
        </div>
      </header>
      ) : null}

      <div className="workspace">
        {!sidebarCollapsed && !rayOpen ? (
          section === 'kb' ? (
            <KbSidebar
              kbMetas={kbMetas}
              activeKbId={activeKbId}
              onSelect={openKb}
              onCreate={() => setCreateKbOpen(true)}
              onRename={renameKnowledgeBase}
              onDelete={(id) => void deleteKnowledgeBase(id)}
              onCollapse={() => setSidebarCollapsed(true)}
            />
          ) : (
            <DocSidebar
              docs={lib.docs}
              folders={lib.folders}
              currentDocId={doc.id}
              noteMode={noteMode}
              onNoteModeChange={changeNoteMode}
              onSelect={(id) => openDoc(id, { fit: true })}
              onCreateMindmap={createMindmap}
              onCreateMarkdown={() => createMarkdown()}
              onCreateFolder={createLibraryFolder}
              onRename={renameDocument}
              onDelete={deleteDocument}
              onRenameFolder={renameLibraryFolder}
              onDeleteFolder={removeLibraryFolder}
              onMoveDoc={moveDocumentToFolder}
              onMoveFolder={moveLibraryFolder}
              onCollapse={() => setSidebarCollapsed(true)}
            />
          )
        ) : null}

        <div className="main">
          {sidebarCollapsed && !rayOpen ? (
            <button
              type="button"
              className="panel-reveal"
              title="展开列表栏"
              aria-label="展开列表栏"
              onClick={() => setSidebarCollapsed(false)}
            >
              <ColumnsIcon size={18} />
            </button>
          ) : null}
          {section === 'notes' ? (
          <TabBar
            tabs={tabItems}
            activeId={activeKbId ?? (tabItems.some((tab) => tab.id === doc.id) ? doc.id : null)}
            canBack={navPast.length > 0}
            canForward={navFuture.length > 0}
            splitOpen={Boolean(splitDoc)}
            allowSplit={!activeKb}
            onActivate={activateTab}
            onClose={closeTab}
            onNew={() => createMarkdown()}
            onBack={goBack}
            onForward={goForward}
            onToggleSplit={toggleSplit}
          />
          ) : null}

          {rayOpen ? (
            <RayView
              kbMetas={kbMetas}
              docs={lib.docs}
              scope={rayScopeIds}
              modelVersion={modelVersion}
              onToggleScope={toggleRayScope}
              onOpenSettings={() => setSettingsOpen(true)}
              onCreateNote={createNoteFromAnswer}
              onOpenNote={(docId, nodeId) => openDoc(docId, { nodeId, fit: false })}
              onToast={showToast}
            />
          ) : section === 'kb' ? (
            activeKb ? (
              <KnowledgeBaseView
                kb={activeKb}
                onToast={showToast}
              />
            ) : (
              <div className="empty-state">
                <div className="empty-card">
                  <span className="empty-kb-icon">
                    <DatabaseIcon size={26} />
                  </span>
                  <h2>还没有知识库</h2>
                  <p>新建一个知识库，导入 PDF / Word / Markdown / 网页或粘贴文本，Ray 会带引用回答。</p>
                  <div className="empty-actions">
                    <button type="button" className="primary-btn" onClick={() => setCreateKbOpen(true)}>
                      <DatabaseIcon size={18} />
                      新建知识库
                    </button>
                  </div>
                </div>
              </div>
            )
          ) : tabs.length === 0 ? (
            <div className="empty-state">
              <div className="empty-card">
                <img
                  className="empty-ray"
                  src="/brand/ray/svg/ray-empty.svg"
                  width={200}
                  height={131}
                  alt=""
                />
                <h2>没有打开的页面</h2>
                <p>从左侧列表选择一个页面，或新建导图页面 / 文档页面 / 知识库开始。</p>
                <div className="empty-actions">
                  <button type="button" className="primary-btn" onClick={createMindmap}>
                    <MindMapIcon size={18} />
                    新建导图页面
                  </button>
                  <button type="button" className="ghost-btn" onClick={() => createMarkdown()}>
                    <FilePlusIcon size={18} />
                    新建文档页面
                  </button>
                  <button type="button" className="ghost-btn" onClick={() => setCreateKbOpen(true)}>
                    <DatabaseIcon size={18} />
                    新建知识库
                  </button>
                </div>
                {recentDocs.length ? (
                  <div className="empty-recent">
                    <span>最近打开</span>
                    <div>
                      {recentDocs.map((item) => (
                        <button
                          key={item.id}
                          type="button"
                          className="empty-recent-item"
                          onClick={() => openDoc(item.id, { fit: true })}
                        >
                          {titleOfDoc(item)}
                        </button>
                      ))}
                    </div>
                  </div>
                ) : null}
              </div>
            </div>
          ) : (
            <div className={`panes${splitDoc ? ' is-split' : ''}`}>
              <section
                className={`pane${activePane === 'main' ? ' is-active' : ''}`}
                onPointerDownCapture={() => activatePane('main', mainDoc.id)}
              >
                {renderPane(mainDoc)}
              </section>

              {splitDoc ? (
                <section
                  className={`pane is-split-pane${activePane === 'split' ? ' is-active' : ''}`}
                  onPointerDownCapture={() => activatePane('split', splitDoc.id)}
                >
                  <div className="pane-head">
                    <span>{titleOfDoc(splitDoc)}</span>
                    <button type="button" className="pane-close" title="关闭分屏" onClick={toggleSplit}>
                      <CloseIcon size={14} />
                    </button>
                  </div>
                  {renderPane(splitDoc)}
                </section>
              ) : null}

              {noteNode ? (
                <aside className={`note-pane${notePaneOpen ? ' is-open' : ''}`} aria-label="节点笔记面板">
                  <NoteEditor
                    key={noteNode.id}
                    title={noteNode.text.trim() || '空白节点'}
                    initialBody={noteNode.body ?? ''}
                    onClose={closeNote}
                  />
                </aside>
              ) : null}
            </div>
          )}

          {section === 'notes' ? (
          <StatusBar
            view={doc.view}
            words={tabs.length ? docStats.words : 0}
            chars={tabs.length ? docStats.chars : 0}
            nodes={tabs.length ? docStats.nodes : 0}
            reading={reading}
            onOpenSync={() => {
              setSettingsPageOpen(false)
              setSettingsOpen(true)
            }}
          />
          ) : null}
          {/* Ray / 知识库没有底部状态栏：把同一个同步徽标浮在窗口右下角 */}
          {section !== 'notes' ? (
            <SyncBadge
              floating
              onOpen={() => {
                setSettingsPageOpen(false)
                setSettingsOpen(true)
              }}
            />
          ) : null}
        </div>
      </div>
      {settingsPageOpen ? (
        <SettingsView
          onClose={() => setSettingsPageOpen(false)}
          onOpenModel={() => setSettingsOpen(true)}
          onOpenSync={() => setSettingsOpen(true)}
          onOpenHelp={() => setHelpOpen(true)}
          onToast={showToast}
          noteMode={noteMode}
          onNoteModeChange={changeNoteMode}
          modelVersion={modelVersion}
        />
      ) : null}
      </div>

      {notePick ? (
        <NoteLinkPicker
          variant={notePick.variant}
          docs={lib.docs}
          folders={lib.folders}
          currentDocId={doc.id}
          onCreateNew={createNoteFromPicker}
          onPick={linkNoteFromPicker}
          onClose={() => setNotePick(null)}
        />
      ) : null}

      {createKbOpen ? (
        <CreateKbModal
          onClose={() => setCreateKbOpen(false)}
          onCreate={(name, cover) => {
            createKnowledgeBase(name, '', cover)
            setCreateKbOpen(false)
          }}
        />
      ) : null}

      {libraryFileOpen ? (
        <LibraryFileModal
          lib={lib}
          onClose={() => setLibraryFileOpen(false)}
          onExport={exportLibraryFile}
          onExportVault={() => void exportMarkdownVault()}
          onImport={importLibraryFile}
        />
      ) : null}

      <SettingsModal
        open={settingsOpen}
        onClose={() => setSettingsOpen(false)}
        onSaved={() => setModelVersion((value) => value + 1)}
        onToast={showToast}
      />

      {vaultOpen ? (
        <VaultModal
          registry={vaults}
          localSupported={localVaultSupported()}
          onClose={() => setVaultOpen(false)}
          onSwitch={switchVault}
          onCreate={createVault}
          onRename={renameVault}
          onDelete={deleteVault}
          onOpenDirectory={() => void openLocalVault()}
          onReload={(id) => void reloadLocalVault(id)}
        />
      ) : null}

      {kbPickNode ? (
        <KbPickerModal
          nodeTitle={(() => {
            const target = findDoc(lib, kbPickNode.docId)
            const node =
              target?.view === 'map' ? findNode(target.root, kbPickNode.nodeId) : null
            return node?.text.trim() || '空白节点'
          })()}
          kbs={kbMetas}
          onPick={(kbId) => {
            void addNodeToKnowledgeBase(kbId)
          }}
          onCreate={createKbAndAddNode}
          onClose={() => setKbPickNode(null)}
        />
      ) : null}

      {toast ? (
        <div className="toast" role="status">
          <CheckIcon size={14} />
          {toast}
        </div>
      ) : null}

      {helpOpen ? (
        <div className="modal-backdrop" onClick={() => setHelpOpen(false)}>
          <div className="modal" role="dialog" aria-label="快捷键" onClick={(event) => event.stopPropagation()}>
            <div className="modal-head">
              <h2>键盘快捷键</h2>
              <button type="button" className="icon-btn" onClick={() => setHelpOpen(false)} aria-label="关闭">
                <CloseIcon size={16} />
              </button>
            </div>
            <ul className="shortcut-list">
              <li>
                <span>添加子节点</span>
                <kbd>Tab</kbd>
              </li>
              <li>
                <span>添加同级节点</span>
                <kbd>Enter</kbd>
              </li>
              <li>
                <span>重命名节点</span>
                <kbd>双击</kbd>
                <span className="or">或</span>
                <kbd>F2</kbd>
              </li>
              <li>
                <span>打开节点笔记</span>
                <kbd>Ctrl + 点击节点</kbd>
              </li>
              <li>
                <span>折叠 / 展开分支</span>
                <kbd>Space</kbd>
              </li>
              <li>
                <span>在节点间移动</span>
                <kbd>↑</kbd>
                <kbd>↓</kbd>
                <kbd>←</kbd>
                <kbd>→</kbd>
              </li>
              <li>
                <span>删除节点</span>
                <kbd>Delete</kbd>
              </li>
              <li>
                <span>撤销 / 重做</span>
                <kbd>⌘/Ctrl Z</kbd>
                <kbd>⇧⌘/Ctrl Z</kbd>
              </li>
              <li>
                <span>自由排版</span>
                <kbd>拖拽节点</kbd>
                <span className="or">·</span>
                <kbd>左键框选多个</kbd>
              </li>
              <li>
                <span>平移画布</span>
                <kbd>中键拖拽</kbd>
                <span className="or">·</span>
                <span className="muted">滚轮或触控板</span>
              </li>
              <li>
                <span>缩放画布</span>
                <kbd>⌘/Ctrl + 滚轮</kbd>
              </li>
            </ul>
            <div className="modal-foot">
              <span className="muted">所有修改自动保存在浏览器本地</span>
              <button type="button" className="primary-btn" onClick={() => setHelpOpen(false)}>
                知道了
              </button>
            </div>
          </div>
        </div>
      ) : null}

      <span className="sr-only">MindFlow 页面与块知识库</span>
    </div>
  )
}

export default App
