# MindFlow 同步与问答功能端到端测试报告

- 日期：2026-12-23
- 执行：WP-3 测试工程师（初版）→ lead 接手收尾并重跑（终版）
- 范围：**同步功能**（真实 `SyncClient` + 真实 `/sync-api` 服务端）与 **问答功能**（真实 BM25 + 真实 `ModelClient` + mock OpenAI SSE 服务）
- 结论速览：**全绿** —— `:app:testDebugUnitTest` **251** 个用例 **0 失败**（31 个测试类；服务在跑时 0 跳过，离线时 17 条集成用例按 Assume 自动跳过）；其中同步集成 **10/10**、问答集成 **5/5**、TeleAI 形状流式 **2/2** 打在真实服务端 / mock 上；node 侧服务端冒烟 **13/13**；`:app:assembleDebug` 产出 19.98 MB 的 debug APK。
- 补充（09:40）：新增 `StreamChunkParseTest`（10 条）与 `TeleAiStreamIntegrationTest`（2 条），修复「Ray 报模型返回了空内容」的 `org.json` null 读值 bug（详见 `docs/teleai-test-report-2026-12-23.md` §7）。
- 补充（10:12）：新增 `SyncVaultAlignmentTest`（13 条）—— 修复「Android 单库 default ↔ PC 随机 id 仓库」对不上导致同步永不收敛的问题（详见 `docs/android-sync-vault-alignment-fix-2026-12-23.md`）。

## 1. 环境

| 项 | 值 |
| --- | --- |
| 仓库 | `C:\Users\pjr18\Documents\mindflow` |
| Node | `C:\Users\pjr18\.dsh\dsh-runtimes\dsh-primary-runtime\dependencies\node\bin\node.exe`（v24，直接跑 .ts） |
| JDK | `C:\Users\pjr18\AppData\Local\Android\Jdk\jdk-17.0.21.1+2`（Temurin 17） |
| Android SDK | `C:\Users\pjr18\AppData\Local\Android\Sdk`（`android/local.properties` 已写入 sdk.dir） |
| Gradle | `android\gradlew.bat --no-daemon :app:testDebugUnitTest`（AGP 8.7.3 / Kotlin 2.0.21 / Gradle 8.9 wrapper） |
| 单测栈 | JUnit 4.13.2 + org.json 20240303（app 模块既有 testImplementation）；kotlinx-coroutines 1.7.3 来自 main 的 implementation，对单测可见 |
| 服务端 | `node server/start.ts`，端口 8799，`FILE_STORAGE_DIR` / `SYNC_DIR` / `USERS_DIR` 指向独立临时目录 |
| 模型 mock | `node mock/model-server.mjs`（8787，OpenAI 兼容 + SSE）；`.review/mock-model-qa.mjs`（8788，补「模型不存在」404 分支） |
| 数据目录 | 全部使用 `%TEMP%\mindflow-qa*` 独立临时目录，未触碰仓库内 `storage/`、`dist/` 与用户已有同步数据 |

## 2. 命令

```powershell
# 服务端（独立临时数据目录）
$env:FILE_SERVICE_PORT="8799"
$env:FILE_STORAGE_DIR="$env:TEMP\mindflow-qa\files"
$env:SYNC_DIR="$env:TEMP\mindflow-qa\sync"
$env:USERS_DIR="$env:TEMP\mindflow-qa\users"
node server/start.ts

# 模型 mock
$env:MOCK_PORT="8787";  node mock/model-server.mjs
$env:MOCK_PORT="8788";  node .review/mock-model-qa.mjs

# node 冒烟
node .review/sync-qa-e2e.mjs

# JVM 全量单测（含集成）
cd android
$env:JAVA_HOME="C:\Users\pjr18\AppData\Local\Android\Jdk\jdk-17.0.21.1+2"
$env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat --no-daemon :app:testDebugUnitTest

# APK
.\gradlew.bat --no-daemon :app:assembleDebug

# 一键脚本（起服务 → 冒烟 → gradle → 收尾）
powershell -ExecutionPolicy Bypass -File .review\run-sync-qa-tests.ps1
```

## 3. 最终结果

| 套件 | 用例数 | 失败 | 跳过 |
| --- | --- | --- | --- |
| **全量 `:app:testDebugUnitTest`（31 个测试类）** | **251** | **0** | 离线 17（Assume 跳过） |
| └ `SyncVaultAlignmentTest`（单库 ↔ PC 仓库 id 对齐，新增） | 13 | 0 | 0 |
| └ `StreamChunkParseTest`（TeleAI / SSE 分片 null 值，新增） | 10 | 0 | 0 |
| └ `TeleAiStreamIntegrationTest`（TeleAI 形状流式端到端，新增） | 2 | 0 | 0 |
| └ `SyncServerIntegrationTest`（同步端到端 a1–a10） | 10 | 0 | 0 |
| └ `RayQaIntegrationTest`（问答端到端 b1–b5） | 5 | 0 | 0 |
| └ `NoteMediaTest`（WP-1 新增：块插入 / 光标改写） | 12 | 0 | 0 |
| └ `NavHistoryTest`（WP-2 新增：页面级导航历史） | 8 | 0 | 0 |
| └ `SyncEngineFlowTest` / `SyncEngineMergeTest` | 10 / 16 | 0 | 0 |
| node 服务端冒烟 `.review/sync-qa-e2e.mjs` | 13 项检查 | 0 | 0 |
| `:app:assembleDebug` | — | — | 成功，`app-debug.apk` 19,981,716 B |

