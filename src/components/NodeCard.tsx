import { useEffect, useRef } from 'react'
import type { PointerEvent as ReactPointerEvent } from 'react'
import type { LayoutNode } from '../lib/layout'
import { DocIcon } from './icons'

interface NodeCardProps {
  item: LayoutNode
  selected: boolean
  editing: boolean
  draft: string
  onDraftChange: (text: string) => void
  onPointerDown: (event: ReactPointerEvent<HTMLDivElement>, item: LayoutNode) => void
  onDoubleClick: (item: LayoutNode) => void
  onCommitText: (id: string, text: string) => void
  onCancelEdit: () => void
  onToggle: (id: string) => void
}

const BADGE_SPACE = 24
const NOTE_BADGE_SPACE = 20

export function NodeCard({
  item,
  selected,
  editing,
  draft,
  onDraftChange,
  onPointerDown,
  onDoubleClick,
  onCommitText,
  onCancelEdit,
  onToggle,
}: NodeCardProps) {
  const textareaRef = useRef<HTMLTextAreaElement>(null)
  const cancelledRef = useRef(false)
  const isRoot = item.depth === 0
  const isEmpty = !item.node.text.trim()
  const spec = item.spec
  const collapsedBadge = item.node.collapsed && item.hasChildren
  const badgeSpace =
    (collapsedBadge ? BADGE_SPACE : 0) + (item.node.noteId ? NOTE_BADGE_SPACE : 0)

  useEffect(() => {
    if (!editing) return
    cancelledRef.current = false
    const el = textareaRef.current
    if (!el) return
    const focus = () => {
      el.focus({ preventScroll: true })
      el.setSelectionRange(el.value.length, el.value.length)
    }
    // 从弹层里新建节点时，弹层按钮的移除会把焦点抢回 body，
    // 下一帧再聚焦一次，确保输入框保持光标
    focus()
    const frame = window.requestAnimationFrame(focus)
    return () => window.cancelAnimationFrame(frame)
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
        item.node.noteId ? 'is-note' : '',
        item.node.body?.trim() ? 'has-note' : '',
        selected ? 'is-selected' : '',
        editing ? 'is-editing' : '',
        item.node.collapsed && item.hasChildren ? 'is-collapsed' : '',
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
        onDoubleClick(item)
      }}
      onContextMenu={(event) => {
        if (event.ctrlKey || event.metaKey) event.preventDefault()
      }}
    >
      {editing ? (
        <textarea
          ref={textareaRef}
          className="node-input"
          value={draft}
          placeholder={isRoot ? '中心主题…' : '输入内容…'}
          spellCheck={false}
          onChange={(event) => onDraftChange(event.target.value)}
          onBlur={() => {
            if (!cancelledRef.current) finish(draft)
          }}
          onKeyDown={(event) => {
            event.stopPropagation()
            if (event.nativeEvent.isComposing) return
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

      {!editing && item.node.noteId ? (
        <span className="node-note-badge" title="已关联笔记，点击节点打开" aria-hidden="true">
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
