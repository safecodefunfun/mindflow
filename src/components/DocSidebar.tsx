import { useEffect, useMemo, useRef, useState } from 'react'
import type { KeyboardEvent as ReactKeyboardEvent, MouseEvent as ReactMouseEvent } from 'react'
import type { Folder, Page } from '../types'
import { descendantFolderIds, folderPath, titleOfDoc } from '../lib/library'
import { walkNodes } from '../lib/tree'
import {
  ChevronDownIcon,
  ChevronLeftIcon,
  ChevronRightIcon,
  DocIcon,
  EditIcon,
  FolderIcon,
  FolderPlusIcon,
  GraphIcon,
  MindMapIcon,
  MoveIcon,
  SearchIcon,
  TrashIcon,
  UnlinkIcon,
} from './icons'

interface DocSidebarProps {
  docs: Page[]
  folders: Folder[]
  currentDocId: string
  /** 每篇内容被链接的次数 */
  refUsage: Map<string, number>
  graphOpen: boolean
  /** 全库失效引用数量 */
  brokenCount: number
  onSelect: (id: string) => void
  onCreateMindmap: () => void
  onCreateMarkdown: () => void
  onCreateFolder: (name: string, parentId: string | null) => void
  onRename: (id: string, title: string) => void
  onDelete: (id: string) => void
  onRenameFolder: (id: string, name: string) => void
  onDeleteFolder: (id: string) => void
  onMoveDoc: (docId: string, folderId: string | null) => void
  onMoveFolder: (folderId: string, parentId: string | null) => void
  onOpenGraph: () => void
  onOpenBroken: () => void
  /** 收起列表栏（与图标栏的收起互为一体） */
  onCollapse: () => void
}

type TypeFilter = 'all' | 'mindmap' | 'markdown'
type RenameState = { type: 'doc' | 'folder'; id: string } | null
type MoveState = { type: 'doc' | 'folder'; id: string; left: number; top: number } | null
type CreateState = { parentId: string | null } | null

/** 侧栏展开状态单独保存在本地，不进入撤销栈 */
const EXPANDED_KEY = 'mindflow.sidebar.v1'

function loadExpanded(): { list: string[]; stored: boolean } {
  try {
    const raw = localStorage.getItem(EXPANDED_KEY)
    if (!raw) return { list: [], stored: false }
    const parsed = JSON.parse(raw) as { expanded?: unknown }
    if (Array.isArray(parsed?.expanded)) {
      return {
        list: parsed.expanded.filter((item): item is string => typeof item === 'string'),
        stored: true,
      }
    }
  } catch {
    // 损坏时按默认（全部展开）处理
  }
  return { list: [], stored: false }
}

/** 简单模糊匹配：子串优先，其次按顺序出现的字符 */
function fuzzyScore(text: string, query: string): number {
  const value = text.toLowerCase()
  const target = query.toLowerCase()
  if (!target) return 1
  const direct = value.indexOf(target)
  if (direct >= 0) return 100 - direct - (value.length - target.length) * 0.05
  let cursor = 0
  for (const char of target) {
    cursor = value.indexOf(char, cursor)
    if (cursor === -1) return -1
    cursor += 1
  }
  return 10
}

/** 列表第二行的时间：今天显示时分，更早显示月/日 */
function listTime(ts: number): string {
  const date = new Date(ts)
  const now = new Date()
  if (date.toDateString() === now.toDateString()) {
    return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
  }
  return `${date.getMonth() + 1}/${date.getDate()}`
}

