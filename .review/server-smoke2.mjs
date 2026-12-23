// 第二轮：验证 ?token= 预览、HTML 响应头、同步竞态复现、快照接口无鉴权
const BASE = 'http://127.0.0.1:8799'
const out = {}
const j = async (r) => { const t = await r.text(); try { return JSON.parse(t) } catch { return { raw: t } } }

const login = await j(await fetch(`${BASE}/auth-api/login`, {
  method: 'POST', headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ username: 'reviewuser', password: 'secret456' }),
}))
const token = login.token

// 上传 HTML 并用 ?token= 读取（模拟 img/iframe 预览）
const up = await j(await fetch(`${BASE}/file-api/files`, {
  method: 'POST',
  headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'text/html', 'X-File-Name': encodeURIComponent('evil.html') },
  body: '<!doctype html><script>alert(document.domain)</script>',
}))
out.upload = { status: up.status, url: up.url, key: up.key }
const dl = await fetch(`${BASE}${up.url}?token=${encodeURIComponent(token)}`)
out.previewWithToken = {
  status: dl.status,
  contentType: dl.headers.get('content-type'),
  disposition: dl.headers.get('content-disposition'),
  nosniff: dl.headers.get('x-content-type-options'),
  cache: dl.headers.get('cache-control'),
  body: (await dl.text()).slice(0, 80),
}

// 同步竞态：重复 5 轮，每轮两个同 baseRevision 的并发写
const payload = (tag) => ({
  version: 1, exportedAt: Date.now(), deviceId: tag,
  registry: { version: 1, currentId: 'v1', vaults: [{ id: 'v1', name: tag, createdAt: 1 }] },
  vaults: { v1: { version: 1, files: { 'a.md': `# ${tag}\n` }, folders: [], currentPath: 'a.md', updatedAt: 1 } },
  kb: { metas: [], sources: [], chunks: [], messages: [] },
})
const rounds = []
for (let i = 0; i < 5; i += 1) {
  const meta = await j(await fetch(`${BASE}/sync-api/meta`, { headers: { Authorization: `Bearer ${token}` } }))
  const rev = meta.revision ?? 0
  const [a, b] = await Promise.all([
    fetch(`${BASE}/sync-api/data`, { method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` }, body: JSON.stringify({ baseRevision: rev, payload: payload(`A${i}`) }) }),
    fetch(`${BASE}/sync-api/data`, { method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` }, body: JSON.stringify({ baseRevision: rev, payload: payload(`B${i}`) }) }),
  ])
  const [aj, bj] = [await j(a), await j(b)]
  const after = await j(await fetch(`${BASE}/sync-api/data`, { headers: { Authorization: `Bearer ${token}` } }))
  rounds.push({
    baseRevision: rev,
    a: { status: a.status, revision: aj.revision },
    b: { status: b.status, revision: bj.revision },
    final: after.payload?.registry?.vaults?.[0]?.name,
    lost: a.status === 200 && b.status === 200 && after.payload?.registry?.vaults?.[0]?.name !== `A${i}` && after.payload?.registry?.vaults?.[0]?.name !== `B${i}`,
  })
}
out.syncRaceRounds = rounds

// 并发首次读取：同一用户新 slot 上同时 GET meta 与 data
const metaRace = await Promise.all([
  fetch(`${BASE}/sync-api/meta`, { headers: { Authorization: `Bearer ${token}` } }),
  fetch(`${BASE}/sync-api/data`, { headers: { Authorization: `Bearer ${token}` } }),
])
out.concurrentRead = { meta: metaRace[0].status, data: metaRace[1].status }

// MCP 快照接口：无鉴权可读/可写
const snapGet = await fetch(`${BASE}/mcp-api/snapshot/meta`)
out.mcpMetaNoAuth = { status: snapGet.status, body: await j(snapGet) }
const snapPost = await fetch(`${BASE}/mcp-api/snapshot`, {
  method: 'POST', headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ version: 1, exportedAt: Date.now(), kbs: [], sources: [], chunks: [], pages: [], stats: { kbCount: 0, sourceCount: 0, chunkCount: 0, pageCount: 0 } }),
})
out.mcpWriteNoAuth = { status: snapPost.status, body: await j(snapPost) }
const snapCors = await fetch(`${BASE}/mcp-api/snapshot/meta`, { headers: { Origin: 'https://evil.example' } })
out.mcpCors = { allowOrigin: snapCors.headers.get('access-control-allow-origin') }

// 未设置 SYNC_TOKEN 时的行为（当前实例设置了 token，这里只验证无令牌请求）
const noToken = await fetch(`${BASE}/sync-api/meta`)
out.syncNoToken = { status: noToken.status }

console.log(JSON.stringify(out, null, 2))
