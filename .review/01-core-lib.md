# src/lib 核心逻辑审查

审查范围：`src/lib/` 全部 24 个文件（重点 library / vault / local-vault / sync / auth / model-client / kb-* / note-blocks / inline-markdown / vault-zip / tree / layout / ray-sessions / ui-settings / mcp-export），并按需回读 `src/types.ts`、`src/App.tsx`、`src/components/LibraryFileModal.tsx` 的调用点。只读审查，未修改任何源码。

## 结论摘要

整体质量中上：持久化层有逐级回退（主库 → 备份 → 旧版键 → 示例库），Markdown 编解码刻意做了「能进能出」的白名单处理，inline-markdown / note-blocks 的链接与 data URL 白名单到位，BM25 与撤销栈按页隔离的实现基本正确，AbortController 超时普遍有清理。最严重的三个问题：

1. **本地文件夹仓库会静默丢弃并随后删除超大/超量 .md**（local-vault.ts 读跳过 + 按清单删除，磁盘数据丢失，C-01）。
2. **同步回拉会用「同步开始时」的快照覆盖本地，且 App 随即从 localStorage 重载内存**，用户正在输入的最后一段内容可被冲掉（C-02）。
3. **多标签页无任何冲突感知**，两个标签同写一个仓库即最后写入者获胜（C-03）。

## 缺陷清单

### C-01 本地仓库读取静默跳过超大/超量文件，随后按清单删除（数据丢失）
- 严重度：高；类型：缺陷（数据丢失）；置信度：高
- 位置：`src/lib/local-vault.ts:128-135`、`src/lib/local-vault.ts:220-233`
- 现象/触发条件：仓库绑定本地目录（storage: 'dir'）后，`readLocalVault` 对 `file.size > 4MB` 或累计超过 5000 个的 .md **静默 continue**，这些文件不进入 `vault.files`；而 `writeLocalLibrary` 会删除「上次清单里有、这次没有」的文件。只要发生一次重新读取（`reloadLocalVault`、切走再切回仓库、setup 重进），超大页面就会从界面消失，并在下一次保存时被 `removeEntry` 从磁盘删掉。
- 代码证据：
```ts
// local-vault.ts:128-135
if (entry.kind !== 'file' || !/\.md$/i.test(entry.name)) continue
if (count >= MAX_FILES) continue
try {
  const file = (await entry.getFile()) as File
  if (file.size > MAX_FILE_BYTES) continue   // 静默跳过，无任何提示
  const text = await file.text()
  files[prefix ? `${prefix}/${entry.name}` : entry.name] = text
```
```ts
// local-vault.ts:220-233
const nextFiles = new Set(Object.keys(vault.files))
let removed = 0
for (const path of previousFiles) {
  if (nextFiles.has(path)) continue
  try {
    const parts = path.split('/')
    const name = parts.pop() as string
    const dir = await directoryOf(parts.join('/'))
    await dir.removeEntry(name)   // 超大页面在此被删
    removed += 1
```
- 影响：一旦某页序列化后超过 4MB（长文档、把 base64 图片当正文粘贴等），重新读取后该页从界面消失，再保存即从磁盘物理删除；超过 5000 页的仓库同理。属不可逆数据丢失。
- 建议修复：读跳过时收集 `skipped: string[]` 并向 UI 告警；`writeLocalLibrary` 的删除清单改为「本次实际读取并写入的文件 ∪ 上次清单中本次仍存在的文件」，对未读取（超大/超量）的文件一律不删；或写入前先按上限分块/提示用户拆分。

