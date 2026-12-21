import { promises as fs } from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'
import type { IncomingMessage, ServerResponse } from 'node:http'

/**
 * 用户认证服务：注册 + 登录 + 会话验证。
 *
 * - POST /auth-api/register  注册新用户
 * - POST /auth-api/login     登录，返回 session token
 * - GET  /auth-api/verify    验证 session token 有效性
 * - POST /auth-api/logout    注销 session
 *
 * 用户数据存储在 JSON 文件中（storage/users.json），
 * 密码使用 scrypt 哈希存储，session token 为随机 UUID。
 */

export const AUTH_API_PREFIX = '/auth-api'

const USERS_DIR = path.resolve(process.env.USERS_DIR ?? 'storage/users')
const USERS_FILE = path.join(USERS_DIR, 'users.json')
const SESSIONS_FILE = path.join(USERS_DIR, 'sessions.json')
const MAX_BODY_BYTES = 10 * 1024

interface UserRecord {
  id: string
  username: string
  passwordHash: string
  salt: string
  createdAt: number
}

interface SessionRecord {
  token: string
  userId: string
  username: string
  createdAt: number
}

type Next = (error?: unknown) => void

let usersCache: UserRecord[] | null = null
let sessionsCache: SessionRecord[] | null = null
let usersLoaded = false
let sessionsLoaded = false

function sendJson(res: ServerResponse, status: number, body: unknown) {
  res.statusCode = status
  res.setHeader('Content-Type', 'application/json; charset=utf-8')
  res.end(JSON.stringify(body))
}

function headerText(value: string | string[] | undefined): string {
  if (Array.isArray(value)) return value[0] ?? ''
  return value ?? ''
}

/** scrypt 密码哈希 */
function hashPassword(password: string, salt: string): string {
  return crypto.scryptSync(password, salt, 64).toString('hex')
}

/** 生成随机盐 */
function generateSalt(): string {
  return crypto.randomBytes(16).toString('hex')
}

/** 生成 session token */
function generateToken(): string {
  return crypto.randomUUID()
}

/** 生成用户 ID */
function generateUserId(): string {
  return crypto.randomUUID()
}

async function loadUsers(): Promise<UserRecord[]> {
  if (usersLoaded) return usersCache ?? []
  usersLoaded = true
  try {
    const raw = await fs.readFile(USERS_FILE, 'utf8')
    const parsed = JSON.parse(raw) as UserRecord[]
    if (Array.isArray(parsed)) {
      usersCache = parsed
    } else {
      usersCache = []
    }
  } catch {
    usersCache = []
  }
  return usersCache ?? []
}

async function saveUsers(users: UserRecord[]): Promise<void> {
  await fs.mkdir(USERS_DIR, { recursive: true })
  const temp = `${USERS_FILE}.part`
  await fs.writeFile(temp, JSON.stringify(users, null, 2), 'utf8')
  await fs.rename(temp, USERS_FILE)
  usersCache = users
}

async function loadSessions(): Promise<SessionRecord[]> {
  if (sessionsLoaded) return sessionsCache ?? []
  sessionsLoaded = true
  try {
    const raw = await fs.readFile(SESSIONS_FILE, 'utf8')
    const parsed = JSON.parse(raw) as SessionRecord[]
    if (Array.isArray(parsed)) {
      sessionsCache = parsed
    } else {
      sessionsCache = []
    }
  } catch {
    sessionsCache = []
  }
  return sessionsCache ?? []
}

async function saveSessions(sessions: SessionRecord[]): Promise<void> {
  await fs.mkdir(USERS_DIR, { recursive: true })
  const temp = `${SESSIONS_FILE}.part`
  await fs.writeFile(temp, JSON.stringify(sessions, null, 2), 'utf8')
  await fs.rename(temp, SESSIONS_FILE)
  sessionsCache = sessions
}

function readBody(req: IncomingMessage): Promise<string> {
  const chunks: Buffer[] = []
  let size = 0
  return new Promise<string>((resolve, reject) => {
    req.on('data', (chunk: Buffer) => {
      size += chunk.length
      if (size > MAX_BODY_BYTES) {
        reject(new Error('请求体超过 10KB 上限'))
        req.destroy()
        return
      }
      chunks.push(chunk)
    })
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')))
    req.on('error', reject)
  })
}

function validateUsername(username: string): string | null {
  if (!username || username.length < 2) return '用户名至少 2 个字符'
  if (username.length > 32) return '用户名最多 32 个字符'
  if (!/^[a-zA-Z0-9_\u4e00-\u9fa5]+$/.test(username)) return '用户名只能包含字母、数字、下划线和中文'
  return null
}

function validatePassword(password: string): string | null {
  if (!password || password.length < 6) return '密码至少 6 个字符'
  if (password.length > 128) return '密码最多 128 个字符'
  return null
}

