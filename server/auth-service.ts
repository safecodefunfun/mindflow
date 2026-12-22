import { promises as fs } from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'
import type { IncomingMessage, ServerResponse } from 'node:http'

/**
 * 用户认证服务：
 * - POST /auth-api/register  注册
 * - POST /auth-api/login     登录，返回 session token
 * - GET  /auth-api/verify    验证 session token
 * - POST /auth-api/logout    注销 session
 * - POST /auth-api/password  修改密码（需 Bearer token）
 *
 * 密码用 scrypt 加盐哈希，session token 是随机 UUID 并落盘，
 * 带 30 天有效期，登录时顺带清理过期会话。
 * 文件服务与同步服务通过 resolveAuth() 复用这里的会话校验。
 */

export const AUTH_API_PREFIX = '/auth-api'

export interface AuthIdentity {
  userId: string
  username: string
}

const USERS_DIR = path.resolve(process.env.USERS_DIR ?? 'storage/users')
const USERS_FILE = path.join(USERS_DIR, 'users.json')
const SESSIONS_FILE = path.join(USERS_DIR, 'sessions.json')
const SESSION_TTL_MS = 30 * 24 * 60 * 60 * 1000
const MAX_BODY_BYTES = 10 * 1024

let usersCache: { id: string; username: string; passwordHash: string; salt: string; createdAt: number }[] | null = null
let sessionsCache: Session[] | null = null
let usersLoaded = false
let sessionsLoaded = false

interface Session {
  token: string
  userId: string
  username: string
  createdAt: number
  expiresAt: number
}

type Next = (error?: unknown) => void

function sendJson(res: ServerResponse, status: number, body: unknown) {
  res.statusCode = status
  res.setHeader('Content-Type', 'application/json; charset=utf-8')
  res.end(JSON.stringify(body))
}

function headerText(value: string | string[] | undefined): string {
  if (Array.isArray(value)) return value[0] ?? ''
  return value ?? ''
}

function bearerToken(req: IncomingMessage): string {
  const auth = headerText(req.headers.authorization).trim()
  return /^Bearer\s+/i.test(auth) ? auth.replace(/^Bearer\s+/i, '').trim() : auth
}

function hashPassword(password: string, salt: string): string {
  return crypto.scryptSync(password, salt, 64).toString('hex')
}

function generateSalt(): string {
  return crypto.randomBytes(16).toString('hex')
}

async function loadUsers(): Promise<NonNullable<typeof usersCache>> {
  if (usersLoaded) return usersCache ?? []
  usersLoaded = true
  try {
    const raw = await fs.readFile(USERS_FILE, 'utf8')
    const parsed = JSON.parse(raw)
    usersCache = Array.isArray(parsed) ? (parsed as NonNullable<typeof usersCache>) : []
  } catch {
    usersCache = []
  }
  return usersCache ?? []
}

async function saveUsers(users: NonNullable<typeof usersCache>): Promise<void> {
  await fs.mkdir(USERS_DIR, { recursive: true })
  const temp = `${USERS_FILE}.part`
  await fs.writeFile(temp, JSON.stringify(users, null, 2), 'utf8')
  await fs.rename(temp, USERS_FILE)
  usersCache = users
}

async function loadSessions(): Promise<Session[]> {
  if (sessionsLoaded) return sessionsCache ?? []
  sessionsLoaded = true
  try {
    const raw = await fs.readFile(SESSIONS_FILE, 'utf8')
    const parsed = JSON.parse(raw)
    sessionsCache = Array.isArray(parsed) ? (parsed as Session[]) : []
  } catch {
    sessionsCache = []
  }
  return sessionsCache ?? []
}

async function saveSessions(sessions: Session[]): Promise<void> {
  await fs.mkdir(USERS_DIR, { recursive: true })
  const temp = `${SESSIONS_FILE}.part`
  await fs.writeFile(temp, JSON.stringify(sessions, null, 2), 'utf8')
  await fs.rename(temp, SESSIONS_FILE)
  sessionsCache = sessions
}

