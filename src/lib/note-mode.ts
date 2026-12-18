/** 子节点创建模式：创造 / 流动 / 自由 */
export type NoteMode = 'creation' | 'flow' | 'free'

export const NOTE_MODE_KEY = 'mindflow.notes.mode.v1'

export const NOTE_MODE_LABELS: Record<NoteMode, string> = {
  creation: '创造',
  flow: '流动',
  free: '自由',
}

export const NOTE_MODE_HINTS: Record<NoteMode, string> = {
  creation: '创造模式：每次添加子节点都直接新建一篇笔记，不提供链接选项',
  flow: '流动模式：添加子节点时优先选择已有笔记，也可以改为新建笔记',
  free: '自由模式：每次添加节点都先选择「新建笔记」还是「链接已有笔记」',
}

export function loadNoteMode(): NoteMode {
  try {
    const raw = localStorage.getItem(NOTE_MODE_KEY)
    if (raw === 'creation' || raw === 'flow' || raw === 'free') return raw
  } catch {
    // 读取失败时使用默认模式
  }
  return 'flow'
}

export function saveNoteMode(mode: NoteMode) {
  try {
    localStorage.setItem(NOTE_MODE_KEY, mode)
  } catch {
    // 存储失败不影响当前会话
  }
}
