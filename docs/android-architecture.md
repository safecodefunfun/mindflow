# MindFlow 安卓客户端架构与多设备适配方案

| 项目 | 内容 |
| --- | --- |
| 适用仓库 | mindflow（`main`，当前快照 `4ae442b`） |
| 文档范围 | 现有代码梳理、安卓技术选型、模块划分、复用边界、手机/平板自适应、服务对接、分阶段实施 |
| 目标形态 | 安卓原生客户端，一套代码同时适配手机与平板（含横竖屏、折叠屏、多窗口） |
| 当前状态 | 方案设计，尚未进入实现 |

---

## 0. 结论先行

1. **现有代码可直接复用的不是 UI，而是「契约 + 算法 + 资产」。** 仓库是 React 19 + TypeScript 的纯前端 SPA，安卓端无论选哪种技术栈都不存在源码级复用。真正能锁死两边行为一致的，是 Markdown 库格式、`.mindflow.json` v4 格式、知识库 schema、OpenAI 兼容模型协议、`/file-api` 接口契约，以及 `layout.ts` / `kb-search.ts` / `vault.ts` 中已经被验证过的算法规格与数值。
2. **推荐原生 Kotlin + Jetpack Compose，而不是 WebView 套壳。** 现有界面按桌面宽度设计，`README` 明确写了「移动端未适配」；核心操作依赖 `Tab` / `Enter` / `Delete` / `F2` / `Space` / `⌘`、滚轮缩放与 `hover`，这些在触屏上都无法成立。套壳只能覆盖平板大屏，手机端仍要重做布局与手势，反而多一层维护成本。
3. **手机与平板的分歧点在「导航骨架」，不在「页面内容」。** 用一套 `WindowSizeClass` 驱动：紧凑屏（<600dp）走底部导航 + 单栏 + 抽屉；中等屏（600–839dp）走侧边导航条 + 列表/详情双栏；扩展屏（≥840dp）走三栏（列表 + 内容 + 详情/笔记），并在此档开启双页并排。
4. **最大风险是「双端行为漂移」，不是技术选型。** 数据格式必须冻结为契约，并建立跨端黄金样例（golden fixtures）做往返一致性测试，否则 Web 与安卓会在引用解析、标题去重、块 id 生成等细节上分叉。
5. **现有后端不承担内容同步。** `/file-api` 只存附件字节且无鉴权，MCP 快照只服务本地工具。安卓端第一期应坚持「本地优先 + 导入导出」，云同步需要新增后端能力，属于独立立项。

---

## 1. 现有代码梳理

### 1.1 项目定位

MindFlow 是一个**本地优先的页面/块知识工作台**：

- 唯一内容实体是「页面」，页面由块树组成，同一页面可在**导图视图**与**文档视图**间切换；
- 页内可做页面引用、块引用、入口跳转，并有失效引用与循环引用检测；
- 内置知识库：导入 PDF / Word / Markdown / 文本 / 图片 / 网页，切分片段后做本地 BM25 检索，再交给大模型带引用回答（Ray）；
- 数据默认只存在浏览器本机（localStorage + IndexedDB），附件存到自建文件服务。

### 1.2 技术栈与运行时形态

| 维度 | 现状 |
| --- | --- |
| 语言/框架 | React 19 + TypeScript，Vite 8 构建，无前端路由（视图状态集中在 `App.tsx`） |
| UI | 无组件库，全部手写；样式集中在 `src/index.css`（约 14000 行） |
| 图形 | 自研树形布局 + SVG 连线 + 自研力导向，无第三方图库 |
| 文档解析 | `pdfjs-dist`（只取文本层）、`mammoth`（`.docx`） |
| 导入导出 | `jszip`（Markdown 库 `.zip`）、JSON 库文件 v4 |
| 静态检查 | `oxlint` |
| 运行形态 1 | 纯静态 SPA，`dist/` 直接托管 |
| 运行形态 2 | Electron 桌面端，主进程起本地 HTTP 服务（静态 + `/file-api` + `/model-proxy`） |
| 运行形态 3 | 三个 Node 附属服务：`server/file-service.ts`（附件）、`server/mcp-bridge.ts` + `mcp-server.ts`（MCP 快照与 stdio MCP） |

### 1.3 目录与模块职责

```
src/
├── App.tsx                 应用外壳：仓库、标签页、分屏、撤销栈、快捷键、弹层编排（3032 行）
├── types.ts                Block / Page / Folder / Library / Ref 数据模型
├── components/             Ribbon(最左导航) DocSidebar TabBar StatusBar
│                           MindMapCanvas NodeCard NoteEditor NoteBlockView
│                           GraphView KnowledgeBaseView KbSourcesPanel RayView RaySidebar
│                           SettingsModal VaultModal LibraryFileModal 等
├── lib/                    纯逻辑层（无 React 依赖）
│   ├── tree.ts             不可变块树操作（增删改、折叠、遍历、路径）
│   ├── library.ts          库级操作：标题唯一化、文件夹、引用/入口、环检测、失效引用、统计、导入合并
│   ├── vault.ts            Markdown 库序列化/解析（页面 ⇄ .md）
│   ├── vault-zip.ts        Markdown 库 zip 打包/解包
│   ├── local-vault.ts      File System Access API：把仓库绑定到本地目录
│   ├── layout.ts           导图自动布局（依赖 canvas measureText 测宽）
│   ├── graph.ts / force.ts 关系图谱模型与力导向模拟
│   ├── kb-store.ts         IndexedDB 存储（sources / chunks / messages）
│   ├── kb-meta.ts          知识库元信息（localStorage）
│   ├── kb-parse.ts         PDF / docx / 文本 / 网页解析
│   ├── kb-ingest.ts        导入解析队列与状态广播
│   ├── kb-search.ts        BM25 检索（中文二元词组 + 英文单词）
│   ├── kb-files.ts         文件服务客户端 + 本地原文件缓存
│   ├── model-client.ts     OpenAI 兼容客户端（SSE 流式、错误分类）
│   ├── model-providers.ts  服务商预设与代理前缀（被 Vite/Electron 共用）
│   ├── note-blocks.ts      Markdown 行级块模型（`/` 菜单、格式标记）
│   └── inline-markdown.tsx 行内 Markdown 渲染
├── index.css               主题 token 与全部样式
└── main.tsx                入口

server/
├── file-service.ts         附件服务：POST 原始字节 + X-File-Name，GET 支持 Range，DELETE
├── mcp-snapshot.ts         `/mcp-api/snapshot` 读写快照
├── mcp-server.ts           MCP stdio 服务
└── mcp-bridge.ts           独立快照 HTTP 进程

electron/main.cjs           本地静态服务 + 文件服务 + 模型代理，窗口最小 1024×680
mock/model-server.mjs       本地 OpenAI 兼容 mock（联调用）
deploy/                     文件服务部署脚本与 systemd 单元
```

