/**
 * Ray 会话索引：消息本身仍按 kbId 存在 IndexedDB，这里只保存会话列表与当前会话。
 * 旧版本只有一条 kbId = "ray" 的会话，首次加载时会自动迁移成第一条记录。
 */

export interface RaySession {
  id: string
  title: string
  createdAt: number
  updatedAt: number
}

export const RAY_LEGACY_THREAD = 'ray'
export const RAY_NEW_SESSION_TITLE = '新会话'

const SESSIONS_KEY = 'mindflow.ray.sessions.v1'
const CURRENT_KEY = 'mindflow.ray.current.v1'

function normalize(input: unknown): RaySession[] {
  if (!Array.isArray(input)) return []
  const seen = new Set<string>()
  const result: RaySession[] = []
  for (const item of input) {
    const value = item as RaySession | null
    if (!value || typeof value.id !== 'string' || !value.id || seen.has(value.id)) continue
    seen.add(value.id)
    result.push({
      id: value.id,
      title:
        typeof value.title === 'string' && value.title.trim()
          ? value.title.trim().slice(0, 60)
          : RAY_NEW_SESSION_TITLE,
      createdAt: typeof value.createdAt === 'number' ? value.createdAt : Date.now(),
      updatedAt: typeof value.updatedAt === 'number' ? value.updatedAt : Date.now(),
    })
  }
  return result.sort((a, b) => b.updatedAt - a.updatedAt)
}

export function loadRaySessions(): RaySession[] {
  try {
    const raw = localStorage.getItem(SESSIONS_KEY)
    if (!raw) return []
    const parsed = JSON.parse(raw) as { sessions?: unknown }
    return normalize(parsed?.sessions)
  } catch {
    return []
  }
}

export function saveRaySessions(sessions: RaySession[]): RaySession[] {
  const next = normalize(sessions)
  try {
    localStorage.setItem(SESSIONS_KEY, JSON.stringify({ sessions: next }))
  } catch {
    // 写不进去时只影响下次启动
  }
  return next
}

export function loadCurrentRaySession(): string | null {
  try {
    return localStorage.getItem(CURRENT_KEY)
  } catch {
    return null
  }
}

export function saveCurrentRaySession(id: string) {
  try {
    localStorage.setItem(CURRENT_KEY, id)
  } catch {
    // 忽略
  }
}

/** 用第一条问题生成会话标题 */
export function raySessionTitle(text: string): string {
  const value = text.replace(/\s+/g, ' ').trim()
  if (!value) return RAY_NEW_SESSION_TITLE
  return value.length > 24 ? `${value.slice(0, 24)}…` : value
}

export function createRaySession(): RaySession {
  const now = Date.now()
  return {
    id: `${RAY_LEGACY_THREAD}-${now.toString(36)}-${Math.random().toString(36).slice(2, 6)}`,
    title: RAY_NEW_SESSION_TITLE,
    createdAt: now,
    updatedAt: now,
  }
}