/** 校验 Bearer 会话令牌；无效或过期返回 null */
export async function resolveAuth(req: IncomingMessage): Promise<AuthIdentity | null> {
  return resolveToken(bearerToken(req))
}

/** 直接校验会话令牌（文件预览等无法带请求头的场景用查询参数传入） */
export async function resolveToken(token: string): Promise<AuthIdentity | null> {
  if (!token) return null
  const sessions = await loadSessions()
  const session = sessions.find((s) => s.token === token)
  if (!session || session.expiresAt < Date.now()) return null
  return { userId: session.userId, username: session.username }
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

/** 登录时顺带清理过期会话，避免 sessions.json 无限增长 */
async function pruneSessions(sessions: Session[]): Promise<Session[]> {
  const now = Date.now()
  const alive = sessions.filter((s) => s.expiresAt >= now)
  if (alive.length !== sessions.length) await saveSessions(alive)
  return alive
}

export async function authServiceHandler(req: IncomingMessage, res: ServerResponse, next: Next): Promise<void> {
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
    if (req.method === 'POST' && rest === 'register') {
      const raw = await readBody(req)
      let body: { username?: unknown; password?: unknown }
      try {
        body = JSON.parse(raw) as typeof body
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
      const user = {
        id: crypto.randomUUID(),
        username,
        passwordHash: hashPassword(password, salt),
        salt,
        createdAt: Date.now(),
      }
      users.push(user)
      await saveUsers(users)

      sendJson(res, 201, { id: user.id, username: user.username, createdAt: user.createdAt })
      return
    }

    if (req.method === 'POST' && rest === 'login') {
      const raw = await readBody(req)
      let body: { username?: unknown; password?: unknown }
      try {
        body = JSON.parse(raw) as typeof body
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
      // 用户不存在与密码错误返回同一提示，避免暴露用户名是否注册过
      if (!user || hashPassword(password, user.salt) !== user.passwordHash) {
        sendJson(res, 401, { error: '用户名或密码不正确' })
        return
      }

      const token = crypto.randomUUID()
      const now = Date.now()
      const sessions = await pruneSessions(await loadSessions())
      sessions.push({ token, userId: user.id, username: user.username, createdAt: now, expiresAt: now + SESSION_TTL_MS })
      await saveSessions(sessions)

      sendJson(res, 200, { token, userId: user.id, username: user.username })
      return
    }

    if (req.method === 'GET' && rest === 'verify') {
      const identity = await resolveAuth(req)
      if (!identity) {
        sendJson(res, 401, { error: '认证令牌无效或已过期' })
        return
      }
      sendJson(res, 200, identity)
      return
    }

    if (req.method === 'POST' && rest === 'logout') {
      const token = bearerToken(req)
      if (!token) {
        sendJson(res, 400, { error: '未提供认证令牌' })
        return
      }
      const sessions = await loadSessions()
      const filtered = sessions.filter((s) => s.token !== token)
      if (filtered.length !== sessions.length) await saveSessions(filtered)
      sendJson(res, 200, { ok: true })
      return
    }

    if (req.method === 'POST' && rest === 'password') {
      const identity = await resolveAuth(req)
      if (!identity) {
        sendJson(res, 401, { error: '认证令牌无效或已过期' })
        return
      }
      const raw = await readBody(req)
      let body: { oldPassword?: unknown; newPassword?: unknown }
      try {
        body = JSON.parse(raw) as typeof body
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
      const user = users.find((u) => u.id === identity.userId)
      if (!user) {
        sendJson(res, 404, { error: '用户不存在' })
        return
      }
      if (hashPassword(oldPassword, user.salt) !== user.passwordHash) {
        sendJson(res, 401, { error: '旧密码不正确' })
        return
      }
      const newSalt = generateSalt()
      user.salt = newSalt
      user.passwordHash = hashPassword(newPassword, newSalt)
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