### C-02 同步回拉用陈旧快照覆盖本地，重载内存冲掉未落盘编辑（并发丢字）
- 严重度：高；类型：缺陷（并发/数据丢失）；置信度：高
- 位置：`src/lib/sync.ts:714-728`、`src/App.tsx:489-508`
- 现象/触发条件：自动同步开启时，编辑停顿 6 秒触发 `runSync`。`buildSyncPayload` 在开头读取 localStorage 得到 `local`；随后 `/meta`、`/data` 网络往返期间用户继续输入（240ms 防抖未到，未写入 localStorage）。`applyPayload` 直接把基于陈旧 `local` 算出的 `merged` 写回 localStorage；`markSyncApplied` 又让 App 的 effect 用 `loadLibrary()` 重载整个库内存态——用户最后几次按键被覆盖，撤销栈里也没有对应记录。
- 代码证据：
```ts
// sync.ts:714-728
async function applyPayload(merged: SyncPayload, local: SyncPayload): Promise<boolean> {
  const vaultWrites: Array<[string, string]> = []
  for (const [id, vault] of Object.entries(merged.vaults)) {
    if (vaultSignature(vault) === vaultSignature(local.vaults[id] ?? emptyVault())) continue
    vaultWrites.push([id, JSON.stringify(vault)])   // local 是同步开始时的快照
```
```tsx
// App.tsx:491-498
subscribeSyncApplied(() => {
  const registry = loadVaultRegistry()
  vaultsRef.current = registry
  vaultIdRef.current = registry.currentId
  setVaults(registry)
  const loaded = loadLibrary(registry.currentId)   // 用磁盘态覆盖内存态
  libRef.current = loaded
  setLib(loaded)
```
- 影响：输入中的最后一段内容丢失（无 toast、无撤销可救）；高频编辑 + 慢网络时窗口更大。
- 建议修复：`applyPayload` 写回前重读 localStorage 与 `merged` 再比对一次，或把「合并结果 vs 当前磁盘最新态」再做一次合并；App 的 applied effect 在重载前检查 `libRef` 与磁盘签名，不一致时提示或先落盘再重载。

### C-03 多标签页同时编辑无任何冲突感知（最后写入者获胜）
- 严重度：中；类型：缺陷（并发）；置信度：高
- 位置：全仓检索 `addEventListener('storage'` / `BroadcastChannel` 无匹配；相关写入点 `src/lib/library.ts:652-664`、`src/App.tsx:403-448`
- 现象/触发条件：同一浏览器的两个标签打开同一仓库，各自编辑后 240ms 防抖写 localStorage，后写覆盖先写，无提示、无合并；知识库 IndexedDB 同理（`kb-store.ts` 各 put 直接覆盖同 id）。
- 代码证据：
```ts
// library.ts:652-664
export function saveLibrary(lib: Library, vaultId: string = DEFAULT_VAULT_ID) {
  const key = vaultKeyOf(vaultId)
  const backupKey = vaultBackupKeyOf(vaultId)
  const payload = JSON.stringify(serializeVault(lib))
  try {
    const previous = localStorage.getItem(key)
    if (previous) localStorage.setItem(backupKey, previous)
  } catch { /* 备份失败不阻断正常保存 */ }
  localStorage.setItem(key, payload)   // 无 storage 事件回读，无版本号
```
- 影响：双标签并发编辑时静默丢一方的改动；用户无从知晓。
- 建议修复：监听 `window 'storage'` 事件（跨标签唯一原生通道）或 `BroadcastChannel`，检测到其他标签写入时提示「内容已在其他窗口更新」并提供「重载/保留本地」选择；至少在文档中说明不支持多标签。

### C-04 Markdown 库往返有损/歧义：字面量被误解析（数据正确性）
- 严重度：中；类型：缺陷；置信度：高
- 位置：`src/lib/vault.ts:186-201`（note 链接误判）、`src/lib/vault.ts:42`（`<br>` 反转义）、`src/lib/vault.ts:216-230` 与 `281-289`（注释块误判）
- 现象/触发条件：
  1. 节点标题恰好是 `[某标题](某页.md)` 形状时，`parseItem` 把它当成笔记关联，读回后节点被写入 `noteId`，数据被改写（用户没建过关联）。
  2. 标题/正文里的字面 `<br>` 在 `blockText` 里被统一换成 `\n`，往返后原文变化。
  3. 文档正文或导图正文里恰有一行 `<!--note` / `<!--outline` / `<!--body`，解析器会把它当结构注释吞掉后续内容，直到 `-->`。
- 代码证据：
```ts
// vault.ts:187-192
const noteLink = /^\[([^\]]*)\]\(([^)]+\.md)\)$/.exec(content)
if (noteLink) {
  node.text = blockText(noteLink[1].trim())
  node.noteId = `@${noteLink[2]}`      // 字面量文本被当成关联
  return node
}
```
```ts
// vault.ts:42
const blockText = (text: string) => text.replace(/<br\s*\/?>/gi, '\n')
```
```ts
// vault.ts:281-289
if (trimmed === '<!--outline') {
  outlineLines = []
  i += 1
  while (i < rest.length && rest[i] !== '-->') { outlineLines.push(rest[i]); i += 1 }
```
- 影响：用户合法文本被静默改写；正文含上述字面量的页面在重新读取后内容缺失（被注释解析吞掉），属数据损坏。
- 建议修复：note 链接解析改为「仅当目标路径确实存在于本库 files 且与序列化格式一致」或序列化时给链接加不可冲突的标记（如 `<!--note:path-->`）；注释标记改为带随机 nonce 的定界符；`<br>` 反转义仅在「本应用写出的 `<br>`」上下文生效（或序列化时转义用户原文里的 `<br`）。