### 1.4 数据模型（安卓端必须一比一对齐）

```ts
Block  { id, text, collapsed, children[], body?, ref?, entry?, image? }
Ref    = { kind:'doc', docId } | { kind:'node', docId, nodeId }
Page   { id, title, view:'map'|'document', root: Block, folderId?, lastOpenedAt?, updatedAt }
Folder { id, name, parentId, createdAt }
Library{ version:4, docs: Page[], folders: Folder[], currentDocId, updatedAt }

KbMeta   { id, name, description, createdAt, updatedAt, sourceCount }
KbSource { id, kbId, title, kind:'text'|'md'|'txt'|'pdf'|'docx'|'image'|'url',
           source, tags[], createdAt, updatedAt, status:'queued'|'parsing'|'done'|'failed',
           error?, warning?, text?, fileKey?, imageDataUrl?, url?, size?, payload?, entryDocId?, origin?, parsedAt? }
KbChunk  { id, kbId, sourceId, index, text }
KbMessage{ id, kbId, role:'user'|'assistant', content, createdAt, citations?, scope?, question?, failed? }
```

关键约束：

- **块 id 是引用锚点**，格式为 `n` + 时间戳 36 进制 + 种子 + 随机串，全库唯一；导入合并时必须整体重分配。
- **页面标题在库内唯一**，重名自动追加序号（`uniqueDocTitle` / `ensureUniqueDocTitles`）。
- **引用节点是叶子**，其文本与子节点实时取自目标，不落库。
- **撤销栈按页面隔离**，全局结构操作单独归到 `library` 作用域，连续输入 700ms 内合并为一步。

### 1.5 持久化现状

| 位置 | 键/库 | 内容 |
| --- | --- | --- |
| localStorage | `mindflow.vault.v1`（默认仓库）、`mindflow.vault.<id>` | Markdown 库：`files`(路径→md)、`folders`、`currentPath` |
| localStorage | `mindflow.vault.v1.backup`、`mindflow.vault.<id>.backup` | 上一版快照，用于自动恢复 |
| localStorage | `mindflow.vaults.v1` | 仓库注册表（id、名称、storage: browser/dir、syncedFiles） |
| localStorage | `mindflow.tabs.v1`、`mindflow.sidebar.v1` | 打开的标签、文件夹展开状态 |
| localStorage | `mindflow.kb.v1` | 知识库元信息数组 |
| localStorage | `mindflow.model.v1`、`mindflow.model.keys.v1` | 模型偏好 / 各服务商 API key（明文） |
| IndexedDB | `mindflow.kb.v1`（v3） | `sources` / `chunks` / `messages`，均按 `kbId` 建索引 |
| IndexedDB | `mindflow-file-cache` | 上传原文件本地缓存（上限 80MB） |
| IndexedDB | `mindflow-local-vaults` | 目录句柄 |

### 1.6 对外接口与协议

| 接口 | 契约 | 备注 |
| --- | --- | --- |
| 附件上传 | `POST /file-api/files`，body 为文件原始字节，头 `Content-Type`、`X-File-Name`（URL 编码） | 上限 200MB，返回 `{key,name,type,size,createdAt,url}` |
| 附件读取 | `GET /file-api/files/{key}`，支持 `Range` / `HEAD` | 响应带 `Content-Range`、`Accept-Ranges` |
| 附件删除 | `DELETE /file-api/files/{key}` | 204 |
| 模型调用 | OpenAI 兼容 `POST {base}/chat/completions`，SSE 流式 | 服务商预设见 `model-providers.ts`；Web 端走同源 `/model-proxy/<provider>` 白名单 |
| MCP 快照 | `GET/POST /mcp-api/snapshot` | 仅本地工具链，安卓端非必需 |

### 1.7 可复用业务逻辑清单

| 模块 | 复用价值 | 安卓侧处理 |
| --- | --- | --- |
| `tree.ts` | 不可变树操作，逻辑极稳定 | 逐函数移植 |
| `library.ts` | 标题唯一化、文件夹移动/删除（子内容上移）、引用/入口解析、环检测、失效引用、统计、导入合并 | 逐函数移植 + 契约测试 |
| `vault.ts` | Markdown ⇄ 块树，是跨端唯一持久化格式 | **按格式重写解析器**，用黄金样例校验 |
| `layout.ts` | 布局规则与 `NODE_SPECS` 数值（字号/行高/内边距/最大宽度/间距） | 数值照搬，测宽改为 Compose `TextMeasurer` |
| `graph.ts` / `force.ts` | 节点/边模型与斥力-弹簧参数 | 移植，渲染改 Canvas |
| `kb-search.ts` | BM25 + 中文 bigram 分词 + 停用词表 | 逐函数移植，保证评分一致 |
| `kb-parse.ts` | 分块与清洗规则 | 分块规则复用，解析器换端上实现 |
| `model-client.ts` | SSE 解析、错误分类（auth/rate/model/cors/timeout/abort） | 协议与分类复用，传输换 OkHttp |
| `note-blocks.ts` | 行级块模型与 `/` 菜单配置 | 模型复用，交互改为底部面板 |

---

## 2. 安卓端技术选型

### 2.1 方案对比

