# MindFlow for Android · 阶段八（0.3.0）

Kotlin + Jetpack Compose 的 Android 客户端。阶段七把左侧深色图标栏改为**浅色底部导航**（Ray / 知识库 / 笔记），设置入口移到顶栏齿轮；阶段八补齐**服务器同步**与**资料库**两块能力。

> 状态说明：底栏使用 `surface` 浅色底（深色主题为深色 surface）+ 顶部 1dp 分隔线，三项「图标在上、文字在下」；选中项图标与标签用 `accentDeep`，未选中用 `muted`。版本号 **0.4.0（versionCode 4）**，设置页「品牌与关于」显示应用版本。
>
> **服务器同步已接入**：设置页「服务器同步」卡片支持连接码、测试连接、自动同步与立即同步；载荷与 PC 完全同构（Markdown 仓库 + 知识库），Android 单库映射到 `default` 仓库，三方合并逐条对齐 `src/lib/sync.ts`。已在 Windows 桌面端与 Android 模拟器之间完成双向验证。
>
> **资料库已接入**：底部导航「知识库」进入独立资料库页，支持粘贴文本、网页链接与本地文件（PDF / Word / Markdown / 文本 / 图片）导入，解析、切分、BM25 检索与 PC 同规则；登录后原文件上传到文件服务，资料与片段随账户同步。
>
> 账户体系：设置页「账户」卡片可注册 / 登录 / 修改密码 / 退出；会话令牌存 `mindflow.android.auth.v1`，服务器地址可在登录页修改（默认 `http://111.229.195.154`）。

---

## 1. 技术选型

| 项目 | 选择 | 理由 |
| --- | --- | --- |
| 语言 / UI | Kotlin 2.0.21 + Jetpack Compose（BOM 2024.12.01） | PC 端是 React 19 + 自研 SVG 布局，DOM/CSS 无法直接搬到 Android；Compose 的声明式模型与 React 最接近，树形布局、主题 token、状态切换可以按同样的思路实现。 |
| 构建 | Gradle 8.9 + Kotlin DSL + AGP 8.7.3 | 与 Android Studio 当前稳定工具链匹配；版本目录 `gradle/libs.versions.toml` 统一依赖，后续升级只改一处。 |
| SDK | minSdk 26 / compileSdk 35 / targetSdk 35 | Android 8.0 起可用自适应图标；API 26+ 覆盖足够广，避免为旧系统维护两套主题与图标。 |
| JDK | 17 | AGP 8.x 要求；`core:model` 也固定 JVM 17，便于后续抽成 KMP 共享模块。 |
| 依赖 | 仅 Compose / Material3 / Lifecycle / Activity | 不引入第三方图库或 UI 库，延续 PC 端「自研布局 + 设计令牌」的路线；品牌图标全部来自仓库内品牌物料。 |
| 存储 / 网络 | 本地 JSON + SharedPreferences | 库体量在 KB 级且按整份读写，直接复用 PC 的 `mindflow-library` v4 JSON 契约；标签与外观用 SharedPreferences。`/sync-api` 仍为预留。 |

### 为什么不是 WebView / React Native / KMP UI

- **WebView 套壳**：能最快复用 PC 页面，但触摸手势、输入法、性能、离线存储边界都要另做一套适配，而且 PC 的鼠标/键盘快捷键体系无法直接映射，最终会变成「移动端另起交互」。
- **React Native**：仍需重写 SVG 画布与块编辑器，收益主要是 JS 复用；团队当前 Android 侧以 Kotlin 为主，维护成本更高。
- **KMP UI（Compose Multiplatform）**：可以作为后续选项；当前先把数据契约抽成纯 Kotlin 的 `core:model`，它已经是 JVM 模块，未来可以被 KMP / 服务端工具复用。UI 仍用 Android Compose，避免为 iOS / 桌面额外承担适配成本。

### 为什么存储不用 Room / DataStore

- 页面是整棵块树，当前操作是「整库读 / 整库写」，没有按行查询、分页或大数据集需求；
- PC 的 `.mindflow.json` 导出格式就是 `mindflow-library` v4，JSON 文件可以直接与导入 / 导出 / 同步载荷对齐，不需要在 Room 实体和同步 DTO 之间再做一层映射；
- `AtomicFile` 已能覆盖写入中断，备份文件对应 PC 的 `BACKUP_KEY`；等知识库二进制、附件或全文索引进来时，再按需引入 Room / 文件分区。

---

## 2. 模块划分与包结构

```
android/
├── settings.gradle.kts              # :app / :core:model / :core:designsystem
├── build.gradle.kts                 # 插件版本统一声明
├── gradle/libs.versions.toml        # 版本目录
├── gradle/wrapper/                  # Gradle 8.9 wrapper
├── scripts/sync-brand-assets.mjs    # 品牌 SVG -> Android vector 派生脚本
├── brand-assets.lock.json           # 生成物清单（脚本自动维护）
├── app/                             # 应用外壳、页面与本地库（com.mindflow.app）
│   └── src/main/java/com/mindflow/app/
│       ├── MainActivity.kt          # 入口、主题状态、系统栏明暗、onStop flush
│       ├── data/                    # LibraryCodec / LibraryStore / TabsStore
│       ├── shell/                   # 外壳：BottomBar / TopBar / TabBar / StatusBar / ViewModel
│       ├── pages/                   # 导航列表、导图布局与画布、文档渲染、检索页、命名弹窗
│       ├── search/                  # NoteSearch（BM25）、高亮工具
│       ├── ray/                     # 模型预设与配置存储、OpenAI 兼容流式客户端、提示词与引用
│       ├── screens/                 # Ray 问答页
│       ├── settings/                # 全页设置、主题与字号持久化
│       ├── screens/                 # Ray 空状态
│       └── content/                 # 页面统计
├── core/model/                      # 纯 Kotlin JVM（com.mindflow.core.model）
│   ├── Page.kt                      # Block / Page / Folder / Library / PageView / SyncContract
│   └── LibraryOps.kt                # 删除 / 移动 / 排序的纯函数，JVM 单测覆盖
└── core/designsystem/               # Android Library（com.mindflow.designsystem）
    ├── theme/                       # Colors / Dimens / Typography / MindFlowTheme
    ├── brand/                       # 品牌资源清单与 Compose 封装
    ├── component/                   # 分段切换、按钮
    └── src/main/res/drawable/       # 由脚本生成的品牌 vector
```

### 模块职责

- **`:core:model`**：数据契约，不依赖 Android。字段与 PC 端 `src/types.ts` 对齐；`LibraryOps` 承载删除 / 移动 / 排序等库级操作，导入 / 导出、同步合并与单元测试都直接复用。
- **`:core:designsystem`**：设计令牌、主题、品牌资源、跨页面基础组件。视觉工程师只需要改这一层，页面不硬编码颜色与字号。
- **`:app`**：应用外壳、页面组织、多标签、Markdown 渲染与本地持久化。`MindFlowViewModel` 持有唯一的 `Library` 快照和标签会话；页面层只发送编辑事件，不各自维护副本。

---

## 3. 与 PC 端的对齐

### 3.1 交互映射

