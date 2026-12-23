// WP-3 服务端直连冒烟：注册 / 登录 / verify / sync meta / data / 409 / 文件上传（含空格中文名）/ 未授权 401。
// 直连真实服务端（默认 http://127.0.0.1:8799），不经过任何客户端封装，
// 用来核对 SyncClient / SyncEngine 依赖的服务端契约是否成立。
// 用法：node .review/sync-qa-e2e.mjs [baseUrl]
// 退出码：全部通过 0，存在失败 1。

const BASE = process.argv[2] || 'http://127.0.0.1:8799'
const stamp = Date.now().toString(36)
const username = `qa_${stamp}`
const password = 'secret123'

const out = { base: BASE, username, checks: {}, failures: [] }

async function json(res) {
  const text = await res.text()
  try {
    return { status: res.status, body: JSON.parse(text) }
  } catch {
    return { status: res.status, body: text.slice(0, 200) }
  }
}

function check(name, ok, detail) {
  out.checks[name] = { ok, detail }
  if (!ok) out.failures.push(name)
}

function bearer(token) {
  return { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' }
}

/** 一份合法同步载荷：vaults + kb 必须是对象，否则服务端 400。 */
function payload(tag) {
  return {
    version: 1,
    exportedAt: Date.now(),
    deviceId: tag,
    registry: { version: 1, currentId: 'default', vaults: [{ id: 'default', name: '我的笔记', createdAt: 1 }] },
    vaults: {
      default: {
        version: 1,
        files: { '首页.md': `---\nid: p-1\nview: map\nupdated: 1\n---\n\n# 首页\n` },
        folders: [],
        currentPath: '首页.md',
        updatedAt: 1,
      },
    },
    kb: { metas: [], sources: [], chunks: [], messages: [] },
  }
}

async function main() {
  // 1. 注册
  const reg = await json(await fetch(`${BASE}/auth-api/register`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  }))
  check('register', reg.status === 201 && Boolean(reg.body.id), { status: reg.status, id: reg.body.id })

  // 2. 登录
  const login = await json(await fetch(`${BASE}/auth-api/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  }))
  const token = login.body.token
  check('login', login.status === 200 && Boolean(token), { status: login.status, userId: login.body.userId })
  out.userId = login.body.userId

  // 3. verify
  const verify = await json(await fetch(`${BASE}/auth-api/verify`, { headers: bearer(token) }))
  check('verify', verify.status === 200 && verify.body.username === username, { status: verify.status, body: verify.body })

  // 4. 未授权访问同步接口 → 401
  const noAuth = await json(await fetch(`${BASE}/sync-api/meta`))
  check('syncMetaUnauthorized401', noAuth.status === 401, { status: noAuth.status, error: noAuth.body.error })

  // 5. 首次 sync meta：不存在
  const meta0 = await json(await fetch(`${BASE}/sync-api/meta`, { headers: bearer(token) }))
  check('syncMetaEmpty', meta0.status === 200 && meta0.body.exists === false, { status: meta0.status, body: meta0.body })

  // 6. 首次 push（baseRevision 0）→ revision 1
  const push1 = await json(await fetch(`${BASE}/sync-api/data`, {
    method: 'POST',
    headers: bearer(token),
    body: JSON.stringify({ baseRevision: 0, payload: payload('device-A') }),
  }))
  check('pushFirst', push1.status === 200 && push1.body.ok === true && push1.body.revision === 1, {
    status: push1.status,
    revision: push1.body.revision,
    stats: push1.body.stats,
  })

  // 7. 过期 baseRevision → 409
  const conflict = await json(await fetch(`${BASE}/sync-api/data`, {
    method: 'POST',
    headers: bearer(token),
    body: JSON.stringify({ baseRevision: 0, payload: payload('device-B') }),
  }))
  check('pushStale409', conflict.status === 409 && conflict.body.revision === 1, {
    status: conflict.status,
    revision: conflict.body.revision,
    error: conflict.body.error,
  })

  // 8. 当前 baseRevision 再推 → revision 2（幂等推进）
  const push2 = await json(await fetch(`${BASE}/sync-api/data`, {
    method: 'POST',
    headers: bearer(token),
    body: JSON.stringify({ baseRevision: 1, payload: payload('device-B') }),
  }))
  check('pushSecond', push2.status === 200 && push2.body.revision === 2, { status: push2.status, revision: push2.body.revision })

  // 9. GET data：服务器上确有 device-B 的页面
  const data = await json(await fetch(`${BASE}/sync-api/data`, { headers: bearer(token) }))
  const files = data.body.payload?.vaults?.default?.files
  check('pullData', data.status === 200 && data.body.revision === 2 && files && Object.keys(files).includes('首页.md'), {
    status: data.status,
    revision: data.body.revision,
    pageCount: Object.keys(files ?? {}).length,
  })

  // 10. 文件上传：空格 + 中文文件名（X-File-Name 头按 encodeURIComponent 编码）
  const fileName = '报告 1.pdf'
  const upload = await fetch(`${BASE}/file-api/files`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/pdf',
      'X-File-Name': encodeURIComponent(fileName),
    },
    body: '%PDF-1.4 mock bytes',
  })
  const uploadBody = await upload.json()
  check('uploadSpacedName', upload.status === 200 && uploadBody.name === fileName, {
    status: upload.status,
    name: uploadBody.name,
    url: uploadBody.url,
    size: uploadBody.size,
  })
  out.fileUrl = uploadBody.url

  // 11. 按返回的 url 下载 → 200 且字节一致
  if (uploadBody.url) {
    const dl = await fetch(`${BASE}${uploadBody.url}`, { headers: bearer(token) })
    const bytes = await dl.text()
    check('downloadSpacedName', dl.status === 200 && bytes === '%PDF-1.4 mock bytes', {
      status: dl.status,
      contentLength: bytes.length,
      contentType: dl.headers.get('content-type'),
    })
  } else {
    check('downloadSpacedName', false, { reason: 'upload 未返回 url' })
  }

  // 12. 未授权上传 → 401
  const noAuthUpload = await fetch(`${BASE}/file-api/files`, {
    method: 'POST',
    headers: { 'Content-Type': 'text/plain', 'X-File-Name': 'x.txt' },
    body: 'x',
  })
  check('uploadUnauthorized401', noAuthUpload.status === 401, { status: noAuthUpload.status })

  // 13. 重复注册 → 409
  const dup = await json(await fetch(`${BASE}/auth-api/register`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  }))
  check('registerDuplicate409', dup.status === 409, { status: dup.status, error: dup.body.error })
}

main()
  .then(() => {
    console.log(JSON.stringify(out, null, 2))
    if (out.failures.length > 0) {
      console.error(`冒烟失败：${out.failures.join(', ')}`)
      process.exitCode = 1
    } else {
      console.log('冒烟全部通过')
    }
  })
  .catch((error) => {
    console.error('冒烟脚本异常', error)
    process.exitCode = 1
  })