### C-05 BM25 分词：单字 CJK 不查停用词（检索质量）
- 严重度：中；类型：缺陷（检索质量）；置信度：高
- 位置：`src/lib/kb-search.ts:19-29`
- 现象/触发条件：中文二元组会过滤停用词（`'的'` 等），但单字 run 直接 push、不查 `STOPWORDS`；于是「的/了/是/我/你…」这些单字被完整索引进 tf/df，单字查询会命中大量含「的」的片段，噪声大；索引体积也被无意义单字撑大。
- 代码证据：
```ts
// kb-search.ts:19-29
const cjkRuns = lower.match(/[\u4e00-\u9fff]+/g) ?? []
for (const run of cjkRuns) {
  if (run.length === 1) {
    result.push(run)          // 单字不查停用词
    continue
  }
  for (let index = 0; index < run.length - 1; index += 1) {
    const bigram = run.slice(index, index + 2)
    if (!STOPWORDS.has(bigram)) result.push(bigram)
  }
}
```
- 影响：无意义单字进入索引，查询「的」「是」返回大量低相关片段；对真实查询影响较小，属质量损耗。
- 建议修复：`if (run.length === 1) { if (!STOPWORDS.has(run)) result.push(run); continue }`。

### C-06 流式解析丢弃缓冲区尾行、收到 finish_reason 即取消 reader（模型客户端）
- 严重度：中；类型：缺陷；置信度：高
- 位置：`src/lib/model-client.ts:425-431`、`src/lib/model-client.ts:466-475`
- 现象/触发条件：SSE 流以 `data: {...}`（无换行）结尾时，`done` 分支直接 `break`，`buffer` 里最后一条未处理的数据行被丢弃，回答尾部丢失；任何 chunk 带 `finish_reason` 就把 `finished` 置真并 `reader.cancel()`，若服务商在 finish_reason 之后还有内容（部分网关如此），剩余 delta 全部丢失。
- 代码证据：
```ts
// model-client.ts:425-431
while (!finished) {
  const { done, value } = await reader.read()
  if (done) break                 // buffer 中未换行的最后一行被丢弃
  resetTimer()
  buffer += decoder.decode(value, { stream: true })
```
```ts
// model-client.ts:466-475
if (reason) finished = true       // 收到结束标记即收尾
...
if (finished) {
  try { await reader.cancel() } catch { /* 忽略取消异常 */ }
}
```
- 影响：回答末尾若干字丢失（用户可见的回答不完整）；不同服务商下表现不一致，难排查。
- 建议修复：`done` 后先 `buffer += decoder.decode()` 再按现有行处理循环收尾；`finish_reason` 只记录不立即结束，继续读到 `[DONE]` 或流结束（可设短宽限期）。

### C-07 注销/校验用相对路径，自定义账户服务器时打错地址（正确性）
- 严重度：低；类型：缺陷；置信度：高
- 位置：`src/lib/auth.ts:145-155`、`src/lib/auth.ts:168-173`
- 现象/触发条件：`logout` 与 `verifySession` 硬编码相对路径 `/auth-api/...`，而 `authBaseUrl()` 在设置了自定义账户服务器（`mindflow.auth.server.v1`）时会拼成绝对地址；此时注销/校验请求打到页面同源而非账户服务器，注销静默失败（本地会话仍被清，问题被 `.catch` 掩盖），校验永远「无法验证」。另外 logout 的 fetch 没有超时，可能挂起。
- 代码证据：
```ts
// auth.ts:148-153
await fetch('/auth-api/logout', {          // 应为 authBaseUrl() + '/logout'
  method: 'POST',
  headers: { Authorization: `Bearer ${session.token}` },
}).catch(() => { /* 注销令牌失败也清本地会话 */ })
```
```ts
// auth.ts:170
const response = await fetch('/auth-api/verify', { ... })
```
- 影响：自定义服务器部署下服务端注销不生效（令牌可能继续有效）；校验功能失效。
- 建议修复：两处改用 `authBaseUrl()` 拼接；logout 加 10s AbortController。