| 方案 | 现有资产复用 | 手机体验 | 平板体验 | 主要问题 |
| --- | --- | --- | --- | --- |
| **A. 原生 Kotlin + Jetpack Compose（推荐）** | 契约、算法、资源、样例（非源码） | 好，可做完整触控手势与 IME 适配 | 好，Material3 Adaptive 原生支持多栏/折叠屏 | UI 与交互全部重写，工作量大 |
| B. WebView / Capacitor 套壳 | 前端 100% | 差：现有 CSS 仅把侧栏压到 146px，无单栏/抽屉结构；`Tab`/`Enter`/滚轮/hover 无法替代 | 可接受（≥900px 已可用） | 手势与布局仍需重做 CSS；localStorage 5MB 上限；文件系统能力弱；启动与滚动性能一般 |
| C. Compose Multiplatform | 无 JS 复用，与 A 等价 | 取决于实现 | 取决于实现 | 团队现有资产是 React，跨端收益不足，复杂度高于 A |
| D. Flutter | 无复用 | 好 | 好 | 与现有 TS 资产零复用，团队需新增技术栈 |

**结论：选 A。** 若需要「尽快让平板用户用上」，可以把 B 降级为**平板专用的过渡形态**（TWA/PWA 包一层现有构建产物），但不作为主客户端，也不承载手机端。

### 2.2 推荐技术栈

| 能力 | 选型 | 说明 |
| --- | --- | --- |
| 语言/并发 | Kotlin 2.x + Coroutines/Flow | 与 Compose 生态一致 |
| UI | Jetpack Compose + Material 3 | 手势、动画、Canvas 支持完善 |
| 自适应 | `material3-adaptive`（`currentWindowAdaptiveInfo`、`ListDetailPaneScaffold`、`SupportingPaneScaffold`） | 官方多设备规范 |
| 导航 | Navigation Compose（类型安全路由） | 单 Activity + 多目的地 |
| 本地库 | Room（KSP）+ 手写 SQLite 索引 | 替代 IndexedDB |
| 偏好/密钥 | DataStore + Android Keystore 包装 AES | 替代 localStorage 明文 key |
| 网络 | OkHttp + `okhttp-sse` | 流式问答；`MockWebServer` 做契约测试 |
| 序列化 | kotlinx.serialization | JSON 库文件；frontmatter 手写解析 |
| 图片 | Coil 3（含 SVG 解码） | 直接吃 `public/brand` 的 SVG |
| 文件 | 内部存储 + SAF（`ACTION_OPEN_DOCUMENT` / `ACTION_CREATE_DOCUMENT`） | 替代 File System Access API |
| PDF 文本 | PdfBox-Android（Apache-2.0） | `PdfRenderer` 只有渲染、没有文本层 API |
| DOCX 文本 | 最小实现：`ZipInputStream` + `document.xml` 文本抽取 | 避免引入 10MB 级 POI |
| 网页抓取 | OkHttp + Jsoup | 安卓无 CORS 限制，比 Web 端更可靠 |
| 后台任务 | WorkManager | 解析/索引进度的可靠执行与重试 |
| 性能 | Baseline Profile + R8 | 冷启动与首屏 |

### 2.3 工程与模块划分

```
android/
├── settings.gradle.kts
├── gradle/libs.versions.toml
├── app/                                  # 组装层：Application、MainActivity、NavHost、DI
│   └── src/main/kotlin/com/mindflow/app/
│       ├── MindFlowApplication.kt
│       ├── MainActivity.kt               # 单 Activity + enableEdgeToEdge
│       └── navigation/AppNavHost.kt
├── core/
│   ├── model/                            # 纯数据：Block/Page/Folder/Library/Ref/Kb*/ModelSettings
│   ├── common/                           # uid、时间、结果类型、Dispatcher
│   ├── vault/                            # VaultCodec、LibraryOps、LinkGraph、LibraryFile、VaultZip
│   ├── storage/                          # Room、DataStore、FileVaultStore、SafVaultStore、SecretStore
│   ├── network/                          # ModelClient(SSE)、ProviderPresets、FileServiceClient、WebClipper
│   ├── kb/                               # Chunker、Bm25Index、Parsers、IngestWorker
│   └── designsystem/                     # 主题 token、通用按钮/空态/弹层
├── feature/
│   ├── notes/                            # 导图（layout/canvas/gesture）、文档编辑、页面列表、标签
│   ├── kb/                               # 知识库列表、资料导入、资料预览
│   ├── ray/                              # 会话、范围选择、引用跳转
│   ├── graph/                            # 关系图谱
│   ├── vaults/                           # 仓库切换、导入导出
│   └── settings/                         # 模型设置、快捷键/手势说明
└── ui/adaptive/                          # WindowSizeClass、AppScaffold、双栏/三栏骨架、Insets
```

依赖规则：

- `feature/* → core/*`，**feature 之间不直接依赖**；跨功能跳转通过导航路由与 `core:model` 的 id 传递；
- `app` 只做组装与 DI，不写业务；
- `ui:adaptive` 不依赖任何 feature，只提供骨架与断点，避免循环依赖。

### 2.4 TypeScript → Kotlin 映射

