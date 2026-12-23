# MindFlow Android 客户端 vs Obsidian 移动端：差距分析与修改建议

> 对照基线：用户提供的 3 张 Obsidian for Android 截图（空笔记 / 笔记正文 / 编辑态键盘）
> 与 MindFlow Android `0.4.0`（`android/`，工作区未提交状态，基线 commit `c0c9d80`）。
> 结论只覆盖**移动端笔记编辑与导航体验**；数据模型（页面 + 块树 + 导图/文档双视图）是
> MindFlow 的立身之本，不在本次对齐范围内。

---

## 0. 结论先行

Obsidian 移动端的体验骨架是**「浮动层 + 键盘层」**：内容区尽量让给正文，所有高频操作
（导航、格式、插入）都以**浮动胶囊**的形式悬在内容之上，编辑时再叠一层**贴着键盘的
格式工具条**。我们目前是**「固定栏 + 文档内嵌工具条」**：顶栏、底栏、工具条都占布局
高度，键盘一弹，工具条被顶走、正文被压缩。

| # | 差距 | 等级 | 一句话 |
| --- | --- | --- | --- |
| G1 | 键盘感知的浮动格式工具条 | **P0** | 我们的工具条在文档里、会滚走、被键盘遮挡；Obsidian 的工具条永远贴在键盘上 |
| G2 | 待办 / 标签 / 图片 / 附件 四类插入 | **P0** | 我们只有 9 个纯文本动作；Obsidian 的工具条一半是「插入」 |
| G3 | 浮动页面级底栏（返回 / 前进 / 搜索 / 新建 / 标签数 / 菜单） | **P1** | 我们的底栏是固定 3 项应用级导航，笔记里没有页面级导航 |
| G4 | 阅读视图切换的位置 | **P1** | Obsidian 把它放在顶栏右上角常驻；我们藏在文档页内部，且与「导图/文档」切换重复 |
| G5 | 图片真正的渲染 | **P1** | 我们渲染成「占位卡片 + 链接文字」，Obsidian 直接显示图片 |
| G6 | 工具栏按钮的语义反馈 | P2 | Obsidian 的 B/I/S 会反映光标处的样式；我们只是无状态按钮 |
| G7 | 标签页切换入口 | P2 | Obsidian 用底栏的数字徽标；我们用顶部 TabBar，笔记页里被挤到第二行 |
| G8 | 粘贴即插图 | P2 | Obsidian 支持剪贴板图片直接进正文；我们完全没有粘贴板通路 |

**本轮做 G1 + G2 + G3 + G4**（P0/P1），G5 只做「图片链接可点开 + 占位卡片信息更完整」，
G6/G7/G8 记入后续 backlog。

---

## 1. 截图逐项对照

### 1.1 截图一：空笔记（Obsidian 新建页）

Obsidian 的画面里只有三样东西：

1. **顶栏两个浮动胶囊**：左上「侧栏开关」，右上「阅读视图 + 更多」；
2. **正文区**：一条光标竖线，没有任何边框、没有按钮、没有分割线；
3. **底部浮动胶囊**：`← → 🔍 ＋ ⑨ ☰`（返回 / 前进 / 搜索 / 新建 / 标签数 / 菜单）。

对照我们（`android/app/src/main/java/com/mindflow/app/`）：

| Obsidian | MindFlow Android | 文件 |
| --- | --- | --- |
| 左上侧栏开关（浮动胶囊） | 左上 `FileTree` 圆形按钮（40dp，`surfaceSunken` 底） | `shell/MindFlowTopBar.kt:164-186` |
| 右上「阅读视图 + 更多」 | 右上「撤销 / 重做 / 更多」三个圆形按钮 | `shell/MindFlowTopBar.kt:104-147` |
| 阅读视图切换 | 无（文档页内部才有「阅读/编辑」两个圆形按钮） | `pages/DocumentPreview.kt:206-231` |
| 底部浮动胶囊（6 个功能） | 固定 3 项底栏（Ray / 知识库 / 笔记），占 64dp 布局高度 | `shell/MindFlowBottomBar.kt:52-97`、`shell/MindFlowApp.kt:140-145` |
| 标签数徽标 | 顶部 `MindFlowTabBar`（独立一行，占高度） | `shell/MindFlowApp.kt:304-336` |

**差距**：Obsidian 的底栏是**页面级导航**（在笔记里返回上一页、前进、搜当前库、新建标签页、
看有几个标签页开着）；我们的底栏是**应用级导航**（切换 Ray / 知识库 / 笔记三个模块）。
两者不在一个层级，不能直接替换，需要**分层**：笔记页显示页面级浮动胶囊，列表/知识库/Ray 页
保留应用级底栏。

### 1.2 截图二：笔记正文

