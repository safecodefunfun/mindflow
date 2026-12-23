# Android 客户端审查

> 只读审查，未修改任何源码，未运行 gradle 构建。审查范围：`android/app/src/main/java/com/mindflow/app/`（sync / auth / kb / data / shell / pages / settings / ray / search / notes / content），对照 PC 端 `src/lib/sync.ts`、`src/lib/vault.ts`、`src/lib/kb-files.ts` 与 `server/file-service.ts`。所有行号均已在引用前复核。

## 结论摘要

- 同步引擎与 PC `src/lib/sync.ts` 逐条对齐度高：三方合并、FNV-1a 指纹、409 重试、基线 manifest、换服务器失效均有单测覆盖（SyncEngineMergeTest / SyncEngineFlowTest），核心算法未发现 Android 特有缺陷。
- 最集中的问题在「生命周期与协程」：ViewModel 在主线程做大量磁盘 I/O 与 JSON 解析（启动读库、每次同步的 exportAll/parse/落盘、导入解析），大库下有掉帧甚至 ANR 风险。
- 两处与 PC/server 的契约不一致会实际造成数据问题：① 悬空笔记关联 Android 保留、PC 删除，导致跨端同步抖动；② 上传文件名含空格时 Android 用 `URLEncoder`（`+`）而服务端按 `decodeURIComponent` 解码，文件名损坏。
- 一处同步配置静默失效：填写不带 scheme 的服务器地址会被 `syncServer` 回退丢弃，实际同步到账户服务器。
- 安全面：令牌明文存 SharedPreferences 且 `allowBackup=true`、默认认证地址硬编码为明文 HTTP 公网 IP；无日志泄露、无 WebView、无导出组件/深层链接，这部分干净。

## 缺陷清单

### A-01 悬空笔记关联（noteId 指向已删除页面）Android 保留、PC 删除，跨端同步抖动
- 位置：`android/app/src/main/java/com/mindflow/app/sync/VaultCodec.kt:486-509`（关键 493-501、504-508）；对照 `src/lib/vault.ts:384-401`（关键 395-396）
- 严重度：中高 | 类型：数据正确性 / PC 契约一致性 | 置信度：高（代码直接比对）
- 触发条件：节点关联的目标页面被删除（或被改名使路径/标题都匹配不上），随后 Android 与 PC 交替同步。
- 代码证据：
  - Android：`val target = pathToId[link] ?: pathToId[decodeURIComponent(link)] ?: titleToId[title] ?: titleToId[decodeURIComponent(title)]`，随后 `nextNoteId` 未命中时保持原 `@xxx.md`，`node.copy(..., noteId = nextNoteId)` 会把悬空 `@` 关联原样写回 `.md`（`[标题](缺失.md)`）。
  - PC：`if (target) node.noteId = target; else delete node.noteId` —— 解析阶段直接丢弃无法解析的关联。
- 影响：同一份 `.md` 在两端被改写成不同内容（Android 保留链接、PC 剥离链接），文件 hash 永远不一致 → 每次同步都判定「双方都改过」并互相覆盖，界面持续显示「已合并服务器更新」，链接永不收敛；Android 端还会显示指向不存在页面的节点。
- 建议修复：与 PC 对齐——`resolveNoteLinks` 在 target 为 null 时把 noteId 置 null（或降级为纯文本节点）；补一条「目标缺失」的单测（VaultCodecTest 目前只测了目标存在的情况，226-243 行）。

