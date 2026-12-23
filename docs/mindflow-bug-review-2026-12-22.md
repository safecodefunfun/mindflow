# MindFlow 缺陷与改进点审查报告

> **审查日期**：2026-12-22
> **审查对象**：`C:\Users\pjr18\Documents\mindflow`（当前工作区，含未提交改动）
> **审查方式**：5 个子代理分区只读审查 + 主代理交叉验证 + 本地服务实测
> **基线**：`tsc -b` 通过；`oxlint` 45 warnings / 0 errors；`vite build` 通过（629ms）
> **报告定位**：给维护者用的「可执行修复清单」，不是泛泛的代码风格建议。每条都尽量给出文件:行号、证据、影响、修复方向和复现方法。
> **阅读建议**：时间紧只看第 0 节和第 6 节；要动手修，按第 2/3 节的 P0/P1 逐条处理；P2/P3 用第 4 节的表格批量排期。

---

## 0. 一页结论

MindFlow 的整体工程质量在中上：数据层有逐级回退、Markdown 编解码有白名单、同步有乐观并发、Electron 安全开关正确、Android 同步算法与 PC 对齐且有单测。但当前版本存在 **10 个 P0 级问题**，集中在三类：

1. **数据丢失**：同步回拉覆盖本地输入、本地文件夹仓库跳过文件后删除、Markdown 往返歧义、文件夹 ID 不稳定。
2. **安全**：上传 HTML 同源存储型 XSS、MCP 快照无鉴权、旧版根目录文件无鉴权、同步并发写丢更新。
3. **核心功能不可用**：默认配置下上传的图片不渲染、桌面端没有本地认证服务。

### 最该先修的 10 件事

| 优先级 | ID | 问题 | 一句话修复 |
| --- | --- | --- | --- |
| P0 | MF-001 | 同步回拉覆盖本地未落盘编辑 | 合并前重读 localStorage，或同步期间冻结编辑 |
| P0 | MF-002 | 相对 `/file-api` 图片被 `safeImageUrl` 拒绝 | 允许同源 `/file-api/files/` 相对路径 |
| P0 | MF-003 | 上传 HTML/SVG 以 `text/html` + `inline` 返回 | 服务端按魔数定类型，危险类型强制 attachment + nosniff |
| P0 | MF-004 | MCP 快照桥无鉴权、CORS `*`、全网卡 | 绑 127.0.0.1 + 共享密钥/来源校验 |
| P0 | MF-005 | 旧版根目录文件无鉴权可读 | 根路径读取要求身份，或迁移后拒绝 |
| P0 | MF-006 | 同步并发写同一 `.part` 文件，丢更新/500 | per-user 串行队列 + 唯一临时文件名 |
| P0 | MF-007 | 桌面端未挂载 `/auth-api` | bridge 导出 auth，main 增加路由，USERS_DIR 指向 userData |
| P0 | MF-008 | 本地仓库跳过 >4MB/>5000 文件后删除 | 跳过时告警，删除清单排除未读取文件 |
| P0 | MF-009 | Markdown 往返歧义（笔记链接/注释标记/`<br>`） | 定界符加 nonce，链接解析要求目标存在 |
| P0 | MF-010 | 文件夹 ID 每次解析重新生成 | 用路径派生稳定 ID，或持久化 ID 映射 |

### 风险分布

| 模块 | P0 | P1 | P2 | P3 | 合计 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Web 数据/同步 | 5 | 6 | 8 | 1 | 20 |
| Web UI/交互 | 0 | 3 | 0 | 6 | 9 |
| 服务端/部署 | 4 | 6 | 11 | 0 | 21 |
| Electron/构建 | 1 | 0 | 7 | 0 | 8 |
| Android | 0 | 1 | 13 | 5 | 19 |
| **合计** | **10** | **16** | **39** | **12** | **77** |

> 说明：P0/P1 在正文逐条展开；P2/P3 在第 4 节用表格给出位置、影响与修复方向。计数按「独立问题」合并了重复项（例如令牌走 URL 在 Web/Android 两端只算一条）。

---

## 1. 审查范围、方法与证据等级

### 1.1 分区

| 子代理 | 范围 | 产出 |
| --- | --- | --- |
| core-lib | `src/lib/` 全部 24 个文件 | `.review/01-core-lib.md`（C-01~C-14） |
| web-ui | `src/App.tsx` + `src/components/*.tsx` | `.review/02-web-ui.md`（U-01~U-11） |
| server-sec | `server/*`、`deploy/*`、`vite.config.ts` | `.review/03-server.md`（S-01~S-15） |
| android-review | `android/app/src/main/**/*.kt` | `.review/04-android.md`（A-01~A-11） |
| desktop-review | `electron/*`、`scripts/*`、打包配置 | `.review/05-desktop.md`（E-01~E-12） |

主代理额外做了：

- 通读 `server/auth-service.ts`、`file-service.ts`、`sync-service.ts`、`mcp-snapshot.ts`、`mcp-bridge.ts`、`start.ts`、`vite.config.ts`、`electron/main.cjs`、`src/lib/sync.ts`、`vault.ts`、`library.ts`、`local-vault.ts`、`auth.ts`、`kb-files.ts`、`note-blocks.ts`、`inline-markdown.tsx`、`model-client.ts`。
- 启动本地 `server/start.ts`（8799）与 `server/mcp-bridge.ts`（8791），用真实 HTTP 请求验证服务端问题。
- 用 Node 24 的 type stripping 直接运行 `note-blocks.ts` / `vault.ts` 的副本，验证图片 URL 与 Markdown 往返行为。
- 运行 `tsc -b`、`oxlint`、`vite build`。

### 1.2 证据等级

| 标记 | 含义 |
| --- | --- |
| 【实测】 | 本地启动服务或运行模块，拿到真实响应/返回值 |
| 【代码】 | 主代理逐行读过代码，行号已复核 |
| 【推演】 | 基于代码路径的静态推理，未执行 |
| 【待复核】 | 子代理报告，主代理未独立复核（本报告尽量少用） |

### 1.3 严重度定义

| 级别 | 定义 |
| --- | --- |
| P0 严重 | 数据丢失、账户接管、全库泄露、核心功能不可用 |
| P1 高 | 主要功能缺陷、明确安全漏洞、明显数据风险 |
| P2 中 | 正确性/健壮性/性能问题，影响部分场景 |
| P3 低 | 体验、打磨、可维护性 |

---

## 2. P0 严重问题（详细）

### MF-001 同步回拉用「同步开始时」的快照覆盖本地，冲掉未落盘输入

- **严重度**：P0（数据丢失）
- **位置**：`src/lib/sync.ts:714-728`、`src/App.tsx:489-508`
- **类型**：并发 / 数据丢失
- **置信度**：高（代码追踪 + core-lib 与 web-ui 两个子代理独立发现）
- **验证**：【推演】未做双端实测；复现步骤见下

**现象**：自动同步开启时，编辑停顿 6 秒触发 `runSync`。`buildSyncPayload()` 在同步开头读取 localStorage 得到 `local`；随后 `/meta`、`/data` 网络往返期间用户继续输入（240ms 防抖未到，尚未写入 localStorage）。`applyPayload()` 直接把基于陈旧 `local` 算出的 `merged` 写回 localStorage；`markSyncApplied` 又让 App 用 `loadLibrary()` 重载整个内存库——用户最后几次按键被覆盖，撤销栈里也没有对应记录。

**证据**：

```ts
// src/lib/sync.ts:714-728
async function applyPayload(merged: SyncPayload, local: SyncPayload): Promise<boolean> {
  const vaultWrites: Array<[string, string]> = []
  for (const [id, vault] of Object.entries(merged.vaults)) {
    if (vaultSignature(vault) === vaultSignature(local.vaults[id] ?? emptyVault())) continue
    vaultWrites.push([id, JSON.stringify(vault)])   // local 是同步开始时的快照
  }
```

```tsx
// src/App.tsx:491-498
subscribeSyncApplied(() => {
  const registry = loadVaultRegistry()
  vaultsRef.current = registry
  vaultIdRef.current = registry.currentId
  setVaults(registry)
  const loaded = loadLibrary(registry.currentId)   // 用磁盘态覆盖内存态
  libRef.current = loaded
  setLib(loaded)
```

**影响**：输入中的最后一段内容丢失（无 toast、无撤销可救）；高频编辑 + 慢网络时窗口更大。知识库的 `replaceKbMetas` / `replaceAllKbData` 也有同样窗口。

**修复建议**：

1. `applyPayload` 写回前重读 localStorage，把「合并结果 vs 当前磁盘最新态」再做一次合并；或
2. 同步期间设置「编辑冻结」标志，`commit` 在冻结期只入内存不落盘，同步结束后统一合并；或
3. 至少把 `markSyncApplied` 的重载改为「只合并远端新增/修改，不整体替换内存库」。

**复现**：开自动同步 → DevTools 限速 → 连续输入 → 等 6 秒触发同步 → 观察最后输入是否还在。

---

### MF-002 默认配置下上传的图片不渲染（相对 `/file-api` URL 被白名单拒绝）

- **严重度**：P0（核心功能不可用）
- **位置**：`src/lib/kb-files.ts:9`、`src/lib/note-blocks.ts:109-127`、`src/components/NoteEditor.tsx:470-478`、`src/components/NoteBlockView.tsx:199-201`
- **类型**：功能缺陷 / URL 校验
- **置信度**：高（主代理用 Node 直接运行模块验证）
- **验证**：【实测】`safeImageUrl('/file-api/files/abc12345')` 返回 `null`

**现象**：图片上传成功后，`persistImage` 返回 `fileUrlOf(remote.key)`，默认是相对路径 `/file-api/files/<key>`。但 `safeImageUrl` 先调用 `safeUrl`，而 `safeUrl` 只接受 `^https?://`，于是相对路径被拒绝，`NoteBlockView` 直接渲染「图片」占位符。视频、音频、文件块同理。

**证据**：

```ts
// src/lib/kb-files.ts:9
const FILE_BASE = import.meta.env.VITE_FILE_API_BASE || '/file-api'
```

```ts
// src/lib/note-blocks.ts:109-127
export function safeUrl(raw: string): string | null {
  const value = raw.trim()
  return /^https?:\/\//i.test(value) ? value : null
}

export function safeImageUrl(raw: string): string | null {
  const value = raw.trim()
  if (/^data:image\/(png|jpe?g|gif|webp);base64,/i.test(value)) return value
  const url = safeUrl(value)
  return url ? withFileToken(url) : null
}
```

```ts
// src/components/NoteEditor.tsx:470-478
const persistImage = async (file: File): Promise<string> => {
  try {
    const remote = await uploadKbFile(file)
    return fileUrlOf(remote.key)          // 默认 /file-api/files/<key>
  } catch (error) {
    return readImage(file)
  }
}
```

**实测**：

```json
{
  "relativeImage": null,
  "absoluteImage": "https://example.com/a.png",
  "dataImage": "data:image/png;base64,AAAA",
  "relativeVideo": null
}
```

**影响**：默认构建（未设置 `VITE_FILE_API_BASE`）下，通过文件服务上传的图片都不显示；任何以相对 `/file-api/files/...` 形式存入的音频/文件/视频块同样会被拒绝（`videoSource` / `safeUrl` 也只认绝对 `http(s)`）。只有手写绝对 URL 或 data URL 的媒体能渲染。知识库来源预览走 `filePreviewUrl` 直接当 `<img src>`，不受影响，所以问题集中在笔记正文。

**修复建议**：

```ts
function safeMediaUrl(raw: string): string | null {
  const value = raw.trim()
  // 允许同源文件服务的短链与账户目录链接
  if (/^\/file-api\/files\/(users\/[0-9a-f-]{36}\/)?[a-z0-9]{8,40}$/i.test(value)) return value
  return safeUrl(value)
}
```

同时保留 `withFileToken` 的同源判断；或者统一在 `fileUrlOf` 里返回绝对地址（`new URL(FILE_BASE, location.origin).toString()`），但要注意同步到别的设备时绝对地址会绑定旧 origin。

**复现**：`npm run dev` → 新建笔记 → 粘贴一张图 → 观察是否显示；或直接在控制台调用 `safeImageUrl('/file-api/files/abc12345')`。

---

### MF-003 上传 HTML/SVG 以 `text/html` + `inline` 同源返回，构成存储型 XSS

