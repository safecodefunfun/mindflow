# MindFlow Android 改进提案（阶段九）

> 目标：**视觉上借鉴 ima 手机端的设计语言，功能上与 Windows 端保持一致。**
> 本文档既是改进点提案，也是本轮实施的工作订单（Work Order）。
> 参考基线：PC 端 `src/`（commit `c0c9d80`）、Android 端 `android/`（0.3.0）。

---

## 0. 结论先行

| 维度 | 现状 | 本轮目标 |
| --- | --- | --- |
| 视觉 | 控件偏小（12–13sp）、圆角小（8–10dp）、层级靠描边、底栏选中态弱 | 字号 +1–2 档、圆角 +2–4dp、层级靠**明度差**、底栏选中态用 `accentSoft` 底片 |
| 结构 | 顶栏 4 个图标挤在标题右侧；列表页无分组；设置页是「卡片堆」 | 顶栏圆形按钮 + 18sp 标题；列表/知识库页分组折叠；设置页改「分组面板 + 行」 |
| 功能 | 缺撤销重做、节点模式、笔记关联、`/` 块菜单、格式工具条、Ray 多会话与范围选择、多知识库、导入导出 | 补齐上述 8 项（见 §3） |

**不做什么**（避免过度设计）：
- 不照搬 ima 的 5 项底栏（MindFlow 没有「发现 / 我」模块），保持 3 项：Ray / 知识库 / 笔记。
- 不引入 ima 的订阅知识库、内容广场、认证徽标等 MindFlow 没有的概念。
- 不照搬 ima 的中性灰深色配色，保持 MindFlow 品牌绿相，只借用**明度层级关系**。
- 不重绘全部图标为实心变体，用 `accentSoft` 底片等价复现选中观感。

---

## 1. 设计语言映射（ima → MindFlow）

### 1.1 新增颜色令牌（`core/designsystem/.../theme/Colors.kt`）

| 令牌 | 浅色 | 深色 | 用途 |
| --- | --- | --- | --- |
| `surfaceSunken` | `#F1F1F3` | `#2C302D` | 输入区 / 搜索框 / 分段容器底 |
| `surfaceSunkenBorder` | `#E4E4E7` | `#3E443F` | 输入区描边 |
| `rowDivider` | `#F1F1F2` | `#3A403B` | 列表行分隔线 |
| `scrimSoft` | `#2E000000` | `#33000000` | 抽屉遮罩 |

### 1.2 新增尺寸令牌（`theme/Dimens.kt`）

| 令牌 | 值 | 用途 |
| --- | --- | --- |
| `radii.inputWell` | `24.dp` | 大圆角输入区 |
| `spacing.groupGap` | `10.dp` | 分组间隔 |
| `sizes.thumbSm` / `thumbMd` | `42.dp` / `62.dp` | 行缩略图 / 卡片缩略图 |
| `sizes.avatarLg` | `56.dp` | 头像 |
| `sizes.rowSm` / `rowMd` / `rowLg` | `50.dp` / `62.dp` / `64.dp` | 设置行 / 知识库行 / 页面行 |
| `sizes.navIndicatorWidth` / `Height` | `40.dp` / `28.dp` | 底栏选中底片 |
| `sizes.topBarHeight` | 由 `60.dp` 调整为 `64.dp` | 顶栏 |

### 1.3 新增字号令牌（`theme/Typography.kt`）

| 令牌 | 值 | 用途 |
| --- | --- | --- |
| `titleLg` | 18sp / 24sp / SemiBold / -0.2sp | 顶栏标题、页面大标题 |
| `titleMd` | 16sp / 22sp / SemiBold | 卡片标题、分组标题 |
| `bodyLg` | 14sp / 21sp | 描述、正文、输入占位 |

### 1.4 新增组件（`core/designsystem/.../component/`）

