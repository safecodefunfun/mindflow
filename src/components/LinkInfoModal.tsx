import type { DocLinks, LinkEdge } from '../lib/library'
import { ArrowJumpIcon, CheckIcon, CloseIcon, DocIcon, LinkIcon } from './icons'

interface LinkInfoModalProps {
  title: string
  subtitle?: string
  links: DocLinks
  onClose: () => void
  onOpenDoc: (docId: string) => void
  onOpenNode: (docId: string, nodeId: string) => void
}

function LinkItem({
  edge,
  direction,
  onOpenDoc,
  onOpenNode,
}: {
  edge: LinkEdge
  direction: 'in' | 'out'
  onOpenDoc: (docId: string) => void
  onOpenNode: (docId: string, nodeId: string) => void
}) {
  const activate = () => {
    if (edge.missing) return
    if (edge.toKind === 'node' && edge.toNodeId) onOpenNode(edge.toDocId, edge.toNodeId)
    else onOpenDoc(edge.toDocId)
  }
  return (
    <li>
      <button
        type="button"
        className={`link-item${edge.missing ? ' is-missing' : ''}`}
        disabled={edge.missing}
        onClick={activate}
        title={edge.missing ? '目标已删除' : '跳转到目标'}
      >
        <span className={`link-kind${edge.type === 'entry' ? ' is-entry' : ''}`}>
          {edge.type === 'entry' ? <DocIcon size={12} /> : <LinkIcon size={12} />}
          {edge.type === 'entry' ? '入口' : '引用'}
        </span>
        <span className="link-body">
          <span className="link-label">
            {direction === 'out' ? edge.toLabel : edge.fromLabel}
            {edge.missing ? '（已失效）' : ''}
          </span>
          <span className="link-sub">
            {direction === 'out'
              ? `${edge.toKind === 'node' ? '节点 · ' : ''}${edge.toDocTitle}`
              : `${edge.fromDocTitle} · ${edge.fromLabel}`}
          </span>
        </span>
        <ArrowJumpIcon size={13} className="link-jump" />
      </button>
    </li>
  )
}

export function LinkInfoModal({
  title,
  subtitle,
  links,
  onClose,
  onOpenDoc,
  onOpenNode,
}: LinkInfoModalProps) {
  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal link-modal"
        role="dialog"
        aria-label="入链与出链"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head">
          <div>
            <h2>关系 · {title}</h2>
            {subtitle ? <p className="modal-sub">{subtitle}</p> : null}
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <CloseIcon size={16} />
          </button>
        </div>

        <div className="link-columns">
          <section className="link-column">
            <h3>
              <span className="link-dir out">出链</span>
              <span className="link-count">{links.out.length}</span>
            </h3>
            {links.out.length ? (
              <ul className="link-list">
                {links.out.map((edge) => (
                  <LinkItem
                    key={edge.id}
                    edge={edge}
                    direction="out"
                    onOpenDoc={onOpenDoc}
                    onOpenNode={onOpenNode}
                  />
                ))}
              </ul>
            ) : (
              <p className="link-empty">还没有出链。按 U 把节点变成引用，或按 I 新建文档。</p>
            )}
          </section>

          <section className="link-column">
            <h3>
              <span className="link-dir in">入链</span>
              <span className="link-count">{links.in.length}</span>
            </h3>
            {links.in.length ? (
              <ul className="link-list">
                {links.in.map((edge) => (
                  <LinkItem
                    key={edge.id}
                    edge={edge}
                    direction="in"
                    onOpenDoc={onOpenDoc}
                    onOpenNode={onOpenNode}
                  />
                ))}
              </ul>
            ) : (
              <p className="link-empty">还没有其他内容链接到这里。</p>
            )}
          </section>
        </div>

        <div className="modal-foot">
          <span className="muted">
            <CheckIcon size={12} /> 链接按稳定 id 绑定，改名不会断开
          </span>
          <button type="button" className="primary-btn" onClick={onClose}>
            关闭
          </button>
        </div>
      </div>
    </div>
  )
}