- **严重度**：P0（账户接管 / 全库泄露）
- **位置**：`server/file-service.ts:90`、`:193-199`；客户端 `src/lib/kb-files.ts:102`
- **类型**：存储型 XSS
- **置信度**：高（主代理本地服务实测响应头）
- **验证**：【实测】上传 `evil.html` 后 `GET` 返回 `Content-Type: text/html`、`Content-Disposition: inline`、无 `X-Content-Type-Options`

**现象**：上传时服务端把客户端传来的 `Content-Type` 原样存进元信息；下载时又原样作为响应头，并强制 `inline`。在同源部署（Web 反向代理 `/file-api`、Electron 本地服务）下，打开这个 URL 就等于在应用 origin 里执行脚本，可读取 `localStorage['mindflow.auth.v1']` 的会话令牌，进而接管账户、读写全部同步数据。

**证据**：

```ts
// server/file-service.ts:90
const type = headerText(req.headers['content-type']) || 'application/octet-stream'
```

```ts
// server/file-service.ts:193-199
res.setHeader('Content-Type', meta?.type || 'application/octet-stream')
res.setHeader('Accept-Ranges', 'bytes')
res.setHeader('Cache-Control', 'private, max-age=86400')
res.setHeader(
  'Content-Disposition',
  `inline; filename*=UTF-8''${encodeURIComponent(meta?.name ?? key)}`,
)
```

**实测响应头**：

```json
{
  "status": 200,
  "contentType": "text/html",
  "disposition": "inline; filename*=UTF-8''evil.html",
  "nosniff": null,
  "cache": "private, max-age=86400",
  "body": "<!doctype html><script>alert(document.domain)</script>"
}
```

**影响**：账户接管 + 整库数据泄露/篡改；`Access-Control-Allow-Origin: *` 还允许跨源发起。SVG 同样可以内嵌脚本，风险等级相同。

**修复建议**：

1. 服务端按扩展名 + 魔数重算 `Content-Type`，只允许白名单（png/jpeg/gif/webp/pdf/mp4/mp3/…）。
2. 对 `text/html`、`image/svg+xml`、`application/xhtml+xml` 强制 `Content-Disposition: attachment`，或直接拒绝上传。
3. 所有文件响应加 `X-Content-Type-Options: nosniff`。
4. 文件服务尽量独立域名/端口，避免与主应用同源。

**复现**：`curl -X POST -H "Authorization: Bearer <token>" -H "Content-Type: text/html" -H "X-File-Name: evil.html" --data "<script>alert(1)</script>" http://127.0.0.1:8799/file-api/files`，然后打开返回的 `url?token=<token>`。

---

### MF-004 MCP 快照桥无鉴权、CORS `*`、默认监听全部网卡

- **严重度**：P0（全库泄露 / 快照投毒）
- **位置**：`server/mcp-snapshot.ts:128-130`、`:186-209`；`server/mcp-bridge.ts:21`
- **类型**：未授权访问 / 数据外泄
- **置信度**：高（主代理启动 `mcp-bridge` 实测）
- **验证**：【实测】无鉴权 `GET/POST /mcp-api/snapshot` 均成功，`Access-Control-Allow-Origin: *`

**现象**：`npm run mcp-bridge` 默认监听 `0.0.0.0:8791`，没有任何身份校验；`mcp-snapshot.ts` 还给所有响应加 `Access-Control-Allow-Origin: *`。本机或同局域网的任意页面都可以 `fetch('http://localhost:8791/mcp-api/snapshot')` 读走整库（页面正文、资料全文、片段），也可以用 `POST` 覆盖快照，向后续 MCP 查询注入投毒内容。

**证据**：

```ts
// server/mcp-snapshot.ts:128-130
res.setHeader('Access-Control-Allow-Origin', '*')
res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS')
res.setHeader('Access-Control-Allow-Headers', 'Content-Type')
```

```ts
// server/mcp-snapshot.ts:186-209
if (req.method === 'POST' && rest === 'snapshot') {
  const raw = await readBody(req)
  const parsed = JSON.parse(raw) as McpSnapshot
  ...
  await fs.writeFile(SNAPSHOT_FILE, JSON.stringify(parsed), 'utf8')
```

```ts
// server/mcp-bridge.ts:21
server.listen(port, () => { ... })   // 未指定 host，默认全部网卡
```

**实测**：

```json
{
  "metaStatus": 200,
  "postStatus": 200,
  "readBackTitle": "私密页面",
  "readBackSource": "这是不该被局域网读取的正文",
  "corsAllowOrigin": "*"
}
```

**影响**：知识库全文泄露；快照可被任意网站静默篡改；`GET /mcp-api/info` 还会泄露服务器绝对路径。Vite dev/preview 也挂载了同一中间件（`vite.config.ts:115-127`），且绑定 `0.0.0.0`，局域网同样可访问。

**修复建议**：

1. `mcp-bridge` 默认只绑 `127.0.0.1`；需要局域网访问时显式传 `--host`。
2. 加共享密钥（`MCP_BRIDGE_TOKEN`），GET/POST 都校验；或至少校验 `Origin` 白名单。
3. 收窄 CORS，不要 `*`。
4. `POST` 改为「临时文件 + rename」原子写。

**复现**：`npm run mcp-bridge` → 浏览器控制台 `fetch('http://localhost:8791/mcp-api/snapshot').then(r=>r.json())`。

---

### MF-005 旧版根目录文件无鉴权可读

- **严重度**：P0（敏感数据暴露，条件触发）
- **位置**：`server/file-service.ts:158-171`、`:299-302`
- **类型**：授权缺失
- **置信度**：高（主代理本地服务实测）
- **验证**：【实测】用旧版 `SYNC_TOKEN` 上传的文件，不带任何令牌 `GET` 返回 200 和正文

**现象**：为兼容旧版笔记链接，`/file-api/files/<key>`（根路径）对未认证请求也直接返回文件字节；已登录用户在自己目录找不到同名 key 时，也会回退读根目录。只要 key 出现在笔记导出、浏览器历史、反向代理日志里，就等于公开。

**证据**：

```ts
// server/file-service.ts:158-171
if (rest.includes('/')) {
  sendJson(res, 404, { error: '文件不存在' })
  return
}
if (sessionUser) {
  const own = path.join(STORAGE_ROOT, 'users', sessionUser.userId, rest)
  if (await fileExists(own)) {
    downloadFrom(req, res, own, rest)
    return
  }
}
downloadFrom(req, res, path.join(STORAGE_ROOT, rest), rest)
```

**实测**：

```json
{
  "uploadStatus": 200,
  "url": "/file-api/files/mxyr05s6c2131a3b6db6b5bb",
  "noAuthStatus": 200,
  "noAuthBody": "legacy secret",
  "otherTokenStatus": 200
}
```

**影响**：迁移期之前经 `SYNC_TOKEN` 上传到根目录的文件（笔记附件、PDF 等）对任何能拿到 key 的人永久可读；多人部署时构成跨用户数据泄露。

**修复建议**：

1. 根路径读取强制要求有效身份（Bearer 会话或 `SYNC_TOKEN`）。
2. 迁移完成后直接拒绝根路径读取，返回 404。
3. 至少对未认证请求返回 404（而不是 200），并加 `Cache-Control: no-store`。

**复现**：用 `SYNC_TOKEN` 上传一个文件，然后 `curl http://127.0.0.1:8799<url>`（不带 Authorization）。

---

### MF-006 同步并发写同一 `.part` 文件：丢更新，甚至 500

- **严重度**：P0（数据丢失 / 服务错误）
- **位置**：`server/sync-service.ts:92-99`、`:230-249`
- **类型**：并发 / 数据一致性
- **置信度**：高（主代理本地服务实测，连续 5 轮）
- **验证**：【实测】两个同 `baseRevision` 的 POST 同时返回 200，最终只保留一个 payload；其中一轮出现 `ENOENT rename ... .part` 500

**现象**：`writeSlot` 用固定的 `${slot.file}.part` 作为临时文件。两个并发 POST 都通过 `baseRevision` 检查后，会同时写同一个 `.part`，再各自 `rename`；先 rename 的会把临时文件移走，后 rename 的直接 `ENOENT` → 500。即使不报错，后写的也会覆盖先写的，两个客户端都以为同步成功。

**证据**：

```ts
// server/sync-service.ts:92-99
async function writeSlot(slot: SyncSlot, record: SyncRecord): Promise<void> {
  await fs.mkdir(path.dirname(slot.file), { recursive: true })
  const temp = `${slot.file}.part`
  await fs.writeFile(temp, JSON.stringify(record), 'utf8')
  await fs.rename(temp, slot.file)
  slot.record = record
  slot.loaded = true
}
```

```ts
// server/sync-service.ts:230-249
const current = await readSlot(slot)
const currentRevision = current?.revision ?? 0
...
if (baseRevision !== currentRevision) { ... 409 ... }
const record: SyncRecord = { revision: currentRevision + 1, ... }
await writeSlot(slot, record)
```

**实测**：

```json
{
  "syncRaceRounds": [
    { "baseRevision": 2, "a": { "status": 200, "revision": 3 }, "b": { "status": 200, "revision": 3 }, "final": "B0" },
    { "baseRevision": 3, "a": { "status": 200, "revision": 4 }, "b": { "status": 200, "revision": 4 }, "final": "B1" },
    { "baseRevision": 5, "a": { "status": 200, "revision": 6 }, "b": { "status": 500 }, "final": "A3" }
  ]
}
```

服务端日志：

```
同步服务异常 Error: ENOENT: no such file or directory, rename
'...\snapshot.json.part' -> '...\snapshot.json'
```

**影响**：两台设备同时同步时，一方的修改被静默丢弃；偶发 500 让用户以为同步失败；`.part` 碰撞还可能留下损坏的中间文件。

**修复建议**：

1. 每个 `SyncSlot` 加进程内 `Promise` 串行队列（或 `p-limit` 风格锁），把「读 revision → 校验 → 写」包成临界区。
2. 临时文件名加随机后缀（`${slot.file}.${randomUUID()}.part`），避免碰撞。
3. 写完后用 `fsync` + `rename`，并处理 `ENOENT` 重试。
4. 多实例部署时改用文件锁或数据库事务。

**复现**：`Promise.all([post(baseRevision=1, A), post(baseRevision=1, B)])`，然后 `GET /data` 看最终 payload。

---

### MF-007 桌面端未挂载 `/auth-api`，本地登录与文件上传整体不可用

- **严重度**：P0（核心功能不可用）
- **位置**：`electron/main.cjs:110-131`、`electron/bridge.ts:6-8`
- **类型**：功能缺失
- **置信度**：高（代码确认）
- **验证**：【代码】`bridge.ts` 只导出 file/model/upstream，`main.cjs` 只路由 `/file-api` 与 `/model-proxy`

**现象**：桌面端本地服务没有 `/auth-api` 路由，`serveStatic` 对 POST 直接 405；`file-service.ts` 又要求上传必须先有身份。结果是：桌面端默认构建下，登录/注册打到本地 405，文件上传打到本地 401。用户只能手动配置远端账户服务器，但本地 `/file-api` 仍然没有本地会话，上传依旧失败。

**证据**：

```js
// electron/main.cjs:120-131
if (url.pathname.startsWith('/file-api')) {
  void bridge.fileServiceHandler(req, res, () => sendJson(res, 404, { error: 'Not Found' }))
  return
}
if (url.pathname.startsWith('/model-proxy')) {
  handleModelProxy(req, res, proxyTargets, url.pathname)
  return
}
void serveStatic(req, res, url, distDir)
```

```ts
// electron/bridge.ts:6-8
export { fileServiceHandler, FILE_API_PREFIX } from '../server/file-service.ts'
export { PROVIDER_PRESETS } from '../src/lib/model-providers.ts'
export { proxyFailureBody, upstreamAgentFor } from '../server/upstream-proxy.ts'
```

**影响**：桌面端「自带文件服务、资料不上外部服务器」的设计目标不成立；新桌面用户无法使用图片/附件/资料上传。

**修复建议**：

1. `bridge.ts` 增加 `export { authServiceHandler, AUTH_API_PREFIX } from '../server/auth-service.ts'`。
2. `main.cjs` 增加 `/auth-api` 路由，放在 `serveStatic` 之前。
3. 把 `USERS_DIR` 也指到 `app.getPath('userData')`，否则打包后落在启动目录。
4. 桌面端登录后，本地 `/file-api` 的 `resolveAuth` 才能读到同一份 `sessions.json`。

