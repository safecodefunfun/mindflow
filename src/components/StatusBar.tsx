import { LinkIcon } from './icons'

interface StatusBarProps {
  view: 'map' | 'document' | 'kb'
  words: number
  chars: number
  nodes: number
  inbound: number
  reading: boolean
  onOpenBacklinks: () => void
}

/** 底部状态栏：反向链接、字数/字符数或节点数、保存状态 */
export function StatusBar({ view, words, chars, nodes, inbound, reading, onOpenBacklinks }: StatusBarProps) {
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
        {view !== 'kb' ? (
          <button type="button" className="statusbar-link" onClick={onOpenBacklinks} title="查看反向链接（入链）">
            <LinkIcon size={12} />
            {inbound} 条反向链接
          </button>
        ) : null}
        <span className="statusbar-saved">
          <span className="save-dot" />
          已保存到本地
        </span>
      </div>
    </footer>
  )
}