Obsidian 的正文里：大标题（H1）、**真图**（SIMD 示意图，全宽居中）、**标注块**
（`关键特征` 带底色）、**嵌套列表**。

对照我们：

| Obsidian | MindFlow Android | 文件 |
| --- | --- | --- |
| 真图渲染 | 图片只渲染成「附件图标 + alt + 链接」的占位卡片，点击跳系统浏览器 | `pages/MarkdownView.kt:393-445` |
| 标注块 `> [!NOTE]` | 未渲染为标注样式，按普通引用渲染（斜体 + 左竖线） | `pages/MarkdownView.kt:177-207`、`notes/NoteBlocks.kt:165-174` |
| 标题即正文 H1 | 标题是独立数据（`Page.title`），正文里不再重复 | `pages/DocumentPreview.kt:236-241` |

**差距**：截图二里 Obsidian 的「真图」是最直观的视觉差距。但 MindFlow 的图片本来就
走文件服务（`kb/KbUpload.kt`），**有上传能力、没有渲染能力**——这是纯渲染层缺口。

### 1.3 截图三：编辑态（键盘 + 工具条）

这是差距最大的一张。Obsidian 在键盘上方浮了一条**格式工具条**：

```
↶  ↷  ☑  ⧉  #  📎  H  B  I  S
```

即：**撤销 / 重做 / 待办 / 粘贴 / 标签 / 附件 / 标题 / 粗体 / 斜体 / 删除线**。
正文里还出现了一条「【图片】」的插入占位条（粘贴图片后的中间态）。

对照我们（`pages/DocumentPreview.kt`）：

| Obsidian 工具条 | MindFlow Android | 说明 |
| --- | --- | --- |
| ↶ 撤销 | 有，但在**顶栏** | `MindFlowTopBar.kt:108-119`；键盘弹出时顶栏仍在，但离手远 |
| ↷ 重做 | 有，但在**顶栏** | `MindFlowTopBar.kt:120-131` |
| ☑ 待办 | **无** | `FormatAction` 枚举（`DocumentPreview.kt:431-449`）只有 Bold/Italic/Strike/Code/H1/H2/Bullet/Quote/Link |
| ⧉ 粘贴 | **无** | 无剪贴板通路 |
| # 标签 | **无** | 无标签语义（PC 也没有），只能退化为「插入 `#` 文本」 |
| 📎 附件 | **无** | `BlockType.File` 存在但 `needsInput = true`，没有文件选择器实现 |
| H 标题 | 有 H1 / H2 | `FormatAction.H1/H2` |
| B / I / S | 有 | `FormatAction.Bold/Italic/Strike` |
| 工具条位置 | **文档内顶部一行，横向滚动** | `DocumentPreview.kt:304-321`；编辑态才出现，`verticalScroll` 里会滚走，键盘弹出后被遮挡 |

**差距**：这是**可达性**差距，不是「有没有」差距。撤销/重做在顶栏、待办/标签/附件/图片
根本不存在、工具条会滚走——三件事叠加起来，手机上一只手写字时几乎用不上格式化。

---

## 2. 修改建议

### P0-1 键盘感知的浮动格式工具条（对应 G1 + G2）

**新增** `android/app/src/main/java/com/mindflow/app/pages/FormatBar.kt`：

- 一个**悬浮在内容之上、贴着键盘**的胶囊工具条：`Modifier.align(BottomCenter)` +
  `Modifier.imePadding()`，`imePadding` 让它在键盘弹出时自动顶到键盘上沿；
- 横向可滚动（`horizontalScroll`），高度 44dp，按钮 36dp 圆角方块，
  `surface` 底 + `border` + `shadow`，与 Obsidian 的浮层观感一致；
- **只在文档页编辑态显示**（阅读态、导图页不显示），避免遮挡正文；
- 按钮序列（左→右，与 Obsidian 对齐，去掉我们没有语义的项）：

  | 组 | 按钮 | 实现 |
  | --- | --- | --- |
  | 历史 | 撤销 / 重做 | `viewModel.undo()` / `redo()`，`canUndo/canRedo` 为 false 时置灰 |
  | 插入 | 待办 / 标签 / 图片 / 附件 | 见 P0-2 |
  | 文本 | H1 / B / I / S / 代码 / 列表 / 引用 / 链接 | 复用现有 `FormatAction` |

- **关键实现点**：`MainActivity` 已 `enableEdgeToEdge()`（`MainActivity.kt:32`），
  API 30+ 的 `softInputMode` 由 `enableEdgeToEdge` 设为 `ADJUST_RESIZE`，
  因此 `WindowInsets.ime` 可用；不需要改 `AndroidManifest.xml`。
  工具条所在容器需要 `Modifier.imePadding()`，且**不能**放在 `verticalScroll` 内部。

