import type { ColorGroup, GraphFilters } from '../lib/graph'
import { CloseIcon, PlusIcon } from './icons'

type FilterState = Pick<GraphFilters, 'types' | 'search' | 'groups'> & {
  /** 是否显示未参与链接的块 */
  showAllBlocks: boolean
}

interface GraphFilterPanelProps {
  filters: FilterState
  onChange: (next: FilterState) => void
  onClose: () => void
}

const TYPE_OPTIONS = [
  { key: 'mindmap', label: '导图页面' },
  { key: 'markdown', label: '文档页面' },
  { key: 'node', label: '块' },
  { key: 'unresolved', label: '失效引用' },
] as const

const GROUP_COLORS = ['#f472b6', '#f59e0b', '#34d399', '#60a5fa', '#a78bfa', '#fb7185']

/** 图谱筛选浮层：节点类型与颜色分组（力参数与显示开关已固定，不再暴露） */
export function GraphFilterPanel({ filters, onChange, onClose }: GraphFilterPanelProps) {
  const updateGroup = (id: string, patch: Partial<ColorGroup>) => {
    onChange({
      ...filters,
      groups: filters.groups.map((group) => (group.id === id ? { ...group, ...patch } : group)),
    })
  }

  const allOff = TYPE_OPTIONS.every((option) => !filters.types[option.key])

  return (
    <aside className="graph-filter-popover" role="dialog" aria-label="图谱筛选与颜色分组">
      <header className="graph-filter-head">
        <strong>筛选与分组</strong>
        <button type="button" className="graph-icon-btn" onClick={onClose} title="关闭筛选">
          <CloseIcon size={13} />
        </button>
      </header>

      <div className="graph-filter-body">
        <div className="graph-filter-section">
          <h4>节点类型</h4>
          <div className="graph-type-row">
            {TYPE_OPTIONS.map((option) => (
              <button
                type="button"
                key={option.key}
                className={`graph-type-chip${filters.types[option.key] ? ' is-on' : ''}`}
                aria-pressed={filters.types[option.key]}
                onClick={() =>
                  onChange({
                    ...filters,
                    types: { ...filters.types, [option.key]: !filters.types[option.key] },
                  })
                }
              >
                {option.label}
              </button>
            ))}
          </div>
          {allOff ? <p className="graph-panel-note is-warn">至少保留一种节点类型，否则图谱为空。</p> : null}
          <button
            type="button"
            className={`graph-type-chip${filters.showAllBlocks ? ' is-on' : ''}`}
            aria-pressed={filters.showAllBlocks}
            title="关闭后只显示页面与参与链接的块"
            onClick={() => onChange({ ...filters, showAllBlocks: !filters.showAllBlocks })}
          >
            全部块
          </button>
          <p className="graph-panel-note">
            开启时每个块都是节点；关闭后只保留页面与参与链接的块，画面更干净。
          </p>
        </div>

        <div className="graph-filter-section">
          <h4>颜色分组</h4>
          <div className="graph-groups">
            {filters.groups.map((group) => (
              <div className="graph-group-row" key={group.id}>
                <input
                  type="color"
                  value={group.color}
                  aria-label="分组颜色"
                  onChange={(event) => updateGroup(group.id, { color: event.target.value })}
                />
                <input
                  type="text"
                  value={group.query}
                  placeholder="匹配名称，如 项目"
                  spellCheck={false}
                  onChange={(event) => updateGroup(group.id, { query: event.target.value })}
                />
                <button
                  type="button"
                  className="graph-icon-btn"
                  title="删除分组"
                  onClick={() =>
                    onChange({
                      ...filters,
                      groups: filters.groups.filter((item) => item.id !== group.id),
                    })
                  }
                >
                  <CloseIcon size={12} />
                </button>
              </div>
            ))}
            <button
              type="button"
              className="graph-mini-btn"
              onClick={() =>
                onChange({
                  ...filters,
                  groups: [
                    ...filters.groups,
                    {
                      id: `group-${Date.now()}`,
                      query: '',
                      color: GROUP_COLORS[filters.groups.length % GROUP_COLORS.length],
                    },
                  ],
                })
              }
            >
              <PlusIcon size={12} />
              添加颜色分组
            </button>
          </div>
        </div>

        <p className="graph-panel-note">孤立节点与失效引用固定显示；点击节点可打开文件或定位节点。</p>
      </div>
    </aside>
  )
}
