import { NOTE_COLORS } from '../lib/note-blocks'
import type { NoteColorKey } from '../lib/note-blocks'

interface NoteColorMenuProps {
  kind: 'text' | 'bg'
  left: number
  top: number
  current?: NoteColorKey | null
  onPick: (key: NoteColorKey | 'default') => void
}

/** 文本颜色 / 背景颜色选择菜单（从选区浮动工具条打开） */
export function NoteColorMenu({ kind, left, top, current, onPick }: NoteColorMenuProps) {
  const suffix = kind === 'text' ? '文本' : '背景'
  return (
    <div
      className="note-color-menu"
      style={{ left, top }}
      role="menu"
      aria-label={kind === 'text' ? '文本颜色' : '背景颜色'}
      onMouseDown={(event) => event.preventDefault()}
    >
      <div className="note-color-title">{kind === 'text' ? '文本颜色' : '背景颜色'}</div>
      <button
        type="button"
        role="menuitem"
        className={`note-color-item${!current ? ' is-active' : ''}`}
        onClick={() => onPick('default')}
      >
        <span className={`color-swatch is-default${kind === 'text' ? ' is-text' : ''}`}>
          {kind === 'text' ? 'A' : ''}
        </span>
        <span>默认{suffix}</span>
      </button>
      {NOTE_COLORS.map((color) => (
        <button
          type="button"
          role="menuitem"
          key={color.key}
          className={`note-color-item${current === color.key ? ' is-active' : ''}`}
          onClick={() => onPick(color.key)}
        >
          {kind === 'text' ? (
            <span className="color-swatch is-text" style={{ color: color.text, background: color.bg }}>
              A
            </span>
          ) : (
            <span className="color-swatch" style={{ background: color.bg }} />
          )}
          <span>
            {color.name}
            {suffix}
          </span>
        </button>
      ))}
    </div>
  )
}