**复现**：`npm run desktop` → 设置里点登录 → 观察请求 `/auth-api/login` 返回 405；上传图片 → 401。

---

### MF-008 本地文件夹仓库跳过 >4MB / >5000 个文件，随后按清单删除

- **严重度**：P0（不可逆数据丢失，边缘触发）
- **位置**：`src/lib/local-vault.ts:128-135`、`:220-233`
- **类型**：数据丢失
- **置信度**：高（代码确认）
- **验证**：【代码】跳过逻辑与删除清单直接相连

**现象**：`readLocalVault` 对 `file.size > 4MB` 或累计超过 5000 个的 `.md` 静默 `continue`，这些文件不进入 `vault.files`；而 `writeLocalLibrary` 会删除「上次清单里有、这次没有」的文件。只要发生一次重新读取（切走再切回仓库、重新进入），超大页面就会从界面消失，并在下一次保存时被 `removeEntry` 从磁盘删掉。

**证据**：

```ts
// src/lib/local-vault.ts:128-135
if (entry.kind !== 'file' || !/\.md$/i.test(entry.name)) continue
if (count >= MAX_FILES) continue
try {
  const file = (await entry.getFile()) as File
  if (file.size > MAX_FILE_BYTES) continue   // 静默跳过，无任何提示
  const text = await file.text()
  files[prefix ? `${prefix}/${entry.name}` : entry.name] = text
```

```ts
// src/lib/local-vault.ts:220-233
const nextFiles = new Set(Object.keys(vault.files))
for (const path of previousFiles) {
  if (nextFiles.has(path)) continue
  const parts = path.split('/')
  const name = parts.pop() as string
  const dir = await directoryOf(parts.join('/'))
  await dir.removeEntry(name)   // 超大页面在此被删
}
```

**影响**：一旦某页序列化后超过 4MB（长文档、把 base64 图片当正文粘贴等），重新读取后该页从界面消失，再保存即从磁盘物理删除；超过 5000 页的仓库同理。

**修复建议**：

1. 读跳过时收集 `skipped: string[]` 并向 UI 告警。
2. `writeLocalLibrary` 的删除清单改为「本次实际读取并写入的文件 ∪ 上次清单中本次仍存在的文件」，对未读取（超大/超量）的文件一律不删。
3. 或在写入前按上限分块/提示用户拆分。

**复现**：在 dir 仓库目录放一个 >4MB 的 `.md` → 点「从磁盘重新读取」→ 页面消失 → 再编辑任意字触发保存 → 检查文件是否被删。

---

### MF-009 Markdown 往返有损/歧义：字面量被误解析、注释标记吞正文

- **严重度**：P0（数据正确性 / 数据损坏）
- **位置**：`src/lib/vault.ts:42`、`:186-201`、`:216-230`、`:281-289`
- **类型**：编解码缺陷
- **置信度**：高（主代理用 Node 直接运行 `vault.ts` 验证）
- **验证**：【实测】`[b](b.md)` 被解析成笔记关联；正文 `<!--outline` 后的内容被吞；`<br>` 被改写成换行

**现象**：

1. 节点标题恰好是 `[某标题](某页.md)` 形状时，`parseItem` 把它当成笔记关联，读回后节点被写入 `noteId`，数据被改写（用户没建过关联）。
2. 文档正文或导图正文里恰有一行 `<!--note` / `<!--outline` / `<!--body`，解析器会把它当结构注释吞掉后续内容，直到 `-->`。
3. 标题/正文里的字面 `<br>` 在 `blockText` 里被统一换成 `\n`，往返后原文变化。

**证据**：

```ts
// src/lib/vault.ts:187-192
const noteLink = /^\[([^\]]*)\]\(([^)]+\.md)\)$/.exec(content)
if (noteLink) {
  node.text = blockText(noteLink[1].trim())
  node.noteId = `@${noteLink[2]}`      // 字面量文本被当成关联
  return node
}
```

```ts
// src/lib/vault.ts:281-289
if (trimmed === '<!--outline') {
  outlineLines = []
  i += 1
  while (i < rest.length && rest[i] !== '-->') { outlineLines.push(rest[i]); i += 1 }
}
```

```ts
// src/lib/vault.ts:42
const blockText = (text: string) => text.replace(/<br\s*\/?>/gi, '\n')
```

**实测**：

```json
{
  "noteLink": { "text": "b", "noteId": "p2" },
  "commentRootBody": "第一段\n第二段",
  "commentBlocks": 1,
  "brText": "第一行\n第二行"
}
```

**影响**：用户合法文本被静默改写；正文含上述字面量的页面在重新读取后内容缺失（被注释解析吞掉），属数据损坏。

**修复建议**：

1. note 链接解析改为「仅当目标路径确实存在于本库 files 且与序列化格式一致」；或序列化时给链接加不可冲突的标记（如 `<!--note:path-->`）。
2. 注释标记改为带随机 nonce 的定界符（`<!--mf-note-<id>`），解析时只认本应用写出的前缀。
3. `<br>` 反转义仅在「本应用写出的 `<br>`」上下文生效；序列化时转义用户原文里的 `<br`。

**复现**：文档正文写一行 `<!--outline`，保存重开，看正文是否被吞；节点标题写 `[a](b.md)` 重开，看是否变成笔记关联。

---

### MF-010 文件夹 ID 每次解析重新生成，侧栏展开状态丢失

- **严重度**：P0（状态丢失，用户可感知）
- **位置**：`src/lib/vault.ts:342-355`、`src/components/DocSidebar.tsx:48-57`、`:190-238`
- **类型**：状态一致性
- **置信度**：高（主代理用 Node 直接运行 `parseLibrary` 验证）
- **验证**：【实测】同一份 vault 连续解析两次，文件夹 ID 不同

**现象**：`parseLibrary` 每次加载都用 `uid()` 重新生成文件夹 ID；`DocSidebar` 把展开状态按文件夹 ID 存进 `mindflow.sidebar.v1`。刷新后 ID 全变，旧 ID 匹配不上，所有文件夹回到默认折叠（或默认展开），用户上次的展开状态丢失。

**证据**：

```ts
// src/lib/vault.ts:342-355
const folderIdByPath = new Map<string, string>()
const folders: Folder[] = []
for (const dir of [...dirs].sort((a, b) => a.split('/').length - b.split('/').length)) {
  const parts = dir.split('/')
  const id = uid()                       // 每次解析都不同
  folderIdByPath.set(dir, id)
  ...
}
```

```ts
// src/components/DocSidebar.tsx:48-57
const EXPANDED_KEY = 'mindflow.sidebar.v1'
...
if (Array.isArray(parsed?.expanded)) {
  list: parsed.expanded.filter((item): item is string => typeof item === 'string'),
}
```

**实测**：

```json
{
  "folderIds": {
    "first": ["nmxyr2fej09gkr"],
    "second": ["nmxyr2fej13ldx"],
    "same": false
  }
}
```

**影响**：侧栏展开/折叠状态在刷新后丢失；任何按 `folderId` 持久化的 UI 状态都会失效。

**修复建议**：

1. 用路径派生稳定 ID（如 `folder:${dir}` 的 hash），或把 `dir → id` 映射持久化到 vault frontmatter。
2. 或在 `DocSidebar` 里按路径存储展开状态，而不是按 ID。
3. 注意：改 ID 生成规则会影响已有 `mindflow.sidebar.v1`，需要做一次迁移或兼容。

**复现**：展开一个文件夹 → 刷新页面 → 观察是否仍展开。

---

## 3. P1 高优先级问题（详细）

### MF-011 登录无速率限制，`scryptSync` 阻塞事件循环，且存在用户名时序枚举

- **严重度**：P1（安全 / 可用性）
- **位置**：`server/auth-service.ts:63-65`、`:231-264`
- **类型**：暴力破解 / DoS / 信息泄露
- **置信度**：高（主代理实测）
- **验证**：【实测】12 次失败登录 344ms 全部 401；存在用户 25.8ms vs 不存在用户 0.5ms

**现象**：`/auth-api/login` 没有 IP/用户名限流、没有失败锁定、没有验证码；`scryptSync` 同步占用事件循环，并发一高就拖垮整个单进程服务（auth/file/sync 同进程）。另外，用户不存在时直接返回，不执行 scrypt，响应时间与「密码错误」相差约 50 倍，可被用来枚举用户名——这与代码注释「避免暴露用户名是否注册过」矛盾。

**证据**：

```ts
// server/auth-service.ts:63-65
function hashPassword(password: string, salt: string): string {
  return crypto.scryptSync(password, salt, 64).toString('hex')
}
```

```ts
// server/auth-service.ts:248-254
const users = await loadUsers()
const user = users.find((u) => u.username.toLowerCase() === username.toLowerCase())
// 用户不存在与密码错误返回同一提示，避免暴露用户名是否注册过
if (!user || hashPassword(password, user.salt) !== user.passwordHash) {
  sendJson(res, 401, { error: '用户名或密码不正确' })
  return
}
```

**实测**：

```json
{
  "timingExisting": { "medianMs": 25.8, "all": [25, 25, 26, 26, 33] },
  "timingMissing": { "medianMs": 0.5, "all": [0, 0, 1, 1, 1] },
  "bruteForce": { "codes": [401, 401, 401, 401, 401, 401, 401, 401, 401, 401, 401, 401], "totalMs": 344 }
}
```

**影响**：在线口令爆破；登录接口成为廉价 DoS 入口；用户名枚举。

**修复建议**：

1. 改用 `crypto.scrypt`（异步），或至少用 `worker_threads` 隔离。
2. 按 IP + 用户名做失败计数/指数退避/临时锁定。
3. 用户不存在时也执行一次假 scrypt（用固定 salt），抹平时间差。
4. 加 `server.maxConnections`、`requestTimeout`、`headersTimeout`。

---

### MF-012 修改密码不失效已签发的会话令牌

- **严重度**：P1（会话管理）
- **位置**：`server/auth-service.ts:289-330`
- **类型**：会话管理缺陷
- **置信度**：高（主代理实测）
- **验证**：【实测】改密后用旧 token 调 `/auth-api/verify` 仍返回 200

**现象**：改密只更新 `users.json`，不清理 `sessions.json`。令牌泄露后受害者改密，旧 Bearer 令牌仍有效 30 天，攻击者不掉线。

**证据**：

```ts
// server/auth-service.ts:324-328
const newSalt = generateSalt()
user.salt = newSalt
user.passwordHash = hashPassword(newPassword, newSalt)
await saveUsers(users)
sendJson(res, 200, { ok: true })
```

**实测**：

```json
{
  "changePassword": { "status": 200, "body": { "ok": true } },
  "oldSessionAfterPasswordChange": { "status": 200, "body": { "userId": "3b18b75c-..." } }
}
```

**影响**：改密无法作为泄露后的止损手段。

**修复建议**：改密成功后删除该用户全部会话（或除当前会话外全部会话），并可选地要求其他设备重新登录。

---

### MF-013 会话令牌经 `?token=` 查询串传递

- **严重度**：P1（凭据泄露面）
- **位置**：`src/lib/kb-files.ts:26-30`、`src/lib/note-blocks.ts:116-120`；服务端 `server/file-service.ts:144-146`
- **类型**：令牌处理
- **置信度**：高（代码确认）
- **验证**：【代码】预览 URL 拼 `?token=`，令牌是 30 天长效会话令牌

**现象**：`<img>` / `<video>` 无法带 `Authorization` 头，前端在 `/file-api/files/<key>` 后附加 `?token=<会话令牌>`。令牌会进入浏览器历史、反向代理 access log、Referer（若预览页成为顶层页面后点击外链），拿到 URL 的人可冒充用户。

**证据**：

```ts
// src/lib/kb-files.ts:26-30
export function filePreviewUrl(key: string): string {
  const token = loadAuthToken()
  const base = fileUrlOf(key)
  return token ? `${base}?token=${encodeURIComponent(token)}` : base
}
```

```ts
// server/file-service.ts:144-146
let sessionUser: AuthIdentity | null = identity === null || identity === 'legacy' ? null : identity
if (!sessionUser && tokenQuery) sessionUser = await resolveToken(tokenQuery)
```