### A-02 ViewModel 在主线程执行磁盘 I/O 与整库 JSON 解析（启动 / 每次同步 / 导入）
- 位置：`shell/MindFlowViewModel.kt:96`（启动 `store.load()` 读整库）、`:209-224`（`kbStore.defaultKb()/sources()/metas()` 三次读文件）、`:451-472`（`importLibrary` 在对话框回调主线程解析 zip/JSON）、`:1140-1196`（`performSync` 在 Main 上 `kbStore.exportAll()` 读 4 个文件，`:1155`）、`:1199-1214`（`applyMergedPayload` 在 Main 上 `VaultCodec.parse` 整库 + `kbStore.replaceAll` 阻塞写 4 文件）、`sync/SyncStore.kt:45-50`（`saveBase` 同步 `writeText`）、`kb/KbStore.kt:326-333`（`run` 用 `future.get()` 阻塞等待写线程）
- 严重度：中高 | 类型：生命周期 / 协程 / 性能 | 置信度：高
- 触发条件：冷启动（读 library.json + 3 个 kb 文件）；每次自动/手动同步完成（exportAll + parse + 4 文件写 + base.json 写）；导入库文件。
- 代码证据：`performSync` 由 `viewModelScope.launch`（Main）直接调用，内部没有对 `applyMergedPayload` / `exportAll` / `saveBase` 做 `withContext(Dispatchers.IO)`；`KbStore.run` 提交单线程 executor 后 `future.get()` 等待，主线程被阻塞到磁盘写完成。
- 影响：库越大越明显——整库 JSON 解析 + 4 个文件原子写在主线程，资料多/页面多时同步完成瞬间掉帧，低端机有 ANR 风险；导入大 zip 时界面卡死。
- 建议修复：`performSync` 整体包 `withContext(Dispatchers.IO)`（网络层已自行切线程，注意避免重复 withContext 或确认嵌套成本）；`importLibrary` 的解析移到 IO；启动时的 kb 读取可用 `Dispatchers.IO` 的一次性初始化或接受小文件并在文档注明上限。

### A-03 资料库列表每行读一次 chunks.json，主线程 O(N) 次全文件读
- 位置：`pages/KbScreen.kt:199-205`（`chunkCount = viewModel.chunksOf(source.id)` 在 LazyColumn item 内调用）；`shell/MindFlowViewModel.kt:1278`（`chunksOf` → `kbStore.chunks(sourceId)`）；`kb/KbStore.kt:52-53`（`readList(chunksFile)` 全文件读 + 解码）
- 严重度：中 | 类型：UI 性能 | 置信度：高
- 触发条件：打开「资料库」页签，N 条资料 → 每次组合化读 N 次 chunks.json（文件随片段线性增长，总读取量 O(N²)）。
- 代码证据：`items(visible, key = { it.id }) { source -> KbSourceRow(source = source, chunkCount = viewModel.chunksOf(source.id), ...) }`。
- 影响：资料数上百时列表出现明显卡顿；每个 item 还各自解码整份 chunks.json。
- 建议修复：`refreshKb()` 时一次性读 chunks 并生成 `Map<sourceId, Int>`（或只读一次文件在内存分组），列表从 map 取值。

### A-04 不带 scheme 的同步服务器地址被静默丢弃，实际同步到账户服务器
- 位置：`shell/MindFlowViewModel.kt:195-200`（`syncServer`）；`sync/SyncClient.kt:48-56`（`normalizeBase` 把裸主机当成相对路径）；`sync/SyncStore.kt:88-99`（保存时归一化并持久化该路径）
- 严重度：中 | 类型：同步正确性 / 配置语义 | 置信度：高
- 触发条件：用户在设置里填 `192.168.1.10:8790/sync-api`（省略 http://）。
- 代码证据：`normalizeBase("192.168.1.10:8790/sync-api")` → `"/192.168.1.10:8790/sync-api"`（相对路径分支）；`syncServer` 判断 `configured.startsWith("http://")` 不成立 → `return SyncClient.normalizeBase(authStore.serverBase())`，用户输入被完全忽略；而 `SettingsScreen.kt:787` 显示的「实际使用：…」与设置里的地址不一致。
- 影响：同步数据被推到账户服务器的 `/sync-api`（可能不是用户意图）；排查困难；地址已持久化但永远不生效。
- 建议修复：Android 没有 origin 语义，裸主机应自动补 `http://`（或提示用户补 scheme）；至少在 `syncServer` 里对「形似 host:port」的输入显式报错而不是静默回退。

