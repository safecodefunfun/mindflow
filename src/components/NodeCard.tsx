import { useEffect, useRef } from 'react'
import type { PointerEvent as ReactPointerEvent } from 'react'
import type { LayoutNode } from '../lib/layout'
import type { EntryDisplay, RefDisplay } from '../lib/library'
import { CloseIcon, DocIcon, LinkIcon } from './icons'

interface NodeCardProps {
  item: LayoutNode
  selected: boolean
  editing: boolean
  draft: string
  refInfo?: RefDisplay
  entryInfo?: EntryDisplay
  onDraftChange: (text: string) => void
  onPointerDown: (event: ReactPointerEvent<HTMLDivElement>, item: LayoutNode) => void
  onDoubleClick: (item: LayoutNode) => void
  onCommitText: (id: string, text: string) => void
  onCancelEdit: () => void
  onToggle: (id: string) => void
  onDelete: (id: string) => void
  /** 按 U：把正在编辑的节点变成引用节点 */
  onRequestRef: (id: string) => void
  /** 按 Alt+I：以节点名 / 当前草稿新建 Markdown 文档 */
  onCreateEntry: (id: string, draft?: string) => void
}

const BADGE_SPACE = 24
const ENTRY_BADGE_SPACE = 22

export function NodeCard({
  item,
  selected,
  editing,
  draft,
  refInfo,
  entryInfo,
  onDraftChange,
  onPointerDown,
  onDoubleClick,
  onCommitText,
  onCancelEdit,
  onToggle,
  onDelete,
  onRequestRef,
  onCreateEntry,
}: NodeCardProps) {
  const textareaRef = useRef<HTMLTextAreaElement>(null)
  const cancelledRef = useRef(false)
  const isRoot = item.depth === 0
  const isEmpty = !item.node.text.trim()
  const isRef = Boolean(item.node.ref)
  const isEntry = Boolean(item.node.entry) && !isRef
  const spec = item.spec
  const collapsedBadge = !isRef && item.node.collapsed && item.hasChildren
  const badgeSpace = isEntry
    ? collapsedBadge
      ? ENTRY_BADGE_SPACE + BADGE_SPACE
      : ENTRY_BADGE_SPACE
    : collapsedBadge
      ? BADGE_SPACE
      : 0

  useEffect(() => {
    if (!editing) return
    cancelledRef.current = false
    const el = textareaRef.current
    if (el) {
      el.focus({ preventScroll: true })
      el.setSelectionRange(el.value.length, el.value.length)
    }
  }, [editing])

  const finish = (text: string) => {
    if (!editing) return
    onCommitText(item.id, text)
  }

  return (
    <div
      className={[
        'node',
        `depth-${Math.min(item.depth, 4)}`,
        isRoot ? 'node-root' : '',
        isRef ? `is-ref ref-${refInfo?.kind ?? 'node'}` : '',
        isRef && refInfo?.missing ? 'is-ref-missing' : '',
        isEntry ? 'is-entry' : '',
        isEntry && entryInfo?.missing ? 'is-entry-missing' : '',
        item.node.body?.trim() ? 'has-note' : '',
        selected ? 'is-selected' : '',
        editing ? 'is-editing' : '',
        !isRef && item.node.collapsed && item.hasChildren ? 'is-collapsed' : '',
      ]
        .filter(Boolean)
        .join(' ')}
      style={{
        // 用 2D 位移并取整：避免每个节点被提升为独立合成层，
        // 缩放时文字被按旧分辨率拉伸，出现「有的清晰、有的模糊」
        transform: `translate(${Math.round(item.x)}px, ${Math.round(item.y)}px)`,
        width: item.w,
        height: item.h,
        fontSize: `${spec.font}px`,
        lineHeight: `${spec.lineHeight}px`,
        fontWeight: spec.weight,
        paddingRight: badgeSpace ? `calc(var(--pad-x) + ${badgeSpace}px)` : undefined,
        ['--pad-x' as string]: `${spec.padX}px`,
        ['--pad-y' as string]: `${spec.padY}px`,
        ['--radius' as string]: `${spec.radius}px`,
        ['--edge' as string]: item.color,
      }}
      onPointerDown={(event) => onPointerDown(event, item)}
      onDoubleClick={(event) => {
        event.stopPropagation()
        if (event.ctrlKey || event.metaKey) return
        // 引用节点 / 入口节点双击不进入内联编辑（点击已跳转）
        if (isRef || isEntry) return
        onDoubleClick(item)
      }}
      onContextMenu={(event) => {
        if (event.ctrlKey || event.metaKey) event.preventDefault()
      }}
    >
      {isRef && refInfo ? (
        <span className={`node-ref${refInfo.missing ? ' is-missing' : ''}`}>
          <span className="node-ref-icon" aria-hidden="true">
            {refInfo.kind === 'doc' ? <DocIcon size={15} /> : <LinkIcon size={15} />}
          </span>
          <span className="node-ref-body">
            <span className="node-ref-label">{refInfo.label}</span>
            <span className="node-ref-sub">{refInfo.subLabel}</span>
          </span>
          <button
            type="button"
            className="node-ref-remove"
            title="删除引用（不影响被引用内容）"
            onPointerDown={(event) => event.stopPropagation()}
            onClick={(event) => {
              event.stopPropagation()
              onDelete(item.id)
            }}
          >
            <CloseIcon size={11} />
          </button>
        </span>
      ) : editing ? (
        <textarea
          ref={textareaRef}
          className="node-input"
          value={draft}
          placeholder={
            isRoot
              ? '中心主题…'
              : '输入内容…'
          }
          spellCheck={false}
          onChange={(event) => onDraftChange(event.target.value)}
          onBlur={() => {
            if (!cancelledRef.current) finish(draft)
          }}
          onKeyDown={(event) => {
            event.stopPropagation()
            if (event.nativeEvent.isComposing) return
            // 明确的组合键，普通 U / I 与中文输入法组合过程不再触发
            if (event.altKey && !event.metaKey && !event.ctrlKey) {
              if (event.key === 'u' || event.key === 'U') {
                event.preventDefault()
                onRequestRef(item.id)
                return
              }
              if (event.key === 'i' || event.key === 'I') {
                event.preventDefault()
                onCreateEntry(item.id, draft)
                return
              }
            }
            if (event.key === 'Enter' && !event.shiftKey) {
              event.preventDefault()
              finish(draft)
            } else if (event.key === 'Escape') {
              event.preventDefault()
              cancelledRef.current = true
              onCancelEdit()
            }
          }}
        />
      ) : (
        <span className={`node-text${isEmpty ? ' is-placeholder' : ''}`}>
          {item.node.text || (isRoot ? '中心主题' : '空白节点')}
        </span>
      )}

      {isEntry ? (
        <span
          className={`node-entry-badge${entryInfo?.missing ? ' is-missing' : ''}`}
          title={`入口页面：${entryInfo?.label ?? '已失效'}`}
          aria-hidden="true"
        >
          <DocIcon size={11} />
        </span>
      ) : null}

      {!editing && item.node.collapsed && item.hasChildren ? (
        <button
          type="button"
          className="node-badge"
          title={`展开 ${item.hiddenCount} 个子节点`}
          onPointerDown={(event) => event.stopPropagation()}
          onClick={(event) => {
            event.stopPropagation()
            onToggle(item.id)
          }}
        >
          {item.hiddenCount}
        </button>
      ) : null}

      {!editing && item.node.body?.trim() ? <span className="node-note-dot" aria-hidden="true" /> : null}
    </div>
  )
}