| 现有文件 | 安卓目标 | 处理方式 |
| --- | --- | --- |
| `src/types.ts` | `core/model/Model.kt` | 直接映射为 `@Serializable data class` |
| `src/lib/tree.ts` | `core/model/BlockTree.kt` | 纯函数移植，保持不可变语义 |
| `src/lib/vault.ts` | `core/vault/VaultCodec.kt` | 按格式重写；解析器需容忍未知字段 |
| `src/lib/library.ts` | `core/vault/LibraryOps.kt` + `LinkGraph.kt` | 逐函数移植，附单测 |
| `src/lib/layout.ts` | `feature/notes/map/MindMapLayout.kt` | 数值照搬，测宽换 `TextMeasurer` |
| `src/lib/graph.ts`、`force.ts` | `feature/graph/GraphModel.kt`、`ForceSimulation.kt` | 参数照搬 |
| `src/lib/kb-store.ts` | `core/storage/db/*Dao.kt` | Room 表结构对齐 |
| `src/lib/kb-search.ts` | `core/kb/Bm25Index.kt` | 分词与评分逐行对齐 |
| `src/lib/kb-parse.ts` | `core/kb/parsers/*` | 分块规则复用，解析器换端上库 |
| `src/lib/kb-ingest.ts` | `core/kb/IngestWorker.kt` | WorkManager 队列 |
| `src/lib/kb-meta.ts` | `core/storage/KbMetaStore.kt` | DataStore/Room |
| `src/lib/model-client.ts` | `core/network/ModelClient.kt` | SSE + 错误分类 |
| `src/lib/model-providers.ts` | `core/network/ProviderPresets.kt` | 常量表原样搬运 |
| `src/lib/kb-files.ts` | `core/network/FileServiceClient.kt` | HTTP 契约不变 |
| `src/lib/note-blocks.ts`、`inline-markdown.tsx` | `core/markdown/*` + `feature/notes/doc/*` | 行模型复用，渲染改 Compose |
| `src/lib/vault-zip.ts` | `core/vault/VaultZip.kt` | `java.util.zip` |
| `src/App.tsx` | `app/MindFlowApp.kt` + `ui/adaptive/AppScaffold.kt` | 状态提升到 ViewModel |

---

## 3. 复用边界

> 重要前提：**本仓库是 TypeScript 前端，安卓端没有源码级复用。** 下表的「直接复用」指跨端资产（文件格式、接口协议、资源、数值规格、测试样例），可直接落地到安卓工程而无需重新设计。

### 3.1 直接复用（零设计成本）

| 资产 | 位置 | 复用方式 |
| --- | --- | --- |
| Markdown 库格式 v1 | `src/lib/vault.ts` | 作为唯一持久化格式；安卓读写同一份 `.md` |
| JSON 库文件 v4 | `src/lib/library.ts` | `{app:'MindFlow', format:'mindflow-library', version:4, exportedAt, library}` |
| Markdown 库 zip | `src/lib/vault-zip.ts` | 每页一个 `.md` + 根级 `mindflow.json`（currentPath、folders） |
| 知识库 schema | `src/lib/kb-types.ts` | 字段名与语义完全一致 |
| BM25 参数与分词 | `src/lib/kb-search.ts` | 停用词表、bigram 规则、`k1=1.2`、`b=0.75` 直接沿用 |
| 模型服务商表 | `src/lib/model-providers.ts` | id/名称/默认模型/接口路径原样搬运 |
| 模型错误分类 | `src/lib/model-client.ts` | `config/auth/rate/model/cors/timeout/http/network/abort/empty` |
| 附件服务契约 | `server/file-service.ts` | 同一后端可直接服务安卓 |
| 布局数值 | `src/lib/layout.ts` | `NODE_SPECS`、层级间距、兄弟间距 |
| 品牌资源 | `public/brand/**` | SVG/PNG 直接放入 `res/drawable` 或 `assets` |
| 示例库 | `sampleLibrary()` | 导出为黄金样例，作为两端回归基准 |

**Markdown 库格式（必须严格遵守）**

```markdown
---
id: <pageId>
view: map            # 或 document
updated: 1700000000000
opened: 1700000000000
collapsed: <blockId> <blockId>
---

# 页面标题

<!-- 导图页：根正文放注释块，块结构是标准嵌套列表 -->
<!--body
根正文 Markdown（`-->` 转义为 `--\>`）
-->

- 块标题 <!--b:<blockId> c-->
  <!--note
  块正文 Markdown（相对缩进）
  -->
  - 子块 <!--b:<blockId>-->
- [[另一个页面]] <!--b:<blockId>-->
- [[另一个页面#<blockId>]] <!--b:<blockId>-->
- [页面标题](页面标题.md) <!--b:<blockId>-->

<!-- 文档页：正文是普通 Markdown，块结构放 outline 注释块 -->
<!--outline
- 块标题 <!--b:<blockId>-->
-->
```

- 引用：`[[页面]]`、`[[页面#块id]]`；入口：`[页面](页面.md)`，其中 `.md` 是必要标识；
- `c` 表示分支折叠；块正文用相对缩进的 `<!--note ... -->`，`-->` 需转义为 `--\>`；
- 页面标题取一级标题，文件名与文件夹路径只决定侧栏组织，不决定标题。

### 3.2 需要移植（逻辑照搬，语言重写）

- 块树的不可变增删改、折叠、路径查找；
- 页面标题唯一化、文件夹重名处理、文件夹移动的环检测、删除文件夹时内容上移；
- 页面/块引用的解析与实时展示、入口跳转、失效引用收集与重定向、引用环检测；
- 库统计（块数、词数、字符数、入链数）；
- Markdown 库序列化/解析、JSON 库校验与合并（合并时重分配所有 id）；
- 导图布局的尺寸与间距规则；
- BM25 打分、中文二元分词、停用词过滤、片段切分；
- 模型 SSE 增量解析、思考态与中止、错误分类；
- 撤销/重做的作用域隔离与 700ms 合并策略。

### 3.3 必须新写

| 领域 | 原因 |
| --- | --- |
| 全部 UI 与导航骨架 | 现有界面为桌面布局 |
| Room 表结构与迁移 | 替代 IndexedDB |
| 文件仓库（内部目录 + SAF） | 替代 File System Access API 与 localStorage 库 |
| 触控手势体系（画布、选择、长按菜单） | 现有为鼠标 + 键盘 |
| 文本编辑器与 IME 适配 | 浏览器 `textarea` + 行渲染需改为 Compose 实现 |
| PDF / DOCX 端上解析 | Web 用 pdfjs / mammoth，安卓需换实现 |
| 后台导入与通知 | 移动端需要可靠后台执行 |
| 密钥加密存储 | 现有为浏览器 localStorage 明文 |
| 分享、系统打开方式、深链 | 移动端独有能力 |
| 多窗口 / 折叠屏 / 横竖屏策略 | 桌面端不存在 |

### 3.4 明确不复用