| PC 端 | Android 端 | 说明 |
| --- | --- | --- |
| 左侧深色 `Ribbon`（Ray / 知识库 / 笔记） | `MindFlowBottomBar` | 改为底部横排三个入口（Ray / 知识库 / 笔记）；浅色 `surface` 底 + 顶部 1dp 分隔线，每项图标在上、文字在下；选中项图标与标签用品牌绿 `accentDeep`，未选中用 `muted`。 |
| 底部更多菜单里的「设置」 | 顶栏齿轮 | 设置从顶栏进入（笔记 / 知识库 / Ray 顶栏都有齿轮），底栏不再放设置；进入全页设置时隐藏底栏，返回后回到进入前的页面。 |
| 顶栏「导图 / 文档」分段切换 | `MindFlowTopBar` 内的 `MindFlowSegmentedControl` | 中性容器 + `mf_accent_soft` 选中底片 + `mf_accent_deep` 文字；切换只改 `Page.view`。 |
| 顶栏新建导图 / 新建文档 | `+` 菜单 | 窄屏收纳为「新建导图页面 / 新建文档页面 / 新建文件夹」；创建后立即进入页面。 |
| 标签栏 | `MindFlowTabBar` | 支持多标签切换、关闭；标签顺序、当前页与关闭后的相邻激活与 PC 一致，分屏未实现。 |
| 页面 / 文件夹侧栏 | `LibraryScreen` | 同一父级下文件夹在前、页面在后，均按中文标题排序；支持展开 / 收起、新建子文件夹、新建页面与重命名。「知识库」与「笔记」共用页面库（尚无独立 KB 资料模型），入口差异只在标题文案。 |
| 空状态（Ray 插画 + 创建入口） | `LibraryEmptyState` | 保留品牌插画与创建入口；最近打开按 `lastOpenedAt` 排序，数据来自本地库。 |
| 底部状态栏（节点数 / 词数 / 字符数） | `MindFlowStatusBar` | 沿用 PC 的展示口径；列表页显示页面数，右侧显示「已自动保存到本机」。 |
| 文档视图窄列 + 大标题 + 页面结构 | `DocumentPreview` | 默认 Markdown 阅读模式，顶部「阅读 / 编辑」可切回标题、正文、块标题 / 块正文编辑。 |
| 导图纯白画布 + 根节点 + 子节点 | `MapPreview` | 手势层统一处理平移 / 缩放 / 双击复位，节点卡片不消费手势；布局由 `computeMapLayout` 从 `src/lib/layout.ts` 的定位规则移植。 |
| 顶栏「搜索」 | `MindFlowTopBar` 搜索按钮 → `SearchScreen` | 打开全页检索，查询即时出结果；点击结果回到页面并高亮命中。 |
| Ray 入口与 Ray 页 | `MindFlowBottomBar` → `RayScreen` | Ray 顶栏同样提供齿轮设置；与 PC `RayView` 同一套交互：输入卡、模型 chip、引用 chip、停止 / 重新生成；检索范围固定为「笔记」。 |
| 页面标题跟随根节点 | 导图根节点 / 文档大标题 | 两处都写回 `Page.title` 与 `root.text`，顶栏与标签栏只读展示。 |

### 3.1.1 底部导航与系统 inset

- **结构**：`MindFlowApp` 改为「内容区 + 底部导航」的纵向布局；内容区 `weight(1f)`，底栏内容高 `bottomBarHeight = 56dp`（不含手势导航 inset），因此列表、导图、文档、Ray、搜索页都只使用剩余高度，不会被底栏盖住。
- **主题**：底栏用 `surface` 底并加顶部 1dp `divider`；浅色主题为白色底，深色主题自动切换到深色 surface，不再是固定深色面板。
- **排布**：三项等宽 `weight(1f)`，每项「图标 24dp 在上、标签 `navLabel`（10.5sp）在下」，图标与文字间距 2dp；单项高度 56dp，实际点击区域覆盖整项，满足触控目标。
- **选中态**：选中项图标与标签统一用 `accentDeep`，未选中用 `muted`；不再绘制 active 底片，也不再使用双色 active 矢量。Ray 采用品牌线性图标 `ai-chat`，与其余两项一致可 tint。
- **inset**：状态栏由内容区 `WindowInsets.statusBars` 让位；导航条 inset 由底栏自身的 `navigationBarsPadding()` 吸收，`surface` 背景会铺到系统手势条后面。设置页隐藏底栏时由内容区补 `navigationBars` 留白。
- **层级**：弹窗仍用 Compose `Dialog` 浮在底栏之上；编辑态的焦点与输入法行为未改动。

### 3.2 数据契约

| PC 端（`src/types.ts`） | Android（`core:model`） | 备注 |
| --- | --- | --- |
| `Block { id, text, collapsed, children, body?, noteId? }` | `Block(...)` 同名字段 | `image` 仅用于旧数据迁移，Android 未建模。 |
| `Page { id, title, view, root, folderId?, lastOpenedAt?, updatedAt }` | `Page(...)` 同名字段 | `view` 为 `PageView.Map / Document`。 |
| `PageView = 'map' \| 'document'` | `enum class PageView { Map, Document }` | JSON 序列化时映射回 `map` / `document`。 |
| `Folder { id, name, parentId, createdAt }` | `Folder(...)` | `parentId = null` 表示根级。 |
| `Library { version: 4, docs, folders, currentDocId, updatedAt }` | `Library(...)` + `LIBRARY_VERSION = 4` | 增加 `format = "mindflow-library"` 常量，落盘时写入。 |
| `/sync-api` + `SYNC_TOKEN` | `SyncContract.BASE_PATH / TOKEN_HEADER` | 当前只记录契约，不发请求。 |

JSON 编解码在 `app/data/LibraryCodec.kt`，使用 Android 内置 `org.json`，不修改 `core:model`，也不引入 Android 专属字段。

### 3.3 本地持久化与迁移

| PC 端 | Android 端 | 语义 |
| --- | --- | --- |
| `localStorage['mindflow.library.v3']`（整库 JSON） | `filesDir/library/library.json` | 整份 `Library` 原子写入；路径在应用私有目录，卸载即清除。 |
| `localStorage['mindflow.library.v3.backup']` | `library.backup.json` | 每次写入前复制上一版；主文件损坏时回退。 |
| `mindflow.library.v2` / 更早的单文档 key | 不单独占文件 | 读取时由 `LibraryCodec` 迁移为 v4 后写回。 |
| 浏览器 `localStorage` 配额 | 应用私有存储 | 不受 5MB 配额限制；当前库为 KB 级。 |
| IndexedDB（`kb-store` / `kb-files` 等） | 尚未实现 | 知识库正文、附件、二进制后续按需放 `filesDir` 或 Room；当前 MVP 不包含知识库。 |
| `localStorage['mindflow.ui.v1']`（`fontScale`） | SharedPreferences `mindflow.android.ui.v1` | `0.9 / 1 / 1.1 / 1.2` 档位与默认值一致；Android 额外保存 `themeMode`。 |
| `localStorage['mindflow.tabs.v1']` | SharedPreferences `mindflow.android.tabs.v1` | 只保存打开的页面 ID 顺序；当前页仍由 `Library.currentDocId` 决定，标签不进入库文件或同步载荷。 |

**版本迁移**（`LibraryCodec.decode`）：

- v4：当前结构，直接读取；
- v3：`kind` + 页面级 `body` + 块上的 `note` 归一为 `view` + 根块 `body`；
- v2：只有 `docs` 的库，全部按导图页面读取；
- v1：单文档 `root` 包装成一个页面；
- 写入始终使用 v4 与 `parseLibraryFile` 兼容的字段，PC 可直接把 `library.json` 当作无信封的 `.mindflow.json` 读取。

**最近打开、当前页与标签**：`Page.lastOpenedAt` 在新建 / 打开 / 切换标签时更新，「最近打开」按它倒序取前 6 个；`Library.currentDocId` 决定当前标签页，`MindFlowTabBar` 的顺序保存在 `mindflow.android.tabs.v1`。关闭当前标签后激活相邻标签，全部关闭时 `currentDocId` 写为空并回到列表；重启时先校验标签 ID，再恢复当前页与标签顺序，不自动打开库里的第一页。

**同步兼容性**：`library.json` 的 `docs / folders / currentDocId / updatedAt` 与 PC 导出结构一致；后续 `/sync-api` 可以直接把这份快照作为本地版本，配合 `X-Sync-Token` 做三方合并。同步队列、冲突提示与 outbox 尚未实现；块级合并粒度以服务端与同步工程师确认的契约为准。

### 3.4 编辑语义

| 操作 | 数据变化 | 视图影响 |
| --- | --- | --- |
| 新建页面 | 追加 `Page`，`root.text = title`，`currentDocId = id` | 进入导图或文档视图；空状态两个入口都可用 |
| 编辑标题 | `Page.title` 与 `root.text` 同步 | 导图根节点、文档大标题、顶栏、标签栏同时更新 |
| 编辑文档正文 | `Page.root.body` | 文档视图正文；字数 / 字符数更新 |
| 编辑块 | 对应 `Block.text` / `Block.body` | 导图节点标题 / 副标题、文档页面结构同步更新 |
| 新增文本块 | 追加到 `root.children` | 导图新增节点，文档页面结构新增一行 |
| 新增子节点 | 追加到该 `Block.children`，同时展开父节点 | 导图向右展开一层；文档页面结构按层级缩进显示 |
| 展开 / 收起 | 只改 `Block.collapsed` | 导图隐藏 / 显示该节点的子树，不删数据 |
| 切换视图 | 只改 `Page.view` | 同一棵块树重新渲染，不复制、不清空内容 |