| 组件 | 文件 | 规范 |
| --- | --- | --- |
| `MindFlowCircleIconButton` | `CircleIconButton.kt` | 40dp 圆形，`surfaceSunken` 底、无描边、图标 20dp `ink2`；热区 48dp |
| `MindFlowListCard` | `ListCard.kt` | 16dp 页边距、12dp 圆角、`raised` 底、1dp `border`、12dp 内边距、卡片间距 8dp |
| `MindFlowGroupHeader` | `GroupHeader.kt` | 44dp 高、15sp Medium 标题 + 计数、右侧 `+` 与 chevron、折叠动画 180ms |
| `MindFlowUnderlineTabs` | `UnderlineTabs.kt` | 44dp 高、14sp、选中 `ink` SemiBold + 3dp 圆角下划线（`accentDeep`）、可横向滚动 |
| `MindFlowTextChipRow` | `TextChipRow.kt` | 40dp 高、15sp、纯文字无容器、选中 `accentDeep` SemiBold |
| `MindFlowQuickChip` | `QuickChip.kt` | 40dp 高、10dp 圆角、1dp `border`、透明底、18dp 图标 + 14sp 文字 |
| `MindFlowSettingsGroup` / `Row` | `SettingsRows.kt` | 全出血分组面板、52dp 行高、22dp 图标 + 15sp 标题 + value + chevron、行间 `rowDivider` |
| `MindFlowDrawer` | `Drawer.kt` | 宽 78%、`background` 底、`scrimSoft` 遮罩、220ms 缓动 |
| `MindFlowComposer` | `Composer.kt` | 24dp 圆角、`surfaceSunken` 底 + `surfaceSunkenBorder` 描边、最小高 96dp、底部 40dp 工具行 |

---

## 2. 逐屏 UI 改进点

### 2.1 底部导航（`shell/MindFlowBottomBar.kt`）
- 选中项：图标 22dp `accentDeep` + **`accentSoft` 40×28dp pill 底片**；标签 10.5sp `accentDeep` Medium。
- 未选中：图标 22dp `muted`，无底片。
- 保留 1dp `divider` 顶部分隔线；`navigationBarsPadding()` 不变。
- 底片与 tint 用 `animateColorAsState(150ms)`。

### 2.2 顶栏（`shell/MindFlowTopBar.kt`）
- 左侧：列表页/知识库页用 `MindFlowCircleIconButton`（`FileTree` 图标）打开**页面树抽屉**；导图/文档页用 `Chevron` 返回。
- 标题：`titleLg` 18sp SemiBold `ink`，单行省略。
- 右侧：最多 2 个 `MindFlowCircleIconButton`（搜索 / 更多），`+` 收进「更多」菜单。
- 「导图 / 文档」分段切换**移出顶栏**，放到内容区顶部。
- 保留 1dp `divider`。

### 2.3 页面 / 文件夹列表（`pages/LibraryScreen.kt`）
- `LibraryHeader`：标题 `titleLg` 18sp；「N 个页面」`caption` 11sp `muted`；排序改 `MindFlowTextChipRow`。
- 「最近打开」：`surfaceSunken` 底 + 无描边 + `radii.lg`，高 36dp。
- `DocRow`：高 62dp；选中 `accentSoft` 底片 + 左侧 3dp `accentDeep` 竖条；标题 `titleMd` 15sp；meta `control` 12sp `faint`；行间 `rowDivider`。
- `FolderRow`：高 48dp；chevron 14dp；展开态标题 `ink` Medium。
- `LibraryEmptyState`：插图 160dp + `titleMd` + `bodyLg` + 1 主按钮 + 2 `MindFlowQuickChip`。

### 2.4 导图页（`pages/MapPreview.kt`）
- `MapNodeCard`：圆角 `radii.xl` 12dp；选中 `accentSoft` 底 + `accentDeep` 1.5dp 描边；未选中 `raised` + `border`；内边距 10dp。
- `MapActionBar`：按钮改 40dp 圆形（`surfaceSunken` 底），图标 20dp，间距 8dp。
- `MapZoomBar`：右下角 pill 浮层（`surface` + `border` + `radii.pill`，高 36dp）。
- 画布加 16dp 点阵（`faint` 10% 透明度）。