**影响**：令牌泄露面扩大；与 MF-003 的 XSS 叠加时，攻击者可以直接拿到令牌。

**修复建议**：

1. 改为一次性短时效下载票据（POST 换取 60 秒有效的签名 URL）。
2. 或由页面同源 `fetch` 拉字节后用 `blob:` URL 渲染。
3. 至少给令牌加「仅 file-api 可用」的作用域限制。

---

### MF-014 systemd 以 root 运行，`SYNC_TOKEN` 明文写入全局可读单元文件

- **严重度**：P1（权限过大 / 机密落盘）
- **位置**：`deploy/install.sh:90-109`；`deploy/mindflow-files.service:5-13`
- **类型**：部署安全
- **置信度**：高（代码确认）
- **验证**：【代码】单元文件无 `User=`、无沙箱指令，`Environment=SYNC_TOKEN=${TOKEN}`

**现象**：`install.sh` 生成的 unit 默认 0644 root:root，任何本地用户 `cat /etc/systemd/system/mindflow-files.service` 即可读到 `SYNC_TOKEN`；服务进程本身以 root 运行，一旦出现路径穿越类缺陷即直接得到 root。

**证据**：

```sh
# deploy/install.sh:90-109
cat > "/etc/systemd/system/${UNIT}.service" <<EOF
[Unit]
Description=MindFlow file & sync service
After=network.target

[Service]
Type=simple
WorkingDirectory=${APP_DIR}
Environment=FILE_SERVICE_PORT=${PORT}
Environment=FILE_STORAGE_DIR=${FILE_DATA}
Environment=SYNC_DIR=${SYNC_DATA}
Environment=SYNC_TOKEN=${TOKEN}
Environment=USERS_DIR=${USERS_DATA}
ExecStart=$(command -v node) ${APP_DIR}/start.js
Restart=always
RestartSec=3
...
EOF
```

**影响**：同机任何用户可获取同步令牌；root 运行放大任意服务漏洞的后果。

**修复建议**：

1. `User=mindflow` + `DynamicUser=yes`、`ProtectSystem=strict`、`PrivateTmp`、`NoNewPrivileges`、`MemoryMax`、`TimeoutSec=30`。
2. 令牌改经 `LoadCredential=` 或 0600 文件注入。
3. `users.json` / `sessions.json` 用 `mode: 0o600` 写。

---

### MF-015 dev/preview 绑定 `0.0.0.0` 且 `allowedHosts: true`

- **严重度**：P1（开发环境暴露面）
- **位置**：`vite.config.ts:168-182`
- **类型**：安全暴露 / Host 校验绕过
- **置信度**：高（代码确认）
- **验证**：【代码】`host: '0.0.0.0'`、`allowedHosts: true`

**现象**：dev/preview 进程把 `/auth-api`、`/file-api`、`/sync-api`、`/mcp-api` 一起暴露在局域网；`allowedHosts: true` 关闭 Vite 的 Host 白名单，配合 DNS 重绑定可让公网页面以用户浏览器直连本机 dev 服务（含 MF-004 的无鉴权快照接口）。

**证据**：

```ts
// vite.config.ts:168-182
server: {
  host: '0.0.0.0',
  port: 5173,
  strictPort: true,
  allowedHosts: true,
  proxy: modelProxy,
},
preview: {
  host: '0.0.0.0',
  port: 4173,
  strictPort: true,
  allowedHosts: true,
  proxy: modelProxy,
},
```

**影响**：局域网设备可访问文件服务与模型代理；Host 校验关闭后任意 Host 头均可命中。

**修复建议**：默认 `host: 'localhost'`；需要局域网预览时用独立脚本显式传 `--host`；`allowedHosts` 改为显式域名列表。

---

### MF-016 部署链：`deploy/file-service` 是旧版无账户隔离产物，Node 下载无校验

- **严重度**：P1（供应链 / 部署回退）
- **位置**：`deploy/file-service/sync-service.js:21-44`、`deploy/remote-setup.sh:16-20`、`deploy/install.sh:33`
- **类型**：供应链一致性
- **置信度**：高（代码确认）
- **验证**：【代码】旧产物 `authorized()` 在 `!TOKEN` 时直接 `return true`，且无 `users/<userId>` 隔离

**现象**：`deploy/file-service/` 下仍是旧版编译产物：单文件共享快照、`authorized()` 只认 `SYNC_TOKEN`、未设令牌则全部放行；`remote-setup.sh` 从 `/tmp/pkg.tar.gz` 解包部署，若该包由 `deploy/file-service` 构建，则部署的正是这条旧路径。`install.sh` 内嵌的 payload 才是与 `server/` 一致的新版，二者并存极易误用。

**证据**：

```js
// deploy/file-service/sync-service.js:21-44
function authorized(req) {
    if (!TOKEN)
        return true;
    ...
}
```

```sh
# deploy/remote-setup.sh:16-20
sudo mkdir -p /opt/mindflow-files /var/lib/mindflow-files
sudo tar -xzf /tmp/pkg.tar.gz -C /opt/mindflow-files
sudo cp /tmp/mindflow-files.service /etc/systemd/system/mindflow-files.service
```

**影响**：走旧产物路径部署时，得到无账户隔离、未设令牌则不鉴权的同步服务；与新版客户端契约不一致。

**修复建议**：删除 `deploy/file-service` 旧产物或标注废弃；统一以 `install.sh` 内嵌 bundle 为唯一发布物；CI 增加「产物与 TS 源码一致性」校验；Node 下载按官方 `SHASUMS256.txt` 校验。

---

### MF-017 多标签页同时编辑无任何冲突感知

- **严重度**：P1（数据丢失）
- **位置**：`src/lib/library.ts:652-664`、`src/App.tsx:403-448`
- **类型**：并发
- **置信度**：高（代码确认，全仓无 `storage` 事件监听）
- **验证**：【代码】`saveLibrary` 直接 `setItem`，无版本号、无 `storage` 监听

**现象**：同一浏览器的两个标签打开同一仓库，各自编辑后 240ms 防抖写 localStorage，后写覆盖先写，无提示、无合并；知识库 IndexedDB 同理。

**证据**：

```ts
// src/lib/library.ts:652-664
export function saveLibrary(lib: Library, vaultId: string = DEFAULT_VAULT_ID) {
  const key = vaultKeyOf(vaultId)
  const backupKey = vaultBackupKeyOf(vaultId)
  const payload = JSON.stringify(serializeVault(lib))
  try {
    const previous = localStorage.getItem(key)
    if (previous) localStorage.setItem(backupKey, previous)
  } catch { /* 备份失败不阻断正常保存 */ }
  localStorage.setItem(key, payload)   // 无 storage 事件回读，无版本号
}
```

**影响**：双标签并发编辑时静默丢一方的改动；用户无从知晓。

**修复建议**：监听 `window 'storage'` 事件或 `BroadcastChannel`，检测到其他标签写入时提示「内容已在其他窗口更新」并提供「重载/保留本地」选择；至少在文档中说明不支持多标签。

---

### MF-018 全局画布快捷键与按钮/标签的键盘操作冲突

- **严重度**：P1（交互缺陷 / 误删）
- **位置**：`src/App.tsx:1922-1936`、`src/components/TabBar.tsx:50-59`
- **类型**：快捷键冲突 / 键盘可达性
- **置信度**：高（代码确认）
- **验证**：【代码】守卫只排除 INPUT/TEXTAREA/contentEditable/.note-pane/.sidebar，未排除 BUTTON 与 .tabbar

**现象**：在「笔记」分区、导图视图、无节点编辑态时，用 Tab 键聚焦任一标签或顶栏按钮后按 Space/Enter/Delete：

- 聚焦标签按 Enter：TabBar 激活标签的同时，App 的全局处理器又执行 `addSibling`，凭空多出一个同级节点。
- 按 Delete：关闭标签的同时删掉当前选中节点。
- 聚焦顶栏按钮按 Space：全局处理器 `preventDefault()` 吞掉按钮的默认激活行为，按钮按不动，同时还折叠了节点。

**证据**：

```ts
// src/App.tsx:1924-1936
const inDocEditor = Boolean(target?.closest?.('.doc-editor-wrap'))
if (
  target &&
  !inDocEditor &&
  (target.tagName === 'INPUT' ||
    target.tagName === 'TEXTAREA' ||
    target.isContentEditable ||
    target.closest?.('.note-pane') ||
    target.closest?.('.sidebar'))
) {
  return
}
```

```tsx
// src/components/TabBar.tsx:50-59
if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); onActivate(id) }
if (event.key === 'Delete' || event.key === 'Backspace') { event.preventDefault(); onClose(id) }
```

**影响**：键盘用户误删节点、按钮失效；鼠标点击按钮后焦点留在按钮上，随后的 Delete 也会误删节点。

**修复建议**：守卫中补充 `target.tagName === 'BUTTON'` 与 `target.closest('.tabbar, .topbar, .node-toolbar, .zoom-bar')` 排除；或改为仅当 `target.closest('.canvas')` 内的键盘事件才走画布快捷键。

---

### MF-019 输入法（IME）组合态下 Enter 被误判为提交

- **严重度**：P1（中文用户日常触发）
- **位置**：`src/components/DocSidebar.tsx:361-366`、`:504-514`、`:622-632`；`NoteEditor.tsx:950-957`；`PdfReader.tsx:649-651`；`KbSidebar.tsx:104-112`；`VaultModal.tsx:103-110`；`CreateKbModal.tsx:125-130`；`KbPickerModal.tsx:78-81`
- **类型**：交互缺陷
- **置信度**：高（代码确认）
- **验证**：【代码】这些 Enter 处理器均未检查 `isComposing`

**现象**：中文/日文输入法组词过程中按 Enter 确认候选词，`keydown` 的 `key === 'Enter'` 且 `isComposing === true`，但各处处理器未检查组合态：

- 搜索框：候选确认瞬间被当作回车，跳转并清空搜索，组词中断。
- 重命名框：以半成品组合文本提交标题，产生残缺标题。
- 文档标题/批注同理。

**证据**：

```tsx
// src/components/DocSidebar.tsx:361-366
if (event.key === 'Enter') {
  event.preventDefault()
  const target = results[Math.min(Math.max(activeIndex, 0), results.length - 1)]
  if (target) handlePickResult(target)
  return
}
```

**影响**：中文用户几乎每天都会触发；轻则打断输入，重则提交残缺标题。

**修复建议**：所有 Enter 处理器统一加守卫：

```ts
if (event.nativeEvent.isComposing || event.keyCode === 229) return
```

项目里 `NoteEditor.tsx:756` 与 `NodeCard.tsx:116` 已有先例，做一次普查补全即可。

---

### MF-020 图片上传失败回退 data URL，可击穿 localStorage 配额

- **严重度**：P1（数据持久化）
- **位置**：`src/components/NoteEditor.tsx:461-478`、`src/App.tsx:403-448`
- **类型**：数据与持久化
- **置信度**：高（代码确认）
- **验证**：【代码】上传失败 `catch` 后 `readImage(file)` 返回 base64 data URL

**现象**：文件服务不可用/超时时粘贴或选择图片，`persistImage` catch 后退回 `readImage`（base64 data URL）直接写入正文。data URL 约为原图体积的 4/3，多张大图即可让整库 JSON 接近/超过 localStorage 典型 5MB 上限。一旦超限，`saveLibrary` 每次抛异常，之后所有编辑都无法持久化，仅第一次弹「本地存储空间不足」，随后静默；刷新后超限之后的所有改动丢失。

**证据**：

```ts
// src/components/NoteEditor.tsx:470-478
const persistImage = async (file: File): Promise<string> => {
  try {
    const remote = await uploadKbFile(file)
    return fileUrlOf(remote.key)
  } catch (error) {
    console.warn('图片上传失败，已退回内嵌 data URL', error)
    return readImage(file)
  }
}
```

**影响**：超限后静默丢改动；用户难以察觉失败是「图片内嵌」引起的。

**修复建议**：上传失败时不要静默内嵌大图——提示用户并降级为「仅本次会话可见」或压缩到很小尺寸再内嵌；同时在设置/状态栏提供「存储占用」指示，保存失败时状态栏文案要同步（见 MF-021）。

---

### MF-021 状态栏恒显示「已保存到本地」，与保存失败矛盾