| 现有实现 | 原因 | 安卓替代 |
| --- | --- | --- |
| localStorage（约 5MB） | 移动浏览器/WebView 配额更紧，且非结构化 | Room + DataStore |
| IndexedDB | 非 Android 原生 | Room |
| File System Access API | Android Chrome/WebView 不支持 `showDirectoryPicker` | SAF + 内部存储 |
| Vite `/model-proxy` | 代理是为绕开浏览器 CORS | 安卓直连，保留自定义 Base URL |
| Electron 主进程 | 桌面壳 | 不需要 |
| MCP 快照 / stdio MCP | 桌面工具链 | 一期不做，格式保留以便后续导出 |

---

## 4. 手机与平板自适应方案

### 4.1 断点定义

以 `WindowSizeClass` 为准，结合现有 Web 断点（900 / 1080）向上对齐：

| 尺寸类 | 宽度 | 典型设备 | 布局策略 |
| --- | --- | --- | --- |
| Compact | 0–599dp | 手机竖屏、分屏小窗 | 单栏 + 底部导航 + 抽屉 |
| Medium | 600–839dp | 手机横屏、小平板竖屏、折叠屏展开窄态 | 侧边导航条 + 双栏 |
| Expanded | 840–1199dp | 平板竖屏、平板横屏小窗 | 侧边导航条 + 双栏 + 可选第三栏 |
| Large | ≥1200dp | 平板横屏、DeX、桌面模式 | 侧边导航条（带文字）+ 三栏 |

高度同样参与判断：横屏手机（约 360dp 高）即使宽度到 800dp，也应折叠顶栏与状态栏，避免内容被压扁。

### 4.2 导航结构

| 尺寸类 | 一级导航 | 页面列表 | 标签页 | 分屏 |
| --- | --- | --- | --- | --- |
| Compact | 底部 `NavigationBar`：Ray / 知识库 / 笔记 | `ModalNavigationDrawer` 或全屏路由 | 顶部横向可滚动 chip，可收进「最近」 | 取消并排，改为标签切换 |
| Medium | `NavigationRail`（仅图标） | 固定列表栏 280dp | 顶栏下方 chip 条 | 可选并排（各 50%） |
| Expanded | `NavigationRail`（仅图标） | 固定列表栏 320dp | 顶栏标签 | 并排 + 第三栏 |
| Large | `NavigationRail` 展开（图标 + 文字，220dp） | 固定列表栏 320dp | 顶栏标签 | 并排 + 第三栏常驻 |

要点：

- **底部导航只放 3 个一级入口**，其余（仓库切换、关系图谱、失效引用、库文件、设置、快捷键）统一收进「更多」底部弹层，对应现有 `Ribbon` 的二级菜单。
- **列表栏在 Compact 不常驻**：进入页面后隐藏，通过右滑/返回键唤出，避免与画布争宽度。
- **标签页在 Compact 降级**为「最近打开」列表，保留「当前页」与「返回」语义，不做多标签并行。
- 返回行为统一：先关弹层/退出多选，再返回上一级，最后退出应用，避免手势返回直接杀进程。

### 4.3 各页面骨架矩阵

| 界面 | Compact | Medium | Expanded / Large |
| --- | --- | --- | --- |
| 页面列表（笔记） | 全屏列表（含文件夹展开、搜索、最近） | 列表栏 + 内容 | 列表栏 + 内容 + 详情 |
| 导图视图 | 全屏画布 + 底部工具条 + 「大纲」切换 | 画布 + 右侧 320dp 大纲/详情 | 画布 + 大纲 + 第三栏（块正文/引用） |
| 文档视图 | 全屏编辑，工具条贴 IME 上方 | 列表 + 编辑（阅读宽度上限 760dp） | 列表 + 编辑 + 大纲栏 |
| 块正文 | 全屏页或 `ModalBottomSheet` | 右侧 40% 分栏 | 第三栏 360dp |
| 关系图谱 | 全屏 + 底部筛选 sheet | 全屏 + 浮动筛选 | 全屏 + 左侧筛选栏 |
| 知识库列表 | 分段：资料 / 问答 / 关联 | 双栏（资料列表 + 详情） | 双栏 + 预览栏 |
| Ray 问答 | 全屏对话，会话历史抽屉，范围选择 sheet | 会话列表 + 对话 | 会话列表 + 对话 + 来源/引用栏 |
| 设置 | 全屏分组列表 | 对话框 | 对话框（双栏：分类 + 内容） |
| 仓库切换 | 全屏列表 | 对话框 | 对话框 |

### 4.4 横竖屏、折叠屏与多窗口

- **不锁方向**：`android:screenOrientation` 不设固定值，`configChanges` 交给 Compose 重组；旋转后由 ViewModel + `SavedStateHandle` 保留滚动位置、选中节点、编辑草稿。
- **`android:resizeableActivity="true"`**：支持分屏与自由窗口；宽度降到 Compact 时自动切单栏，不崩溃、不丢状态。
- **折叠屏**：监听 `WindowInfoTracker` 的 `FoldingFeature`：
  - 垂直铰链（书本态）→ 双栏以铰链为界，左列表右内容；
  - 水平铰链（桌面态）→ 上半内容、下半工具条/键盘区；
  - 展开/折叠切换时只重排，不重建数据。
- **边到边**：`enableEdgeToEdge()` + `WindowInsets.systemBars/navigationBars/ime`；画布与列表分别处理 Insets，避免内容被手势条遮挡。
- **外接键鼠（DeX/Chromebook）**：保留 `Tab` 加子块、`Enter` 加同级、`Delete` 删除、`F2` 重命名、`Space` 折叠、`⌘/Ctrl+Z` 撤销的映射；触屏设备同时提供等价按钮与长按菜单。

### 4.5 导图视图的触控与降级

现有画布完全依赖鼠标与键盘，需重建交互模型：