### A. 同步功能（真实服务端 + 真实 SyncClient）10/10 通过

| 用例 | 内容 | 结果 |
| --- | --- | --- |
| a1 | 首次同步：注册+登录 → 2 页 Library（含子块）→ sync(base=null)；断言 error==null、pushed=true、revision≥1；再 `SyncClient.data` 直读服务器断言 payload 含 2 页、路径集合 `{"首页.md","归档/第二页.md"}`、子块标记 `b:b-1` | ✅ |
| a2 | 二次同步幂等：同 local + a1 的 newBase 再 sync → pushed=false、pulled=false、revision 不变 | ✅ |
| a3 | 远端变更下拉：设备 B（同 token）推入新页面 → 设备 A sync → pulled=true 且 merged 含「新页面.md」 | ✅ |
| a4 | 双向修改三方合并：A 改正文 / B 改标题，各 sync 再各 sync → 两台设备收敛到同一份内容，两处修改都保留（B 回写 merged 后） | ✅ |
| a5 | 删除传播：B 删页面 2 → A sync → merged 里页面 2 消失 | ✅ |
| a6 | 鉴权失败：错误 token 调 `SyncClient.meta` → isFailure 且文案含「令牌」 | ✅ |
| a7 | 409 冲突：服务器 revision>0 时 `postData(base, token, 0, payload)` → 返回 `PostResult.Conflict` | ✅ |
| a8 | Markdown 往返：`VaultCodec` 导出 → 解析 → 再导出，页面/块/正文/文件夹数量与关键内容一致 | ✅ |
| a9 | 文件服务 + 空格文件名：上传 `报告 1.pdf` → 返回 name 精确为 `报告 1.pdf`（非 `报告+1.pdf`），GET 200 且字节一致 | ✅ |
| a10 | **重复注册 / 错误密码登录**：`AuthClient.register` 重复用户名必须失败且文案含「用户名已存在」；`AuthClient.login` 错密码文案含「用户名或密码不正确」（回归用户截图里的 HTTP 409 裸文案问题） | ✅ |

### B. 问答功能（真实 SSE + 真实 BM25）5/5 通过

| 用例 | 内容 | 结果 |
| --- | --- | --- |
| b1 | BM25 检索：中英混合语料 → 最相关片段排第一、英文查询命中英文资料、噪声资料不进前列 | ✅ |
| b2 | 流式回答：`ModelClient.streamChat` 打 mock → 多增量分片、最终文本非空、`deltas.last()==answer`、含 `[1]` | ✅ |
| b3 | 中止：收到首个分片后 `handle.abort()` → 无未捕获异常、已收分片保留（最终文本以中止时为前缀）、归类 Abort | ✅ |
| b4 | 引用可定位：`RayPrompt.citedNumbers` 解析 `[1]` → 映射回检索第一名（docId/chunkId 一致、带摘要） | ✅ |
| b5 | 错误分类：未知模型名 → 抛 `ModelError`（非裸 IOException），文案含「模型不存在」与模型名 | ✅ |

### C. 服务端直连冒烟 13/13 通过（node，真实服务端 8799）

register 201 → login 200 → verify 200 → meta(未授权) 401 → meta(空) exists=false → pushFirst rev1 → pushStale 409 →
pushSecond rev2 → pullData pageCount=1 → uploadSpacedName name=`报告 1.pdf` → downloadSpacedName 200 字节一致 →
uploadUnauthorized 401 → registerDuplicate 409「用户名已存在」。脚本输出 `failures: []`，打印「冒烟全部通过」。

## 4. 测试过程中修掉的问题

集成测试首跑有 4 个失败，全部定位并修复后重跑全绿：

| # | 失败用例 | 根因 | 修法 |
| --- | --- | --- | --- |
| 1 | `NoteMediaTest.insertAt works after multibyte characters` | **测试期望值写错**：`"你好world"` 的码元下标 4 是 `wo` 之后，不是 `你好` 之后 | 光标改 `TextRange(2)`，断言 `"你好!world"`、caret=3 |
| 2 | `NoteMediaTest.insertLinePrefixAt only touches the caret line…` | **测试期望值写错**：期望 `- [ ] 五行`，实际第二行是 `第二行` | 期望改为 `第一行\n- [ ] 第二行\n第三行`，光标 12 |
| 3 | `a4_bidirectionalEditsConvergeOnBothDevices` | **测试模拟失真**：B 同步一次后没有把 merged 回写本地库，拿「同步前的本地」+ 新基线去算三方合并，把 A 已同步的改动误判成「本地改过」而回滚 | 新增 `libraryFrom(payload)`（`VaultCodec.parse`）模拟 ViewModel 的 `applyMergedPayload`；B 回写 merged 后再收敛同步 |
| 4 | `b3_abortKeepsPartialDeltasWithoutUncaughtException` | **竞态**：`abort()` 与读取线程并发，可能已有一块在回调途中，最终文本比中止时多 | 断言改为「最终文本以中止时文本为前缀」（只增不减），不再严格相等 |