### A-05 服务器返回畸形响应时 SyncClient 抛未捕获运行时异常，只剩「同步失败」
- 位置：`sync/SyncClient.kt:105-132`（`meta` 只 catch IOException，`:121` `JSONObject(raw)` 可抛 JSONException）；`:134-159`（`data` 只 catch IOException，`:151` `SyncPayload.fromJson(record.optJSONObject("payload"))`）；`sync/SyncModels.kt:134-137`（`fromJson(null)` → `obj.has(...)` NPE）
- 严重度：中低 | 类型：健壮性 / 错误处理 | 置信度：高（代码路径明确）
- 触发条件：服务器 `/meta` 返回非 JSON 正文，或 `/data` 返回缺少 `payload` 字段 / payload 非对象。
- 代码证据：`catch (error: IOException)` 拦不住 `JSONException`/`NullPointerException`；异常沿 `SyncEngine.sync` 上抛，被 `MindFlowViewModel.performSync` 的 `catch (error: Exception)` 兜底成 `error.message ?: "同步失败"`（`:1189-1192`）。
- 影响：服务端数据格式问题时用户只看到「同步失败」，拿不到 PC 端「服务器返回的数据格式不正确」这类可操作的文案；NPE 路径本可提前以 Result.failure 优雅返回。
- 建议修复：`meta`/`data` 的 catch 改为 `Exception`（或补 `catch (error: org.json.JSONException)`），按既有文案返回 `Result.failure`；`SyncPayload.fromJson` 增加 `obj ?: return null` 判空。

### A-06 上传文件名含空格时服务端存错名字（`+` vs `%20` 编码不一致）
- 位置：`kb/KbUpload.kt:56`（`URLEncoder.encode(fileName, "UTF-8")` 写入 `X-File-Name`）；对照 `server/file-service.ts:81-89`（`decodeURIComponent(rawName)`）与 PC `src/lib/kb-files.ts:103`（`encodeURIComponent(file.name)`）
- 严重度：中 | 类型：PC/服务端契约一致性 / 数据正确性 | 置信度：高
- 触发条件：导入文件名含空格的资料（`报告 1.pdf`），几乎每次带空格的导入都触发。
- 代码证据：Android `URLEncoder.encode("报告 1.pdf")` → `报告+1.pdf`；服务端 `decodeURIComponent("报告+1.pdf")` → `报告+1.pdf`（`+` 不会被还原成空格）；PC 用 `encodeURIComponent` 产出 `%20`，两端结果不同。
- 影响：Android 上传的文件在服务端被存成 `+` 替代空格的错误名字（且与 PC 同步出去的记录不一致）；`name` 字段回传后本地展示也被污染。
- 建议修复：`URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")`，或改用只按 RFC 3986 百分号编码的实现，与 `decodeURIComponent`/`encodeURIComponent` 对称。

### A-07 令牌明文存 SharedPreferences + 云备份放行 + 默认明文 HTTP 地址
- 位置：`auth/AuthStore.kt:14-29`（token/userId 明文 `getString/putString`）、`:58`（`DEFAULT_SERVER = "http://111.229.195.154"`）；`AndroidManifest.xml:8`（`allowBackup="true"`）、`:14`（`usesCleartextTraffic="true"`）；`settings/SettingsScreen.kt:794-798`（同步令牌以明文文本框回显）
- 严重度：中 | 类型：安全 | 置信度：高（事实确认）
- 触发条件：任何安装（默认配置即明文 HTTP + 备份开启）；Root/云备份提取。
- 代码证据：`prefs.edit().putString(KEY_TOKEN, session.token).apply()`；manifest 同时开启 `allowBackup` 与明文流量。
- 影响：账户会话 token 可从备份包/root 直接读出；默认配置下认证与同步流量可被链路窃听；设置页令牌明文回显增加截图泄露面。PC 端 localStorage 同样不加密，属平台惯例，但 Android 有 `EncryptedSharedPreferences` 成熟方案可显著收敛风险。
- 建议修复：令牌改存 `EncryptedSharedPreferences`（或 Keystore 派生密钥的文件）；release 构建限制 cleartext（network security config 白名单）；`allowBackup=false` 或 backup rules 排除该 prefs；设置页令牌默认掩码。

