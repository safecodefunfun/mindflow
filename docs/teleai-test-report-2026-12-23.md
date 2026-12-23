# TeleAI 接入实测报告（Windows 桌面端 + Android）

> **状态更新（2026-12-23 09:35）**：§3.4 定位的 `finishReasonOf` / `contentOfValue` 空值 bug **已修复并在 Android 模拟器上真机验证通过**。修复与验证见 §7。旧版本 APK 需重新安装 `android/app/build/outputs/apk/debug/app-debug.apk`。
>
> **测试日期**：2026-12-23
> **测试对象**：MindFlow Windows 桌面端（Electron）与 Android 客户端
> **服务商**：TeleAI
> **接口地址**：`https://api-maas.teleai.com.cn/v1`
> **模型**：`Xing4.1-Preview`
> **密钥**：由用户提供，仅用于本次测试；未写入源码、未提交仓库、未写入本报告。Windows 端存在 Electron 的 localStorage，Android 端存在应用私有目录 `noBackupFilesDir/model-keys.json`。

---

## 0. 结论速览

| 端 | 测试项 | 结果 | 说明 |
| --- | --- | --- | --- |
| API | 非流式 `/chat/completions` | ✅ 通过 | HTTP 200，中文回答正常，`finish_reason=stop` |
| API | 流式 `/chat/completions` | ✅ 通过 | HTTP 200，`text/event-stream`，先 `reasoning_content` 后 `content` |
| API | 应用同形请求（不传 `max_tokens`） | ✅ 通过 | 简单问答 ~1.0s；知识库问答 ~2.1s，引用 `[1]` 正常 |
| Windows 桌面端 | 配置 TeleAI + Ray 问答 | ✅ 通过 | 回答成功，模型芯片显示 `TeleAI · Xing4.1-Preview` |
| Windows 桌面端 | 流式增量输出 | ✅ 通过 | 回答长度 315 → 389 → 528 → 576 递增 |
| Android | 「测试连接」 | ✅ 通过 | 提示「TeleAI 连接成功，模型「Xing4.1-Preview」可用」 |
| Android | Ray 流式问答 | ❌ **失败** | 返回「模型返回了空内容…」 |
| Android | 根因 | ✅ 已定位 | `ModelClient.finishReasonOf` 把 JSON `"finish_reason": null` 读成字符串 `"null"`，首块即结束 |

**一句话**：TeleAI 的 key、地址、模型在两端都可用；Windows 端完整可用；Android 端被一个 **`org.json` 空值处理 bug** 卡住，和 TeleAI 本身无关，换成 DeepSeek/OpenAI 等同样会失败。

---

## 1. API 连通性实测

### 1.1 非流式

请求：

```http
POST https://api-maas.teleai.com.cn/v1/chat/completions
Authorization: Bearer <key>
Content-Type: application/json

{
  "model": "Xing4.1-Preview",
  "messages": [
    {"role":"system","content":"你是 MindFlow 的连通性测试助手，请用中文简短回答。"},
    {"role":"user","content":"请用一句话说明你是谁，并给出 1+1 的结果。"}
  ],
  "stream": false,
  "max_tokens": 120
}
```

结果：

```json
{
  "status": 200,
  "contentType": "application/json",
  "latencyMs": 856,
  "model": "xing4.1-preview",
  "content": "我是 MindFlow 的连通性测试助手，1+1=2。",
  "finishReason": "stop",
  "usage": {
    "prompt_tokens": 34,
    "completion_tokens": 106,
    "total_tokens": 140,
    "completion_tokens_details": { "reasoning_tokens": 87, "text_tokens": 106 }
  }
}
```

### 1.2 流式

请求体与上面相同，`stream: true`。响应头：

```text
content-type: text/event-stream;charset=utf-8
transfer-encoding: chunked
```

SSE 的原始结构（截取）：

```text
data: {"choices":[{"index":0,"delta":{"reasoning_content":"","content":"","role":"assistant"},"finish_reason":null}]}
data: {"choices":[{"index":0,"delta":{"content":"","reasoning_content":"The"},"finish_reason":null}]}
...
data: {"choices":[{"index":0,"delta":{"content":"1. ","reasoning_content":""},"finish_reason":null}]}
...
data: {"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}
data: [DONE]
```

**关键发现**：

