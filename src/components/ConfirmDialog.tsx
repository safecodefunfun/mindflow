import { useEffect, useSyncExternalStore } from 'react'
import { CloseIcon } from './icons'
import { confirmSnapshot, settleConfirm, subscribeConfirm } from '../lib/confirm'

/** 挂在应用外壳里，任何组件都能通过 confirmAction 唤起 */
export function ConfirmHost() {
  const request = useSyncExternalStore(subscribeConfirm, confirmSnapshot)

  useEffect(() => {
    if (!request) return
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault()
        event.stopPropagation()
        settleConfirm(false)
      }
      if (event.key === 'Enter') {
        event.preventDefault()
        settleConfirm(true)
      }
    }
    window.addEventListener('keydown', onKeyDown, true)
    return () => window.removeEventListener('keydown', onKeyDown, true)
  }, [request])

  if (!request) return null

  return (
    <div className="modal-backdrop" onClick={() => settleConfirm(false)}>
      <div
        className="modal confirm-modal"
        role="alertdialog"
        aria-modal="true"
        aria-label={request.title}
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head">
          <div>
            <h2>{request.title}</h2>
            {request.description ? <p className="modal-sub">{request.description}</p> : null}
          </div>
          <button type="button" className="icon-btn" aria-label="关闭" onClick={() => settleConfirm(false)}>
            <CloseIcon size={16} />
          </button>
        </div>
        <div className="modal-foot">
          <button type="button" className="ghost-btn" onClick={() => settleConfirm(false)}>
            {request.cancelLabel ?? '取消'}
          </button>
          <button type="button" className="primary-btn" autoFocus onClick={() => settleConfirm(true)}>
            {request.confirmLabel ?? '确定'}
          </button>
        </div>
      </div>
    </div>
  )
}