- **严重度**：P1（错误提示不可见）
- **位置**：`src/components/StatusBar.tsx:26-30` vs `src/App.tsx:407-415`
- **类型**：状态不一致
- **置信度**：高（代码确认）
- **验证**：【代码】`StatusBar` 没有保存状态入参，纯静态文案

**现象**：App 已弹「内容可能未保存」，状态栏却仍宣称「已保存到本地」，误导用户。

**证据**：

```tsx
// src/components/StatusBar.tsx:26-30
<div className="statusbar-right">
  <span className="statusbar-saved">
    <span className="save-dot" />
    已保存到本地
  </span>
</div>
```

**影响**：用户以为已保存，刷新后丢数据。

**修复建议**：把保存状态（ok/failed/未保存）作为 prop 传入状态栏，失败时显示「保存失败」并变色。

---

### MF-022 仓库删除/重命名不同步（`mergeRegistry` 无 tombstone）

- **严重度**：P1（同步正确性）
- **位置**：`src/lib/sync.ts:592-608`、`:694-710`
- **类型**：同步缺陷
- **置信度**：高（代码确认）
- **验证**：【代码】`mergeRegistry` 以本地仓库列表为基准，只追加远端独有的仓库；`localRegistryOf` 又会把本地仓库补回

**现象**：删除一个仓库只改本地 `mindflow.vaults.v1`，没有 tombstone；下次同步时远端仍有该仓库，`mergeRegistry` 会把它重新加回来。重命名同理：`mergeRegistry` 保留本地名字，远端改名被忽略，随后 `signatureOf` 判定不一致又把本地名字推回去，形成「改名永远同步不了」。

**证据**：

```ts
// src/lib/sync.ts:592-608
function mergeRegistry(local: VaultRegistry, remote: VaultRegistry): VaultRegistry {
  const localIds = new Set(local.vaults.map((meta) => meta.id))
  const vaults: VaultMeta[] = [...local.vaults]
  for (const meta of remote.vaults) {
    if (localIds.has(meta.id)) continue
    vaults.push({ id: meta.id, name: meta.name, createdAt: meta.createdAt, storage: 'browser' })
  }
  ...
}
```

```ts
// src/lib/sync.ts:703-705
for (const meta of current.vaults) {
  if (!vaults.some((item) => item.id === meta.id)) vaults.push(meta)
}
```

**影响**：删除的仓库「复活」；重命名只在本机生效；多设备用户会看到重复/消失的仓库。

**修复建议**：在 registry 里增加 `deletedAt` / tombstone 字段；合并时尊重 tombstone；重命名用 `updatedAt` 做 LWW，而不是固定本地优先。

---

### MF-023 三方合并「双方都改且 updated 相同」固定取本地

- **严重度**：P1（同步数据丢失）
- **位置**：`src/lib/sync.ts:419-422`、`:465-470`
- **类型**：同步正确性
- **置信度**：高（代码确认）
- **验证**：【代码】`updatedOf(remote) > updatedOf(local) ? remote : local`

**现象**：`mergeVault` 双方都改且内容不同时用 `updatedOf()` 比较 frontmatter 的 `updated:`；两边都没有 `updated:`（或数值相同）时固定取本地，远端改动静默丢失。`updatedOf` 用行首正则抽取 `updated:`，正文里恰好出现 `updated: 123` 的行也会干扰判断。

**证据**：

```ts
// src/lib/sync.ts:465-470
if (localChanged && remoteChanged) {
  if (localText === undefined) value = remoteText
  else if (remoteText === undefined) value = localText
  else if (localText === remoteText) value = localText
  else value = updatedOf(remoteText) > updatedOf(localText) ? remoteText : localText
}
```

**影响**：时钟相同/缺 `updated` 时远端改动丢失；概率低（需要同毫秒级 `updated` 且内容不同），但一旦发生就是静默覆盖。

**修复建议**：比较结果相等时改为「保留两者」策略（如目录级保留远端、本地标记冲突）或至少记日志；`updatedOf` 限定只在 frontmatter 区段内抽取。

---

### MF-024 SSE 流式解析丢弃缓冲区尾行，收到 `finish_reason` 即取消 reader

- **严重度**：P1（回答不完整）
- **位置**：`src/lib/model-client.ts:425-431`、`:466-475`
- **类型**：模型客户端缺陷
- **置信度**：高（代码确认）
- **验证**：【代码】`done` 分支直接 `break`，未处理 `buffer` 中最后一条未换行数据

**现象**：SSE 流以 `data: {...}`（无换行）结尾时，`done` 分支直接 `break`，`buffer` 里最后一条未处理的数据行被丢弃，回答尾部丢失；任何 chunk 带 `finish_reason` 就把 `finished` 置真并 `reader.cancel()`，若服务商在 `finish_reason` 之后还有内容（部分网关如此），剩余 delta 全部丢失。

**证据**：

```ts
// src/lib/model-client.ts:425-431
while (!finished) {
  const { done, value } = await reader.read()
  if (done) break                 // buffer 中未换行的最后一行被丢弃
  resetTimer()
  buffer += decoder.decode(value, { stream: true })
```

```ts
// src/lib/model-client.ts:466-475
if (reason) finished = true       // 收到结束标记即收尾
...
if (finished) {
  try { await reader.cancel() } catch { /* 忽略取消异常 */ }
}
```

**影响**：回答末尾若干字丢失（用户可见的回答不完整）；不同服务商下表现不一致，难排查。

**修复建议**：`done` 后先 `buffer += decoder.decode()` 再按现有行处理循环收尾；`finish_reason` 只记录不立即结束，继续读到 `[DONE]` 或流结束（可设短宽限期）。

---

### MF-025 `saveLibrary` 每次保存都复制一份备份，配额更早耗尽

- **严重度**：P1（存储容量 / 性能）
- **位置**：`src/lib/library.ts:652-664`
- **类型**：存储 / 性能
- **置信度**：高（代码确认）
- **验证**：【代码】每次保存先读旧值写备份，再写主库

**现象**：`saveLibrary` 每次调用都把上一版整库 JSON 写进 `backupKey`，再写主库。localStorage 约 5MB，备份等于把有效容量砍半；大库（3MB）在主库还没满时就会因为「主库 + 备份」超限而保存失败。同时每次保存都做两次全量 `setItem`，大库下卡顿明显。

**证据**：

```ts
// src/lib/library.ts:652-664
const payload = JSON.stringify(serializeVault(lib))
try {
  const previous = localStorage.getItem(key)
  if (previous) localStorage.setItem(backupKey, previous)
} catch { /* 备份失败不阻断正常保存 */ }
localStorage.setItem(key, payload)
```

**影响**：有效容量减半；保存失败更早出现；每次编辑都写两份 JSON，性能差。

**修复建议**：

1. 备份只在结构性变更（导入、迁移、删除仓库）时写，或限制备份频率。
2. 主数据迁移到 IndexedDB（容量更大、支持事务）。
3. 保存失败时区分「主库失败」与「备份失败」，不要因为备份失败影响主库。

---

## 4. P2/P3 中低优先级清单

> 这一节用表格压缩呈现；每条都保留了位置与修复方向。P2 建议在下一个迭代处理，P3 可随版本顺手修。

### 4.1 Web 数据/同步

| ID | 级别 | 问题 | 位置 | 影响 | 修复方向 |
| --- | --- | --- | --- | --- | --- |
| MF-026 | P2 | 深树递归无深度上限，导入超深嵌套可栈溢出 | `src/lib/library.ts:686-704`、`src/lib/vault.ts:203-247` | 单个畸形文件可让应用白屏 | `parseOutline` 限制最大层级；遍历改显式栈 |
| MF-027 | P2 | zip 导出 `..` 文件夹名可造成 zip-slip | `src/lib/vault.ts:29-34`、`src/lib/vault-zip.ts:19-33` | 其他解压工具可能写出目录 | `safeName` 过滤 `.`/`..`/保留名 |
| MF-028 | P2 | IndexedDB `dbPromise` 失败后永不重置 | `src/lib/kb-store.ts:15-47` | 升级阻塞时知识库功能永久失效 | 失败时 `dbPromise = null`，允许重试 |
| MF-029 | P2 | 单字 CJK 不查停用词；片段定位过滤单字 | `src/lib/kb-search.ts:19-29`、`:93-97` | 检索噪声大、单字查询片段错位 | 单字也查 `STOPWORDS`；定位允许单字 |
| MF-030 | P2 | 撤销栈存 80 份整库快照 | `src/App.tsx:307-336` | 大库内存占用可达数百 MB | 改为操作日志/差异快照 |
| MF-031 | P2 | 打开页面即改 `lastOpenedAt` 并触发同步 | `src/App.tsx:938-947` | 每次翻页都产生同步流量 | 把 `lastOpenedAt` 排除在同步/脏事件外 |
| MF-068 | P2 | 标签持久化写失败静默 | `src/App.tsx:2104-2110` | 用户以为标签已记住 | 写失败 toast 一次 |
| MF-069 | P2 | `kb-meta` 模块级缓存跨标签过期 | `src/lib/kb-meta.ts:8,32-45` | 另一标签改知识库名后本标签显示旧值 | 监听 `storage` 或每次读 |
| MF-075 | P3 | `layout` 截断末行只 1 字符时变空行 | `src/lib/layout.ts:148-150` | 节点标题显示异常 | 截断前判断长度 |

### 4.2 服务端/部署

| ID | 级别 | 问题 | 位置 | 影响 | 修复方向 |
| --- | --- | --- | --- | --- | --- |
| MF-032 | P2 | 500 响应回显内部错误原文 | `server/auth-service.ts:333-338`、`server/sync-service.ts:260-265` | 泄露文件系统路径 | 生产只回固定文案，详情写日志 |
| MF-033 | P2 | `users.json` / `sessions.json` 默认 0644 | `server/auth-service.ts:84-90`、`:105-111` | 同机用户可读哈希与令牌 | `writeFile(..., { mode: 0o600 })` |
| MF-034 | P2 | 上传无每用户配额，服务无显式超时 | `server/file-service.ts:28`、`server/start.ts:21-29` | 磁盘耗尽 / 慢速连接占用 | 配额 + `requestTimeout`/`headersTimeout` |
| MF-035 | P2 | 元信息/快照写入非原子 | `server/file-service.ts:121-123`、`server/mcp-snapshot.ts:196` | 崩溃留下半成品 | 临时文件 + fsync + rename |
| MF-036 | P2 | 并发登录互相覆盖，会话丢失 | `server/auth-service.ts:258-260` | 用户莫名被登出 | 写回串行队列或按 token 增量合并 |
| MF-037 | P2 | 未设 `SYNC_TOKEN` 时同步返回 401，与文档「不鉴权」不符 | `server/sync-service.ts:67-75` | 旧客户端升级后同步失败 | 统一行为并更新文档 |
| MF-038 | P2 | file-api CORS 缺 `Authorization` | `server/file-service.ts:281` | 跨源 `VITE_FILE_API_BASE` 上传预检失败 | 允许 `Authorization`、`X-Sync-Token` |
| MF-039 | P2 | `readSlot` 先置 `loaded=true` 再读，并发读返回 null | `server/sync-service.ts:77-90` | 偶发 404/丢更新 | 用 in-flight Promise 去重 |
| MF-040 | P2 | 同步 100MB body 全量进内存 | `server/sync-service.ts:30`、`:115-131` | 大库同步内存峰值高 | 流式解析/分片 |
| MF-041 | P2 | mock 模型服务监听全部网卡、请求体无上限 | `mock/model-server.mjs:152-153`、`:10-25` | 局域网可调用、超大 POST 可 OOM | 绑 127.0.0.1 + 10MB 上限 |
| MF-049 | P2 | file-api CORS 全放开 | `server/file-service.ts:279` | 任意 origin 可读旧版根文件 | 桌面端收窄到 `127.0.0.1` |

### 4.3 Electron/构建