1. `Xing4.1-Preview` 是**推理模型**：先发 `delta.reasoning_content`（思考过程），再发 `delta.content`（最终回答）。
2. 每个 chunk 都带 `"finish_reason": null`，直到最后一个 chunk 才是 `"stop"`。
3. 不传 `max_tokens` 时，模型默认预算足够；传很小的 `max_tokens`（例如 200）会被 reasoning 耗尽，返回 `finish_reason: "length"` 且没有 `content`。
4. 首字延迟：简单问答约 0.9s，知识库问答约 1.7s；总耗时约 1.0s / 2.1s。

### 1.3 应用同形请求（不传 `max_tokens`）

| 场景 | 总耗时 | 首字延迟 | reasoning 字符 | content 字符 | finish |
| --- | ---: | ---: | ---: | ---: | --- |
| 简单问答 | 997ms | 873ms | 559 | 50 | stop |
| 知识库问答（带 `[1]` 引用） | 2112ms | 1742ms | 1426 | 148 | stop |

知识库问答的 content 示例：

```text
1. 思维导图以中心主题为起点，将相关信息围绕这一核心进行组织，使知识有了明确的聚焦点。[1]
2. 它借助分支层层展开内容，并用关键词提炼要点，让知识的层次与关联一目了然。[1]
3. 通过这种方式，思维导图把零散的信息整合为清晰的知识结构，从而帮助人们更有效地理解、记忆和运用所学内容。[1]
```

结论：**API、key、模型、流式协议都正常**。PC 端 `model-client.ts` 只读 `delta.content`，会忽略 `reasoning_content`，但能在 ~0.9–1.7s 后收到正文，功能不受影响。

---

## 2. Windows 桌面端（Electron）实测

### 2.1 环境

- 应用：`electron/main.cjs` + `dist/`（Vite 8.4.3 构建，627ms）
- 本地服务：`http://127.0.0.1:54044/`
- 窗口标题：`标记类型 · MindFlow`
- 模型配置：通过 Electron 渲染进程的 localStorage 写入
  - `mindflow.model.v1`：`{"provider":"teleai","models":{"teleai":"Xing4.1-Preview"},"customBaseUrl":"","updatedAt":...}`
  - `mindflow.model.keys.v1`：`{"teleai":"<key>"}`

### 2.2 Ray 问答

在 Ray 视图提问：

```text
请用三句话说明「思维导图」对整理知识有什么帮助。
```

实际回答（截取）：

```text
1. 资料仅提到顶栏可以在「导图 / 文档」之间切换视图，说明思维导图是该工具提供的一种视图方式[1]。
2. 资料并未说明思维导图具体如何帮助整理知识，缺少关于导图结构、节点层级或整理功能的描述。
3. 建议补充资料，例如思维导图如何以中心主题向外发散、建立层级关系来梳理知识，或导图与文件夹整理页面的配合方式。[1]
```

界面状态：

- 模型芯片：`TeleAI · Xing4.1-Preview`
- 引用：`[1]` 正常渲染
- 回答来源：`笔记 · 开始记录`

### 2.3 流式验证

再次提问「请用五句话介绍「思维导图」的定义、结构和用途。」，每 300ms 采样一次 Ray 视图文本长度：

```json
[315,315,315,315,315,389,528,576,576,576,576,576,576,576,576,576,576,576,576,576,576,576,576,576]
```

长度从 315 递增到 389 → 528 → 576，说明**不是等最终结果一次性渲染，而是增量流式输出**。

### 2.4 Windows 端结论

✅ **通过**。TeleAI 在 Windows 桌面端可以完成「配置 → 测试 → 问答 → 流式输出 → 引用」的完整链路。

---

## 3. Android 端实测

### 3.1 环境

- 模拟器：`Medium_Phone_API_37.0`（API 37，`emulator-5554`）
- APK：`android/app/build/outputs/apk/debug/app-debug.apk`（2026-12-22 20:14 构建，比所有 `src/main` 源文件新）
- 包名：`com.mindflow.app`
- 配置：
  - SharedPreferences `mindflow.android.model.v1`：`provider=teleai`、`baseUrl=https://api-maas.teleai.com.cn/v1`、`model=Xing4.1-Preview`
  - `noBackupFilesDir/model-keys.json`：`{"teleai":"<key>"}`

### 3.2 「测试连接」：通过

在「设置 → 模型」选择 TeleAI，填入 key，点「测试连接」：