| 操作 | 桌面（现有） | 安卓（新） |
| --- | --- | --- |
| 选中 | 单击 | 单击；长按进入多选 |
| 移动节点 | 拖拽 | 单指拖拽节点 |
| 平移画布 | 中键 / 空白拖拽 | 单指拖空白 / 双指拖动 |
| 缩放 | `⌘/Ctrl + 滚轮`、缩放条 | 双指捏合（`transformable`） |
| 加子块 / 同级 | `Tab` / `Enter` | 长按菜单 + 悬浮「+」按钮（贴在选中节点旁） |
| 删除 / 重命名 / 折叠 | `Delete` / `F2` 或双击 / `Space` | 长按菜单对应项 |
| 块正文 | `Ctrl + 单击` | 单击节点后点「正文」，或双击 |
| 批量操作 | 框选 | 长按多选 + 顶部操作条 |

- 命中区域不小于 48dp；节点文字最小 13sp，终端缩放到 0.25×–2× 与现有 `MIN_ZOOM/MAX_ZOOM` 一致。
- **Compact 默认「适应宽度」**：首次进入自动 fit，节点最大宽度按屏幕宽度收缩（`NODE_SPECS.maxWidth` 取 `min(原值, 屏宽 - 32dp)`）。
- **大纲降级**：手机竖屏提供「导图 / 大纲」切换，大纲用缩进列表承载同一棵树，深树场景比无限画布更易操作。
- 折叠分支显示子块数、引用虚线、入口绿色标记等视觉语义保持不变。

### 4.6 文档与块正文编辑

- 沿用现有**行级块模型**（标题/列表/待办/引用/表格/代码/分隔线/媒体），不引入第三方富文本编辑器，保证与 Web 的 Markdown 源码一致。
- `/` 菜单：在光标处弹出 `ModalBottomSheet`，支持关键字过滤与上下选择；插入后保持源码编辑态。
- 格式工具条：贴 IME 上方的 `BottomAppBar`，包含加粗/斜体/删除线/行内代码/标题/列表/引用/链接/文字色/背景色。
- 中文 IME：用 `TextFieldValue` 管理组合态，提交前判断 `composition != null`，避免拼音上屏被当作命令。
- 阅读模式：渲染态展示，窄列（≤760dp）排版，与现有阅读视图对齐。
- 自动保存：沿用「输入即保存 + 700ms 合并撤销步」的策略，落盘加 300ms 防抖，退出前强制 flush。

### 4.7 视觉 token 对齐

`src/index.css` 的 `:root` 已是完整设计 token（颜色、圆角、阴影、间距、字号、动效），安卓端建 `MindFlowTokens` 直接映射：

| CSS 变量 | Compose |
| --- | --- |
| `--accent #be36d3` / `--accent-deep #a21caf` | `primary` / `primaryContainer` |
| `--bg #f6f7f9` / `--surface #fff` | `background` / `surface` |
| `--ink / --ink-2 / --ink-3` | `onSurface` 三档透明度 |
| `--r-sm…--r-2xl` | `Shapes`（6/8/10/12/16dp） |
| `--fs-2xs…--fs-lg` | `Typography`（10/11/12/12.5/13/14.5sp） |
| `--dur-fast/default/slow` + `--ease` | `MotionScheme`（140/180/300ms） |

品牌色与 Ray 头像资源直接复用 `public/brand`。

---

## 5. 与现有服务 / 数据的对接

### 5.1 数据落位

| 现有 | 安卓 |
| --- | --- |
| `mindflow.vaults.v1` 仓库注册表 | `DataStore` 的 `vaults.json` |
| `mindflow.vault.*` Markdown 库 | `filesDir/vaults/<vaultId>/**.md` + 索引元数据 |
| 目录仓库（File System Access） | SAF 持久化 URI 权限，等价映射 |
| `mindflow.tabs.v1` / `sidebar.v1` | DataStore 偏好 |
| `mindflow.kb.v1`（元信息） | Room `kb_meta` 表 |
| IndexedDB `sources/chunks/messages` | Room 同名表，索引保持一致 |
| `mindflow-file-cache` | `cacheDir/file-cache` + LRU 80MB |
| `mindflow.model.keys.v1`（明文） | Keystore 包装 AES 加密后存 DataStore |

Room 建议 schema：

```sql
CREATE TABLE kb_meta (id TEXT PRIMARY KEY, name TEXT NOT NULL, description TEXT NOT NULL,
                      createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, sourceCount INTEGER NOT NULL);
CREATE TABLE sources (id TEXT PRIMARY KEY, kbId TEXT NOT NULL, title TEXT NOT NULL, kind TEXT NOT NULL,
                      source TEXT NOT NULL, tags TEXT NOT NULL, createdAt INTEGER NOT NULL,
                      updatedAt INTEGER NOT NULL, status TEXT NOT NULL, error TEXT, warning TEXT,
                      text TEXT, fileKey TEXT, url TEXT, size INTEGER, entryDocId TEXT,
                      originDocId TEXT, originNodeId TEXT, parsedAt INTEGER);
CREATE INDEX idx_sources_kb ON sources(kbId);
CREATE TABLE chunks (id TEXT PRIMARY KEY, kbId TEXT NOT NULL, sourceId TEXT NOT NULL,
                     chunkIndex INTEGER NOT NULL, text TEXT NOT NULL);
CREATE INDEX idx_chunks_kb ON chunks(kbId);
CREATE INDEX idx_chunks_source ON chunks(sourceId);
CREATE TABLE messages (id TEXT PRIMARY KEY, kbId TEXT NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL,
                       createdAt INTEGER NOT NULL, citations TEXT, scope TEXT, question TEXT, failed INTEGER);
CREATE INDEX idx_messages_kb ON messages(kbId);
```

检索仍走内存 BM25（与 Web 同参），Room 只负责持久化；数据量大时再加 FTS5 预筛，但打分公式不变。

### 5.2 导入导出