| ID | 级别 | 问题 | 位置 | 影响 | 修复方向 |
| --- | --- | --- | --- | --- | --- |
| MF-042 | P2 | 生产构建无 CSP | `index.html:1-15`、`electron/main.cjs` | XSS 可直接执行 | 加 `default-src 'self'` 等策略 |
| MF-043 | P2 | 生产保留 F12/Ctrl+Shift+I 打开 DevTools | `electron/main.cjs:392-399` | 用户可查看全部本地数据 | 用 `app.isPackaged` 门控 |
| MF-044 | P2 | 主进程无崩溃恢复/全局异常兜底 | `electron/main.cjs:356-401` | 渲染崩溃后白屏不自愈 | `render-process-gone` 重载 + 日志 |
| MF-045 | P2 | Windows 安装包未签名 | `electron-builder.yml:28-42` | SmartScreen/杀软警告 | 自签或 EV 证书 |
| MF-046 | P2 | `electron/bridge.ts` 不在 tsc 检查范围 | `tsconfig.app.json:25`、`tsconfig.node.json:22` | 桥代码类型错误静默进入产物 | 新建 `tsconfig.electron.json` |
| MF-047 | P2 | 构建脚本无失败清理/产物新鲜度校验 | `scripts/build-app.mjs:9-11`、`scripts/build-electron.mjs:8-17` | 旧 chunk/旧 bridge 打进产物 | `emptyOutDir` + 失败删除 |
| MF-048 | P2 | 窗口状态不持久化、日志仅 console | `electron/main.cjs:358-374` | 每次重启回默认尺寸；无法回传日志 | 存 bounds + 写 userData/logs |

### 4.4 Android

| ID | 级别 | 问题 | 位置 | 影响 | 修复方向 |
| --- | --- | --- | --- | --- | --- |
| MF-050 | P2 | 主线程执行磁盘 I/O 与整库 JSON 解析 | `MindFlowViewModel.kt:1140-1214`、`KbStore.kt:326-333` | 大库同步/启动掉帧，低端机 ANR | `withContext(Dispatchers.IO)` |
| MF-051 | P2 | 上传文件名含空格时 `URLEncoder` 产出 `+`，服务端按 `decodeURIComponent` 解 | `KbUpload.kt:56` vs `server/file-service.ts:85` | 文件名变成 `报告+1.pdf` | `replace("+", "%20")` |
| MF-052 | P2 | 不带 scheme 的同步地址被静默丢弃，实际同步到账户服务器 | `MindFlowViewModel.kt:195-200` | 同步目标与设置不一致 | 裸主机自动补 `http://` 或报错 |
| MF-053 | P2 | 令牌明文 SharedPreferences + `allowBackup=true` + 默认明文 HTTP | `AuthStore.kt:58`、`AndroidManifest.xml:8,14` | 备份/root 可提取令牌；流量可窃听 | EncryptedSharedPreferences + backup rules + network security config |
| MF-054 | P2 | `flush()` 不等待库写入，写失败被静默吞掉 | `MindFlowViewModel.kt:1086-1095`、`LibraryStore.kt:38-43` | 切后台后毫秒级丢数据；写失败无提示 | 同步写/等待 executor + 错误上报 |
| MF-055 | P2 | KbStore 多文件写入无事务 | `KbStore.kt:136-161`、`:204-224`、`:286-302` | 崩溃后孤儿记录 | journal + 启动 GC |
| MF-056 | P2 | 单条坏记录让整份 JSON 被当作空表 | `KbStore.kt:348-356`、`:378-397` | 资料列表无解释地清空 | 逐条 `runCatching` 过滤坏记录 |
| MF-057 | P2 | 资料库列表每行读一次 `chunks.json` | `KbScreen.kt:202`、`MindFlowViewModel.kt:1278` | 资料多时 O(N²) 卡顿 | 一次性读 chunks 建 `Map<sourceId, Int>` |
| MF-058 | P2 | `SyncClient` 只 catch `IOException`，畸形 JSON 抛未捕获异常 | `SyncClient.kt:105-132`、`:134-159` | 用户只看到「同步失败」 | catch `Exception` + `fromJson` 判空 |
| MF-059 | P2 | 导图布局每次编辑全量重算 | `MapPreview.kt:111` | 大导图输入延迟 | 按结构签名记忆化/局部重算 |
| MF-060 | P2 | `mergeChunks` 按资料整组替换 | `SyncEngine.kt:343-379` | 双端重新解析时另一侧片段被整组丢弃 | 按 chunk id 合并 |
| MF-061 | P2 | 重命名冲突产出两个同内容页面 | `SyncEngine.kt:245-264` | 同步后出现重复页 | 内容 hash 识别重命名 |
| MF-062 | P2 | 同步后撤销可把已合并删除的内容推回 | `MindFlowViewModel.kt:1579-1584` | 删除「复活」 | 同步应用后清空/标记撤销栈 |
| MF-063 | P3 | `safeName` 截断可切断 emoji 代理对 | `VaultCodec.kt:171` | 81+ emoji 标题丢字 | 按 code point 截断 |
| MF-064 | P3 | `normalizeHttpUrl` 对带 query 的地址解析错误 | `SyncClient.kt:58-68` | 请求发往错误主机 | 用 `java.net.URI` 解析 |
| MF-065 | P3 | `collectRayHits` 在主线程做 BM25 | `MindFlowViewModel.kt:1058-1083` | 大库提问/搜索卡顿 | 移入 `Dispatchers.Default` |
| MF-066 | P3 | 设置页同步令牌明文回显 | `SettingsScreen.kt:794-798` | 截图泄露 | 默认掩码 |
| MF-067 | P3 | `KbSource.status = queued/parsing` 时同步跳过 | `SyncEngine.kt:53-55,448-452` | 异步解析改造后可能漏同步 | 明确状态机并补测试 |

### 4.5 Web UI/交互（P2/P3）

| ID | 级别 | 问题 | 位置 | 影响 | 修复方向 |
| --- | --- | --- | --- | --- | --- |
| MF-070 | P3 | PDF 页码输入逐字符跳转 | `src/components/PdfReader.tsx:542-550` | 输入 42 时先跳 4 再跳 42 | 失焦/回车提交 |
| MF-071 | P3 | Ray「重新生成」与删除消息未串行化 | `src/components/RayView.tsx:452-458` | 删除失败时旧消息残留/重复 | `await deleteMessage` 后再 `ask` |
| MF-072 | P3 | 异步插图在笔记面板关闭后仍写状态 | `src/components/NoteEditor.tsx:481-519` | 图片静默丢失 | await 后检查 `closedRef` |
| MF-073 | P3 | 两处短定时器未纳入清理 | `src/components/NoteEditor.tsx:268-272`、`PdfReader.tsx:415-493` | 卸载后定时器仍触发 | effect 返回清理函数 |
| MF-074 | P3 | 搜索防抖依赖 `sources` 导致结果抖动 | `src/components/KbSourcesPanel.tsx:102-116` | 大批量导入时列表反复重排 | 检索只依赖查询条件 |
| MF-076 | P3 | 画布键盘可达性不足（只能鼠标平移/缩放） | `src/components/MindMapCanvas.tsx` | 键盘用户无法操作画布 | 方向键平移 + `+/-` 缩放 |

---

## 5. 改进建议（非缺陷）

> 这些不是「当前会坏」的问题，但能显著降低后续维护成本和事故概率。按价值排序。

### 5.1 数据层

1. **把主库从 localStorage 迁到 IndexedDB**：5MB 上限是当前大量问题的根因（图片内嵌、备份翻倍、大库保存失败）。IndexedDB 容量更大、支持事务、可存 Blob，能同时缓解 MF-020/MF-025/MF-030。
2. **撤销栈改操作日志**：现在 `commit` 存整库快照，80 步 × 大库 = 数百 MB。改成 `{type, path, before, after}` 的逆操作，内存和序列化成本都降一个数量级。
3. **同步加设备级 tombstone**：删除/重命名需要显式墓碑，否则会出现 MF-022 的「删除复活」和重命名不同步。
4. **冲突保留副本**：三方合并遇到「双方都改且无法判断新旧」时，不要静默取一侧，写一个 `*.conflict.md` 或 `*.conflict.json`，让用户决定。
5. **保存状态可视化**：把「保存中/已保存/失败/未保存」接到状态栏，失败时给出「导出备份」入口。

### 5.2 同步

1. **服务端 per-user 串行队列**：把「读 revision → 校验 → 写」包成临界区，彻底消除 MF-006。
2. **客户端同步期间冻结编辑**：或至少「合并前重读最新态」，消除 MF-001。
3. **增量同步**：现在每次上传整库快照（最大 100MB），大库下慢且容易超时。改成按文件/按块的增量 + 版本号。
4. **大文件分片上传**：PDF/视频走分片，支持断点续传和进度条。
5. **同步冲突 UI**：显示「哪台设备、什么时候、改了哪些页」，而不是一句「已合并服务器更新」。

### 5.3 安全

1. **CSP**：`default-src 'self'; script-src 'self'; connect-src 'self' https://api.deepseek.com ...`，投入最小、收益最大。
2. **上传类型白名单 + nosniff + attachment**：彻底消除 MF-003。
3. **短时预览票据**：替代 `?token=`，消除 MF-013。
4. **令牌哈希存储**：`sessions.json` 只存 `sha256(token)`，磁盘泄露也不能直接冒充。
5. **登录限流 + 异步 scrypt**：消除 MF-011。
6. **systemd 加固**：非 root、`ProtectSystem=strict`、`LoadCredential`，消除 MF-014。
7. **dev 默认 localhost**：消除 MF-015。

### 5.4 桌面端

1. **补本地 `/auth-api`**：MF-007 的修复，让桌面端真正「离线可用」。
2. **崩溃恢复 + 日志落盘**：`render-process-gone` 自动重载，主进程异常写 `userData/logs/desktop.log`。
3. **窗口状态持久化**：存 bounds，重启恢复。
4. **签名 + 自动更新**：至少本地自签，长期接 generic provider。
5. **把 `electron/` 纳入 tsc**：避免桥代码类型错误静默进入产物。

### 5.5 Android

1. **统一线程模型**：`performSync` 的本地部分、`importLibrary` 解析、`chunksOf` 全部移入 `Dispatchers.IO`/`Default`。
2. **加密存储 + 备份规则**：`EncryptedSharedPreferences`，`allowBackup=false` 或 backup rules 排除会话。
3. **事务性写入**：KbStore 四文件写入加 journal，启动时做孤儿清理。
4. **错误上报**：写失败、同步失败、解析失败至少落日志，别全部 `runCatching` 吞掉。
5. **列表计数缓存**：`chunksOf` 改成一次性 `Map`，消除 O(N²)。

### 5.6 工程化

1. **CI**：`tsc -b` + `oxlint` + Android 单测 + `vite build`，任何一项失败就阻断合并。
2. **E2E**：用 Playwright 覆盖「新建页面 → 编辑 → 刷新 → 数据还在」「导入/导出」「同步冲突」三条主链路。
3. **产物一致性校验**：`deploy/file-service` 与 `server/` 源码对比，防止旧产物误部署。
4. **依赖锁文件**：`package-lock.json` 已存在，建议加 `npm ci` 和依赖审计。
5. **chunk 拆分**：`index-CTQ-qIL5.js` 616KB、`pdf` 500KB、`pdf.worker` 1.3MB；PDF 相关可以动态 import，首屏只加载编辑器。

---

## 6. 修复路线图

### 第 1 周（P0，先止血）

| 顺序 | ID | 工作 | 验收 |
| --- | --- | --- | --- |
| 1 | MF-001 | 同步合并前重读最新态，或同步期间冻结编辑 | 双端编辑同一页，最后输入不丢 |
| 2 | MF-002 | `safeImageUrl` 允许同源 `/file-api/files/` | 上传图片/视频正常显示 |
| 3 | MF-003 | 上传类型白名单 + nosniff + 危险类型 attachment | `evil.html` 下载为 attachment，脚本不执行 |
| 4 | MF-004 | MCP 桥绑 127.0.0.1 + 共享密钥 | 无密钥请求 401，CORS 不再 `*` |
| 5 | MF-005 | 根路径文件要求身份 | 无令牌 `GET` 返回 404 |
| 6 | MF-006 | per-user 串行队列 + 唯一 `.part` | 并发 POST 不再丢更新/500 |
| 7 | MF-007 | 桌面端挂载 `/auth-api` + `USERS_DIR` 指向 userData | 桌面端可注册/登录/上传 |

### 第 2 周（P1，补安全与方法）