### A-08 `flush()` 不等待库写入完成，且 LibraryStore 写失败被静默吞掉
- 位置：`shell/MindFlowViewModel.kt:1086-1095`（`flush` 调 `store.save(library)` 后不等待）；`data/LibraryStore.kt:38-43`（`writer.execute { runCatching { write(snapshot) } }` 吞异常）；`MainActivity.kt:61-65`（onStop 调 flush）
- 严重度：中低 | 类型：数据可靠性 | 置信度：高
- 触发条件：用户切后台后系统在 executor 写盘前杀死进程；写盘失败（磁盘满/IO 错）。
- 代码证据：`flush()` 里 `store.save(library)` 是 fire-and-forget（对比同函数里 `raySessionStore.flush()` 会等待）；`runCatching` 把写入异常完全吞掉，无日志无用户提示。
- 影响：注释声称「进入后台立即落盘」，实际存在毫秒级丢数据窗口；写失败完全静默，用户以为已保存。
- 建议修复：`flush()` 用同步写或等待 executor 任务完成；`write` 失败至少记录并向 UI 暴露「保存失败」状态。

### A-09 KbStore 多文件写入无事务，中途崩溃留下孤儿数据
- 位置：`kb/KbStore.kt:136-161`（`deleteKb` 连写 metas/sources/chunks/messages 四文件）、`:204-224`（`deleteSource` 写两文件）、`:286-302`（`replaceAll` 写四文件）
- 严重度：中低 | 类型：数据可靠性 | 置信度：高
- 触发条件：删除知识库/资料或同步落库过程中进程被杀（每两个文件写入之间都有窗口）。
- 代码证据：`writeList(metasFile, ...)` → `writeList(sourcesFile, ...)` → `writeList(chunksFile, ...)` → `writeList(messagesFile, ...)` 依次独立 rename，无回滚。
- 影响：崩溃后出现「元信息已删、资料还在」的孤儿记录；下次同步时 `mergePayload` 按 kbIds 过滤会清掉 sources（`:411`），本地列表直到下次同步前显示异常。PC 用 IndexedDB 单事务，Android 侧是尽力而为。
- 建议修复：四文件写入前先写一个 journal（或至少把「删除」改为标记 + 启动时 GC），启动加载时做一次孤儿清理（sources/chunks 的 kbId 必须命中 metas）。

### A-10 单个坏记录会让整份 JSON 被当作空表（readList 全有或全无）
- 位置：`kb/KbStore.kt:348-356`（`readList` 的 `getOrDefault(emptyList())`）；`:378-397`（`decodeMetas/decodeSources/...` 中任一 `getString` 抛 JSONException 即整表失败）
- 严重度：中低 | 类型：数据可靠性 / 健壮性 | 置信度：高（行为确认；坏记录的来源待确认）
- 触发条件：任一记录缺必填字符串字段（如 `id`/`title`），来源可能是历史数据、外部导入或 A-09 的半写状态。
- 代码证据：`(0 until array.length()).map { KbSource.fromJson(array.getJSONObject(it)) }` —— 一条记录缺 `id` 即抛 JSONException，`readList` 兜底返回空列表。
- 影响：一条坏记录让整份 sources/chunks/messages 在 UI 与同步导出中「消失」（文件仍在盘上，下次同步以本地为准回推才恢复），表现为无解释的整表清空。
- 建议修复：解码逐条 `runCatching` 过滤坏记录（与 `SyncPayload.fromJson` 的容错规则一致），坏记录计数写日志。

### A-11 导图布局每次编辑全量重算
- 位置：`pages/MapPreview.kt:111`（`remember(page.root) { computeMapLayout(page.root) }`）
- 严重度：低中 | 类型：UI 性能 | 置信度：高
- 触发条件：导图页连续输入（每次击键 `page.root` 身份变化 → 布局重算）。
- 代码证据：`remember(page.root)` 以根块引用为 key，任何文本编辑都产生新根对象，触发整图 `computeMapLayout`。
- 影响：节点数百的导图在输入时有可感知延迟；仅性能问题，不影响正确性。
- 建议修复：布局按「结构签名」（子节点 id 序列）记忆化，或按脏区域局部重算；大图时降级为节流。

