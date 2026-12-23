// 只读冒烟测试：针对本地 8799 端口的 MindFlow 服务验证若干安全问题。
const BASE = 'http://127.0.0.1:8799'
const out = {}

async function json(res) {
  const text = await res.text()
  try { return JSON.parse(text) } catch { return { raw: text } }
}

// 1. 注册 + 登录
const reg = await fetch(`${BASE}/auth-api/register`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ username: 'reviewuser', password: 'secret123' }),
})
out.register = { status: reg.status, body: await json(reg) }

const login = await fetch(`${BASE}/auth-api/login`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ username: 'reviewuser', password: 'secret123' }),
})
const loginBody = await json(login)
out.login = { status: login.status, userId: loginBody.userId, hasToken: Boolean(loginBody.token) }
const token = loginBody.token
const userId = loginBody.userId

// 2. 上传 HTML 文件（存储型 XSS 前提）
const up = await fetch(`${BASE}/file-api/files`, {
  method: 'POST',
  headers: {
    Authorization: `Bearer ${token}`,
    'Content-Type': 'text/html',
    'X-File-Name': encodeURIComponent('evil.html'),
  },
  body: '<!doctype html><script>alert(document.domain)</script>',
})
const upBody = await json(up)
out.uploadHtml = { status: up.status, url: upBody.url }

if (upBody.url) {
  const dl = await fetch(`${BASE}${upBody.url}`)
  out.downloadHtmlHeaders = {
    status: dl.status,
    contentType: dl.headers.get('content-type'),
    disposition: dl.headers.get('content-disposition'),
    nosniff: dl.headers.get('x-content-type-options'),
    cache: dl.headers.get('cache-control'),
  }
  await dl.text()
}

// 3. CORS 预检是否允许 Authorization
const pre = await fetch(`${BASE}/file-api/files`, {
  method: 'OPTIONS',
  headers: {
    Origin: 'https://example.com',
    'Access-Control-Request-Method': 'POST',
    'Access-Control-Request-Headers': 'authorization,content-type,x-file-name',
  },
})
out.corsPreflight = {
  status: pre.status,
  allowOrigin: pre.headers.get('access-control-allow-origin'),
  allowHeaders: pre.headers.get('access-control-allow-headers'),
}

// 4. 同步并发写：同一 baseRevision 两个请求同时提交
const payload = (tag) => ({
  version: 1,
  exportedAt: Date.now(),
  deviceId: tag,
  registry: { version: 1, currentId: 'v1', vaults: [{ id: 'v1', name: tag, createdAt: 1 }] },
  vaults: { v1: { version: 1, files: { 'a.md': `# ${tag}\n` }, folders: [], currentPath: 'a.md', updatedAt: 1 } },
  kb: { metas: [], sources: [], chunks: [], messages: [] },
})
const first = await fetch(`${BASE}/sync-api/data`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
  body: JSON.stringify({ baseRevision: 0, payload: payload('first') }),
})
out.syncFirst = { status: first.status, body: await json(first) }

const [r1, r2] = await Promise.all([
  fetch(`${BASE}/sync-api/data`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    body: JSON.stringify({ baseRevision: 1, payload: payload('device-A') }),
  }),
  fetch(`${BASE}/sync-api/data`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    body: JSON.stringify({ baseRevision: 1, payload: payload('device-B') }),
  }),
])
out.syncConcurrent = {
  a: { status: r1.status, body: await json(r1) },
  b: { status: r2.status, body: await json(r2) },
}
const after = await fetch(`${BASE}/sync-api/data`, { headers: { Authorization: `Bearer ${token}` } })
const afterBody = await json(after)
out.syncAfter = { status: after.status, revision: afterBody.revision, vaultName: afterBody.payload?.registry?.vaults?.[0]?.name }

// 5. 用户枚举：存在用户 vs 不存在用户的登录耗时
async function timing(username) {
  const times = []
  for (let i = 0; i < 5; i += 1) {
    const t0 = performance.now()
    await fetch(`${BASE}/auth-api/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username, password: 'wrong-password' }),
    })
    times.push(performance.now() - t0)
  }
  times.sort((a, b) => a - b)
  return { medianMs: Math.round(times[2] * 10) / 10, all: times.map((t) => Math.round(t)) }
}
out.timingExisting = await timing('reviewuser')
out.timingMissing = await timing('no-such-user-xyz')

// 6. 改密后旧会话是否失效
const login2 = await json(await fetch(`${BASE}/auth-api/login`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ username: 'reviewuser', password: 'secret123' }),
}))
const change = await fetch(`${BASE}/auth-api/password`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
  body: JSON.stringify({ oldPassword: 'secret123', newPassword: 'secret456' }),
})
out.changePassword = { status: change.status, body: await json(change) }
const verifyOld = await fetch(`${BASE}/auth-api/verify`, { headers: { Authorization: `Bearer ${login2.token}` } })
out.oldSessionAfterPasswordChange = { status: verifyOld.status, body: await json(verifyOld) }

// 7. 未认证上传 / 路径穿越 / 跨用户读取
const noAuthUpload = await fetch(`${BASE}/file-api/files`, {
  method: 'POST',
  headers: { 'Content-Type': 'text/plain', 'X-File-Name': 'x.txt' },
  body: 'x',
})
out.unauthUpload = { status: noAuthUpload.status, body: await json(noAuthUpload) }

const traversal = await fetch(`${BASE}/file-api/files/..%2f..%2fusers%2fusers.json`)
out.traversal = { status: traversal.status }

const reg2 = await json(await fetch(`${BASE}/auth-api/register`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ username: 'reviewuser2', password: 'secret123' }),
}))
const login3 = await json(await fetch(`${BASE}/auth-api/login`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ username: 'reviewuser2', password: 'secret123' }),
}))
const cross = await fetch(`${BASE}/file-api/files/users/${userId}/${upBody.key ?? 'aaaaaaaa'}`, {
  headers: { Authorization: `Bearer ${login3.token}` },
})
out.crossUserRead = { status: cross.status }

// 8. 限流：连续 12 次失败登录
const t0 = performance.now()
const codes = []
for (let i = 0; i < 12; i += 1) {
  const r = await fetch(`${BASE}/auth-api/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'reviewuser', password: 'bad' }),
  })
  codes.push(r.status)
}
out.bruteForce = { codes, totalMs: Math.round(performance.now() - t0) }

console.log(JSON.stringify(out, null, 2))