### C-08 深树递归无深度上限，导入超深嵌套可栈溢出（边界）
- 严重度：低；类型：缺陷（边界）；置信度：中
- 位置：`src/lib/library.ts:697-704`（revealPath）、`src/lib/library.ts:686-694`（flattenNodes）、`src/lib/library.ts:292-309`（embedImages）、`src/lib/vault.ts:203-247`（parseOutline 由缩进造树）
- 现象/触发条件：`parseOutline` 的层级完全由缩进决定，导入一个缩进极深的 .md（或手工构造/恶意 JSON 库）可造出几千层深的块树；随后 `revealPath`/`flattenNodes`/`embedImages`/`normalizeBlock`/`walkNodes` 等递归遍历直接 RangeError，页面白屏或迁移中断。
- 代码证据：
```ts
// library.ts:697-704
export function revealPath(root: Block, id: string): string[] | null {
  if (root.id === id) return []
  for (const child of root.children) {
    const path = revealPath(child, id)    // 无深度保护
    if (path) return [root.id, ...path]
  }
  return null
}
```
- 影响：单个畸形文件可让整个应用崩溃；概率低但触发成本低。
- 建议修复：parseOutline 限制最大层级（如 64，超过的降级为同级）；遍历函数改显式栈或加深度参数上限。

### C-09 三方合并「双方都改且 updated 相同」固定取本地（同步正确性）
- 严重度：低；类型：缺陷；置信度：中
- 位置：`src/lib/sync.ts:419-422`、`src/lib/sync.ts:465-470`
- 现象/触发条件：`mergeVault` 双方都改且内容不同时用 `updatedOf()` 比较 frontmatter 的 `updated:`；两边都没有 `updated:`（或数值相同）时固定取本地，远端改动静默丢失；`updatedOf` 用行首正则抽取 `updated:`，正文里恰好出现 `updated: 123` 的行也会干扰判断（虽然只匹配行首，风险有限）。
- 代码证据：
```ts
// sync.ts:465-470
if (localChanged && remoteChanged) {
  if (localText === undefined) value = remoteText
  else if (remoteText === undefined) value = localText
  else if (localText === remoteText) value = localText
  else value = updatedOf(remoteText) > updatedOf(localText) ? remoteText : localText
```
- 影响：时钟相同/缺 updated 时远端改动丢失；概率低（需要同毫秒级 updated 且内容不同）。
- 建议修复：比较结果相等时改为「保留两者」策略（如目录级保留远端、本地标记冲突）或至少记日志；`updatedOf` 限定只在 frontmatter 区段内抽取。

### C-10 makeSnippet 过滤单字词，单字 CJK 查询永远回退头部截断（检索质量）
- 严重度：低；类型：缺陷（检索质量）；置信度：高
- 位置：`src/lib/kb-search.ts:93-97`
- 现象/触发条件：`terms` 过滤 `term.length > 1`，单字 CJK 查询（如「水」「的」）没有可用定位词，`index` 保持 -1，直接返回前 140 字加省略号，命中位置完全错位。
- 代码证据：
```ts
// kb-search.ts:95-97
const terms = [...new Set([query.trim(), ...tokenize(query)])]
  .filter((term) => term.length > 1)
  .sort((a, b) => b.length - a)
```
- 影响：单字查询的片段展示无意义；多字查询不受影响。
- 建议修复：单字 CJK 也允许参与定位（可先查 bigram 命中再回退单字）。

### C-11 IndexedDB 打开失败后 dbPromise 永不重置，KB 功能永久失效（可靠性）
- 严重度：低；类型：缺陷（可靠性）；置信度：中
- 位置：`src/lib/kb-store.ts:15-47`
- 现象/触发条件：`openDb` 把 Promise 缓存进模块级 `dbPromise`；`onblocked`（其他标签占用旧版本库）或 `onerror` reject 后，该 Promise 永久处于 rejected 状态，后续所有 `putSource`/`listChunks` 等都直接抛同一错误，只能刷新页面恢复。
- 代码证据：
```ts
// kb-store.ts:15-22
function openDb(): Promise<IDBDatabase> {
  if (dbPromise) return dbPromise
  dbPromise = new Promise((resolve, reject) => {
    ...
    request.onblocked = () => reject(new Error('知识库数据库被其他页面占用'))
```
- 影响：升级数据库版本期间另一标签打开时，本标签知识库功能（导入/检索/问答）全部失败且无自愈。
- 建议修复：失败时 `dbPromise = null` 并允许重试；`onblocked` 时提示用户关闭其他标签。

