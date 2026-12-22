/**
 * 账户体系：注册 / 登录 / 注销 / 会话校验。
 *
 * - token 与用户信息只存本机 localStorage（mindflow.auth.v1），不写进源码
 * - 登录后同步与文件上传自动携带 Bearer 令牌，服务端按用户隔离数据
 * - token 失效（401）时清掉本地会话，由 UI 引导重新登录
 */

export interface AuthUser {
  userId: string
  username: string
}

interface AuthSession {
  token: string
  user: AuthUser
}

const SESSION_KEY = 'mindflow.auth.v1'

export type AuthError = string

function readSession(): AuthSession | null {
  try {
    const raw = localStorage.getItem(SESSION_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as AuthSession
    if (typeof parsed?.token === 'string' && parsed?.user?.userId) return parsed
  } catch {
    /* 损坏的会话直接丢弃 */
  }
  return null
}

function writeSession(session: AuthSession | null) {
  if (session) localStorage.setItem(SESSION_KEY, JSON.stringify(session))
  else localStorage.removeItem(SESSION_KEY)
}

export function loadAuth(): AuthUser | null {
  return readSession()?.user ?? null
}

export function loadAuthToken(): string {
  return readSession()?.token ?? ''
}

export function isLoggedIn(): boolean {
  return readSession() !== null
}

export function clearAuth() {
  writeSession(null)
}

async function request(path: string, body?: unknown): Promise<Response> {
  const session = readSession()
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), 10000)
  try {
    return await fetch(`/auth-api/${path}`, {
      method: 'POST',
      signal: controller.signal,
      headers: {
        'Content-Type': 'application/json',
        ...(session?.token ? { Authorization: `Bearer ${session.token}` } : {}),
      },
      ...(body ? { body: JSON.stringify(body) } : {}),
    })
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw new Error('连接认证服务超时')
    }
    throw new Error('无法连接认证服务，请确认 /auth-api 可用')
  } finally {
    window.clearTimeout(timer)
  }
}

export async function register(username: string, password: string): Promise<AuthError | null> {
  const response = await request('register', { username, password })
  const data = await response.json().catch(() => null)
  if (response.status === 201) {
    // 注册成功不自动登录，引导用户显式登录
    return null
  }
  return extractError(data, response, '注册失败')
}

export async function login(username: string, password: string): Promise<AuthError | null> {
  const response = await request('login', { username, password })
  const data = (await response.json().catch(() => null)) as
    | { token?: string; userId?: string; username?: string; error?: string }
    | null
  if (response.ok && data?.token && data?.userId) {
    writeSession({ token: data.token, user: { userId: data.userId, username: data.username ?? '' } })
    return null
  }
  return extractError(data, response, '登录失败')
}

export async function logout(): Promise<void> {
  const session = readSession()
  if (!session) return
  await fetch('/auth-api/logout', {
    method: 'POST',
    headers: { Authorization: `Bearer ${session.token}` },
  }).catch(() => {
    /* 注销令牌失败也清本地会话，离线时允许直接退出 */
  })
  clearAuth()
}

export async function changePassword(oldPassword: string, newPassword: string): Promise<AuthError | null> {
  const response = await request('password', { oldPassword, newPassword })
  const data = await response.json().catch(() => null)
  if (response.ok) return null
  return extractError(data, response, '修改密码失败')
}

export async function verifySession(): Promise<AuthError | null> {
  const session = readSession()
  if (!session) return null
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), 8000)
  try {
    const response = await fetch('/auth-api/verify', {
      headers: { Authorization: `Bearer ${session.token}` },
      signal: controller.signal,
    })
    if (response.ok) return null
    if (response.status === 401) {
      clearAuth()
      return '登录已过期，请重新登录'
    }
    return '无法验证登录状态'
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') return '验证登录状态超时'
    return '无法连接认证服务'
  } finally {
    window.clearTimeout(timer)
  }
}

function extractError(data: { error?: string } | null, response: Response, fallback: string): AuthError {
  if (data?.error) return data.error
  if (response.status === 409) return '用户名已存在'
  if (response.status === 401) return '用户名或密码不正确'
  return fallback
}