文本输入按 250ms 防抖落盘；新建、打开、关闭、切换视图立即落盘；`MainActivity.onStop()` 与 `ViewModel.onCleared()` 会 flush 最后一笔编辑。

### 3.5 页面 / 文件夹导航

| 行为 | Android 实现 | 与 PC 对齐 |
| --- | --- | --- |
| 列表入口 | 底部导航「笔记」与「知识库」都进入同一份页面 / 文件夹库，标题文案不同 | PC 的知识库是独立资料来源；Android 暂无 KB 数据模型，本阶段先让两个入口都能导航页面，不把页面藏起来，独立资料 / 检索留给后续阶段 |
| 层级 | `Folder.parentId` 递归展开，文件夹可建子文件夹 | 与 `DocSidebar` 的文件夹树一致 |
| 排序 | 同一父级下文件夹在前、页面在后；默认按 `Collator(Locale.CHINA)` 标题排序，可切换「最近打开」查看排序（不写库） | 名称排序对齐 PC 的 `localeCompare('zh')`；最近排序是 Android 的查看项，PC 无手动 / 最近排序字段 |
| 新建 | 顶栏 `+` 新建导图 / 文档 / 根文件夹；文件夹菜单可建子文件夹与页面 | 保留 PC 的新建入口语义 |
| 重命名 | 页面 / 文件夹的 `more` 菜单打开命名弹窗；页面重命名同步 `root.text` | PC 的重命名行为 |
| 打开 | 点击页面加入标签并进入页面；文件夹只展开 / 收起 | 对齐 PC 的文档树打开逻辑 |
| 删除 / 移动 | `more` 菜单进入二次确认删除、或「移动到…」文件夹选择弹窗 | 语义对齐 PC，交互从拖拽改为弹窗（见 3.5.1） |

**当前页高亮**：列表中以 `currentDocId` 高亮当前标签页；关闭当前标签后，标签栏和列表状态同步更新。

### 3.5.1 整理：删除 / 移动 / 排序

行为基准来自 PC：`src/lib/library.ts` 的 `deleteFolder` / `moveDocToFolder` / `moveFolder`，以及 `src/App.tsx` 的 `deleteDocument` / `removeLibraryFolder` / `moveLibraryFolder`。Android 侧实现为 `core:model` 的 `LibraryOps` 纯函数，界面只负责确认与提示。

| 操作 | Android 语义 | 与 PC 的差异 |
| --- | --- | --- |
| 删除页面 | `more` →「删除页面」→ 二次确认；从库中移除页面，清理标签与 `currentDocId`，其它页面里 `noteId` 指向它的节点退化为普通节点；至少保留一个页面，只剩一页时菜单禁用 | PC 的删除按钮没有确认弹窗（直接删），Android 按阶段要求补二次确认；「至少保留一个页面」与 PC 一致 |
| 删除文件夹 | `more` →「删除文件夹」→ 二次确认，弹窗列出子树内的页面与子文件夹数量；删除后直接子文件夹与页面**上移到父级**，不级联删除内容 | **与阶段描述的「文件夹会连带子项」不同**：PC 的 `deleteFolder` 是「内容上移到上一级，不丢数据」，Android 沿用 PC 语义，避免误删整棵子树；确认弹窗明确写出影响数量与「会上移、不会删除」。如后续产品确需级联删除，应在 PC 与同步契约同步调整后再改 |
| 移动页面 | `more` →「移动到…」→ 选择根目录或文件夹；只改 `folderId`，页面 id、标签、`lastOpenedAt`、检索跳转目标都不变 | PC 用拖拽到文件夹；Android 没有 hover / 拖拽落点，改为文件夹选择弹窗，语义相同 |
| 移动文件夹 | 同上；目标列表排除自身与整棵子树，禁止移入自身 / 子级；只改 `parentId`，id 不变；目标父级下重名时自动追加「 2」「 3」 | 与 PC 的 `moveFolder` 一致 |
| 排序 | 列表头部「名称 / 最近打开」分段切换，只影响展示，不写库、不同步；文件夹始终按名称排序，页面在两种模式下分别按标题 / `lastOpenedAt` 排序 | PC 只有名称排序，没有手动顺序字段；Android 不引入手动顺序，避免与 PC / 同步载荷冲突 |
| 备份文件 | 删除只改 `library.json` 里的页面 / 文件夹；`library.json.backup` 保留，不作为删除对象 | 与 `LibraryStore` 的备份策略一致 |

**移动后的引用稳定性**：移动不修改页面 id，标签会话（`mindflow.android.tabs.v1`）、`currentDocId`、最近打开与检索跳转都按 id 关联，因此不会失效。移动文件夹后，其子页面仍在同一子树内，路径变化只影响展示层级。

**排序的视图边界**：排序状态保存在外壳的 `rememberSaveable` 中，退出应用或重启后回到 PC 默认的名称排序；`Library.updatedAt` 不会因为切换排序而变化。

### 3.6 多标签

- 标签顺序即打开顺序；点击标签切换页面，关闭标签后激活相邻标签（优先右侧，没有则左侧）。
- 关闭最后一个标签时 `currentDocId` 置空、回到列表，页面本身仍保留在库中。
- 标签列表写入 `mindflow.android.tabs.v1`；`currentDocId` 随 Library 落盘。启动时：
  1. 过滤掉不存在的页面 ID；
  2. 标签有效但当前页不在标签中时，激活第一个标签；
  3. 标签为空时回到列表，不自动打开库里的第一页。
- 与「最近打开」一致：切换标签会更新 `lastOpenedAt`，列表的最近打开顺序随之变化。
- 未实现分屏、标签拖拽排序、前进 / 后退。

### 3.7 文档 Markdown 渲染

文档视图默认进入阅读模式，顶部「阅读 / 编辑」切换。阅读只读取 `Page.root.body`，编辑仍写回同一个字段，因此切换不会改内容。