**顺带修**：现有 `FormatToolbar`（`DocumentPreview.kt:459-505`）保留为「文档内工具条」，
但改为**只在没有聚焦输入框时显示**（聚焦后由浮动工具条接管），避免两套工具条同时出现。

### P0-2 待办 / 标签 / 图片 / 附件 四类插入（对应 G2）

**新增** `android/app/src/main/java/com/mindflow/app/notes/NoteMedia.kt`：

- `fun todoSnippet(): String = "- [ ] "`；
- `fun tagSnippet(tag: String): String = "#$tag "`（**只插入文本**，不建标签索引，
  与 PC 端一致——PC 没有标签体系，Android 也不应造出跨端不同步的语义）；
- `fun imageMarkdown(alt: String, url: String): String = "![$alt]($url)"`；
- `fun attachmentMarkdown(name: String, url: String): String = "[$name]($url)"`；
- `fun insertAt(value: TextFieldValue, snippet: String): TextFieldValue`
  —— 在**光标处**插入（不是新建块），插入后光标落在 snippet 之后；
  复用 `DocumentPreview.kt:745-778` 已有的 `wrapSelection` / `toggleLinePrefix` 语义。

**图片 / 附件的上传通路**（复用现有能力，不新造）：

- `kb/KbUpload.kt` 已经封装了「读 Uri → 上传 `/file-api/files` → 返回 URL」，
  但它的调用方只有知识库导入。本次把它提升为可被笔记复用的公开函数
  （`KbUpload.upload(context, uri, token, base): Result<String>`）；
- ViewModel 新增一个窄接口：
  `suspend fun uploadNoteMedia(uri: Uri): Result<String>`（内部走 `KbUpload` +
  `authStore.token` + `syncServer`），返回可直接写进 Markdown 的 URL；
- 失败时（未登录 / 未配置文件服务 / 网络错误）**明确提示**，不静默失败
  （与 PC 端 `kb-files.ts` 的错误分类一致）。

**入口**：
- 浮动工具条的「图片」「附件」按钮 → `ActivityResultContracts.OpenDocument`
  （`image/*` / `*/*`）→ 上传 → `insertAt(光标处)`；
- 正文里**长按 / 粘贴板有图片**时，工具条「图片」按钮高亮提示（P2 再做真粘贴）。

### P0-3 浮动页面级底栏（对应 G3）

**新增** `android/app/src/main/java/com/mindflow/app/shell/MindFlowFloatBar.kt`：

- 形态：`align(BottomCenter)` 的圆角胶囊（`radii.pill`、`surface` 底、`border`、
  12dp 阴影），高 52dp，`navigationBarsPadding()` 之上再留 12dp；
- 内容：`← → 🔍 ＋ ⑨ ☰`，与 Obsidian 截图一一对应：
  - `←` 返回上一页（页面级历史，见下）；
  - `→` 前进；
  - `🔍` 打开检索页（复用现有 `SearchScreen`）；
  - `＋` 新建页面（导图 / 文档二选一的底部弹层）；
  - `⑨` 标签数徽标 → 点开标签切换弹层（复用 `MindFlowTabBar` 的数据）；
  - `☰` 菜单（设置 / 新建文件夹 / 导出）。
- **分层规则**（避免与现有 3 项底栏打架）：
  - 笔记页（导图 / 文档）→ **隐藏** `MindFlowBottomBar`，显示 `MindFlowFloatBar`；
  - 列表页 / 知识库页 / Ray 页 → 保留 `MindFlowBottomBar`，不显示浮动胶囊；
  - 这样 Obsidian 的「页面级导航」与 MindFlow 的「应用级导航」各归其位。

**页面级历史**（不放进 ViewModel，与现有 `collapsedFolders` / `searchOpen` 一样
做成 `LibraryShell` 的本地 UI 状态，避免污染同步载荷）：

```kotlin
// shell/NavHistory.kt（新增，纯函数 + 单测）
class NavHistory(private val limit: Int = 50) {
    fun current(): String?
    fun visit(pageId: String)      // 前进时截断 index 之后的历史
    fun back(): String?
    fun forward(): String?
    val canBack: Boolean
    val canForward: Boolean
}
```

- 打开页面 → `visit(id)`；点 `←` → `back()` 返回上一页 id，没有则回列表页；
- 上限 50 条，超出丢最旧（与 PC `App.tsx` 的前进/后退语义一致）。

### P1-1 阅读视图切换上移（对应 G4）

- 顶栏右侧（`MindFlowTopBar.kt:104-147`）在**文档页**增加一个「阅读 / 编辑」圆形按钮，
  与 Obsidian 的「书」图标位置一致；