## 改进建议（非缺陷，按价值排序）

1. **A-02 顺带统一线程模型**：把 `performSync` 的本地部分（exportAll/合并应用/落盘）与 `importLibrary` 解析全部移入 `Dispatchers.IO`，可一次消除 A-02/A-03 两类主线程阻塞。
2. **同步后撤销的语义**：`applyMergedPayload` 之后旧撤销条目仍在栈里，撤销会恢复「同步前」的库并经 `saveNow → scheduleAutoSync`（`MindFlowViewModel.kt:1579-1584`）在 6 秒后把合并已删除的内容推回服务器。PC 同语义，但两端都建议：同步应用后清空/标记撤销栈，或在撤销后抑制一次自动同步。
3. **重命名冲突**：路径式合并下（`SyncEngine.kt:245-264`）同页双端改名为不同名字会产出两个同内容页面（rename = 删旧路径 + 加新路径）。PC 同样；可作为后续「内容 hash 识别重命名」改进项。
4. **mergeChunks 整组替换**（`SyncEngine.kt:343-379`）：按资料 updatedAt 整组取一侧片段，双端都重新解析同一资料时另一侧片段被整组丢弃。可改为按 chunk id 合并。
5. **A-08/A-9 合并为「写入可靠性」专项**：同步落库路径（LibraryStore/KbStore/SyncStore）统一加错误上报与启动自检（孤儿清理 + 坏记录隔离）。
6. **令牌掩码**：设置页同步令牌默认掩码显示（同 A-07）。
7. **`collectRayHits`（`MindFlowViewModel.kt:1058-1083`）与 `searchKb` 在主线程做 BM25**：库大时提问/搜索框输入会卡，建议移入 `Dispatchers.Default`（KbScreen 的搜索已做，A-11 之外的遗留点）。
8. **`previewUrl` 令牌走 query**（`KbUpload.kt:102-106`）：与 PC `filePreviewUrl` 一致，属已知折衷；可后续改为短时预览票据。

## 已检查但未发现问题的点

- 三方合并核心：与 PC `sync.ts` 逐条对齐且单测覆盖——`mergeVault`（删除 vs 修改、frontmatter updated 判新旧）、`mergeFolders`（新增/删除尊重）、`mergeByUpdatedAt`、`mergeMessages`、`mergeChunks`、`mergeRegistry`（`SyncEngine.kt:211-390`；SyncEngineMergeTest）。
- FNV-1a 指纹与 PC 一致（有 `hashOf` 向量测试，含中文/大小写）；签名比较、基线 manifest 生成、换服务器基线失效（`SyncStore.kt:40-50,114-125` 的 server 归属字段）。
- 409 冲突只重试一次、第二次报「服务器数据持续变化」；签名相同只更新基线不推送；服务器清空按首次同步合并不删除本地内容（SyncEngineFlowTest 全部覆盖）。
- Markdown 编解码往返：CRLF 归一化（`VaultCodec.kt:391`）、frontmatter 解析、注释块 `-->` 转义/反转义、嵌套列表缩进栈、空行/标题兜底，均与 PC `vault.ts` 一致（VaultCodecGoldenTest / VaultCodecTest）。
- 空文件夹：序列化时显式写入 `folders`，解析时与文件路径推导目录合并还原；`mergeFolders` 正确处理空文件夹的新增/删除。
- 文件名冲突：`safeName` 替换特殊字符 + 同目录重名追加序号，与 PC 一致。
- UndoStack：80 步上限、700ms 同页同键合并、撤销/重做按页面隔离、撤销后禁用合并——与 PC `App.tsx` 语义对齐且有单测。
- LibraryCodec：v4 写入、v3/v2/v1 读取归一、导入信封兼容；LibraryTransfer 的合并导入重分配 id、覆盖导入保留 currentDocId，与 PC `mergeLibraries`/`importLibraryFile` 一致。
- Compose：LibraryScreen/KbScreen/SearchScreen 的 LazyColumn 均提供 key；返回键分层（搜索页 > 外壳 > 设置页）用嵌套 BackHandler 实现正确；文本输入用 TextFieldValue 保留选区，IME Done 动作接入提交。
- 协程：无 GlobalScope；ray 流式 job 在 `viewModelScope` 内，`stopRay` 先断连再取消（`ModelClient.kt:22-34` 的 StreamHandle），取消路径落 `finishStopped`。
- 安全：无 `android.util.Log`/printStackTrace 泄露；无 WebView；Manifest 仅 launcher activity，无导出组件、无深层链接 intent-filter；上传/预览令牌不进库文件（与 PC `fileUrlOf` 语义一致）。
- AuthClient：用户名/密码校验规则、`/auth-api/<action>` 路径、Bearer 头、服务端 error 文案透传与 PC 一致。

