export interface ConfirmOptions {
  title: string
  description?: string
  confirmLabel?: string
  cancelLabel?: string
}

export interface PendingConfirm extends ConfirmOptions {
  id: number
  resolve: (ok: boolean) => void
}

let pending: PendingConfirm | null = null
let seq = 0
const listeners = new Set<() => void>()

function publish() {
  for (const listener of listeners) listener()
}

export function subscribeConfirm(listener: () => void) {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

export function confirmSnapshot() {
  return pending
}

/** 应用内确认弹层：替代 window.confirm，避免部分环境阻塞渲染进程 */
export function confirmAction(options: ConfirmOptions): Promise<boolean> {
  return new Promise((resolve) => {
    // 同一时间只保留一个确认框，旧的按取消处理
    pending?.resolve(false)
    pending = { ...options, id: ++seq, resolve }
    publish()
  })
}

export function settleConfirm(ok: boolean) {
  const current = pending
  if (!current) return
  pending = null
  publish()
  current.resolve(ok)
}