```text
TeleAI 连接成功，模型「Xing4.1-Preview」可用
```

说明 Android 的 **非流式** 请求、鉴权、地址、模型名都正常。

### 3.3 Ray 流式问答：失败

在 Ray 视图点击快捷问题「帮我梳理一下我的笔记里都讲了什么？」并发送，结果：

```text
模型返回了空内容，请检查模型名、账户额度或该服务商是否支持流式输出
```

随后用短问题 `What`、`Hello` 重试，结果相同。**不是上下文太长或某个问题的问题**。

### 3.4 根因定位

Android 的 `ModelClient.streamChat` 在读取每个 SSE chunk 时调用：

```kotlin
// android/app/src/main/java/com/mindflow/app/ray/ModelClient.kt:270-271
private fun finishReasonOf(payload: JSONObject): String =
    choiceOf(payload)?.optString("finish_reason", "").orEmpty()
```

Android 的 `org.json.JSONObject.optString(name, fallback)` 对 JSON `null` 的处理是：`JSON.toString(JSONObject.NULL)` 返回字符串 `"null"`，而不是 `fallback`。因此：

- TeleAI 每个 chunk 都带 `"finish_reason": null`；
- `finishReasonOf` 返回 `"null"`（非空字符串）；
- `streamChat` 在**第一个 chunk** 就执行 `if (reason.isNotEmpty()) break`；
- 此时还没有任何 `delta.content`，`full` 为空；
- 最终抛出 `describeEmptyFinish("null")`，落入 else 分支，显示「模型返回了空内容…」。

对应代码：

```kotlin
// ModelClient.kt:101-109
val reason = finishReasonOf(parsed)
if (reason.isNotEmpty()) finishReason = reason
val delta = contentOf(parsed)
if (delta.isNotEmpty()) {
    full += delta
    withContext(Dispatchers.Main.immediate) { onDelta(full) }
}
// 收到结束标记就收尾，避免个别服务端保持连接
if (reason.isNotEmpty()) break
```

### 3.5 mock SSE 对照实验（确证）

为了排除 TeleAI 服务端差异，启动本地 mock SSE 服务（`http://10.0.2.2:8899/v1`），Android 端指向它：

**实验 A：chunk 带 `"finish_reason": null`**

```json
{"choices":[{"index":0,"delta":{"content":""},"finish_reason":null}]}
{"choices":[{"index":0,"delta":{"content":"Hello"},"finish_reason":null}]}
{"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}
```

Android 结果：❌ 空内容。

**实验 B：chunk 完全省略 `finish_reason` 字段**

```json
{"choices":[{"index":0,"delta":{"content":""}}]}
{"choices":[{"index":0,"delta":{"content":"Hello"}}]}
{"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}
```

Android 结果：✅ 正常显示 `Hello from mock`。

对照实验证明：**问题就是 `optString` 对 JSON `null` 的处理，不是 TeleAI、不是网络、不是提示词**。

### 3.6 影响范围

这不是 TeleAI 专属问题。所有 OpenAI 兼容流式服务商，只要在每个 chunk 里带 `"finish_reason": null`（DeepSeek、OpenAI、智谱、Kimi、百炼、TeleAI 等常见做法），Android 端都会在第一个 chunk 提前结束，Ray 问答表现为「模型返回了空内容」。

PC 端不受影响，因为 `model-client.ts` 用的是 JS 的 `choice?.finish_reason`，`null` 是 falsy：

```ts
// src/lib/model-client.ts:456-467
const reason = finishReasonOf(choice)
if (reason) finishReason = reason
...
if (reason) finished = true
```

### 3.7 修复建议

最小修复（3 行）：

```kotlin
// ModelClient.kt:270-271
private fun finishReasonOf(payload: JSONObject): String {
    val choice = choiceOf(payload) ?: return ""
    val value = choice.opt("finish_reason")
    return if (value is String) value else ""
}
```

或者：

```kotlin
private fun finishReasonOf(payload: JSONObject): String =
    choiceOf(payload)?.optString("finish_reason", "")
        ?.takeIf { it.isNotEmpty() && it != "null" }
        .orEmpty()
```

同时建议检查同一文件里的 `contentOfValue`：

```kotlin
// ModelClient.kt:285-292
is JSONObject -> value.optString("text", "")
    .ifEmpty { contentOfValue(value.opt("content")) }
```