### 2.5 文档页（`pages/DocumentPreview.kt` / `MarkdownView.kt`）
- `EditableTitle`：`docTitle` 26sp Medium，行高 36sp。
- `EditableParagraph`：`bodyLg` 14sp / 24sp 行高，段间距 12dp。
- 阅读 / 编辑切换移入文档顶部右侧（`MindFlowUnderlineTabs` 或圆形按钮）。
- `BlockEditor`：块间距 10dp；聚焦块左侧 2dp `accentDeep` 竖条 + `accentSoft` 底片。
- 代码块 / 引用块：圆角 `radii.lg`，底 `surfaceSunken`，左侧 2dp `border`。
- **新增**：格式工具条（加粗 / 斜体 / 删除线 / 行内代码 / H1 / H2 / 列表 / 引用 / 链接）与 `/` 块菜单。

### 2.6 Ray 页（`screens/RayScreen.kt`）
- `RayTopBar`：左侧 40dp 圆形菜单按钮 + 标题「Ray」18sp + 右侧 40dp 圆形设置按钮。
- `RayHome`：问候语 `docTitle` 26sp Regular + 3 个 `MindFlowQuickChip`。
- `RayBanner`：pill 高 28dp，`surfaceSunken` 底，6dp `accent` 圆点 + `caption` 11sp。
- `RayComposer`：按 `MindFlowComposer` 规范重做。
- 消息气泡：用户消息右对齐 `accentSoft` 底、圆角 16dp（左上 4dp）；Ray 消息左对齐无底片。
- **新增**：会话历史抽屉（`MindFlowDrawer`）+ 检索范围选择器（笔记 + 各知识库）。

### 2.7 知识库页（`pages/KbScreen.kt`）
- `KbHeader`：标题 `titleLg` 18sp；副标题 `caption`。
- `KbSearchBox`：`surfaceSunken` + `radii.lg` + 40dp 高。
- `KbSourceRow`：62dp 行 + 42dp 缩略图 + 行间 `rowDivider`；标题 `titleMd` 14sp；meta `caption`。
- 分组：`MindFlowGroupHeader`（个人 / 共享 / 订阅）+ 行列表，组间 10dp。
- 类型筛选：`MindFlowTextChipRow`（全部 / 文本 / 文档 / 图片 / 网页）。
- 「添加资料」：右下角 56dp 圆形 FAB（`accentDeep` + `Plus` 24dp）。
- **新增**：多知识库切换、标签编辑、资料预览、解析队列状态。

### 2.8 设置页（`settings/SettingsScreen.kt` / `AuthScreen.kt`）
- `SettingsCard` → `MindFlowSettingsGroup` + `MindFlowSettingsRow`（全出血分组面板、52dp 行高）。
- `SettingsTextField`：`surfaceSunken` + `radii.lg` + 聚焦 2dp `focusRing`。
- 危险区独立分组，标题 `danger`。
- 顶栏：左侧 40dp 返回 + 标题「设置」18sp。

### 2.9 搜索页（`pages/SearchScreen.kt`）
- 搜索框：`surfaceSunken` + `radii.lg` + 40dp 高 + 聚焦 `focusRing`。
- `SearchResultCard` → `MindFlowListCard`；命中片段 `bodyLg` `ink2`，高亮 `accentSoft` 底 + `accentDeep` 文字。
- 分组：`MindFlowGroupHeader`（页面 / 知识库资料）。
- **新增**：按视图筛选（全部 / 导图 / 文档）。

---

## 3. 功能对齐改进点（对照 PC）