- 文档页内部的「阅读 / 编辑」两个圆形按钮（`DocumentPreview.kt:206-231`）**保留**，
  但改为跟随顶栏状态（单一数据源：`DocumentPreview` 的 `reading` 提升到 `PageWorkspace`，
  或用一个 `rememberSaveable(page.id)` 的共享状态）。
  **本轮采取更稳的做法**：顶栏按钮只负责「切到阅读 / 切到编辑」，内部按钮保留，
  两者通过 `PageWorkspace` 传入的 `reading`/`onReadingChange` 同步。

### P1-2 图片渲染（对应 G5，只做轻量版）

- 不引入 Coil / Glide（保持零图片库依赖，与现有决策一致）；
- `MarkdownImageCard`（`MarkdownView.kt:393-445`）改为：
  - 用 `rememberAsyncImagePainter` 不可用 → 用 `android.graphics.BitmapFactory` +
    `remember(url)` + `LaunchedEffect` 在 IO 上解码，渲染 `Image(bitmap)`；
  - 失败 / 加载中 → 退回现有占位卡片；
  - 点击仍然用系统浏览器打开原图（保持现有行为）。
- **风险**：`BitmapFactory` 需要网络权限（已有 `INTERNET`）+ 大图解码 OOM。
  本轮**只做**：`http(s)://` 链接走 `BitmapFactory.decodeStream` + `inSampleSize` 降采样
  （目标宽 ≤ 1080px），并加 60s 超时与失败回退。若实现复杂度过高，**降级为不做**，
  只保留占位卡片，并在 backlog 记录。

---

## 3. 本轮实施范围（Work Order）

| 包 | 内容 | 文件（写作用域） | 依赖 |
| --- | --- | --- | --- |
| **WP-1** | 浮动格式工具条 + 待办/标签/图片/附件插入 | `pages/FormatBar.kt`(新)、`notes/NoteMedia.kt`(新)、`pages/DocumentPreview.kt`、`pages/PageWorkspace.kt`、`kb/KbUpload.kt`、`shell/MindFlowViewModel.kt`、`app/src/test/.../pages/FormatBarTest.kt`(新) | 无 |
| **WP-2** | 浮动页面级底栏 + 页面级导航历史 + 顶栏阅读切换 | `shell/MindFlowFloatBar.kt`(新)、`shell/NavHistory.kt`(新)、`shell/MindFlowApp.kt`、`shell/MindFlowTopBar.kt`、`app/src/test/.../shell/NavHistoryTest.kt`(新) | 无（与 WP-1 文件不重叠） |
| **WP-3** | 同步 / 问答端到端测试 | `app/src/test/.../integration/*.kt`(新)、`.review/*.mjs`、`docs/*test-report*.md` | 需 WP-1/WP-2 完成后跑全量 |

**WP-1 与 WP-2 文件不重叠**，可并行；两者都新增 `app/src/test` 下的测试文件，但文件名不同。

### 验收标准

1. `./gradlew :app:assembleDebug` 通过；
2. `./gradlew :app:testDebugUnitTest` 全绿（含新增单测）；
3. 新增逻辑（`NavHistory`、`NoteMedia` 的 snippet 生成与光标插入、`FormatBar` 的
   动作枚举与置灰规则）有单元测试覆盖；
4. 深色 / 浅色各走查一遍（代码层面：不硬编码颜色，全部走 `MindFlowTheme.colors`）；
5. 不引入新的第三方依赖（不引入 Coil / Glide / 富文本编辑器）。

### 明确不做（避免过度设计）

- 不做真正的富文本 / WYSIWYG 编辑（MindFlow 的正文就是 Markdown 源码，PC 端同样如此）；
- 不做标签体系（PC 没有，做了会造成跨端不同步的语义）；
- 不替换现有 3 项应用级底栏（那是 MindFlow 的信息架构）；
- 不照搬 Obsidian 的「文件资源管理器」侧栏形态（我们已有 `PageTreeDrawer` 与列表页）；
- 不引入图片加载库。

---

## 4. 与既有文档的关系

- `android/IMPROVEMENTS.md`（阶段九）对齐的是 **ima 手机端**的视觉语言与 PC 端功能补齐；
  本文档对齐的是 **Obsidian 移动端**的交互形态，两者不冲突：
  IMPROVEMENTS 的 §2.5 已经提出「格式工具条」，本文档把它从「文档内一行」升级为
  「键盘感知的浮动层」，并补齐待办 / 标签 / 图片 / 附件四类插入。
- `.review/04-android.md` 是只读缺陷审查（A-01 ~ A-11），本文档不重复其内容；
  但 **A-02（主线程磁盘 I/O）** 与本轮的图片上传/解码直接相关，
  WP-1 的图片上传必须走 `Dispatchers.IO`，不得在 Main 上解码。