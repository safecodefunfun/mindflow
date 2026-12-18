/**
 * 同步事件总线：把「本地数据变了 / 已应用远端数据」从各个存储模块解耦出来。
 *
 * - markSyncDirty：页面或知识库发生写入时调用，自动同步据此重新计时
 * - muteSyncDirty：应用远端数据期间静音，避免刚拉下来的内容又立刻触发上传
 * - markSyncApplied：本地数据被远端合并结果替换后广播，界面据此重新加载
 */

type Listener = () => void

const dirtyListeners = new Set<Listener>()
const appliedListeners = new Set<Listener>()
let muted = 0

export function markSyncDirty() {
  if (muted) return
  dirtyListeners.forEach((listener) => listener())
}

export function subscribeSyncDirty(listener: Listener): () => void {
  dirtyListeners.add(listener)
  return () => dirtyListeners.delete(listener)
}

/** 同步写库期间静音脏事件，结束后恢复 */
export async function muteSyncDirty<T>(task: () => Promise<T>): Promise<T> {
  muted += 1
  try {
    return await task()
  } finally {
    muted -= 1
  }
}

export function markSyncApplied() {
  appliedListeners.forEach((listener) => listener())
}

export function subscribeSyncApplied(listener: Listener): () => void {
  appliedListeners.add(listener)
  return () => appliedListeners.delete(listener)
}