如果 `text` 字段是 JSON `null`，`optString("text", "")` 同样会返回 `"null"`，导致内容变成字符串 `"null"` 而不是回退到 `content`。建议改成：

```kotlin
is JSONObject -> {
    val text = value.opt("text")
    if (text is String && text.isNotEmpty()) text else contentOfValue(value.opt("content"))
}
```

### 3.8 回归测试建议

在 `android/app/src/test` 增加一个不依赖网络的 SSE 解析测试，覆盖：

1. 首块 `finish_reason: null`，第二块 `content: "Hello"`，最后 `finish_reason: "stop"` → 应返回 `"Hello"`。
2. 首块省略 `finish_reason` → 应返回 `"Hello"`。
3. 首块 `finish_reason: "length"` 且无 content → 应抛 `Empty`，文案为「模型输出被长度限制截断…」。
4. `delta.reasoning_content` 有内容、`delta.content` 为空 → 不应把 reasoning 当正文，也不应提前结束。

---

## 4. 其他观察与建议

### 4.1 推理模型的 `reasoning_content` 没有展示

PC 和 Android 都只读 `delta.content`，会忽略 `reasoning_content`。这不会导致失败，但用户体验上是「先空白 0.9–1.7 秒，然后突然出答案」。建议：

- 在 UI 上显示「思考中…」状态；
- 或把 `reasoning_content` 作为可折叠的「思考过程」展示；
- 或在设置里提供「显示推理过程」开关。

### 4.2 推理模型的 `max_tokens` 预算

TeleAI 的 `Xing4.1-Preview` 会先消耗 reasoning tokens。应用当前不传 `max_tokens`，默认预算足够；但如果以后给请求加 `max_tokens`，建议对推理模型设置更大的值（例如 4096），否则 reasoning 可能耗尽预算，返回 `finish_reason: "length"` 且没有正文。

### 4.3 首字延迟

TeleAI 的首字延迟约 0.9–1.7s，属于正常范围。如果要做「打字机」效果，建议在 UI 上先显示「正在思考…」，避免用户以为卡死。

### 4.4 密钥安全

- 本次测试的 key 已写入 Windows Electron 的 localStorage 和 Android 的 `noBackupFilesDir/model-keys.json`，这是应用设计的本机存储位置，不会进同步载荷。
- key 在聊天记录中已经出现，如果这段对话会被分享或归档，建议到 TeleAI 控制台**轮换 key**。
- 不要把 key 写进源码、`.env`、测试脚本或提交到仓库。

---

## 5. 测试环境与清理

| 项目 | 状态 |
| --- | --- |
| Windows Electron | 已构建并启动，端口 54044，DevTools 9222；测试完成后已关闭 |
| Windows 模型配置 | `mindflow.model.v1` / `mindflow.model.keys.v1` 已写入 TeleAI（保留在应用 localStorage） |
| Android 模拟器 | `Medium_Phone_API_37.0`；测试完成后已停止 |
| Android APK | 已安装 `com.mindflow.app` |
| Android 模型配置 | 已恢复为 `https://api-maas.teleai.com.cn/v1` + `Xing4.1-Preview` |
| Android key | 保留在 `noBackupFilesDir/model-keys.json`（应用私有目录） |
| mock SSE 服务 | 已停止 |
| 临时 JDK 下载 | 已放弃（镜像下载停滞，未验证修复后的 APK） |

---

## 6. 最终结论

1. **TeleAI 接入本身没有问题**：key、地址、模型、非流式、流式、中文回答、引用都正常。
2. **Windows 桌面端完整可用**：Ray 问答成功，流式增量输出已验证。
3. **Android 端「测试连接」成功，但 Ray 流式问答失败**，根因是 `ModelClient.finishReasonOf` 对 JSON `null` 的处理，属于 Android 客户端 bug，影响所有 OpenAI 兼容流式服务商。
4. **修复成本很低**：改 `finishReasonOf` 3 行，顺带修 `contentOfValue` 的 `optString` 空值风险，再加一条 SSE 回归测试。
5. **修复后建议重新跑一次 Android Ray 问答**，确认「测试连接」和「流式问答」都通过。

---

*报告生成：2026-12-23 · 测试者：MindFlow 代码审查小组（主代理）*
*相关代码：`android/app/src/main/java/com/mindflow/app/ray/ModelClient.kt`、`src/lib/model-client.ts`、`src/lib/model-providers.ts`*

