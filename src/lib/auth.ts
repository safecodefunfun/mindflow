/**
 * 前端认证工具：token 存取 + API 调用。
 * token 持久化在 localStorage，页面刷新后自动恢复会话。
 */

const TOKEN_KEY = 'mindflow.auth.token.v1'
const USER_KEY = 'mindflow.auth.user.v1'

export interface AuthUser {
  userId: string
  username: string
}

export function getToken(): string | null {
  try {
    return localStorage.getItem(TOKEN_KEY)
  } catch {
    return null
  }
}

export function setToken(token: string): void {
  try {
    localStorage.setItem(TOKEN_KEY, token)
  } catch { /* ignore */ }
}

export function clearToken(): void {
  try {
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
  } catch { /* ignore */ }
}

export function getStoredUser(): AuthUser | null {
  try {
    const raw = localStorage.getItem(USER_KEY)
    if (!raw) return null
    return JSON.parse(raw) as AuthUser
  } catch {
    return null
  }
}

export function setStoredUser(user: AuthUser): void {
  try {
    localStorage.setItem(USER_KEY, JSON.stringify(user))
  } catch { /* ignore */ }
}

/** 注册 */
export async function register(username: string, password: string): Promise<AuthUser> {
  const res = await fetch('/auth-api/register', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  })
  const data = await res.json() as { id?: string; username?: string; error?: string }
  if (!res.ok) throw new Error(data.error ?? '注册失败')
  return { userId: data.id!, username: data.username! }
}

/** 登录 */
export async function login(username: string, password: string): Promise<AuthUser> {
  const res = await fetch('/auth-api/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  })
  const data = await res.json() as { token?: string; userId?: string; username?: string; error?: string }
  if (!res.ok) throw new Error(data.error ?? '登录失败')
  setToken(data.token!)
  const user: AuthUser = { userId: data.userId!, username: data.username! }
  setStoredUser(user)
  return user
}

/** 验证当前 token 是否有效 */
export async function verifyToken(): Promise<AuthUser | null> {
  const token = getToken()
  if (!token) return null
  try {
    const res = await fetch('/auth-api/verify', {
      headers: { Authorization: `Bearer ${token}` },
    })
    if (!res.ok) {
      clearToken()
      return null
    }
    const data = await res.json() as { userId?: string; username?: string }
    const user: AuthUser = { userId: data.userId!, username: data.username! }
    setStoredUser(user)
    return user
  } catch {
    clearToken()
    return null
  }
}

/** 注销 */
export async function logout(): Promise<void> {
  const token = getToken()
  if (token) {
    try {
      await fetch('/auth-api/logout', {
        method: 'POST',
        headers: { Authorization: `Bearer ${token}` },
      })
    } catch { /* ignore */ }
  }
  clearToken()
}

/** 修改密码 */
export async function changePassword(oldPassword: string, newPassword: string): Promise<void> {
  const token = getToken()
  if (!token) throw new Error('未登录')
  const res = await fetch('/auth-api/password', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    body: JSON.stringify({ oldPassword, newPassword }),
  })
  const data = await res.json() as { error?: string }
  if (!res.ok) throw new Error(data.error ?? '修改密码失败')
}