/** 同时兼容 Vite 中间件与独立 http 服务 */
export async function authServiceHandler(
  req: IncomingMessage,
  res: ServerResponse,
  next: Next,
): Promise<void> {
  const url = new URL(req.url ?? '/', 'http://localhost')
  if (!url.pathname.startsWith(AUTH_API_PREFIX)) {
    next()
    return
  }

  res.setHeader('Access-Control-Allow-Origin', '*')
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS')
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization')
  res.setHeader('Access-Control-Max-Age', '86400')

  if (req.method === 'OPTIONS') {
    res.statusCode = 204
    res.end()
    return
  }

  const rest = url.pathname.slice(AUTH_API_PREFIX.length).replace(/^\//, '')

  try {
    // 注册
    if (req.method === 'POST' && rest === 'register') {
      const raw = await readBody(req)
      let body: { username?: unknown; password?: unknown }
      try {
        body = JSON.parse(raw) as { username?: unknown; password?: unknown }
      } catch {
        sendJson(res, 400, { error: '请求体不是合法的 JSON' })
        return
      }

      const username = typeof body.username === 'string' ? body.username.trim() : ''
      const password = typeof body.password === 'string' ? body.password : ''

      const usernameError = validateUsername(username)
      if (usernameError) {
        sendJson(res, 400, { error: usernameError })
        return
      }
      const passwordError = validatePassword(password)
      if (passwordError) {
        sendJson(res, 400, { error: passwordError })
        return
      }

      const users = await loadUsers()
      if (users.some((u) => u.username.toLowerCase() === username.toLowerCase())) {
        sendJson(res, 409, { error: '用户名已存在' })
        return
      }

      const salt = generateSalt()
      const passwordHash = hashPassword(password, salt)
      const user: UserRecord = {
        id: generateUserId(),
        username,
        passwordHash,
        salt,
        createdAt: Date.now(),
      }
      users.push(user)
      await saveUsers(users)

      sendJson(res, 201, { id: user.id, username: user.username, createdAt: user.createdAt })
      return
    }

    // 登录
    if (req.method === 'POST' && rest === 'login') {
      const raw = await readBody(req)
      let body: { username?: unknown; password?: unknown }
      try {
        body = JSON.parse(raw) as { username?: unknown; password?: unknown }
      } catch {
        sendJson(res, 400, { error: '请求体不是合法的 JSON' })
        return
      }

      const username = typeof body.username === 'string' ? body.username.trim() : ''
      const password = typeof body.password === 'string' ? body.password : ''

      if (!username || !password) {
        sendJson(res, 400, { error: '用户名和密码不能为空' })
        return
      }

      const users = await loadUsers()
      const user = users.find((u) => u.username.toLowerCase() === username.toLowerCase())
      if (!user) {
        sendJson(res, 401, { error: '用户名或密码不正确' })
        return
      }

      const passwordHash = hashPassword(password, user.salt)
      if (passwordHash !== user.passwordHash) {
        sendJson(res, 401, { error: '用户名或密码不正确' })
        return
      }

      const token = generateToken()
      const sessions = await loadSessions()
      const session: SessionRecord = {
        token,
        userId: user.id,
        username: user.username,
        createdAt: Date.now(),
      }
      sessions.push(session)
      await saveSessions(sessions)

      sendJson(res, 200, { token, userId: user.id, username: user.username })
      return
    }

    // 验证 token
    if (req.method === 'GET' && rest === 'verify') {
      const auth = headerText(req.headers.authorization).trim()
      const token = /^Bearer\s+/i.test(auth) ? auth.replace(/^Bearer\s+/i, '').trim() : auth
      if (!token) {
        sendJson(res, 401, { error: '未提供认证令牌' })
        return
      }

      const sessions = await loadSessions()
      const session = sessions.find((s) => s.token === token)
      if (!session) {
        sendJson(res, 401, { error: '认证令牌无效或已过期' })
        return
      }

      sendJson(res, 200, { userId: session.userId, username: session.username, token })
      return
    }

    // 注销
    if (req.method === 'POST' && rest === 'logout') {
      const auth = headerText(req.headers.authorization).trim()
      const token = /^Bearer\s+/i.test(auth) ? auth.replace(/^Bearer\s+/i, '').trim() : auth
      if (!token) {
        sendJson(res, 400, { error: '未提供认证令牌' })
        return
      }

      const sessions = await loadSessions()
      const filtered = sessions.filter((s) => s.token !== token)
      if (filtered.length !== sessions.length) {
        await saveSessions(filtered)
      }
      sendJson(res, 200, { ok: true })
      return
    }

    // 修改密码
    if (req.method === 'POST' && rest === 'password') {
      const auth = headerText(req.headers.authorization).trim()
      const token = /^Bearer\s+/i.test(auth) ? auth.replace(/^Bearer\s+/i, '').trim() : auth
      if (!token) {
        sendJson(res, 401, { error: '未提供认证令牌' })
        return
      }

      const sessions = await loadSessions()
      const session = sessions.find((s) => s.token === token)
      if (!session) {
        sendJson(res, 401, { error: '认证令牌无效或已过期' })
        return
      }

      const raw = await readBody(req)
      let body: { oldPassword?: unknown; newPassword?: unknown }
      try {
        body = JSON.parse(raw) as { oldPassword?: unknown; newPassword?: unknown }
      } catch {
        sendJson(res, 400, { error: '请求体不是合法的 JSON' })
        return
      }

      const oldPassword = typeof body.oldPassword === 'string' ? body.oldPassword : ''
      const newPassword = typeof body.newPassword === 'string' ? body.newPassword : ''

      if (!oldPassword || !newPassword) {
        sendJson(res, 400, { error: '请填写旧密码和新密码' })
        return
      }

      const passwordError = validatePassword(newPassword)
      if (passwordError) {
        sendJson(res, 400, { error: passwordError })
        return
      }

      const users = await loadUsers()
      const user = users.find((u) => u.id === session.userId)
      if (!user) {
        sendJson(res, 404, { error: '用户不存在' })
        return
      }

      const oldHash = hashPassword(oldPassword, user.salt)
      if (oldHash !== user.passwordHash) {
        sendJson(res, 401, { error: '旧密码不正确' })
        return
      }

      const newSalt = generateSalt()
      const newHash = hashPassword(newPassword, newSalt)
      user.salt = newSalt
      user.passwordHash = newHash
      await saveUsers(users)

      sendJson(res, 200, { ok: true })
      return
    }

    sendJson(res, 404, { error: '接口不存在' })
  } catch (error) {
    console.error('认证服务异常', error)
    sendJson(res, 500, {
      error: error instanceof Error ? error.message : '认证服务内部错误',
    })
  }
}