| 场景 | 实现 |
| --- | --- |
| 导入 JSON 库 | SAF `ACTION_OPEN_DOCUMENT` → 校验 `format/version`（兼容 v3，迁移到 v4）→ 选择「合并 / 覆盖」→ 覆盖前写备份 |
| 导入 Markdown zip | 解压到临时目录 → 解析 `mindflow.json` 与 `.md` → 同上 |
| 导出 JSON / zip | SAF `ACTION_CREATE_DOCUMENT`，`application/json` / `application/zip` |
| 导入知识库资料 | SAF 多选（txt/md/pdf/docx/图片）或拍照/相册，复制到 `cacheDir` 后入队 |
| 分享单页 | `ACTION_SEND` 分享 Markdown 文本或 `.md` 文件 |
| 从其他应用打开 | 注册 `text/markdown`、`application/pdf` 的 `VIEW` intent |

### 5.3 附件服务

沿用现有 HTTP 契约，无需改后端：

```
POST {FILE_BASE}/files
Content-Type: <mime>
X-File-Name: <URL 编码的文件名>
<body: 原始字节>

→ 200 {key, name, type, size, createdAt, url}
GET  {FILE_BASE}/files/{key}      // 支持 Range，用于 PDF 分页与视频
DEL  {FILE_BASE}/files/{key}
```

- `FILE_BASE` 由构建配置注入（对应 `VITE_FILE_API_BASE`），默认指向自建服务；
- 上传前先写本地缓存，预览优先读本地文件，失败再回源；
- 断点/大文件（>20MB）用 WorkManager 前台任务，展示进度通知。

### 5.4 模型接入

- 走 OpenAI 兼容 `POST {base}/chat/completions`，`stream: true`；
- 安卓无浏览器 CORS 限制，**直接连服务商**，不需要 `/model-proxy`；自定义服务商仍允许填 Base URL 或完整地址；
- 保留现有错误分类与用户提示文案，新增 Android 特有分支：无网络、证书错误、后台被系统限制；
- API key 存 Keystore 加密区，不写日志、不出现在崩溃上报中；
- 支持「停止生成」：取消 `Call`，保留已收到的增量；
- 引用编号 `[n]` 的解析与跳转逻辑与 Web 一致（同一套 `KbCitation`）。

### 5.5 网页抓取

安卓端用 OkHttp + Jsoup 直接抓取，绕开了 Web 端的 CORS 限制，是**体验升级点**：

- 请求头使用常见浏览器 UA，超时 15s，限制响应体大小；
- 抽取 `<title>` 与正文容器，失败时保留标题 + 链接并给出提示（与 Web 一致）；
- 不做登录态抓取，不做 JS 渲染页面（与现有能力边界一致）。

### 5.6 同步策略

现状是**单机单人、无账号、无内容 API**，必须明确告诉用户安卓端不会自动同步。

| 方案 | 说明 | 建议 |
| --- | --- | --- |
| A. 本地优先 + 导入导出 | 与现状一致，零后端改动 | **一期采用** |
| B. WebDAV / S3 兼容备份 | 整库快照上传，冲突按「最后写入优先」 | 二期可选，成本低 |
| C. 自建内容同步服务 | 需要账号、增量协议、冲突合并（块级） | 独立立项，不建议夹在客户端一期 |

注意：现有 `/file-api` **不能**当作内容同步后端——它无鉴权、无版本、只存附件字节。

### 5.7 安全与合规

- 附件服务当前 `Access-Control-Allow-Origin: *` 且无鉴权，生产必须置于带鉴权的反向代理之后；
- 全链路 HTTPS；
- 本地库可选「应用锁」（生物识别）；
- 导出文件包含全部笔记，需在导出前提示；
- 崩溃上报默认关闭，开启时脱敏（不含 API key、不含正文）。

---

## 6. 分阶段实现步骤

> 每个阶段都以「可验收的产物」结束，便于客户端开发与测试直接接手。

### 阶段 0：契约冻结与可行性验证

**产出**

1. `docs/contracts/` 下四份规范：Markdown 库格式、JSON 库 v4、知识库 schema、附件与模型接口；
2. 3–5 个黄金样例库：含多级文件夹、导图页/文档页、页面引用、块引用、入口、失效引用、折叠状态、知识库资料与问答记录；
3. 技术验证 Demo：Compose 画布渲染 500 节点并测帧率、`okhttp-sse` 流式、PdfBox 抽取中文 PDF、SAF 导入导出。

**验收**：样例库在 Web 端导出后，安卓解析再序列化，除时间戳外文本完全一致。

### 阶段 1：工程骨架与数据层

**产出**

- Gradle 多模块工程、CI（编译 + lint + 单测）；
- `core:model` / `core:vault` / `core:storage` 完成，含 Room 与文件仓库；
- 仓库切换、导入导出（JSON / zip）、备份与恢复；
- 主题 token 与 `ui:adaptive` 骨架（三档断点空壳）。

**验收**：能导入 Web 导出的库并在列表中展示；杀进程重启数据不丢；两档布局可切换。

### 阶段 2：笔记核心

**产出**

- 导图视图：布局、渲染、缩放平移、节点编辑、增删改、折叠、整理；
- 文档视图：行级 Markdown 编辑、格式条、`/` 菜单、阅读模式；
- 块正文、页面/块引用、入口、失效引用、关系面板；
- 撤销/重做（按页面隔离）、标签页、搜索、状态栏统计。

**验收**：与 Web 端同一页面在两种视图下结构一致；引用跳转与环检测行为一致。

### 阶段 3：知识库与 Ray

**产出**

- 资料导入（文件/网页/粘贴）、解析队列、分块、BM25 索引；
- 问答流式输出、`[n]` 引用定位、停止/重生成、保存为笔记；
- 会话历史分组、检索范围选择。

**验收**：同一批资料在两端检索 Top-K 结果顺序一致；SSE 中断可恢复。

### 阶段 4：多设备适配与交互打磨

**产出**

- Compact / Medium / Expanded / Large 四档布局全覆盖；
- 抽屉、底部导航、双栏/三栏、分屏并排；
- 横竖屏、折叠屏、多窗口、边到边 Insets；
- 手势体系、长按菜单、外接键鼠快捷键映射；
- 无障碍：TalkBack 标签、对比度、字号缩放。