## 疑似但未确认（附验证方法）

1. **safeName 截断可切断代理对（emoji 标题）**：`VaultCodec.kt:171` `.take(80)` 按 UTF-16 单元截断，81+ 个 emoji 的标题会留下孤立代理项，UTF-8 化时变成 `?`，往返丢字。PC `.slice(0, 80)` 同样按 UTF-16 截断，**两端共享**该缺陷。验证：构造 81 个 emoji 标题的页面，导出 zip 往返 + 同步到 PC 检查标题。
2. **normalizeHttpUrl 对带 query 的地址解析错误**：`SyncClient.kt:58-68` 的 `([^/]+)` 会把 `http://h/p?x=1` 的 authority 捕获成 `h?x=1`，请求发往错误主机；PC 用 `new URL()` 会分离 query。验证：设置 baseUrl 为带 `?` 的地址，观察请求 Host。
3. **undo 后 6 秒自动同步把合并删除的内容推回**（见改进建议 2）：PC 同语义，需双端实测确认是否造成「删除复活」。验证：另一端删除页面 → 本端同步 → 立即撤销 → 观察 auto-sync 消息与服务器状态。
4. **A-10 坏记录的来源**：行为确认（单条坏记录清空整表），但正常流程是否会产生缺字段记录未确认（同步载荷有 id 过滤，导入走 KbSource 构造）。验证：向 sources.json 手工注入一条缺 `title` 的记录，重启后观察资料列表。
5. **KbSource.status = queued/parsing 时同步跳过**（`SyncEngine.kt:53-55,448-452`）：Android 的解析是同步阻塞的（`importKbFile` 内 withContext IO），queued 状态几乎不出现；若未来改异步解析需重新验证该闸门。验证：审查/改造解析流程时确认。

## 复核清单

- [ ] A-01：补「目标页面缺失」的 VaultCodec 往返单测，确认与 PC `delete node.noteId` 对齐后的签名不再抖动。
- [ ] A-02：在真机用大库（数百页 + 数百资料）实测同步完成瞬间与冷启动的帧率/ANR（StrictMode diskI/O 检测可快速定位）。
- [ ] A-03：资料库 100+ 资料时的列表滚动帧率；确认 chunks 计数改一次性加载后的收益。
- [ ] A-04：真机填 `192.168.1.10:8790/sync-api`（无 scheme）验证实际请求目标与设置页展示。
- [ ] A-05：用本地 mock 服务返回非 JSON /data 与缺 payload 的 /data，验证错误文案。
- [ ] A-06：上传含空格文件名，用服务端存储目录确认落盘名；对照 PC 上传同名文件。
- [ ] A-07：确认 EncryptedSharedPreferences 迁移方案与备份策略；与产品确认明文 HTTP 默认是否可接受。
- [ ] A-08/A-09：模拟写盘中途 kill（adb shell kill）与磁盘满场景，验证丢数据窗口与孤儿记录自愈。
- [ ] A-10：注入坏记录验证整表行为，确定是否需要逐条容错。
- [ ] 与 PC 端复核「同步后撤销」与「重命名冲突」两条共享语义，确认是否列为跨端共同改进项。
