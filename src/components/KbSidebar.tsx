import type { KbMeta } from '../lib/kb-types'
import { formatTime } from './KbBits'
import { ChevronLeftIcon, DatabaseIcon, PlusIcon } from './icons'

interface KbSidebarProps {
  kbMetas: KbMeta[]
  activeKbId: string | null
  onSelect: (id: string) => void
  onCreate: () => void
  onCollapse: () => void
}

/** 知识库页第二列：知识库列表 */
export function KbSidebar({ kbMetas, activeKbId, onSelect, onCreate, onCollapse }: KbSidebarProps) {
  const totalSources = kbMetas.reduce((sum, kb) => sum + kb.sourceCount, 0)

  return (
    <aside className="sidebar kb-side" aria-label="知识库列表">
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
        <span className="sidebar-title">知识库</span>
        <span className="sidebar-actions">
          <button
            type="button"
            className="sidebar-add"
            title="新建知识库"
            aria-label="新建知识库"
            onClick={onCreate}
          >
            <PlusIcon size={14} />
          </button>
        </span>
      </div>
      <p className="sidebar-hint">
        {kbMetas.length} 个知识库 · {totalSources} 条资料
      </p>

      <div className="tree-scroll">
        {kbMetas.length ? (
          <ul className="kb-tree-list">
            {kbMetas.map((kb) => (
              <li key={kb.id}>
                <button
                  type="button"
                  className={`kb-tree-row${activeKbId === kb.id ? ' is-current' : ''}`}
                  title={`${kb.name} · ${kb.sourceCount} 条资料`}
                  onClick={() => onSelect(kb.id)}
                >
                  <span className="kb-tree-icon">
                    <DatabaseIcon size={14} />
                  </span>
                  <span className="kb-tree-text">
                    <span className="kb-tree-name">{kb.name}</span>
                    <span className="kb-tree-meta">
                      {kb.sourceCount} 条资料 · {formatTime(kb.updatedAt)}
                    </span>
                  </span>
                </button>
              </li>
            ))}
          </ul>
        ) : (
          <div className="kb-side-empty">
            <DatabaseIcon size={20} />
            <p>还没有知识库</p>
            <span>新建后可以导入 PDF、Word、网页或粘贴文本</span>
          </div>
        )}
      </div>

      <div className="ray-side-foot">知识库资料保存在这台设备的浏览器里</div>
    </aside>
  )
}