| 顺序 | ID | 工作 | 验收 |
| --- | --- | --- | --- |
| 8 | MF-011 | 异步 scrypt + 登录限流 + 假 scrypt | 12 次失败登录被限速；时序差 < 10% |
| 9 | MF-012 | 改密清理会话 | 旧 token 调 verify 返回 401 |
| 10 | MF-013 | 短时预览票据 | 预览 URL 不再含长效令牌 |
| 11 | MF-014 | systemd 非 root + 令牌注入 | `systemctl cat` 无明文令牌 |
| 12 | MF-015 | dev 默认 localhost | 局域网访问被拒绝 |
| 13 | MF-016 | 删除旧产物 + Node 校验 | 部署路径唯一 |
| 14 | MF-017 | 多标签 `storage` 提示 | 双标签编辑有冲突提示 |
| 15 | MF-018 | 快捷键守卫排除 BUTTON/.tabbar | 聚焦标签按 Enter 不再加节点 |
| 16 | MF-019 | IME 守卫普查 | 中文输入确认候选不误提交 |
| 17 | MF-020 | 图片失败不内嵌大图 | 断网插图不再击穿配额 |
| 18 | MF-021 | 状态栏保存状态 | 保存失败时显示「保存失败」 |
| 19 | MF-022 | registry tombstone | 删除的仓库不再复活 |
| 20 | MF-023 | 冲突保留副本 | 双方都改时生成 conflict 文件 |
| 21 | MF-024 | SSE 收尾 flush | 无换行结尾的回答完整 |
| 22 | MF-025 | 备份频率/容量优化 | 大库保存不再因备份失败 |

### 第 1 个月（P2/P3 + 工程化）

- 数据层迁移 IndexedDB、撤销栈操作日志、增量同步。
- 服务端配额/超时/原子写/会话合并。
- 桌面端崩溃恢复、日志、签名、自动更新。
- Android IO 线程、加密存储、事务写入、列表计数缓存。
- CI + E2E + 产物一致性校验 + chunk 拆分。

---

## 7. 验证记录

### 7.1 静态检查

| 命令 | 结果 |
| --- | --- |
| `node node_modules/typescript/bin/tsc -b --pretty false` | exit 0，无错误 |
| `node node_modules/oxlint/bin/oxlint --format=github` | 45 warnings，0 errors |
| `node node_modules/vite/bin/vite.js build` | exit 0，629ms，产物 6 个 chunk |

`oxlint` 的主要告警类别：

- `react(refs)`：`MindMapCanvas.tsx:140`、`RayView.tsx:98/104`、`NoteEditor.tsx:189-194`、`App.tsx:167-249` 等在渲染期读 ref。多数是「读 ref 做派生值」的模式，不一定是 bug，但违反 React 19 的渲染纯度假设，建议后续改成 `useMemo`/`useState`。
- `react(set-state-in-effect)`：`SourcePreview.tsx:47/60`、`SettingsModal.tsx:77`、`DocSidebar.tsx:331`、`KbSourcesPanel.tsx:94`、`MindMapCanvas.tsx:170/194`、`PdfReader.tsx:132`、`RayView.tsx:147`、`NoteEditor.tsx:198`、`App.tsx:239/1485/2114`。多数是「派生状态」写法，功能上可工作，但会增加渲染次数。
- `react-hooks(exhaustive-deps)`：`SettingsView.tsx:83/90`、`SettingsModal.tsx:116`。属于「多余依赖」，不是缺失依赖，风险低。
- `react(only-export-components)`：`KbCover.tsx`、`KbBits.tsx`。只影响 Fast Refresh，不影响生产。
- `no-control-regex`：`src/lib/kb-parse.ts:91`。解析控制字符，属预期行为，可加注释抑制。

### 7.2 本地服务实测

启动：

```powershell
$env:FILE_SERVICE_PORT="8799"
$env:FILE_STORAGE_DIR="$env:TEMP\mindflow-review\files"
$env:SYNC_DIR="$env:TEMP\mindflow-review\sync"
$env:USERS_DIR="$env:TEMP\mindflow-review\users"
$env:SYNC_TOKEN="review-token-123"
node server/start.ts
```

关键结果：

| 测试 | 结果 | 对应 |
| --- | --- | --- |
| 上传 HTML 后 `GET` | `Content-Type: text/html`、`inline`、无 `nosniff` | MF-003 |
| MCP 桥无鉴权 `GET/POST` | 200，读回「私密页面」正文 | MF-004 |
| 旧版根文件无令牌 `GET` | 200，返回正文 | MF-005 |
| 两个同 `baseRevision` 的并发 POST | 都 200、同 revision，最终只保留一个 payload | MF-006 |
| 并发 POST 的 `.part` 碰撞 | 一轮 500，日志 `ENOENT rename ... .part` | MF-006 |
| 存在用户 vs 不存在用户登录耗时 | 25.8ms vs 0.5ms | MF-011 |
| 12 次失败登录 | 344ms，全部 401，无限流 | MF-011 |
| 改密后旧 token `verify` | 200 | MF-012 |
| file-api CORS 预检 | `allow-headers` 缺 `Authorization` | MF-038 |
| 未设令牌同步 | 401（与文档「不鉴权」不符） | MF-037 |
| 路径穿越 `..%2f..%2fusers.json` | 404 | 已防护 |
| 跨用户读 `users/<other>/<key>` | 404 | 已防护 |
| 未认证上传 | 401 | 已防护 |

### 7.3 模块级实测

用 Node 24 type stripping 直接运行 `note-blocks.ts` / `vault.ts` 的副本：

```json
{
  "relativeImage": null,
  "absoluteImage": "https://example.com/a.png",
  "dataImage": "data:image/png;base64,AAAA",
  "relativeVideo": null,
  "folderIds": { "first": ["nmxyr2fej09gkr"], "second": ["nmxyr2fej13ldx"], "same": false },
  "noteLink": { "text": "b", "noteId": "p2" },
  "commentRootBody": "第一段\n第二段",
  "brText": "第一行\n第二行"
}
```

对应 MF-002、MF-009、MF-010。

---

## 8. 附录

### 8.1 发现总表

| ID | 级别 | 模块 | 标题 | 位置 | 状态 |
| --- | --- | --- | --- | --- | --- |
| MF-001 | P0 | Web 同步 | 同步回拉覆盖本地未落盘编辑 | `src/lib/sync.ts:714-728` | 已确认 |
| MF-002 | P0 | Web 功能 | 相对 `/file-api` 图片不渲染 | `src/lib/note-blocks.ts:109-127` | 已实测 |
| MF-003 | P0 | 服务端安全 | 上传 HTML/SVG 存储型 XSS | `server/file-service.ts:90,193-199` | 已实测 |
| MF-004 | P0 | 服务端安全 | MCP 快照桥无鉴权 | `server/mcp-snapshot.ts:128-209` | 已实测 |
| MF-005 | P0 | 服务端安全 | 旧版根目录文件无鉴权 | `server/file-service.ts:158-171` | 已实测 |
| MF-006 | P0 | 服务端同步 | 并发写丢更新/500 | `server/sync-service.ts:92-99,230-249` | 已实测 |
| MF-007 | P0 | 桌面端 | 未挂载 `/auth-api` | `electron/main.cjs:110-131` | 已确认 |
| MF-008 | P0 | Web 数据 | 本地仓库跳过文件后删除 | `src/lib/local-vault.ts:128-135,220-233` | 已确认 |
| MF-009 | P0 | Web 数据 | Markdown 往返歧义 | `src/lib/vault.ts:42,186-201,281-289` | 已实测 |
| MF-010 | P0 | Web 状态 | 文件夹 ID 不稳定 | `src/lib/vault.ts:342-355` | 已实测 |
| MF-011 | P1 | 服务端安全 | 登录无限流 + scryptSync + 时序枚举 | `server/auth-service.ts:63-65,231-264` | 已实测 |
| MF-012 | P1 | 服务端安全 | 改密不失效旧会话 | `server/auth-service.ts:289-330` | 已实测 |
| MF-013 | P1 | 安全 | 令牌走 `?token=` URL | `src/lib/kb-files.ts:26-30` | 已确认 |
| MF-014 | P1 | 部署 | systemd root + 明文令牌 | `deploy/install.sh:90-109` | 已确认 |
| MF-015 | P1 | 开发环境 | dev/preview 0.0.0.0 + allowedHosts | `vite.config.ts:168-182` | 已确认 |
| MF-016 | P1 | 部署 | 旧产物 + Node 下载无校验 | `deploy/file-service/*`、`install.sh:33` | 已确认 |
| MF-017 | P1 | Web 数据 | 多标签页无冲突感知 | `src/lib/library.ts:652-664` | 已确认 |
| MF-018 | P1 | Web 交互 | 全局快捷键与按钮/标签冲突 | `src/App.tsx:1922-1936` | 已确认 |
| MF-019 | P1 | Web 交互 | IME Enter 误提交 | `src/components/DocSidebar.tsx:361-366` 等 | 已确认 |
| MF-020 | P1 | Web 数据 | 图片失败回退 data URL 击穿配额 | `src/components/NoteEditor.tsx:470-478` | 已确认 |
| MF-021 | P1 | Web 状态 | 状态栏恒显示已保存 | `src/components/StatusBar.tsx:26-30` | 已确认 |
| MF-022 | P1 | Web 同步 | 仓库删除/重命名不同步 | `src/lib/sync.ts:592-608` | 已确认 |
| MF-023 | P1 | Web 同步 | 双方都改且 updated 相同取本地 | `src/lib/sync.ts:465-470` | 已确认 |
| MF-024 | P1 | Web 模型 | SSE 尾行丢失 | `src/lib/model-client.ts:425-431,466-475` | 已确认 |
| MF-025 | P1 | Web 存储 | 备份翻倍写，配额更早耗尽 | `src/lib/library.ts:652-664` | 已确认 |
| MF-026 | P2 | Web 边界 | 深树递归栈溢出 | `src/lib/library.ts:686-704` | 已确认 |
| MF-027 | P2 | Web 数据 | zip 导出 `..` 文件夹名 | `src/lib/vault.ts:29-34` | 已确认 |
| MF-028 | P2 | Web 存储 | `dbPromise` 失败永不重置 | `src/lib/kb-store.ts:15-47` | 已确认 |
| MF-029 | P2 | Web 检索 | 单字 CJK 停用词/片段定位 | `src/lib/kb-search.ts:19-29,93-97` | 已确认 |
| MF-030 | P2 | Web 性能 | 撤销栈存 80 份整库快照 | `src/App.tsx:307-336` | 已确认 |
| MF-031 | P2 | Web 同步 | 打开页面触发同步 | `src/App.tsx:938-947` | 已确认 |
| MF-032 | P2 | 服务端 | 500 回显内部错误 | `server/auth-service.ts:333-338` | 已确认 |
| MF-033 | P2 | 服务端 | `users.json`/`sessions.json` 0644 | `server/auth-service.ts:84-90,105-111` | 已确认 |
| MF-034 | P2 | 服务端 | 上传无配额/超时 | `server/file-service.ts:28` | 已确认 |
| MF-035 | P2 | 服务端 | 元信息/快照非原子写 | `server/file-service.ts:121-123` | 已确认 |
| MF-036 | P2 | 服务端 | 并发登录会话丢失 | `server/auth-service.ts:258-260` | 已确认 |
| MF-037 | P2 | 服务端 | 无令牌同步 401 与文档不符 | `server/sync-service.ts:67-75` | 已实测 |
| MF-038 | P2 | 服务端 | CORS 缺 `Authorization` | `server/file-service.ts:281` | 已实测 |
| MF-039 | P2 | 服务端 | `readSlot` loaded 竞态 | `server/sync-service.ts:77-90` | 已确认 |
| MF-040 | P2 | 服务端 | 100MB body 全量进内存 | `server/sync-service.ts:30,115-131` | 已确认 |
| MF-041 | P2 | 开发工具 | mock 服务全网卡/无体上限 | `mock/model-server.mjs:152-153` | 已确认 |
| MF-042 | P2 | 桌面端 | 无 CSP | `index.html:1-15` | 已确认 |
| MF-043 | P2 | 桌面端 | 生产保留 F12 | `electron/main.cjs:392-399` | 已确认 |
| MF-044 | P2 | 桌面端 | 无崩溃恢复 | `electron/main.cjs:356-401` | 已确认 |
| MF-045 | P2 | 桌面端 | 未签名 | `electron-builder.yml:28-42` | 已确认 |
| MF-046 | P2 | 构建 | `bridge.ts` 不在 tsc | `tsconfig.app.json:25` | 已确认 |
| MF-047 | P2 | 构建 | 构建无清理 | `scripts/build-app.mjs:9-11` | 已确认 |
| MF-048 | P2 | 桌面端 | 窗口状态/日志 | `electron/main.cjs:358-374` | 已确认 |
| MF-049 | P2 | 服务端 | file-api CORS `*` | `server/file-service.ts:279` | 已确认 |
| MF-050 | P2 | Android | 主线程 I/O | `MindFlowViewModel.kt:1140-1214` | 已确认 |
| MF-051 | P2 | Android | 文件名 `+` 编码 | `KbUpload.kt:56` | 已确认 |
| MF-052 | P2 | Android | 无 scheme 地址静默回退 | `MindFlowViewModel.kt:195-200` | 已确认 |
| MF-053 | P2 | Android | 令牌明文 + allowBackup + cleartext | `AuthStore.kt:58`、`AndroidManifest.xml:8,14` | 已确认 |
| MF-054 | P2 | Android | flush 不等待 + 写失败静默 | `MindFlowViewModel.kt:1086-1095` | 已确认 |
| MF-055 | P2 | Android | KbStore 多文件无事务 | `KbStore.kt:136-161` | 已确认 |
| MF-056 | P2 | Android | 单条坏记录清空整表 | `KbStore.kt:348-356` | 已确认 |
| MF-057 | P2 | Android | 资料库每行读 chunks O(N²) | `KbScreen.kt:202` | 已确认 |
| MF-058 | P2 | Android | SyncClient 畸形响应未捕获 | `SyncClient.kt:105-132` | 已确认 |
| MF-059 | P2 | Android | 导图布局每次编辑重算 | `MapPreview.kt:111` | 已确认 |
| MF-060 | P2 | Android | mergeChunks 整组替换 | `SyncEngine.kt:343-379` | 已确认 |
| MF-061 | P2 | Android | 重命名冲突重复页面 | `SyncEngine.kt:245-264` | 已确认 |
| MF-062 | P2 | Android | 同步后撤销复活 | `MindFlowViewModel.kt:1579-1584` | 已确认 |
| MF-063 | P3 | Android | emoji 截断 | `VaultCodec.kt:171` | 待复核 |
| MF-064 | P3 | Android | normalizeHttpUrl query | `SyncClient.kt:58-68` | 待复核 |
| MF-065 | P3 | Android | collectRayHits 主线程 BM25 | `MindFlowViewModel.kt:1058-1083` | 已确认 |
| MF-066 | P3 | Android | 令牌明文回显 | `SettingsScreen.kt:794-798` | 已确认 |
| MF-067 | P3 | Android | queued/parsing 同步跳过 | `SyncEngine.kt:53-55,448-452` | 待复核 |
| MF-068 | P2 | Web 状态 | 标签持久化写失败静默 | `src/App.tsx:2104-2110` | 已确认 |
| MF-069 | P2 | Web 状态 | kb-meta 缓存跨标签过期 | `src/lib/kb-meta.ts:8,32-45` | 待复核 |
| MF-070 | P3 | Web 交互 | PDF 页码逐字符跳转 | `src/components/PdfReader.tsx:542-550` | 已确认 |
| MF-071 | P3 | Web 交互 | Ray 重新生成/删除未串行化 | `src/components/RayView.tsx:452-458` | 已确认 |
| MF-072 | P3 | Web 交互 | 异步插图后面板关闭 | `src/components/NoteEditor.tsx:481-519` | 已确认 |
| MF-073 | P3 | Web 清理 | 短定时器未清理 | `src/components/NoteEditor.tsx:268-272` | 已确认 |
| MF-074 | P3 | Web 检索 | 搜索防抖依赖 sources | `src/components/KbSourcesPanel.tsx:102-116` | 已确认 |
| MF-075 | P3 | Web 布局 | 截断末行变空行 | `src/lib/layout.ts:148-150` | 待复核 |
| MF-076 | P3 | Web 可访问性 | 画布键盘可达性不足 | `src/components/MindMapCanvas.tsx` | 已确认 |
| MF-077 | P1 | Android | 流式 `finish_reason: null` 误判 | `ModelClient.kt:270-271` | 已实测 |