### C-12 流式请求无总时长上限（模型客户端/资源占用）
- 严重度：低；类型：缺陷（性能/可靠性）；置信度：高
- 位置：`src/lib/model-client.ts:377-383`
- 现象/触发条件：`resetTimer` 每个 chunk 重置 90s 超时，服务端每 89s 吐一个空 chunk 即可让请求无限进行，占住连接与内存；UI 只能靠用户手动停止。
- 代码证据：
```ts
// model-client.ts:377-383
const resetTimer = () => {
  window.clearTimeout(timer)
  timer = window.setTimeout(() => { timedOut = true; controller.abort() }, timeoutMs)
}
```
- 影响：慢速服务商/异常网关下请求永不超时。
- 建议修复：改为「空闲超时 + 总时长上限」双闸（总上限如 10 分钟）。

### C-13 同步载荷对 `files` 只做对象类型判断，数组可混入（健壮性）
- 严重度：低；类型：缺陷（健壮性）；置信度：中
- 位置：`src/lib/sync.ts:264-265`、`src/lib/sync.ts:817-820`
- 现象/触发条件：`typeof parsed.files !== 'object'` 对数组同样为 true，恶意/损坏的服务器响应把 `files` 传成数组时，`Object.entries` 遍历数字键，`vault.files` 变成数字键映射，随后的 `serializeLibrary`/签名计算行为异常（不会崩但数据错乱）。
- 代码证据：
```ts
// sync.ts:264-265
if (!parsed || typeof parsed !== 'object' || typeof parsed.files !== 'object') return null
```
- 影响：仅影响同步远端数据来源异常的场景，自建服务器可控；风险低。
- 建议修复：加 `!Array.isArray(parsed.files)` 判断（`sanitizeRemote` 处同样）。

### C-14 文件预览令牌放 URL query（安全提示）
- 严重度：低；类型：安全；置信度：中
- 位置：`src/lib/kb-files.ts:26-30`、`src/lib/note-blocks.ts:116-120`
- 现象/触发条件：令牌以 `?token=` 出现在预览 URL 中，仅限同源 `/file-api`（`withFileToken` 有同源前缀校验，处理得当）；但 URL 会进入 Markdown 源码、同步载荷与浏览器历史，若正文里手写 `/file-api/files/...` 的链接则不带令牌（取决于服务端是否公开读），令牌本身不随库同步（`fileUrlOf` 刻意不含令牌，设计正确）。
- 代码证据：
```ts
// kb-files.ts:26-30
export function filePreviewUrl(key: string): string {
  const token = loadAuthToken()
  const base = fileUrlOf(key)
  return token ? `${base}?token=${encodeURIComponent(token)}` : base
}
```
- 影响：同源限制下风险有限；主要残留风险是服务端对 `/file-api/files/*` 的默认鉴权策略（若默认公开，账户文件可被同源任意页面读取）。
- 建议修复：确认服务端默认拒绝无令牌读取；预览 URL 改为短期一次性 ticket。

## 改进建议（非缺陷，按价值排序）

1. **同步前重读本地最新态**（涉及行为变更）：`applyPayload` 写回前重读 localStorage，把「合并结果 vs 当前磁盘」再做一次合并，消除 C-02 窗口。（高价值）
2. **本地仓库跳过文件显式化**（涉及行为变更）：读跳过收集 skipped 列表并告警、写盘不删未读取文件，直接消除 C-01。（高价值）
3. **多标签页冲突提示**（涉及行为变更）：监听 `storage` 事件，检测到外部写入时提示「内容已在其他窗口更新」。（中价值）
4. **Markdown 定界符加 nonce**（涉及行为变更）：`<!--note`/`<!--outline`/`<!--body` 改成 `<!--mf-note-<id>` 形式，消除 C-04 的字面量误判。（中价值）
5. **递归遍历改显式栈 + 深度上限**（行为不变）：消除 C-08。（中价值）
6. **流解析收尾处理 buffer**（行为微调）：消除 C-06 尾行丢失。（中价值）
7. **单字 CJK 停用词过滤**（行为微调）：一行修复 C-05。（低价值但零成本）
8. **dbPromise 失败重置**（行为不变）：消除 C-11。（低价值）