/** 列表第二行的摘要：Markdown 取正文开头，导图取节点数 */
function docSummary(doc: Page): string {
  if (doc.view === 'document') {
    const text = (doc.root.body ?? '')
      .replace(/```[\s\S]*?```/g, ' ')
      .replace(/[#>*`~\-[\]()!]/g, ' ')
      .replace(/\s+/g, ' ')
      .trim()
    return text ? text.slice(0, 30) : '还没有内容'
  }
  let count = 0
  walkNodes(doc.root, () => {
    count += 1
  })
  return count > 1 ? `${count} 个节点` : '空白导图'
}

export function DocSidebar({
  docs,
  folders,
  currentDocId,
  refUsage,
  graphOpen,
  brokenCount,
  onSelect,
  onCreateMindmap,
  onCreateMarkdown,
  onCreateFolder,
  onRename,
  onDelete,
  onRenameFolder,
  onDeleteFolder,
  onMoveDoc,
  onMoveFolder,
  onOpenGraph,
  onOpenBroken,
  onCollapse,
}: DocSidebarProps) {
  const [renaming, setRenaming] = useState<RenameState>(null)
  const [draft, setDraft] = useState('')
  const [creating, setCreating] = useState<CreateState>(null)
  const [newFolderName, setNewFolderName] = useState('')
  const [moveMenu, setMoveMenu] = useState<MoveState>(null)
  const [dragOverId, setDragOverId] = useState<string | null>(null)
  const [query, setQuery] = useState('')
  const [typeFilter, setTypeFilter] = useState<TypeFilter>('all')
  const [, setSearchFocused] = useState(false)
  const [activeIndex, setActiveIndex] = useState(0)
  const [expandedState, setExpandedState] = useState(() => loadExpanded())
  const cancelled = useRef(false)
  const creatingActive = useRef(false)
  const inputRef = useRef<HTMLInputElement>(null)
  const searchRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    if (!renaming) return
    cancelled.current = false
    const input = inputRef.current
    if (input) {
      input.focus()
      input.select()
    }
  }, [renaming])

  // 点击菜单以外区域时收起「移动到」
  useEffect(() => {
    if (!moveMenu) return
    const onPointerDown = (event: PointerEvent) => {
      const target = event.target as Element | null
      if (target?.closest('.move-menu') || target?.closest('.doc-action')) return
      setMoveMenu(null)
    }
    const close = (event?: Event) => {
      const target = event?.target as Element | null
      if (target?.closest?.('.move-menu')) return
      setMoveMenu(null)
    }
    document.addEventListener('pointerdown', onPointerDown, true)
    window.addEventListener('resize', close)
    window.addEventListener('scroll', close, true)
    return () => {
      document.removeEventListener('pointerdown', onPointerDown, true)
      window.removeEventListener('resize', close)
      window.removeEventListener('scroll', close, true)
    }
  }, [moveMenu])

  // Ctrl/Cmd + K 聚焦搜索
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        setSearchFocused(true)
        searchRef.current?.focus()
      }
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [])

  const expandedSet = useMemo(
    () =>
      new Set(
        expandedState.stored ? expandedState.list : folders.map((folder) => folder.id),
      ),
    [expandedState, folders],
  )

  // 新建的文件夹默认展开，避免刚创建就看不见内容
  const knownFolders = useRef<Set<string>>(new Set(folders.map((folder) => folder.id)))
  useEffect(() => {
    const known = knownFolders.current
    const added = folders.filter((folder) => !known.has(folder.id)).map((folder) => folder.id)
    knownFolders.current = new Set(folders.map((folder) => folder.id))
    if (!added.length) return
    setExpandedState((previous) => {
      if (!previous.stored) return previous
      const list = [...new Set([...previous.list, ...added])]
      try {
        localStorage.setItem(EXPANDED_KEY, JSON.stringify({ expanded: list }))
      } catch {
        // 忽略存储失败
      }
      return { list, stored: true }
    })
  }, [folders])

  const expandFolder = (id: string) => {
    const base = expandedState.stored
      ? expandedState.list
      : folders.map((folder) => folder.id)
    if (base.includes(id)) return
    const next = [...base, id]
    setExpandedState({ list: next, stored: true })
    try {
      localStorage.setItem(EXPANDED_KEY, JSON.stringify({ expanded: next }))
    } catch {
      // 存储失败不影响使用
    }
  }

  const toggleExpand = (id: string) => {
    const base = expandedState.stored
      ? expandedState.list
      : folders.map((folder) => folder.id)
    const next = base.includes(id) ? base.filter((item) => item !== id) : [...base, id]
    setExpandedState({ list: next, stored: true })
    try {
      localStorage.setItem(EXPANDED_KEY, JSON.stringify({ expanded: next }))
    } catch {
      // 存储失败不影响使用
    }
  }

  const startRename = (doc: Page) => {
    setRenaming({ type: 'doc', id: doc.id })
    setDraft(titleOfDoc(doc))
  }

  const finishRename = (doc: Page) => {
    const value = draft.trim()
    setRenaming(null)
    if (!value || value === titleOfDoc(doc)) return
    onRename(doc.id, value)
  }

  const startRenameFolder = (folder: Folder) => {
    setRenaming({ type: 'folder', id: folder.id })
    setDraft(folder.name)
  }

  const finishRenameFolder = (folder: Folder) => {
    const value = draft.trim()
    setRenaming(null)
    if (!value || value === folder.name) return
    onRenameFolder(folder.id, value)
  }

  const startCreateFolder = (parentId: string | null) => {
    creatingActive.current = true
    setCreating({ parentId })
    setNewFolderName('')
    setMoveMenu(null)
  }

  /** 移动菜单用固定定位，避免被侧栏滚动容器裁切 */
  const openMoveMenu = (
    event: ReactMouseEvent<HTMLButtonElement>,
    type: 'doc' | 'folder',
    id: string,
  ) => {
    const rect = event.currentTarget.getBoundingClientRect()
    // .move-menu 的宽度随内容在 168–220 之间变化：按最窄宽度右对齐，
    // 并限制在侧栏内，否则菜单会压到左侧图标栏底下、菜单文字被遮住
    const menuWidth = 168
    const menuHeight = 264
    const sidebarLeft =
      event.currentTarget.closest('.sidebar')?.getBoundingClientRect().left ?? 0
    setMoveMenu((current) =>
      current?.type === type && current.id === id
        ? null
        : {
            type,
            id,
            left: Math.max(
              sidebarLeft + 4,
              Math.min(rect.right - menuWidth, window.innerWidth - menuWidth - 8),
            ),
            top: Math.max(8, Math.min(rect.bottom + 4, window.innerHeight - menuHeight)),
          },
    )
  }

  const finishCreateFolder = () => {
    if (!creatingActive.current) return
    creatingActive.current = false
    const parentId = creating?.parentId ?? null
    const value = newFolderName.trim()
    setCreating(null)
    setNewFolderName('')
    if (!value) return
    onCreateFolder(value, parentId)
  }

  const mapCount = docs.filter((doc) => doc.view === 'map').length
  const markdownCount = docs.length - mapCount

  const trimmedQuery = query.trim()
  const searchMode = Boolean(trimmedQuery) || typeFilter !== 'all'

  const results = useMemo(() => {
    if (!searchMode) return []
    return docs
      .filter(
        (doc) =>
          typeFilter === 'all' ||
          (doc.view === 'map' ? 'mindmap' : 'markdown') === typeFilter,
      )
      .map((doc) => ({ doc, score: trimmedQuery ? fuzzyScore(titleOfDoc(doc), trimmedQuery) : 1 }))
      .filter((item) => item.score >= 0)
      .sort(
        (a, b) =>
          b.score - a.score || titleOfDoc(a.doc).localeCompare(titleOfDoc(b.doc), 'zh'),
      )
      .map((item) => item.doc)
  }, [docs, searchMode, trimmedQuery, typeFilter])

  useEffect(() => {
    setActiveIndex(0)
  }, [trimmedQuery, typeFilter])

  const recent = useMemo(
    () =>
      [...docs]
        .sort(
          (a, b) => (b.lastOpenedAt ?? b.updatedAt) - (a.lastOpenedAt ?? a.updatedAt),
        )
        .slice(0, 5),
    [docs],
  )

  const handlePickResult = (doc: Page) => {
    onSelect(doc.id)
    setQuery('')
    setSearchFocused(false)
  }

  const handleSearchKeyDown = (event: ReactKeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'ArrowDown') {
      event.preventDefault()
      setActiveIndex((index) => Math.max(0, Math.min(results.length - 1, index + 1)))
      return
    }
    if (event.key === 'ArrowUp') {
      event.preventDefault()
      setActiveIndex((index) => Math.max(0, index - 1))
      return
    }
    if (event.key === 'Enter') {
      event.preventDefault()
      const target = results[Math.min(Math.max(activeIndex, 0), results.length - 1)]
      if (target) handlePickResult(target)
      return
    }
    if (event.key === 'Escape') {
      event.preventDefault()
      if (query || typeFilter !== 'all') {
        setQuery('')
        setTypeFilter('all')
      } else {
        setSearchFocused(false)
        event.currentTarget.blur()
      }
    }
  }

  const renderMoveMenu = (target: MoveState) => {
    if (!target) return null
    const blocked =
      target.type === 'folder' ? descendantFolderIds(folders, target.id) : new Set<string>()
    return (
      <div
        className="move-menu"
        role="menu"
        aria-label="移动到"
        style={{ left: target.left, top: target.top }}
      >
        <p className="move-menu-title">移动到</p>
        <button
          type="button"
          className="move-menu-item"
          onClick={() => {
            if (target.type === 'doc') onMoveDoc(target.id, null)
            else onMoveFolder(target.id, null)
            setMoveMenu(null)
          }}
        >
          <FolderIcon size={13} />
          根目录
        </button>
        {folders
          .filter((folder) => !blocked.has(folder.id))
          .map((folder) => (
            <button
              key={folder.id}
              type="button"
              className="move-menu-item"
              title={folderPath(folders, folder.id)}
              onClick={() => {
                if (target.type === 'doc') onMoveDoc(target.id, folder.id)
                else onMoveFolder(target.id, folder.id)
                expandFolder(folder.id)
                setMoveMenu(null)
              }}
            >
              <FolderIcon size={13} />
              <span className="move-menu-label">{folderPath(folders, folder.id)}</span>
            </button>
          ))}
      </div>
    )
  }

  const renderCreateFolder = () => (
    <li className="tree-create">
      <FolderIcon size={13} />
      <input
        className="folder-create-input"
        value={newFolderName}
        placeholder="文件夹名称"
        autoFocus
        spellCheck={false}
        onChange={(event) => setNewFolderName(event.target.value)}
        onBlur={finishCreateFolder}
        onKeyDown={(event) => {
          event.stopPropagation()
          if (event.key === 'Enter') {
            event.preventDefault()
            finishCreateFolder()
          } else if (event.key === 'Escape') {
            event.preventDefault()
            creatingActive.current = false
            setCreating(null)
            setNewFolderName('')
          }
        }}
      />
    </li>
  )

  const renderLevel = (parentId: string | null, depth: number) => {
    const childFolders = folders
      .filter((folder) => (folder.parentId ?? null) === parentId)
      .sort((a, b) => a.name.localeCompare(b.name, 'zh'))
    const childDocs = docs
      .filter((doc) => (doc.folderId ?? null) === parentId)
      .sort((a, b) => titleOfDoc(a).localeCompare(titleOfDoc(b), 'zh'))

    return (
      <ul className={`tree-level${depth === 0 ? ' is-root' : ''}`}>
        {creating && creating.parentId === parentId ? renderCreateFolder() : null}

        {childFolders.map((folder) => {
          const active = renaming?.type === 'folder' && renaming.id === folder.id
          const expanded = expandedSet.has(folder.id)
          const docCount = docs.filter((doc) => (doc.folderId ?? null) === folder.id).length
          const subCount = folders.filter((item) => item.parentId === folder.id).length
          return (
            <li
              key={folder.id}
              className={`tree-folder${dragOverId === folder.id ? ' is-drop' : ''}`}
              onDragOver={(event) => {
                event.preventDefault()
                if (dragOverId !== folder.id) setDragOverId(folder.id)
              }}
              onDragLeave={() => setDragOverId((value) => (value === folder.id ? null : value))}
              onDrop={(event) => {
                event.preventDefault()
                setDragOverId(null)
                const docId = event.dataTransfer.getData('text/mindflow-doc')
                const folderId = event.dataTransfer.getData('text/mindflow-folder')
                if (docId) {
                  onMoveDoc(docId, folder.id)
                  expandFolder(folder.id)
                } else if (folderId) {
                  onMoveFolder(folderId, folder.id)
                  expandFolder(folder.id)
                }
              }}
            >
              {active ? (
                <input
                  ref={inputRef}
                  className="doc-rename folder-rename"
                  style={{ marginLeft: 12 + depth * 12 }}
                  value={draft}
                  spellCheck={false}
                  onChange={(event) => setDraft(event.target.value)}
                  onBlur={() => {
                    if (!cancelled.current) finishRenameFolder(folder)
                  }}
                  onKeyDown={(event) => {
                    event.stopPropagation()
                    if (event.key === 'Enter') {
                      event.preventDefault()
                      finishRenameFolder(folder)
                    } else if (event.key === 'Escape') {
                      event.preventDefault()
                      cancelled.current = true
                      setRenaming(null)
                    }
                  }}
                />
              ) : (
                <div
                  className="folder-row"
                  style={{ paddingLeft: 4 + depth * 12 }}
                  draggable
                  onDragStart={(event) => {
                    event.dataTransfer.setData('text/mindflow-folder', folder.id)
                    event.dataTransfer.effectAllowed = 'move'
                  }}
                >
                  <button
                    type="button"
                    className="folder-toggle"
                    title={expanded ? '收起文件夹' : '展开文件夹'}
                    aria-label={expanded ? '收起文件夹' : '展开文件夹'}
                    onClick={() => toggleExpand(folder.id)}
                  >
                    {expanded ? <ChevronDownIcon size={12} /> : <ChevronRightIcon size={12} />}
                  </button>
                  <button
                    type="button"
                    className="folder-main"
                    title={folderPath(folders, folder.id)}
                    onClick={() => toggleExpand(folder.id)}
                    onDoubleClick={() => startRenameFolder(folder)}
                  >
                    <span className="doc-type-icon is-folder">
                      <FolderIcon size={14} />
                    </span>
                    <span className="folder-name">{folder.name}</span>
                    {docCount + subCount > 0 ? (
                      <span className="folder-count">{docCount + subCount}</span>
                    ) : null}
                  </button>
                  <span className="doc-actions">
                    <button
                      type="button"
                      className="doc-action"
                      title="重命名文件夹"
                      onClick={() => startRenameFolder(folder)}
                    >
                      <EditIcon size={13} />
                    </button>
                    <button
                      type="button"
                      className="doc-action"
                      title="新建子文件夹"
                      onClick={() => startCreateFolder(folder.id)}
                    >
                      <FolderPlusIcon size={13} />
                    </button>
                    <button
                      type="button"
                      className="doc-action"
                      title="移动文件夹"
                      onClick={(event) => openMoveMenu(event, 'folder', folder.id)}
                    >
                      <MoveIcon size={13} />
                    </button>
                    <button
                      type="button"
                      className="doc-action danger"
                      title="删除文件夹（内容上移）"
                      onClick={() => onDeleteFolder(folder.id)}
                    >
                      <TrashIcon size={13} />
                    </button>
                  </span>
                  {moveMenu?.type === 'folder' && moveMenu.id === folder.id
                    ? renderMoveMenu(moveMenu)
                    : null}
                </div>
              )}

              {expanded ? (
                <div className="tree-children">{renderLevel(folder.id, depth + 1)}</div>
              ) : null}
            </li>
          )
        })}

        {childDocs.map((doc) => {
          const active = doc.id === currentDocId && !graphOpen
          const usage = refUsage.get(doc.id) ?? 0
          const isMap = doc.view === 'map'
          const isRenaming = renaming?.type === 'doc' && renaming.id === doc.id
          return (
            <li
              key={doc.id}
              className={`doc-row${active ? ' is-current' : ''} kind-${doc.view === 'map' ? 'mindmap' : 'markdown'}`}
              style={{ marginLeft: depth * 12 }}
              draggable={!isRenaming}
              onDragStart={(event) => {
                event.dataTransfer.setData('text/mindflow-doc', doc.id)
                event.dataTransfer.effectAllowed = 'move'
              }}
            >
              {isRenaming ? (
                <input
                  ref={inputRef}
                  className="doc-rename"
                  value={draft}
                  spellCheck={false}
                  onChange={(event) => setDraft(event.target.value)}
                  onBlur={() => {
                    if (!cancelled.current) finishRename(doc)
                  }}
                  onKeyDown={(event) => {
                    event.stopPropagation()
                    if (event.key === 'Enter') {
                      event.preventDefault()
                      finishRename(doc)
                    } else if (event.key === 'Escape') {
                      event.preventDefault()
                      cancelled.current = true
                      setRenaming(null)
                    }
                  }}
                />
              ) : (
                <>
                  <button
                    type="button"
                    className="doc-main"
                    title={`${titleOfDoc(doc)} · ${folderPath(folders, doc.folderId)}`}
                    onClick={() => onSelect(doc.id)}
                    onDoubleClick={() => startRename(doc)}
                  >
                    <span className={`doc-type-icon ${isMap ? 'is-map' : 'is-md'}`}>
                      {isMap ? <MindMapIcon size={14} /> : <DocIcon size={14} />}
                    </span>
                    <span className="doc-row-text">
                      <span className="doc-name">{titleOfDoc(doc)}</span>
                      <span className="doc-meta">
                        {listTime(doc.updatedAt)} · {docSummary(doc)}
                        {usage > 0 ? ` · 被引用 ${usage}` : ''}
                      </span>
                    </span>
                  </button>
                  <span className="doc-actions">
                    <button
                      type="button"
                      className="doc-action"
                      title="重命名"
                      onClick={() => startRename(doc)}
                    >
                      <EditIcon size={13} />
                    </button>
                    <button
                      type="button"
                      className="doc-action"
                      title="移动到文件夹"
                      onClick={(event) => openMoveMenu(event, 'doc', doc.id)}
                    >
                      <MoveIcon size={13} />
                    </button>
                    <button
                      type="button"
                      className="doc-action danger"
                      title="删除"
                      onClick={() => onDelete(doc.id)}
                    >
                      <TrashIcon size={13} />
                    </button>
                  </span>
                  {moveMenu?.type === 'doc' && moveMenu.id === doc.id
                    ? renderMoveMenu(moveMenu)
                    : null}
                </>
              )}
            </li>
          )
        })}
      </ul>
    )
  }

  return (
    <aside className="sidebar" aria-label="库列表">
      <div className="sidebar-head">
        <button
          type="button"
          className="sidebar-collapse"
          title="收起列表栏"
          aria-label="收起列表栏"
          onClick={onCollapse}
        >
          <ChevronLeftIcon size={14} />
        </button>
        <span className="sidebar-title">笔记</span>
        <span className="sidebar-actions">
          <button
            type="button"
            className="sidebar-add"
            title="新建导图页面"
            aria-label="新建导图页面"
            onClick={onCreateMindmap}
          >
            <MindMapIcon size={14} />
          </button>
          <button
            type="button"
            className="sidebar-add"
            title="新建文档页面"
            aria-label="新建文档页面"
            onClick={onCreateMarkdown}
          >
            <DocIcon size={14} />
          </button>
          <button
            type="button"
            className="sidebar-add"
            title="新建文件夹"
            aria-label="新建文件夹"
            onClick={() => startCreateFolder(null)}
          >
            <FolderPlusIcon size={14} />
          </button>
        </span>
      </div>
      <p className="sidebar-hint">
        导图页面 {mapCount} · 文档页面 {markdownCount} · 文件夹 {folders.length}
      </p>

      <button
        type="button"
        className={`sidebar-graph${graphOpen ? ' is-active' : ''}`}
        onClick={onOpenGraph}
        title="打开关系图谱"
      >
        <GraphIcon size={15} />
        <span>关系图谱</span>
        {graphOpen ? <span className="graph-chip">当前</span> : null}
      </button>

      <div className="sidebar-search">
        <SearchIcon size={13} />
        <input
          ref={searchRef}
          className="sidebar-search-input"
          value={query}
          placeholder="搜索标题（Ctrl+K）"
          spellCheck={false}
          onFocus={() => setSearchFocused(true)}
          onBlur={() => setSearchFocused(false)}
          onChange={(event) => setQuery(event.target.value)}
          onKeyDown={handleSearchKeyDown}
        />
        {query ? (
          <button
            type="button"
            className="sidebar-search-clear"
            title="清空搜索"
            onClick={() => {
              setQuery('')
              searchRef.current?.focus()
            }}
          >
            ×
          </button>
        ) : null}
      </div>

      <div className="sidebar-filter" role="group" aria-label="按类型筛选">
        {(
          [
            { key: 'all', label: '全部' },
            { key: 'mindmap', label: '导图' },
            { key: 'markdown', label: '文档' },
          ] as const
        ).map((item) => (
          <button
            key={item.key}
            type="button"
            className={`sidebar-filter-btn${typeFilter === item.key ? ' is-active' : ''}`}
            aria-pressed={typeFilter === item.key}
            onClick={() => setTypeFilter(item.key)}
          >
            {item.label}
          </button>
        ))}
      </div>

      {searchMode ? (
        <ul className="search-results" aria-label="搜索结果">
          {results.map((doc, index) => {
            const isMap = doc.view === 'map'
            const usage = refUsage.get(doc.id) ?? 0
            return (
              <li key={doc.id}>
                <button
                  type="button"
                  className={`search-result${index === activeIndex ? ' is-active' : ''}${doc.id === currentDocId && !graphOpen ? ' is-current' : ''}`}
                  title={`${titleOfDoc(doc)} · ${folderPath(folders, doc.folderId)}`}
                  onMouseEnter={() => setActiveIndex(index)}
                  onClick={() => handlePickResult(doc)}
                >
                  <span className={`doc-type-icon ${isMap ? 'is-map' : 'is-md'}`}>
                    {isMap ? <MindMapIcon size={14} /> : <DocIcon size={14} />}
                  </span>
                  <span className="search-result-main">
                    <span className="search-result-name">{titleOfDoc(doc)}</span>
                    <span className="search-result-path">
                      {isMap ? '导图视图' : '文档视图'} · {folderPath(folders, doc.folderId)}
                    </span>
                  </span>
                  {usage > 0 ? <span className="doc-ref-count">{usage}</span> : null}
                </button>
              </li>
            )
          })}
          {!results.length ? (
            <li className="search-empty">
              <SearchIcon size={18} />
              <p>没有匹配的文件</p>
              <span>换个关键词，或调整上方的类型筛选</span>
            </li>
          ) : null}
        </ul>
      ) : (
        <>
          <div className="tree-scroll">
            {recent.length ? (
              <div className="side-group">
                <p className="side-group-title">最近打开</p>
                <ul className="side-recent">
                  {recent.map((item) => (
                    <li key={item.id}>
                      <button
                        type="button"
                        className="side-recent-row"
                        title={titleOfDoc(item)}
                        onClick={() => handlePickResult(item)}
                      >
                        <span className="doc-row-text">
                          <span className="doc-name">{titleOfDoc(item)}</span>
                          <span className="doc-meta">
                            {listTime(item.lastOpenedAt ?? item.updatedAt)} · {docSummary(item)}
                          </span>
                        </span>
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            ) : null}

            <div className="side-group">
              <p className="side-group-title">
                全部文件
                <span className="side-group-count">{docs.length}</span>
              </p>
              {!docs.length && !folders.length ? (
                <div className="sidebar-empty">
                  <span className="sidebar-empty-icon">
                    <MindMapIcon size={20} />
                  </span>
                  <p>库还是空的</p>
                  <span>新建页面（导图或文档视图）开始整理内容</span>
                  <div className="sidebar-empty-actions">
                    <button type="button" className="empty-action" onClick={onCreateMindmap}>
                      <MindMapIcon size={13} />
                      新建导图页面
                    </button>
                    <button type="button" className="empty-action" onClick={onCreateMarkdown}>
                      <DocIcon size={13} />
                      新建文档页面
                    </button>
                  </div>
                </div>
              ) : (
                renderLevel(null, 0)
              )}
            </div>
          </div>
        </>
      )}

      <button
        type="button"
        className={`sidebar-broken${brokenCount ? ' has-items' : ''}`}
        onClick={onOpenBroken}
        title="查看目标已删除或失效的引用"
      >
        <UnlinkIcon size={14} />
        <span>失效引用</span>
        {brokenCount > 0 ? (
          <span className="sidebar-broken-count">{brokenCount}</span>
        ) : (
          <span className="sidebar-broken-ok">无</span>
        )}
      </button>

      <p className="sidebar-foot">
        Alt+U 变成引用、Alt+I 新建文档页面；拖动页面到文件夹，或使用「移动」菜单。Ctrl+K 搜索标题。
      </p>
    </aside>
  )
}