### 8.2 已排除的误报

| 原报告 | 结论 | 复核依据 |
| --- | --- | --- |
| A-01「Android 保留悬空 noteId，PC 删除」 | **误报** | `VaultCodec.kt:486-509` 的 `resolveNoteLinks` 在 `target == null` 时把 `noteId` 置 null，与 PC `vault.ts:395-396` 的 `delete node.noteId` 行为一致；`resolveNoteLinks` 在解析入口 `VaultCodec.kt:151` 被调用。两端不会因此产生签名抖动。 |
| C-14「文件预览令牌放 URL」 | 与 MF-013 重复 | 合并为一条，避免重复计数。 |
| E-03「令牌走 URL」 | 与 MF-013 重复 | 同上。 |
| S-07「并发登录丢会话」 | 降级为 P2 | 代码上存在交错窗口，但需要「pruneSessions 产生新数组」才触发；未做并发实测，保留为 P2 而非 P1。 |
| A-10「单条坏记录清空整表」 | 保留为 P2，但标记「坏记录来源待确认」 | 行为确认，正常流程是否会产生缺字段记录未确认。 |

### 8.3 已检查但未发现问题的点

- **XSS（inline-markdown）**：`safeHref` 只允许 `http(s)/mailto/#`，文本走 React 转义，无 `dangerouslySetInnerHTML`；`safeImageUrl` 只放行 raster data URL，SVG/HTML 被拒；iframe 仅 YouTube/Vimeo 白名单。
- **路径穿越**：`file-service` 的 `KEY_PATTERN` + `scopedPattern` 双保险；`scoped[0] !== sessionUser.userId` 校验；含 `/` 的 rest 一律 404；实测 `..%2f..%2fusers.json` 返回 404。
- **跨用户隔离**：实测 `users/<other>/<key>` 返回 404；`users/<userId>` 目录拼接本身安全。
- **模型代理白名单**：`vite.config.ts` 只转发 `PROVIDER_PRESETS` 登记的前缀；`electron/main.cjs` 同样只转发登记前缀；未登记路径 404。
- **Electron 安全开关**：`contextIsolation: true`、`nodeIntegration: false`、`sandbox: true`；无 preload/ipcMain，IPC 攻击面为零。
- **单实例锁**：`app.requestSingleInstanceLock()` + `second-instance` 聚焦，正确。
- **静态服务路径穿越**：`path.relative(root, filePath).startsWith('..')` 拦截有效；仅 GET/HEAD。
- **同步乐观并发**：`baseRevision` 不匹配返回 409；签名相同只更新基线不推送；服务器清空按首次同步合并不删除本地内容。
- **Android 同步算法**：三方合并、FNV-1a 指纹、409 重试、基线 manifest、换服务器失效均有单测覆盖（`SyncEngineMergeTest` / `SyncEngineFlowTest`）。
- **Android Compose**：LazyColumn 有 key；返回键分层正确；文本输入用 `TextFieldValue` 保留选区；无 `GlobalScope`；ray 流式 job 在 `viewModelScope` 内。
- **Android 安全**：无 `Log`/printStackTrace 泄露；无 WebView；Manifest 仅 launcher activity，无导出组件/深层链接。
- **构建产物**：`electron-builder.yml` 的 files 白名单只含 dist、electron 三件套、package.json；不会把 `node_modules`/`storage`/`.env` 打进产物。
- **上传原子性**：字节先写 `.part` 再 rename；失败清理临时文件；200MB 上限 + 413 处理正确。
- **密码存储**：scrypt 加盐；登录失败统一提示；会话 30 天过期并顺带清理。
- **Range 请求**：`^bytes=(\d*)-(\d*)$` + 边界钳制，越界 416。

### 8.4 局限与后续

1. **未做双端真机同步测试**：MF-001/MF-022/MF-023 的结论来自代码追踪，建议用两台设备（或两个浏览器 profile）做一次真实同步回归。
2. **未做 Android 真机性能剖析**：MF-050/MF-057 的主线程 I/O 结论来自代码，建议用 StrictMode `detectDiskReads`/`detectDiskWrites` 或 Perfetto 验证。
3. **未做 Electron 打包安装实测**：MF-007 的结论来自代码，建议 `npm run dist:win` 安装后实际登录/上传一次。
4. **未做渗透测试**：MF-003/MF-004/MF-005 的实测是功能级验证，不是完整攻击链；上线前建议做一次针对文件服务、认证、同步的渗透测试。
5. **未覆盖 `android/core/designsystem`**：本次只审了 `android/app`，设计系统组件未逐行看。
6. **未覆盖 `assets/ray-brand-kit`**：设计物料，不参与运行。
7. **未覆盖 `mock/model-server.mjs` 的完整协议兼容性**：只看了监听地址和请求体上限。

---

## 8.5 补充发现（TeleAI 实测新增）

### MF-077 Android 流式问答把 `"finish_reason": null` 读成字符串 `"null"`，首块即结束

- **严重度**：P1（Android 端所有 OpenAI 兼容流式服务商都受影响）
- **位置**：`android/app/src/main/java/com/mindflow/app/ray/ModelClient.kt:270-271`、`:101-109`
- **类型**：流式解析缺陷
- **置信度**：高（真实 TeleAI + 本地 mock SSE 对照实验）
- **验证**：【实测】mock 带 `"finish_reason": null` → 空内容；去掉该字段 → 正常返回 `Hello from mock`

**现象**：Android 的 `finishReasonOf` 使用 `optString("finish_reason", "")`。Android `org.json` 对 JSON `null` 的 `optString` 返回字符串 `"null"`，而不是 fallback。TeleAI（以及 DeepSeek/OpenAI 等常见服务商）在每个 chunk 里都带 `"finish_reason": null`，于是 Android 在第一个 chunk 就 `break`，此时还没有任何 `delta.content`，最终显示「模型返回了空内容…」。

**证据**：

```kotlin
// ModelClient.kt:270-271
private fun finishReasonOf(payload: JSONObject): String =
    choiceOf(payload)?.optString("finish_reason", "").orEmpty()
```

```kotlin
// ModelClient.kt:101-109
val reason = finishReasonOf(parsed)
if (reason.isNotEmpty()) finishReason = reason
val delta = contentOf(parsed)
if (delta.isNotEmpty()) { full += delta; onDelta(full) }
if (reason.isNotEmpty()) break   // 首块 reason == "null"，直接退出
```

**修复**：

```kotlin
private fun finishReasonOf(payload: JSONObject): String {
    val choice = choiceOf(payload) ?: return ""
    val value = choice.opt("finish_reason")
    return if (value is String) value else ""
}
```

同时建议把 `contentOfValue` 里的 `value.optString("text", "")` 改成先判断 `value.opt("text") is String`，避免 `text: null` 被读成 `"null"`。

**影响**：Android 端 Ray 问答对所有常见 OpenAI 兼容流式服务商都会失败；PC 端不受影响（JS 的 `null` 是 falsy）。详细实测见 [TeleAI 接入实测报告](<C:\Users\pjr18\Documents\mindflow\docs\teleai-test-report-2026-12-23.md>)。

---

## 9. 结语

这份报告里的 P0 问题大多不是「重构级」的，而是「几行到几十个文件」的修复：

- MF-002 是一个正则白名单的补充；
- MF-003 是服务端响应头 + 类型白名单；
- MF-004 是绑定地址 + 一个共享密钥；
- MF-005 是根路径加一行鉴权；
- MF-006 是一个 per-user 队列 + 随机临时文件名；
- MF-007 是 bridge 多导出两个符号 + main 多一个路由；
- MF-008 是删除清单排除未读取文件；
- MF-009 是定界符加 nonce；
- MF-010 是 ID 生成规则改成路径派生；
- MF-001 是合并前重读一次最新态。

建议按第 6 节的路线图，先花一周把 P0 止血，再花一周把 P1 的安全与方法补上，最后用一个月做数据层和工程化。这样既能解决用户当前最痛的「图片不显示/桌面不能登录/同步丢数据」，也能把后续事故的地板抬起来。

---

*报告生成：2026-12-22 · 审查者：MindFlow 代码审查小组（5 个子代理 + 主代理）*
*原始分区报告：`.review/01-core-lib.md` ~ `.review/05-desktop.md`*