## 已检查但未发现问题的点

- **XSS（inline-markdown）**：`safeHref` 协议白名单（http/https/mailto/#），`javascript:`、`data:`、`//host` 均被拒；文本一律走 React 转义，无 `dangerouslySetInnerHTML`。确认安全。
- **图片/媒体协议**：`safeImageUrl` 的 data URL 仅放行 png/jpeg/gif/webp base64，SVG/HTML 被拒；`videoSource` 的 iframe src 仅由 `[\w-]` / `\d+` 捕获拼出，无注入面。确认安全。
- **SSRF/开放代理**：模型代理前缀在 `model-providers.ts` 里是写死的白名单（vite.config 按 `proxyPrefix` 转发），自定义服务商只能直连用户自填地址；`fetchUrlContent` 是用户主动输入 URL 的浏览器直连，无服务端代理面。未发现开放代理。
- **原型链污染**：所有 `JSON.parse` 结果均按 `unknown` + 显式字段读取，`mergeLibraries`/`normalize` 用白名单重建对象，未见 `__proto__`/`constructor` 直赋值。
- **zip 导入穿越**：JSZip 路径规范化，`parseLibrary` 按 `/` 拆分只读内存，无写盘面。
- **撤销栈按页隔离**：`commit` 的 scope 默认当前 doc id，结构/导入传 `'library'`；`undo`/`redo` 均校验 `entry.scope !== 'library' && entry.scope !== activeId` 时拒绝，跨页误撤被挡住。确认正确。
- **BM25 公式**：k1=1.2、b=0.75、idf `log(1+(N-df+0.5)/(df+0.5))`、长度归一化实现正确。
- **备份回退链**：`loadLibrary` 主库 → 备份 → 旧 JSON 键 → v2 → v1 逐级回退，每级 try/catch，损坏不扩散。确认健壮。
- **AbortController 清理**：sync/auth/model-client/kb-parse 的超时与 signal 解绑均在 `finally` 处理，未见泄漏。

## 疑似但未确认（附验证方法）

- **合并对「本地删除 + 远端未改」尊重删除、「本地删除 + 远端改」取远端**（sync.ts:514-520）：逻辑上自洽，但双设备实测（设备 A 删页、设备 B 改同一页再同步）时删除是否最终传播，需要真机验证。
- **note 链接按标题兜底匹配**（vault.ts:389-394）：两个同名页面时 `titleToId` 取第一个，可能错误关联到非目标页。用「两个同名 .md + 跨目录引用」导入验证。
- **kb-meta 模块级 cache 在多标签页过期**（kb-meta.ts:8,32-45）：另一标签改 localStorage 后本标签 `getKbMetas` 返回旧值，直到重启。双标签改知识库名验证。
- **layout 截断省略号**：`wrapLines` 截断时对末行 `slice(0,-1)` 去掉末字符再加 `…`，若末行只有 1 字符会变成空行（layout.ts:148-150）。需超宽单字符节点触发。

## 复核清单（主代理可据此快速验证）

1. C-01：造一个 >4MB 的 .md 放进 dir 仓库目录 → 点「从磁盘重新读取」→ 页面消失 → 再编辑任意字触发保存 → 检查文件是否被删（`fsQueue` 路径，App.tsx:421-442）。
2. C-02：开自动同步，慢网络（DevTools throttle）下连续输入 → 等 6s 触发同步 → 检查最后输入是否还在（App.tsx:460-486 + sync.ts:945-946）。
3. C-03：两个标签同开一仓库，标签 A 改页 1、标签 B 改页 2，各自等防抖 → 对比两页内容。
4. C-04：文档正文写一行 `<!--outline`，保存重开，看正文是否被吞；节点标题写 `[a](b.md)` 重开，看是否变成笔记关联。
5. C-05：知识库导入含大量「的」的文本，搜「的」，看命中噪声。
6. C-06：Mock 一个以 `data: {...}`（无换行）结尾的 SSE 响应（或 finish_reason 后仍有 chunk 的网关），比对返回文本是否完整。
7. C-07：设置自定义账户服务器后点注销，确认服务端是否收到请求（Network 面板）。
8. C-08：导入缩进 2000 层的 .md，看是否 RangeError。
9. C-11：两个标签同时首次打开（触发 DB 升级阻塞），观察其中一个标签的知识库导入是否永久报错。
