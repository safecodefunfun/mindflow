import type { BrokenLink } from '../lib/library'
import { ArrowJumpIcon, CloseIcon, LinkIcon, TrashIcon, UnlinkIcon } from './icons'

interface BrokenLinksModalProps {
  items: BrokenLink[]
  onClose: () => void
  onJump: (item: BrokenLink) => void
  onRemove: (item: BrokenLink) => void
  onRetarget: (item: BrokenLink) => void
}

export function BrokenLinksModal({
  items,
  onClose,
  onJump,
  onRemove,
  onRetarget,
}: BrokenLinksModalProps) {
  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal broken-modal"
        role="dialog"
        aria-label="失效引用"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head">
          <div>
            <h2>
              失效引用
              <span className="broken-count">{items.length}</span>
            </h2>
            <p className="modal-sub">
              目标页面或块已删除，链接无法跳转。可以定位到来源块后修复，或重设 / 删除引用。
            </p>
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <CloseIcon size={16} />
          </button>
        </div>

        {items.length ? (
          <ul className="broken-list">
            {items.map((item) => (
              <li key={item.id} className="broken-item">
                <span className={`broken-type${item.type === 'entry' ? ' is-entry' : ''}`}>
                  <UnlinkIcon size={12} />
                  {item.type === 'entry' ? '入口' : '引用'}
                </span>
                <div className="broken-main">
                  <div className="broken-source">
                    <span className="broken-doc">{item.fromDocTitle}</span>
                    <span className="broken-path">{item.fromPath}</span>
                  </div>
                  <div className="broken-target">
                    <span className="broken-target-doc">{item.targetDocTitle}</span>
                    {item.targetLabel ? (
                      <span className="broken-target-label">· {item.targetLabel}</span>
                    ) : null}
                    <span className="broken-reason">{item.reason}</span>
                  </div>
                </div>
                <div className="broken-actions">
                  <button
                    type="button"
                    className="broken-action"
                    title="跳转到来源节点"
                    onClick={() => onJump(item)}
                  >
                    <ArrowJumpIcon size={13} />
                    定位
                  </button>
                  <button
                    type="button"
                    className="broken-action"
                    title="重新指定目标"
                    onClick={() => onRetarget(item)}
                  >
                    <LinkIcon size={13} />
                    重设
                  </button>
                  <button
                    type="button"
                    className="broken-action danger"
                    title={item.type === 'entry' ? '移除入口引用（保留节点）' : '删除该引用节点'}
                    onClick={() => onRemove(item)}
                  >
                    <TrashIcon size={13} />
                    删除
                  </button>
                </div>
              </li>
            ))}
          </ul>
        ) : (
          <div className="broken-empty">
            <UnlinkIcon size={22} />
            <p>没有失效引用</p>
            <span>所有引用和入口都指向可用的文件或节点。</span>
          </div>
        )}

        <div className="modal-foot">
          <span className="muted">失效引用会随目标删除实时更新，侧栏入口显示数量</span>
          <button type="button" className="primary-btn" onClick={onClose}>
            关闭
          </button>
        </div>
      </div>
    </div>
  )
}