| Markdown | 渲染 |
| --- | --- |
| `#` – `######` | 六级标题，字号 / 行高按层级递减 |
| `-` / `*` / `+` 列表 | 圆点列表；连续行合并为一组 |
| `1.` / `1)` 列表 | 有序列表，按组内序号渲染 |
| `>` 引用 | 左侧 2dp 竖线 + 弱化斜体 |
| 以 \`\`\` 开头的围栏代码块 | 等宽字体、`surface2` 底、可横向滚动 |
| `---` 分隔线 | 1dp 分隔线 |
| `**粗体**` / `*斜体*` / `~~删除~~` / `` `行内代码` `` | 对应 `SpanStyle` |
| `[文本](https://…)` | `LinkAnnotation.Url`，绿色下划线，点击交给系统浏览器 / 邮件 |
| 段落 | 连续行以空格合并，空行分段 |

**边界**：图片、表格、HTML、嵌套列表、任务列表按普通段落或文本处理，不做不安全 HTML 注入；相对链接只做样式、不注册点击。链接点击依赖 Compose `Text` 的 `LinkAnnotation`，需在真机上确认系统浏览器跳转。

### 3.8 设计令牌

中性色逐项取自 PC 端 `src/index.css` 文件末尾的「设计系统收敛层」；强调色按 Android 设计令牌 1.1.0 改为品牌绿。深色档的中性色按同一层级推导，绿色按深底规则提亮。

| Kotlin token | 浅色 | 深色 | 用途 |
| --- | --- | --- | --- |
| `background` | `#F7F7F8` | `#121413` | 应用底色 |
| `surface` | `#FFFFFF` | `#191C1A` | 顶栏、标签栏、状态栏、内容区 |
| `surface2` | `#F7F7F8` | `#1E211F` | 分段控件底、次级按钮 |
| `surface3` | `#F1F1F2` | `#242825` | 标签选中、禁用底 |
| `surfaceHover` | `#EFEFF0` | `#2A2E2B` | 按压 / 悬停 |
| `raised` | `#FFFFFF` | `#2A2E2B` | 节点卡片等浮起表面 |
| `ink` / `ink2` / `ink3` | `#18181B` / `#3F3F46` / `#52525B` | `#F4F6F2` / `#C9CEC8` / `#A8AFA8` | 标题 / 次级文字 / 正文 |
| `muted` / `faint` | `#71717A` / `#A1A1AA` | `#8F978F` / `#6F776F` | 说明文字 / 极弱信息 |
| `border` / `borderStrong` / `divider` | `#ECECEE` / `#DEDEE1` / `#F1F1F2` | `#2B302C` / `#3A403B` / `#232724` | 描边与分隔线 |
| `accent`（`mf_accent`） | `#2E9E60` | `#4CBA7F` | 选中态、品牌细节 |
| `accentDeep`（`mf_accent_deep`） | `#1E7A46` | `#4CBA7F` | 主按钮、焦点环、选中态文字 |
| `accentSoft`（`mf_accent_soft`） | `#E6F2E9` | `#1E2A23` | 选中态底片，由容器绘制 |
| `onAccent`（`mf_on_accent`） | `#FFFFFF` | `#101312` | 主按钮文字 / 图标 |
| `focusRing`（`mf_focus_ring`） | `#1E7A46` | `#4CBA7F` | 焦点环，直接取 accent_deep |
| `rail` / `railInk` | `#171A18` / `#F4F6F2` | `#0E100F` / `#F4F6F2` | 品牌深色底与反白文字（当前底栏改用 `surface`，令牌保留） |
| `spacing` | `2 / 4 / 6 / 8 / 12 / 16 / 22dp` | 同左 | 对应 `--sp-*` |
| `radii` | `4 / 6 / 8 / 10 / 12 / 16 / 999dp` | 同左 | 对应 `--r-*` |
| `typography` | `9.5 / 10 / 11 / 12 / 12.5 / 13 / 15 / 26sp` | 同左 | 对应 `--fs-*` 与文档大标题 |
| `strokes` | `1dp` 描边 / 图标 1.5 / 焦点环 3dp | 同左 | 对应 1px 边框与品牌描边规范 |

**绿色使用规则**：只用于选中态、主按钮（每屏最多一个）、焦点环和品牌细节；正文、边框、未选中图标继续用中性色；不使用亮绿做正文或大面积背景。主按钮与焦点环取 `accentDeep`，不取 `accent`。

**已知偏差**：PC 端控件高度多为 22–28px，Android 为了触控把主要按钮提高到 34–36dp、顶栏图标按钮热区 40dp；标签关闭与「最近打开」chip 仍接近 PC 尺寸（24–32dp），后续统一提升到 48dp。视觉比例保持，数值不等同。

### 3.9 导图画布交互

布局由 `pages/MapLayout.kt` 的 `computeMapLayout` 计算，移植自 PC `src/lib/layout.ts` 的定位规则：根节点在左、子节点向右展开、父节点在自己的子树块内垂直居中、兄弟间距随层级收紧、折叠节点不参与布局也不产生连线。

| 交互 | 实现 | 与 PC 的关系 |
| --- | --- | --- |
| 画布结构 | 全屏手势层位于世界层之下，节点卡片不挂 `clickable`，由画布统一做命中测试 | PC 是 SVG + 鼠标事件；Android 用同一套「先命中、再分发」的思路，避免缩放 / 平移与点击抢事件 |
| 平移 | 单指拖动，超过 `touchSlop` 才开始移动 | 对应 PC 的拖拽画布 |
| 缩放 | 双指捏合以手势中心缩放，范围 `0.25`–`2.0` | 直接取 PC 的 `MIN_ZOOM` / `MAX_ZOOM` |
| 缩放按钮 | 底部 `−` / `＋` 每次 ×1.2；点百分比重置 100%；「适应」重新 fit | 与 PC 工具栏按钮同一因子与语义 |
| 双击 | 空白处复位到「适应画布」；节点上进入标题编辑 | PC 双击节点是重命名，语义一致 |
| 单击节点 | 选中，节点描边变 `accent_deep`，底部出现「编辑 / 子节点 / 展开收起」 | PC 用右键 / 悬浮菜单，Android 收敛成底部操作条 |
| 折叠 | 改写 `Block.collapsed`，节点右下角显示隐藏的子节点数 | 字段与 PC 完全相同，切到 PC 后折叠状态仍然生效 |
| 编辑入口 | 根节点编辑写 `Page.title` + `root.text`；子节点编辑写 `Block.text`；顶栏标题保持只读 | 与阶段三的标题同源规则一致 |
| 缩放 / 平移状态 | `remember(page.id)`，只在内存中；切页、重进导图、双击空白都会复位 | 按要求不持久化，不写库、不进同步载荷 |

**尺寸取整**：根节点 190×60dp、子节点 160×52dp；`gapAfter` 58 / 44 / 34，`siblingGap` 18 / 12 / 8。PC 对应值为 92 / 62 / 50 与 22 / 14 / 11，但 PC 除根节点外是纯文字节点（宽度由文本测量），Android 用固定宽高卡片 + 两行省略，手机视口只有 360–420dp，因此等比收紧，避免一屏只能看到两三个节点。

**编辑态**：进入编辑会移除手势层，`BasicTextField` 独占事件；「完成」或键盘 Done 退出编辑，避免输入法与画布手势互相打断。

### 3.10 BM25 检索与命中高亮

`search/NoteSearch.kt` 逐行对齐 PC 的 `src/lib/note-search.ts` 与 `src/lib/kb-search.ts`，没有重新调参：

| 环节 | 规则 |
| --- | --- |
| 分词 | 英文 / 数字按 `[a-z0-9_]+`，长度 ≥ 2 且不在停用词表；中文按二元组切分，单字中文保留 |
| 分块 | 文档按 `\n{2,}` 分段，每段 ≤ 600 字；超长段落从 0 起每 500 字切 600 字；导图每个节点（`text` + `body`）独立成块 |
| 字段 | 词频文本 = `docTitle + "\n" + nodeLabel + "\n" + text`，空节点用「空白节点」占位 |
| 打分 | `k1 = 2.2`、`b = 0.75`；`idf = ln(1 + (N - df + 0.5) / (df + 0.5))`；`norm = 1.2 + len / avg × 0.75`；`score += idf × (count × 2.2) / (count + norm)` |
| 加权 | 标题包含查询 +1.6，节点名包含查询 +1.1 |
| 结果 | 按分数倒序，摘要窗口 `makeSnippet` 同参数（pad 90），检索页取前 20 条 |

**入口与结果**：顶栏「搜索」图标打开 `SearchScreen`，输入即检索（不分词前缀、不发网络请求）；每条结果展示页面标题、类型（导图节点 / 文档段落）、命中节点名与高亮摘要。

**跳转与高亮**：

- 节点命中 → 切到导图、自动展开祖先链、把节点居中并选中，节点标题按查询词高亮，顶部同时显示命中片段（覆盖只命中 `body` 的情况）；
- 文档命中 → 切到文档阅读模式，顶部显示命中片段 callout，正文里所有命中词加 `accentSoft` 底 + `accentDeep` 文字（保留原有粗体 / 链接样式）；
- 高亮状态 `SearchJump` 只在 ViewModel 内存里，切页、切视图、回列表即清空，不写库、不进 `/sync-api` 载荷。

**打分一致性校验**：`NoteSearchTest` 使用与 PC 相同的一批样例（导图 3 层 + 文档 4 段），期望分数由 PC 端 TypeScript 实际运行得到，Kotlin 侧按 `1e-9` 容差逐条比对；覆盖「检索」「Android」「BM25 检索」「高亮」与无命中查询，并校验分词序列与摘要窗口。

### 3.11 Ray 问答

实现位于 `ray/`，逐项对齐 PC `src/lib/model-providers.ts`、`src/lib/model-client.ts` 与 `src/components/RayView.tsx` 的笔记分支。

| 环节 | PC | Android | 说明 |
| --- | --- | --- | --- |
| 服务商预设 | `PROVIDER_PRESETS`，内置走 Vite 同源代理 | `ModelProviders`，取预设里的 `directBaseUrl` | Android 没有开发代理，直接连官方 OpenAI 兼容地址；自定义服务商同样支持 Base URL 或完整地址 |
| 配置存储 | `mindflow.model.v1` + `mindflow.model.keys.v1`（均 localStorage） | SharedPreferences `mindflow.android.model.v1` + `noBackupFilesDir/model-keys.json` | 地址 / 模型名 / 服务商进 SharedPreferences；**API Key 单独存应用私有且不参与系统备份的目录**，不写日志、不进库文件与同步载荷 |
| 请求 | `fetch` + SSE | `HttpURLConnection` + 逐行 SSE 解析 | 规则一致：只认 `data:` 行、忽略注释 / 心跳、`[DONE]` 结束、200 流里的 `error` 也按失败处理 |
| 超时 | 90s 空闲计时器 | `readTimeout = 90s` + `connectTimeout = 15s` | socket 读超时等价于「多久没有新数据就判超时」 |
| 错误分类 | `ModelError.kind` | `ModelErrorKind` | 鉴权 401/403、额度 402、限流 429、模型不存在 404/400、地址 404、5xx、超时、网络、空内容、停止；文案与 PC 一致 |
| 停止 | `AbortController` | `StreamHandle.abort()` + 协程取消 | 先 `disconnect()` 打断阻塞读取，再取消协程；已生成的部分保留、不挂引用 |
| 重试 | 删除该回答后用原问题重问 | `retryRay(messageId)` | 失败的回答显示错误原因 + 「重试」；正常回答显示「重新生成」 |
| 会话存储 | IndexedDB `messages`（`kbId = "ray"`） | `filesDir/ray/thread.json` | 原子写入、最多 200 条；失败 / 停止的消息也保留，便于重试 |

**上下文与引用规则**（与 PC 完全一致，`RayPrompt`）：

- 检索：`NoteSearch.search(pages, question, 6)`，即最多 **6 条** BM25 命中；
- 去重：查询词在分词阶段 `distinct()`；引用编号按 `n = index + 1` 生成；回答解析出的编号也用 `Set` 去重；
- 截断：每条资料正文只取前 **1200 字**（`CONTEXT_CHAR_LIMIT`），资料之间空行分隔；
- 标题：导图节点是 `页面标题 · 节点名`，文档段落只有页面标题；
- 无命中时上下文为「（没有检索到相关资料）」，system 提示词会要求模型说明缺少什么；
- system 提示词、`来源：笔记 / 页面 / 节点` 格式、`[n]` 正则（1–2 位）、历史 `slice(-6)` 都照抄 PC；`[100]` 这类三位编号不会被当作引用；
- 回答完成后只保留真正被引用到的 citation chips，行内 `[n]` 可点击。

**引用跳转**：点击行内 `[n]` 或底部 citation chip，会把引用还原成一条检索命中并复用 `openSearchHit`：节点引用切到导图、展开祖先链、居中选中并高亮；文档段落引用切到阅读模式并置顶显示命中片段。当前问题词作为高亮词，与搜索跳转是同一套 `SearchJump`。

**状态与失败**：

| 场景 | 表现 |
| --- | --- |
| 未配置模型 / 未填 key | 顶部横幅说明缺什么 + 「去设置」；输入仍可编辑，但发送会先给出该提示，不发请求 |
| 无网络 / DNS 失败 | 回答正文显示「网络错误：…」，横幅同步显示，可「重试」 |
| 鉴权失败 / 限流 / 模型不存在 / 5xx | 按状态码给出具体中文原因（含当前服务商与模型名），可「重试」 |
| 请求超时 | 「请求超时：模型接口在 90 秒内没有响应」 |
| 停止生成 | 保留已生成片段、提示「已停止生成」，不标失败 |
| 空内容 / 内容过滤 | 按 `finish_reason` 给出说明（长度截断 / 内容过滤 / 空内容） |

**模型设置**：设置页「模型」卡片提供服务商切换、接口地址、模型名（含常用模型快选）、API Key（默认掩码，可显示）、「测试连接」与错误结果；说明文案会指出与 PC 配置项的对应关系与本地存储位置。

**网络与安全**：`AndroidManifest` 只新增 `INTERNET` 权限；未开启明文流量，自定义地址必须是 HTTPS。仓库与构建产物中不含任何 key，设置页默认掩码显示，代码里没有打印 key 的日志。


---

## 4. 品牌资源接入

### 4.1 来源与命名

| 生成资源 | 源文件 | 说明 |
| --- | --- | --- |
| `brand_ic_<name>.xml`（28 个） | `assets/ray-brand-kit/icons/svg/line/*.svg` | 24 网格线性图标，描边 1.5，写为墨色，运行期 tint，用于未选中态。 |
| `brand_ic_<name>_active.xml`（28 个） | `assets/ray-brand-kit/icons/svg/active/*.svg` | 双色 active：`#1E7A46` 描边 + `#2E9E60` 点缀；生成时剥离 `#E6F2E9` 底片，运行期不加 tint，底片由容器绘制。 |
| `brand_logo_mark.xml` | `logo/svg/mark.svg` | 墨底板 + 白字形 + 绿右半。 |
| `brand_logo_mark_inverse.xml` | `logo/svg/mark-inverse.svg` | 反白品牌标记；底部导航不再挂载，资源仍由品牌脚本维护。 |
| `brand_logo_mark_glyph.xml` | `logo/svg/mark-glyph.svg` | 顶栏 16dp 字形。 |
| `brand_logo_mark_glyph_white.xml` | `logo/svg/mark-glyph-white.svg` | 深底字形，也是启动图标前景的来源。 |
| `brand_ray_avatar.xml` / `_dark` / `_24` | `ray/svg/ray-avatar*.svg` | Ray 三种尺寸 / 底色。 |
| `brand_ray_empty.xml` | `ray/svg/ray-empty.svg` | 空状态插画；卡片与线条颜色引用 `@color/brand_illu_*`，浅色 / 深色各一套。 |
| `ic_launcher_foreground.xml` / `ic_launcher_background.xml` / `ic_launcher_monochrome.xml` | `logo/svg/mark-glyph-white.svg` + `app-icon.svg` 的墨色底板 | 自适应图标与 Android 13 主题图标；`mipmap-anydpi-v26` / `mipmap-anydpi-v33` 分别提供基础版与含 monochrome 的版本。 |

命名规则与设计物料一致：小写连字符的图标名 + 状态目录；Android 资源把连字符换成下划线，并加 `brand_` 前缀，避免与系统或其他库冲突。

**源文件选择**：`public/brand` 是 PC / Electron 运行期镜像（保持 `/brand/...` 绝对路径），`assets/ray-brand-kit` 是设计交付源。已核对两者的 `icons/svg/line`、`icons/svg/active`、`logo/svg`、`ray/svg` 内容一致（`assets` 额外包含 `inverse` 目录）。脚本以 `assets/ray-brand-kit` 为唯一输入，避免双源漂移；`public/brand` 不参与 Android 构建。

**图标状态**：`line/` 当前用于底部导航，运行时按选中 / 未选中 tint `accentDeep` / `muted`；`active/` 双色值写死在 vector 中，作为品牌包保留资源，本阶段底栏不再绘制底片、也不使用 active 矢量。`inverse/` 不单独导入，用 tint 即可。这样 28 个图标各有一套单色与一套双色源，不会把底片烘焙进图标。

**为什么没有多密度位图**：本阶段用到的 56 个图标状态、logo、Ray 与空状态插画都是形状简单的 SVG，全部派生为 vector drawable；`minSdk 26` 对 vector 支持完整，不需要 mdpi～xxxhdpi 的 PNG。后续若加入复杂插画（渐变、纹理、大量路径），再按密度导出位图，并在 lockfile 中登记。

### 4.2 更新流程

1. 设计侧更新 `assets/ray-brand-kit/`（SVG 为唯一源，位图由 PC 的 `npm run brand:icons` 重新导出）。
2. 在仓库根目录运行：

   ```bash
   node android/scripts/sync-brand-assets.mjs
   ```

3. 检查生成文件头部的来源注释、`android/brand-assets.lock.json` 与 `git diff`。
4. 构建验证：`cd android && ./gradlew :app:assembleDebug`。

脚本会校验：line / active 图标各必须是 28 个、必须是 24 网格、遇到 `transform` 会直接报错（避免静默生成错误资源）。**不要手改 `core/designsystem/src/main/res/drawable/brand_*` 与 `app/src/main/res/drawable/ic_launcher_*`**，下次同步会覆盖。

### 4.3 已知差异

- VectorDrawable 不支持 `stroke-dasharray`，`ray-empty` 的两条虚线连接线在 Android 上退化为实线；脚本在文件头注释与 lockfile 中记录。
- 启动图标使用「墨色底 + 白 / 绿字形」的自适应图标；PC 的 `app-icon.svg` 是全出血 1024 图，Android 需要给系统留出安全区，所以前景按 108 视口重新缩放。

---

## 5. 本地构建与运行

### 前置条件

- Android Studio Ladybug 或更新版本（自带 JDK 17）
- Android SDK Platform 35、Build-Tools 35.0.0
- 或命令行：JDK 17 + `ANDROID_HOME` 指向 SDK

### 命令行

```bash
cd android

# 只编译 debug APK
./gradlew :app:assembleDebug

# 安装到已连接的设备 / 模拟器
./gradlew :app:installDebug

# 本地库 codec 单元测试 / lint
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
```

产物：`android/app/build/outputs/apk/debug/app-debug.apk`；交付时另存为带版本号的 `app-debug-0.2.0.apk`（同一份构建）。

### 版本核对

- 应用内：设置 →「品牌与关于」→「应用版本」显示 `0.2.0（versionCode 2）`，页脚也显示相同版本。
- 命令行：`adb shell dumpsys package com.mindflow.app | grep -E "versionName|versionCode"`，应看到 `versionName=0.2.0` 与 `versionCode=2`。
- APK 元数据：`android/app/build/outputs/apk/debug/output-metadata.json` 中 `versionName` 为 `0.2.0`、`versionCode` 为 `2`。
- 若设备仍显示 `0.1.0`，说明装的是旧包：卸载旧包后重新安装 `app-debug-0.2.0.apk`，或使用 `adb install -r` 覆盖安装。

### Android Studio

1. `File → Open` 选择 `android/`（不要选仓库根目录）。
2. 等待 Gradle Sync；`local.properties` 由 IDE 自动生成，已被根 `.gitignore` 忽略。
3. 选择 `app` 运行配置，启动模拟器或真机。

### 更新品牌资源

```bash
# 仓库根目录
node android/scripts/sync-brand-assets.mjs
```

---

## 6. 本阶段验证结论

已在沙箱内完成的验证：

- Gradle 配置、版本目录、三个模块的依赖关系可由 Gradle 解析；
- `:app:assembleDebug` 编译通过并产出 debug APK（详见本任务交付说明）；
- 设计令牌已切到 Android 1.1.0：`mf_accent` / `mf_accent_deep` / `mf_accent_soft` / `mf_on_accent` / `mf_focus_ring` 在浅色 / 深色都有对应值，旧 `brandGreen*` 与中性 accent 引用已清除；
- 28 个双色 active 图标已生成，脚本验证底片 `#E6F2E9` 未出现在生成物中；当前底栏改用 line 图标 + `accentDeep` / `muted` tint，active 资源保留在品牌包；
- 新建页面、标题 / 正文 / 块编辑、追加文本块、双视图切换的数据路径已通过编译；
- 页面 / 文件夹导航、新建子文件夹、页面与文件夹重命名、多标签切换 / 关闭的数据路径已通过编译；
- 导航布局改为浅色底部导航：`MindFlowBottomBar` 使用 `surface` 底 + 顶部 1dp 分隔线，横排 Ray / 知识库 / 笔记，图标 24dp 在上、标签 10.5sp 在下；选中项图标与标签用 `accentDeep`，未选中用 `muted`；设置入口统一放在笔记 / 知识库 / Ray 顶栏的齿轮，打开设置时底栏隐藏，关闭后回到进入前的 destination 与页面；
- 版本号升到 `0.2.0`（versionCode 2），设置页「品牌与关于」与页脚显示 `BuildConfig.VERSION_NAME / VERSION_CODE`；构建产物另存为 `app-debug-0.2.0.apk`；
- 内容区按 `statusBars` 留白，底栏自身吸收 `navigationBars` inset，列表、导图、文档、Ray、搜索页均只占底栏以上的高度；原 `MindFlowRail.kt` 与 `railWidth / railIconBox / railLabel` 令牌已删除；
- 页面 / 文件夹整理已接入：`more` 菜单的删除（二次确认 + 影响数量）、「移动到…」文件夹选择弹窗、列表头部的名称 / 最近打开排序切换；删除当前页后标签与 `currentDocId` 同步清理，移动只改 `folderId` / `parentId`；
- 标签顺序写入 `mindflow.android.tabs.v1`，当前页与「最近打开」继续由 `currentDocId / lastOpenedAt` 驱动；
- 文档 Markdown 阅读模式已接入标题、段落、列表、引用、代码块、分隔线与内联粗体 / 斜体 / 删除线 / 行内代码 / 安全链接；编辑模式仍使用原字段；检索命中时正文内联高亮，页面结构递归展示嵌套块；
- `LibraryCodec` 覆盖 v1 / v2 / v3 / v4 读取并统一写 v4；
- `:app:testDebugUnitTest` 44 个 JVM 单元测试全部通过：`LibraryCodecTest` 6（v4 round-trip、v3 / v2 / v1 迁移、PC 导出信封、非法 JSON），`LibraryOpsTest` 18（移动页面保留 id / 标题、无效目标回退根目录、自身与后代循环校验、移动到根目录、重名追加序号、删除文件夹上移子项、子树影响统计、删除页面清理标签与 `currentDocId`、删除非当前页保持状态、删空标签补下一页、解除 `noteId` 引用、拒绝删除最后一页、名称 / 最近排序、移动目标排除子树与深度），`MapLayoutTest` 4（全树展开、折叠隐藏子孙、父节点在子树内居中、折叠后世界尺寸收缩），`NoteSearchTest` 3（分词、同一批样例分数在 1e-9 内一致、摘要窗口），`RayPromptTest` 7（引用编号与标题、上下文格式与 1200 字截断、system 提示词逐字对齐、最近 6 条历史、引用编号解析、配置判定），`ModelClientLogicTest` 6（地址归一、错误体提取、状态码分类、模型问题识别、空内容说明、预设地址）；
- Ray 页面接入底部导航：顶部同样有齿轮设置入口；提问、流式展示、停止、重试 / 重新生成、引用 chip 跳转，复用 `SearchJump` 的跳转与高亮；
- 模型配置写入设置页，API Key 存 `noBackupFilesDir`，不写日志、不进库文件；`AndroidManifest` 只新增 `INTERNET` 权限；
- 检索入口在顶栏，`SearchScreen` 即时检索并展示页面 / 节点 / 摘要，点击结果切到对应视图、展开祖先并高亮命中；`SearchJump` 不落盘；
- `LibraryStore` 使用 `AtomicFile` + 上一版备份 + 单线程串行写入；
- `Page.view`、标签、主题、字号与 `currentDocId` 均写入持久层，启动时由 ViewModel 恢复；
- 所有生成资源均为合法 XML，`aapt2` 资源链接通过；
- 品牌脚本可重复执行，生成 73 个资源文件与 lockfile（含 28 个 line、28 个 active 与启动图标 / 插画 / 色值）；
- `:app:lintDebug` 0 error / 1 warning：`ObsoleteSdkInt`（自适应图标必须显式放在 `mipmap-anydpi-v26` 才会被 AAPT2 打包，不能合并到无版本限定的 `mipmap-anydpi`）；
- Kotlin 源码通过编译（Compose 编译器、资源引用、R 类均正常）；Markdown 内联 / 块级正则已在 JVM 侧单独校验。

**未验证 / 未实现**：

- 未在真机或模拟器上启动过：沙箱没有可用的 Android Emulator / KVM；**底部导航的浅色底 / 分隔线 / 图标与文字间距 / 触控热区、手势导航 inset 与横竖屏留白、设置页的进入 / 返回与版本号展示、删除 / 移动弹窗的确认与 Toast、列表排序切换、平移 / 双指缩放 / 双击的手感与事件冲突、表单焦点与输入法、检索跳转后的居中与高亮、Ray 的行内引用点击与流式滚动、Markdown 链接跳转、旋转与进程回收均未做运行验证**；
- **未做真实模型调用**：沙箱没有 API Key，也没有对服务商发起网络请求；流式 SSE 解析、停止时 `disconnect()` 是否立刻打断读取、超时分支都只在代码层面实现，需要填入真实 key 后在设备上联调；
- 模型设置里的「测试连接」同样未实测；
- 检索摘要与命中片段只做文本窗口，不做 PDF / 图片区域定位；文档命中后不会自动滚动到段落位置，只在顶部显示命中片段；
- 知识库入口当前复用页面库，没有独立的 KB 资料来源、导入与索引；Ray 的检索范围固定为「笔记」，没有 PC 的多知识库 / 范围选择器；
- Ray 未做 PC 的「保存为笔记」按钮（本阶段未要求），也没有语音输入、重新编辑提问等扩展入口；
- Ray 回答只渲染标题、列表、段落与行内引用，不渲染表格 / 代码块 / 图片；
- 导图仍不支持节点拖动排序、框选、多选与拖拽新增父子关系；
- 整理只做了删除 / 移动 / 查看排序：没有拖拽移动、拖拽排序、多选批量操作，也没有 PC 那样的撤销栈；删除不可撤销（二次确认已明确提示）；
- 删除文件夹采用 PC 的「内容上移」语义，不做级联删除；如后续改为级联，需要与 PC、`/sync-api` 合并语义一起调整；
- 没有分屏、标签拖拽排序、前进 / 后退；
- 没有模型调用与 `/sync-api` 同步；
- Markdown 不渲染图片、表格、HTML、嵌套列表与任务列表；相对链接只做样式，不注册点击；
- 深色档已按令牌 1.1.0 取值（`#4CBA7F` / `#4CBA7F` / `#1E2A23` / `#101312`），但仍需视觉工程师在真机上校准对比度。

---

## 7. 对 PC 端 / Electron 的影响

- 新增 `android/` 独立 Gradle 工程；Vite、Electron、`server/` 不引用它，PC 构建与桌面打包不受影响。
- 本阶段只改 `android/`：未修改 `src/`、`electron/`、`server/`，未改动绿色令牌（`mf_accent*`）与 `public/brand` / `assets/ray-brand-kit` 品牌资源；底部导航是 Android 独有的移动端适配，PC 的左侧 Ribbon 保持原样。
- 根 `.gitignore` 只增加 Android 构建产物与 `local.properties` 忽略项。
- 品牌脚本**只读** `assets/ray-brand-kit`，不会修改 `public/brand` 或设计物料；PC 的 `npm run brand:icons` 保持不变。
- 数据契约与设计令牌以 PC 端为准；Android 侧只做映射，不反向修改 PC 端 token。
- Android 的 `library.json` 可作为 PC `.mindflow.json` 的无信封 v4 库读取；两端共享字段，不新增 Android 专属字段。标签只是本地会话，PC 的标签状态不会被 Android 改写。

---

## 8. 后续阶段建议

1. 在真机 / 模拟器补运行验证：底部导航与手势导航 inset、设置页进入 / 返回、平移与双指缩放手感、双击复位的判定阈值、节点编辑的焦点与输入法、检索跳转后的居中和命中高亮、Markdown 链接、杀进程与重启恢复。
2. 导图补齐节点拖动排序、框选与长按菜单；检索补「命中位置滚动定位」与结果分页（当前取前 20 条）。
3. 整理能力后续可补：PC 式拖拽移动 / 拖拽排序、多选批量移动删除、删除撤销栈；文件夹级联删除需先与 PC 与同步契约统一。
4. 接入 `/sync-api`：SYNC_TOKEN 鉴权、三方合并、冲突提示；与服务端同步工程师确认请求 / 响应字段后再写 DTO。
5. 知识库资料来源与导入（PDF / Word / 网页 / 粘贴文本）：ShellDestination.KnowledgeBase 的独立模型、索引与 Ray 检索范围选择器。
6. 视觉校准：在真机上核对深色档、触控热区、字号缩放与横屏布局。

---

## 9. 阶段八：服务器同步与资料库（0.3.0）

### 9.1 同步实现

代码在 `app/src/main/java/com/mindflow/app/sync/`，逐条对齐 PC 的 `src/lib/vault.ts` 与 `src/lib/sync.ts`：

| 文件 | 职责 |
| --- | --- |
| `VaultData.kt` | `VaultData{files, folders, currentPath, updatedAt}` 与 JSON 编解码 |
| `VaultCodec.kt` | `Library v4 ↔ VaultData`：页面 = 一个 `.md`，frontmatter 存 `id/view/updated/opened/collapsed`，导图用嵌套列表 + `<!--b:id-->` / `<!--note-->`，文档用 `<!--outline-->`，节点关联笔记写成 `[标题](路径.md)` |
| `SyncModels.kt` | `SyncSettings` / `SyncPayload` / `Registry` / `BaseManifest` / `SyncRun`；`SyncPayload.fromLibrary` 把 Android 单库映射到 `VAULT_ID = "default"` |
| `SyncStore.kt` | SharedPreferences `mindflow.android.sync.v1` + `filesDir/sync/base.json`（带 `server` 归属，换服务器即失效） |
| `SyncClient.kt` | `GET /meta`、`GET /data`、`POST /data`，`Authorization: Bearer <账户令牌>`，409 → `Conflict` |
| `SyncEngine.kt` | 三方合并：`mergeFolders` / `mergeVault` / `mergeByUpdatedAt` / `mergeMessages` / `mergeChunks` / `mergeRegistry` / `mergePayload`，FNV-1a 指纹与签名比较，409 重试一次 |
| `SyncCode.kt` | 解析部署脚本输出的 `MFSYNC:` 连接码（base64 / base64url） |

**与 PC 的关键一致性**

- 仓库 id 固定为 `default`（PC 的 `DEFAULT_VAULT_ID`），否则两端永远合不到一起；
- 序列化逐字符对齐 PC：`safeName` 的字符替换与 80 字截断、`<br>` 与换行的往返、`<!--note-->` 缩进、`-->` 转义；
- 合并语义一致：删除尊重、双方修改按 frontmatter `updated` 判新旧、签名相同只更新基线、409 带合并结果重试一次；
- 知识库按 `org.json` 原样进出，字段名与 `src/lib/kb-types.ts` 完全一致，`fromJson` 按 `sanitizeRemote` 过滤坏记录。

**Android 特有的处理**

- Android 没有 PC 的同源 `/sync-api`，设置里是相对地址（默认 `/sync-api`）时回退到账户服务器，登录后无需再填一次地址；
- 基线存在 `filesDir/sync/base.json`（PC 用 IndexedDB），同样带服务器归属；
- 账户令牌优先于设置里的访问令牌；未登录时只能用访问令牌。

### 9.2 资料库实现

代码在 `app/src/main/java/com/mindflow/app/kb/`，界面在 `app/src/main/java/com/mindflow/app/pages/KbScreen.kt`：

| 文件 | 职责 |
| --- | --- |
| `KbModels.kt` | `KbMeta` / `KbSource` / `KbChunk` / `KbMessage` / `KbCitation`，字段与 PC 逐项对齐 |
| `KbStore.kt` | `filesDir/kb/{metas,sources,chunks,messages}.json`，`.part` + rename 原子写、单线程串行；`exportAll` / `replaceAll` 与 PC 整库导出同构 |
| `KbIngest.kt` | txt / md 去 BOM；docx 读 `word/document.xml` 按 `w:p` 抽段落；PDF 用 PDFBox-Android `PDFTextStripper`；图片不 OCR；网页抓取去噪；切分 600 字上限 / 500 字步长，正文为空时用标题做占位片段 |
| `KbSearch.kt` | 中文二元分词 + 英文单词、BM25（k1=2.2、b=0.75、标题 +1.6）、摘要窗口 90 |
| `KbUpload.kt` | `POST {root}/file-api/files`，`X-File-Name` + `Bearer`，返回 `key/url`；预览用 `?token=` |

**界面**：底部导航「知识库」→ 资料库页；顶部搜索框即时验证 BM25；「添加资料」支持从文件导入（SAF）、粘贴文本、网页链接；点资料看解析后的正文；`⋯` 删除（连带删片段）。

### 9.3 验证结论

已在真机链路（Windows 桌面端 + Android 模拟器 + 部署服务器 `111.229.195.154`）完成：

- **单元测试**：`:app:testDebugUnitTest` 141 个用例全绿，其中 `VaultCodecGoldenTest` 用 PC 真实实现生成的 5 组 golden fixture 逐字符比对 `serialize` / `parse`；
- **Windows → 服务器 → Android**：桌面端推送 2 页，Android 登录同一账户后「立即同步」拉到「产品灵感地图」「使用指南」；
- **Android → 服务器 → Windows**：模拟器新建 `Android-Sync-Page`（含正文），同步后服务器 revision 3，桌面端「立即同步」合并出 4 页 6 条资料，页面 Markdown 与 Android 写出的内容一致；
- **资料库**：粘贴文本、`.docx`、`.pdf`、`.txt`、`.md`、`.png` 全部导入成功；PDF 文本层抽取正确；图片按 PC 语义生成占位片段；
- **文件服务**：登录后导入 PDF 会上传到 `/var/lib/mindflow-files/users/<userId>/`，`?token=` 预览返回 `application/pdf` 与原字节；
- **检索**：资料库搜索「PDFBox」命中 PDF 片段并给出摘要。

**未验证 / 已知差异**

- Ray 的检索范围仍是「笔记」，没有 PC 的「知识库」范围选择器；
- 资料库删除只删本地记录，不删文件服务上的原文件（PC 同样只删本地记录）；
- 网页抓取受目标站点限制，失败时保留标题与链接并给提示；
- 中文输入未通过 adb 自动化验证（`adb shell input text` 不支持非 ASCII），中文内容由单元测试与 PC 侧覆盖。

---

## 10. 阶段九：视觉对齐 ima 与功能补齐（0.4.0）

> 设计提案见 [`IMPROVEMENTS.md`](IMPROVEMENTS.md)。原则：**视觉上借鉴 ima 手机端的设计语言，功能上与 Windows 端保持一致。**

### 10.1 设计系统（`core/designsystem`）

新增令牌（`theme/Colors.kt` / `Dimens.kt` / `Typography.kt`）：

| 类别 | 新增 |
| --- | --- |
| 颜色 | `surfaceSunken` / `surfaceSunkenBorder` / `rowDivider` / `scrimSoft` |
| 尺寸 | `radii.inputWell`(24dp)、`spacing.groupGap`(10dp)、`sizes.thumbSm/thumbMd/avatarLg/rowSm/rowMd/rowLg/navIndicatorWidth/navIndicatorHeight`，`topBarHeight` 60→64dp |
| 字号 | `titleLg`(18sp) / `titleMd`(16sp) / `bodyLg`(14sp) |

新增组件（`component/`）：`MindFlowCircleIconButton`、`MindFlowListCard`、`MindFlowGroupHeader`、`MindFlowUnderlineTabs`、`MindFlowTextChipRow`、`MindFlowQuickChip`、`MindFlowSettingsGroup` / `MindFlowSettingsRow`、`MindFlowDrawer`、`MindFlowComposer`。

### 10.2 逐屏改造

| 屏 | 改造 |
| --- | --- |
| 底部导航 | 选中项 `accentSoft` 40×28dp pill 底片 + `accentDeep` 图标 / 标签，150ms 过渡 |
| 顶栏 | 40dp 圆形按钮 + `titleLg` 18sp 标题；导图 / 文档页露出撤销 / 重做，搜索与设置收进「更多」；「导图 / 文档」切换移到标签栏右侧，给标题让出宽度 |
| 列表页 | 64dp 行 + 16sp 标题 + `rowDivider`；选中行 `accentSoft` 底 + 左侧 3dp 竖条；排序改文字 chip；空状态改快捷 chip |
| 导图页 | 节点卡片 12dp 圆角 + 选中 `accentSoft` / `accentDeep` 描边；操作条 40dp 圆形；缩放条改右下 pill；画布 16dp 点阵 |
| 文档页 | 正文 `bodyLg`；聚焦块 2dp 竖条 + `accentSoft` 底；**新增格式工具条**（粗体 / 斜体 / 删除线 / 行内代码 / H1 / H2 / 列表 / 引用 / 链接）与 **`/` 块菜单**（21 种块，按「基本区块 / 媒体」分组，支持关键字过滤） |
| Ray 页 | 大圆角输入区（24dp）；空状态问候语 + 3 个快捷 chip；**多会话抽屉**；**检索范围选择器**（笔记 + 各知识库） |
| 知识库页 | 62dp 行 + 42dp 缩略图 + `rowDivider`；**多知识库切换**（新建 / 重命名 / 删除）；**类型筛选**；资料预览 |
| 设置页 | 分组面板 + 52dp 行 + chevron；模型卡片显示**限流提示** |
| 搜索页 | 结果卡片化；**按视图筛选**（全部 / 导图 / 文档）；分组标题 |

### 10.3 功能补齐（对照 PC）

| # | 功能 | 实现 |
| --- | --- | --- |
| F1 | 撤销 / 重做 | `data/UndoStack.kt`：80 步、700ms 同键合并、按页面隔离；顶栏按钮 |
| F2 | 节点模式 + 笔记关联 | `notes/NoteMode.kt` + `NoteModeStore`；`linkNodeToPage` / `createNoteForNode` |
| F3 | `/` 块菜单 | `notes/NoteBlocks.kt` 的 `BlockType`（21 项，与 PC `SLASH_ITEMS` 逐项对齐） |
| F4 | 文档格式工具条 | `DocumentPreview` 的 `TextFieldValue` 选区包裹 / 行首切换 |
| F5 | Ray 多会话 + 范围选择 | `ray/RaySessions.kt`；`collectRayHits` 按范围合并笔记与知识库命中 |
| F6 | 多知识库 | `KbStore.metas/createMeta/updateMeta/deleteKb`；知识库切换菜单 |
| F7 | 库文件导入 / 导出 | `data/LibraryTransfer.kt`：`.mindflow.json` v4 + Markdown zip，合并 / 覆盖 |
| F8 | 搜索按视图筛选 | `SearchScreen` 的 `MindFlowTextChipRow` |
| F11 | TeleAI 服务商 | `ModelProviders` 补 `teleai` 预设 + `rateLimit` 字段（100 RPM / 2,000,000 TPM） |

### 10.4 验证结论

已在 Android 模拟器（`sdk_gphone64_x86_64`，API 37，1080×2400）上逐步走查：

- **构建**：`:app:assembleDebug` 通过；`:app:testDebugUnitTest` **191 个用例全绿**（新增 `UndoStackTest` 11、`LibraryTransferTest` 11、`RaySessionsTest` 7、`KbStoreMultiTest` 10、`NoteBlocksTest` 6、`ModelProvidersTest` 5）；
- **底栏 / 顶栏**：选中态 pill、圆形按钮、18sp 标题、撤销 / 重做启用态均正常；
- **列表页**：行高、分隔线、选中竖条、排序 chip、最近打开 chip 正常；
- **导图页**：节点卡片、点阵画布、缩放条正常；**添加块 → 撤销** 验证块数 5 → 4、重做按钮随之启用；
- **文档页**：阅读 / 编辑切换、格式工具条（行内代码插入已验证）、`/` 块菜单（21 项 + 搜索框 + 分组）正常；
- **Ray 页**：大圆角输入区、快捷 chip、**会话抽屉**（新建 / 切换 / 删除）、范围选择器正常；
- **知识库页**：行式列表、类型筛选、**知识库切换菜单**（新建 / 重命名 / 删除）正常；
- **设置页**：分组行、主题切换（浅色 / 深色 / 跟随系统）、限流提示正常；
- **搜索页**：即时检索、视图筛选、命中高亮正常；
- **深色模式**：全部页面走查一遍，无对比度问题。

**未验证 / 已知差异**

- 未做真实模型调用（沙箱无 API Key）；流式 SSE、停止、超时分支仍只在代码层面；
- 知识库引用的点击跳转仍提示「没有可跳转的页面」（PC 会打开原文预览）；
- 分屏、前进 / 后退、快捷键面板本轮未做（PC 有，见 `IMPROVEMENTS.md` §3 的 F9 / F10）；
- 导图仍不支持节点拖动排序、框选多选；
- 中文输入未通过 adb 自动化验证。