| # | 改进点 | PC 入口 | Android 现状 | 优先级 |
| --- | --- | --- | --- | --- |
| F1 | **撤销 / 重做**（80 步、按页面隔离、700ms 同键合并） | `App.tsx:307-400` | 无 | P0 |
| F2 | **节点模式**（创造 / 流动 / 自由）+ **节点↔笔记关联**（`noteId`） | `note-mode.ts`、`App.tsx:1273-1320` | `Block.noteId` 已建模但无 UI | P0 |
| F3 | **`/` 块菜单**（文本 / H1–H4 / 无序 / 有序 / 待办 / 折叠 / 标注 / 引用 / 表格 / 分隔线 / 代码 / 图片 / 页面 / 链接） | `note-blocks.ts:183-205` | 无 | P0 |
| F4 | **文档格式工具条**（粗体 / 斜体 / 删除线 / 行内代码 / H1 / H2 / 列表 / 引用 / 链接） | `NoteEditor.tsx:980-1063` | 无 | P0 |
| F5 | **Ray 多会话** + **检索范围选择器**（笔记 + 各知识库） | `ray-sessions.ts`、`RayView.tsx:505-554` | 单会话、范围固定「笔记」 | P1 |
| F6 | **多知识库** + 标签 + 类型筛选 + 资料预览 + 解析队列 | `KbSidebar.tsx`、`KbSourcesPanel.tsx` | 单库、无标签/筛选/预览 | P1 |
| F7 | **库文件导入 / 导出**（`.mindflow.json` v4 + Markdown zip，合并 / 覆盖） | `LibraryFileModal.tsx`、`App.tsx:1845-1904` | 无 | P1 |
| F8 | **搜索按视图筛选** + 结果分组 | `DocSidebar.tsx:784-802` | 无筛选 | P2 |
| F9 | 分屏 / 前进后退 | `App.tsx:1146-1197` | 无 | P2（本轮不做） |
| F10 | 快捷键面板 | `App.tsx:2660+` | 无 | P2（本轮不做） |
| F11 | **TeleAI 服务商预设**（PC 有、Android 缺失）+ 限流提示 | `model-providers.ts:107-117` | Android 预设表缺 `teleai` | P0（已修） |

---

## 4. 本轮实施范围（Work Order）

### WO-1 设计系统（`core/designsystem/**`）
- 新增 §1.1–§1.3 的颜色 / 尺寸 / 字号令牌。
- 新增 §1.4 的 9 个组件。
- 不修改任何页面文件。

### WO-2 外壳（`shell/MindFlowBottomBar.kt`、`MindFlowTopBar.kt`、`MindFlowApp.kt`、新增 `PageTreeDrawer.kt`）
- 底栏选中态、顶栏圆形按钮 + 18sp 标题、页面树抽屉。

### WO-3 列表与搜索（`pages/LibraryScreen.kt`、`pages/SearchScreen.kt`）
- 卡片 / 行 / 分组 / 快捷 chip / 空状态；搜索卡片与视图筛选。

### WO-4 Ray（`screens/RayScreen.kt`、`ray/RaySessions.kt`、`ray/RayStore.kt`）
- 多会话抽屉、检索范围选择器、大圆角输入区、空状态快捷 chip。

### WO-5 知识库（`pages/KbScreen.kt`、`kb/KbModels.kt`、`kb/KbStore.kt`）
- 多知识库、行式列表、类型筛选、资料预览、解析队列。

### WO-6 文档与导图（`pages/DocumentPreview.kt`、`pages/MarkdownView.kt`、`pages/MapPreview.kt`）
- 格式工具条、`/` 块菜单、节点卡片与操作条。

### WO-7 设置与账户（`settings/SettingsScreen.kt`、`settings/AuthScreen.kt`）
- 分组面板 + 行、圆形按钮顶栏。

### WO-8 核心逻辑（`shell/MindFlowViewModel.kt`、新增 `data/UndoStack.kt`、`data/LibraryTransfer.kt`）
- 撤销重做、节点模式、笔记关联、块插入、导入导出。

### 依赖与顺序
1. WO-1 先行（其他 WO 依赖新组件）。
2. WO-8 与 WO-1 并行（互不重叠）。
3. WO-2 ~ WO-7 在 WO-1 完成后并行。

### 验收标准
- `./gradlew :app:assembleDebug` 通过，`:app:testDebugUnitTest` 全绿。
- 模拟器安装后逐屏走查：底栏 / 顶栏 / 列表 / 导图 / 文档 / Ray / 知识库 / 设置 / 搜索 / 账户。
- 深色与浅色各走查一遍。
- 新增功能有单元测试覆盖（撤销栈、块插入、导入导出编解码）。