**验收**：手机竖屏、手机横屏、折叠屏展开/折叠、平板横竖屏、分屏 5 类场景无截断、无重叠、无功能缺失。

### 阶段 5：发布准备

**产出**

- 性能：冷启动基线、1k 块页面布局耗时、画布帧率、内存峰值；
- 稳定性：崩溃恢复、数据库迁移、磁盘满/权限拒绝降级；
- 包体与签名、渠道配置、隐私政策、数据导出说明；
- 内测分发与问题收集。

**验收**：低端机（4GB 内存）可用；断网可读写本地；升级不丢数据。

---

## 7. 测试策略

| 层级 | 内容 |
| --- | --- |
| 契约测试 | 黄金样例往返：`parse(serialize(x)) == x`（忽略时间戳）；JSON v4 兼容 v3 |
| 单元测试 | 树操作、标题唯一化、文件夹移动、引用环检测、BM25 打分、SSE 增量解析 |
| 接口测试 | `MockWebServer` 模拟 `/file-api` 与模型 SSE，覆盖 401/429/超时/断流 |
| UI 截图测试 | Paparazzi/Roborazzi，覆盖 360×640、412×915、600×960、840×1280、1280×800 |
| 手势测试 | Compose UI Test：拖拽、捏合、长按多选 |
| 性能测试 | Macrobenchmark：冷启动、滚动、画布帧率 |
| 设备矩阵 | 直板手机、折叠屏、11 寸平板、DeX/桌面模式、分屏 |

---

## 8. 风险与缓解

| # | 风险 | 影响 | 缓解 |
| --- | --- | --- | --- |
| 1 | **双端行为漂移**：TS 逻辑重写为 Kotlin，细节（id 生成、标题去重、引用解析）易分叉 | 高 | 冻结格式契约；黄金样例往返测试进 CI；关键函数逐行对照移植 |
| 2 | **UI 全量重写**，工作量被低估 | 高 | 阶段 0 先做骨架 Demo 校准；按「笔记 → 知识库 → Ray」切片交付 |
| 3 | **现有 Web 端移动端未适配**，若选 WebView 方案需重做 CSS 与手势 | 中 | 不把套壳作为主方案；仅作平板过渡形态 |
| 4 | **布局依赖 canvas 测宽**，Compose 文本测量结果不同 | 中 | `TextMeasurer` 重写测量层；以截图对比校准节点尺寸 |
| 5 | **PDF 文本抽取能力弱**：`PdfRenderer` 无文本层 API，扫描件无 OCR | 中 | 引入 PdfBox-Android；扫描件维持现有「只能保留文件」的边界；必要时服务端解析 |
| 6 | **DOCX 解析**：POI 体积大 | 低 | 自研 `document.xml` 文本抽取，先覆盖常规文档 |
| 7 | **无云同步**，多设备数据割裂 | 中 | 一期明确「本地优先」；提供导入导出；二期评估 WebDAV |
| 8 | **附件服务无鉴权** | 高（生产） | 反向代理加鉴权 + HTTPS + 私有网络 |
| 9 | **大库性能**：上千块页面、几百节点图谱 | 中 | 布局缓存、可视区裁剪、分页加载；图谱节点上限提示 |
| 10 | **撤销栈语义**若实现偏差，会误撤其他页面 | 中 | 按页面作用域的撤销栈做单测覆盖 |
| 11 | **平板功能预期**：用户可能期待与桌面 Electron 对等（MCP、本地目录仓库） | 低 | 明确能力矩阵；SAF 目录仓库可在二期补齐，MCP 不做 |

---

## 9. 待决策事项（需团队负责人确认）

1. **是否接受「UI 全重写、仅复用契约与算法」这一前提**——这决定工作量的量级，也是本方案的核心假设。
2. **一期是否包含云同步**——若包含，需要后端新增账号与内容 API，属于独立立项，不在本方案范围内。
3. **平板是否需要与桌面端功能对等**（本地目录仓库、MCP 导出）——建议一期不做，保留格式兼容。
4. **PDF / DOCX 解析放端上还是服务端**——端上免服务依赖但能力受限；服务端体验好但需要新增接口与上传流程。
5. **是否需要多仓库（vault）概念在手机上暴露**——建议保留能力，但入口收敛到「更多」菜单。
6. **过渡期是否发布平板 WebView 版**——可作为早期用户验证手段，但不建议与原生客户端并行维护超过一个版本周期。

---

## 附录 A：现有代码与安卓模块对照速查

| 能力 | Web 入口 | 安卓落点 |
| --- | --- | --- |
| 应用外壳 / 导航 | `App.tsx`、`Ribbon.tsx`、`TabBar.tsx` | `app/` + `ui/adaptive/AppScaffold` |
| 页面列表 / 文件夹 | `DocSidebar.tsx`、`library.ts` | `feature/notes/list` + `core/vault/LibraryOps` |
| 导图 | `MindMapCanvas.tsx`、`NodeCard.tsx`、`layout.ts` | `feature/notes/map` |
| 文档 / 块正文 | `NoteEditor.tsx`、`NoteBlockView.tsx`、`note-blocks.ts` | `feature/notes/doc` + `core/markdown` |
| 引用 / 入口 | `RefPicker.tsx`、`library.ts` | `feature/notes/ref` + `core/vault/LinkGraph` |
| 图谱 | `GraphView.tsx`、`graph.ts`、`force.ts` | `feature/graph` |
| 知识库 | `KnowledgeBaseView.tsx`、`KbSourcesPanel.tsx`、`kb-*` | `feature/kb` + `core/kb` |
| Ray | `RayView.tsx`、`RaySidebar.tsx`、`model-client.ts` | `feature/ray` + `core/network` |
| 设置 | `SettingsModal.tsx`、`model-providers.ts` | `feature/settings` |
| 导入导出 | `LibraryFileModal.tsx`、`VaultModal.tsx`、`vault-zip.ts` | `feature/vaults` + `core/vault` |
| 文件服务 | `server/file-service.ts`、`kb-files.ts` | `core/network/FileServiceClient` |