---

## 7. 修复与真机验证（2026-12-23 09:35，已闭环）

### 7.1 为什么单测全绿、真机却报错（关键）

同一个 `optString("finish_reason", "")` 在两端行为不同：

| 运行环境 | `org.json` 实现 | `finish_reason: null` 的 `optString(name,"")` |
| --- | --- | --- |
| JVM 单测 | Maven `org.json:json:20240303`（`testImplementation`） | 返回 fallback `""` ✅ 单测看不出来 |
| 真机 / 模拟器 | **Android 平台自带 `org.json`**（main 用的是 android.jar） | 返回字符串 `"null"` ❌ |

在模拟器上用 `dalvikvm` 直接跑平台 `org.json` 的实测输出（可复现）：

```text
PLATFORM org.json = android framework
LEGACY optString("finish_reason","") = [null]  isNotEmpty=true
FIXED  optStringOrNull(...)          = []      isNotEmpty=false
LEGACY nested text = [null]
FIXED  nested text = [real-content]
```

→ 旧代码在真机第一个分片就把 `"null"` 当 finish_reason → `break` → 正文没到 → 「模型返回了空内容」。
**这就是为什么 238 个 JVM 单测全绿、用户手机上仍然失败。**

### 7.2 修复内容（`ModelClient.kt`）

- 新增 `optStringOrNull(source, name)`：`opt(name)` 只有 `is String` 才取值，JSON null / 其它一律返回 `""`。
- `finishReasonOf` / `contentOfValue`（`text` 字段）/ `payloadErrorOf`（`message` 字段）全部改用它，不再依赖 `optString` 对 NULL 的实现差异（PC 端 `null` 是 falsy，语义对齐）。
- 抽出 `internal fun parseStreamChunk(payload): StreamChunk`（content / finishReason / error），把分片解析变成可单测的纯函数。
- 不改请求体、不传 `max_tokens`、不改 UI；reasoning 模型仍只取 `delta.content`。

### 7.3 新增回归测试

| 测试 | 内容 | 结果 |
| --- | --- | --- |
| `ray/StreamChunkParseTest`（10 条） | `finish_reason:null` 归一为空串；首块空 content 不结束；reasoning 不进正文；`text:null` 回退 content；`error.message:null` 回退 code；`stop`/`length`；非流式 message；usage-only 分片 | ✅ 10/10 |
| `integration/TeleAiStreamIntegrationTest`（2 条） | 真实 `ModelClient.streamChat` 打 `.review/mock-model-teleai.mjs`（真实 TeleAI 形状：每片 `finish_reason:null`、先 reasoning 后 content、末片 stop）→ 多分片、完整正文含 `[1]`、reasoning 不泄露；以及非流式 `testConnection` | ✅ 2/2 |
| 全量 `:app:testDebugUnitTest` | 含上述新用例 | **238 用例 / 0 失败 / 0 跳过** |

### 7.4 模拟器真机验证（Medium_Phone_API_37.0）

1. 安装新 `app-debug.apk`；把模型配置指到 `http://10.0.2.2:8789/v1` + `Xing4.1-Preview`（TeleAI 形状 mock）。
2. Ray 页问 `hello` → **正常流式输出**：
   > 同步采用三方合并：本地、服务器快照与上次同步基线对比，双方都改时按 updatedAt 取新，冲突返回 409 由客户端带合并结果重试 [1]。
   引用 `[1]` 正常，`reasoning_content` 未混入正文，旧的「模型返回了空内容」不再出现。
3. 对照截图：`docs/screenshots/teleai-before-empty-content.png`（修复前）→ `docs/screenshots/teleai-fixed-ray-answer.png`（修复后）。
4. 模拟器 `adb ... install` 后仅需重新安装新 APK；模型配置与 key 保留在本机，无需重填。

### 7.5 遗留建议（不阻塞）

- `Xing4.1-Preview` 是推理模型，先 reasoning 后 content，首字延迟约 0.9–1.7s；可在 UI 上显示「思考中…」，或把 `reasoning_content` 做成可折叠展示（PC/Android 当前都只读 `delta.content`）。
- 若以后给请求加 `max_tokens`，注意留给 reasoning 的预算，否则可能 `finish_reason: length` 且无正文。