### 顺带修掉的生产代码问题（WP-1 半成品收尾）

| 问题 | 修法 |
| --- | --- |
| `docs` 里 `NoteMedia` 写成顶层函数但 `DocumentPreview` 按 `NoteMedia.xxx` 调用 → 编译不过 | `NoteMedia` 收进 `object NoteMedia`（与 `KbSearch`/`KbUpload` 同风格），12 条单测直接用 |
| `DocumentPreview.kt` 的 KDoc 里写了 `image/*`：Kotlin 块注释**可嵌套**，`/*` 把其后整文件吞成注释 → `Unclosed comment` | 改为「图片限定 image 类型」并加注释提醒；已全仓 grep 确认无第二处 |
| `DocumentPreview.kt` 缺 `pendingMediaIsImage` / `mediaPicker` 声明（半成品） | 补齐 `rememberLauncherForActivityResult(OpenDocument)` + `rememberCoroutineScope`，成功插入 `![alt](url)` / `[name](url)`，失败 Toast 不静默 |
| `MindFlowApp.kt` 未给 `PageWorkspace` 传 `canUndo/canRedo/onUndo/onRedo/onInsertMedia` | 接 `viewModel::undo/redo` 与 `{ uri, _ -> viewModel.uploadNoteMedia(uri) }` |
| 纯 JVM 单测没有 `Dispatchers.Main`（`ModelClient` 内部 `withContext(Dispatchers.Main.immediate)` 抛异常），反射注入 `MainDispatcherLoader` 的方案在 coroutines 1.7.3 上编译不过 | 给 `ModelClient.streamChat` 加 `mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate` 参数（默认行为不变），测试传 `Dispatchers.Unconfined` |

### 用户截图暴露的问题（2026-12-23 09:11）

截图：账户页用用户名 `pjr` 点「注册并登录」，出现 `服务器返回 HTTP 409（http://111.229.195.154/auth-api/register）`。

- **409 的含义**：该用户名已存在（实测 `curl` 该地址返回 `409 {"error":"用户名已存在"}`）。应切到「登录」页签用该用户名登录，或换一个用户名注册。
- **客户端缺陷**：`AuthClient.call` 在非 2xx 时读的是 `connection.inputStream`（HttpURLConnection 对其会抛 IOException），服务端 JSON 在 `errorStream` 里 → `runCatching` 吞成空串，服务端文案丢失，只剩没有信息量的兜底文案。已修：按状态码选择 `errorStream`，并补 `409 → 用户名已存在` / `401 → fallback` 兜底（与 PC `extractError` 对齐）；`KbUpload` 的同一类读流错误一并修掉；新增 `a10` 回归用例。

## 5. 发现与说明

1. **A-06 空格文件名缺陷已修并验证**：`KbUpload` 的 `X-File-Name` 从 `URLEncoder.encode(...)`（`+`）改为 `.replace("+","%20")`；a9 与 node 冒烟均断言服务端存回 `报告 1.pdf`。
2. **a4 暴露的语义（非缺陷，但值得记）**：同步引擎的三方合并依赖「客户端同步后把 merged 回写本地」。真实链路里 ViewModel 的 `applyMergedPayload` 会做这一步；**任何绕过它直接拿旧本地库再同步的调用方都会把远端已合并内容回滚**。测试已按真实语义建模。
3. **abort 竞态**：`StreamHandle.abort()` 与读取线程无锁，中止后可能再收到 1 个分片。UI 上是安全的（最终文本只增不减），测试已按「前缀不变」断言。
4. **测试守卫**：两个集成测试类都用 `Assume.assumeTrue(服务存活)`，没有服务端时自动跳过，不会把主测试套件搞红。
5. **未覆盖**：真机 / 模拟器 UI 走查（本机未起 AVD）；Android 端真实账号登录后的手动同步点击路径；这三项属于设备侧验证，建议安装 `app-debug.apk` 后补走查。

## 6. 交付物清单

| 文件 | 说明 |
| --- | --- |
| `android/app/src/test/java/com/mindflow/app/integration/SyncServerIntegrationTest.kt` | 同步集成测试 a1–a10（Assume 守卫，端口 `mindflow.test.syncBase`） |
| `android/app/src/test/java/com/mindflow/app/integration/RayQaIntegrationTest.kt` | 问答集成测试 b1–b5（Assume 守卫，`mindflow.test.modelBase` / `modelErrorBase`） |
| `.review/sync-qa-e2e.mjs` | 服务端直连冒烟（13 项检查，JSON 输出，失败 exit 1） |
| `.review/mock-model-qa.mjs` | 问答测试专用 mock（未知模型名 404 model not found） |
| `.review/run-sync-qa-tests.ps1` | 一键脚本（独立临时目录、后台进程 try/finally 收尾、输出写日志） |
| `docs/android-sync-qa-test-report-2026-12-23.md` | 本报告 |
