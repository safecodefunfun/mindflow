import { SyncBadge } from './SyncBadge'

interface StatusBarProps {
  view: 'map' | 'document' | 'kb'
  words: number
  chars: number
  nodes: number
  reading: boolean
  /** 点击右下角同步徽标 → 打开「AI 与同步」设置 */
  onOpenSync?: () => void
}

/** 底部状态栏：字数/字符数或节点数、保存状态、同步状态徽标 */
export function StatusBar({ view, words, chars, nodes, reading, onOpenSync }: StatusBarProps) {
  return (
    <footer className="statusbar" aria-label="状态栏">
      <div className="statusbar-left">
        {view === 'document' ? (
          <>
            <span className="statusbar-item">{words} 词</span>
            <span className="statusbar-item">{chars} 字符</span>
            {reading ? <span className="statusbar-item is-muted">阅读模式</span> : null}
          </>
        ) : view === 'kb' ? (
          <span className="statusbar-item">知识库 · {nodes} 条资料</span>
        ) : (
          <span className="statusbar-item">{nodes} 个节点</span>
        )}
      </div>
      <div className="statusbar-right">
        <span className="statusbar-saved">
          <span className="save-dot" />
          已保存到本地
        </span>
        <SyncBadge onOpen={onOpenSync} />
      </div>
    </footer>
  )
}
