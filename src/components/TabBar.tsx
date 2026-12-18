import type { KeyboardEvent as ReactKeyboardEvent } from 'react'
import {
  ArrowLeftIcon,
  ArrowRightIcon,
  CloseIcon,
  ColumnsIcon,
  DatabaseIcon,
  FilePlusIcon,
  MindMapIcon,
  PlusIcon,
} from './icons'

export interface TabItem {
  id: string
  title: string
  view: 'map' | 'document' | 'kb'
}

interface TabBarProps {
  tabs: TabItem[]
  activeId: string | null
  canBack: boolean
  canForward: boolean
  splitOpen: boolean
  /** 知识库等非文档视图下隐藏分屏按钮 */
  allowSplit?: boolean
  onActivate: (id: string) => void
  onClose: (id: string) => void
  onNew: () => void
  onBack: () => void
  onForward: () => void
  onToggleSplit: () => void
}

/** 顶部多标签栏：前进/后退、标签切换与关闭、新建、分屏 */
export function TabBar({
  tabs,
  activeId,
  canBack,
  canForward,
  splitOpen,
  allowSplit = true,
  onActivate,
  onClose,
  onNew,
  onBack,
  onForward,
  onToggleSplit,
}: TabBarProps) {
  const handleKey = (event: ReactKeyboardEvent<HTMLDivElement>, id: string) => {
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault()
      onActivate(id)
    }
    if (event.key === 'Delete' || event.key === 'Backspace') {
      event.preventDefault()
      onClose(id)
    }
  }

  return (
    <div className="tabbar" role="tablist" aria-label="打开的文档">
      <div className="tabbar-nav">
        <button
          type="button"
          className="tabnav-btn"
          title="后退"
          disabled={!canBack}
          onClick={onBack}
        >
          <ArrowLeftIcon size={16} />
        </button>
        <button
          type="button"
          className="tabnav-btn"
          title="前进"
          disabled={!canForward}
          onClick={onForward}
        >
          <ArrowRightIcon size={16} />
        </button>
      </div>

      <div className="tabbar-list">
        {tabs.length === 0 ? <span className="tabbar-empty">没有打开的标签</span> : null}
        {tabs.map((tab) => (
          <div
            key={tab.id}
            role="tab"
            tabIndex={0}
            aria-selected={tab.id === activeId}
            className={`tab-item${tab.id === activeId ? ' is-active' : ''}`}
            title={tab.title}
            onClick={() => onActivate(tab.id)}
            onKeyDown={(event) => handleKey(event, tab.id)}
            onAuxClick={(event) => {
              if (event.button === 1) onClose(tab.id)
            }}
          >
            <span className="tab-icon" aria-hidden="true">
              {tab.view === 'map' ? (
                <MindMapIcon size={15} />
              ) : tab.view === 'kb' ? (
                <DatabaseIcon size={15} />
              ) : (
                <FilePlusIcon size={15} />
              )}
            </span>
            <span className="tab-title">{tab.title || '未命名'}</span>
            <button
              type="button"
              className="tab-close"
              title={`关闭「${tab.title || '未命名'}」`}
              onClick={(event) => {
                event.stopPropagation()
                onClose(tab.id)
              }}
            >
              <CloseIcon size={13} />
            </button>
          </div>
        ))}
        <button type="button" className="tab-new" title="新建文档页面" onClick={onNew}>
          <PlusIcon size={15} />
        </button>
      </div>

      {allowSplit ? (
        <button
          type="button"
          className={`tab-split${splitOpen ? ' is-active' : ''}`}
          title={splitOpen ? '关闭分屏' : '左右分屏'}
          aria-pressed={splitOpen}
          onClick={onToggleSplit}
        >
          <ColumnsIcon size={16} />
        </button>
      ) : null}
    </div>
  )
}
