# MindFlow Android 视觉落地规格（图标 + 跨端令牌）

> 版本 v1.0 · 2026-12 · 适用仓库 `mindflow`（main）
> 本文档只做「规格与样例」，不包含 `android/` 工程代码，也不改动 `public/brand` 路径约定与 PC 端既有样式。

## 1. 范围

用户目标：为 MindFlow 开发安卓版，复用现有 icon 资产，风格与 PC 端保持同步。
本轮交付：**icon 资产盘点 → Android 接入规格 → 跨端设计令牌表**，并给出可直接拷进 `android/` 工程的最小样例。

| 文档 | 内容 |
| --- | --- |
| [01-icon-inventory.md](./01-icon-inventory.md) | 361 个运行期品牌文件的文件名、尺寸、格式、用途；逐项判定「转 VectorDrawable / 需多密度位图 / 保持位图」 |
| [02-icon-integration-spec.md](./02-icon-integration-spec.md) | 资源命名、drawable / mipmap 目录、尺寸梯度、深浅色主题、adaptive icon 数值、转换规则、走查清单 |
| [03-design-tokens.md](./03-design-tokens.md) | 从 PC 端 CSS 与布局代码提取的颜色 / 间距 / 字号 / 圆角 / 线宽 / 动效，及 Android 落地值 |
| [tokens/mindflow-tokens.json](./tokens/mindflow-tokens.json) | 上表的机器可读版本（PC 原值 + Android 资源名 + 置信度） |
| [samples/](./samples/) | 6 组可直接落地的 XML 样例：矢量图标、图标底片、自适应启动图标、日/夜色、尺寸、插值器 |

## 2. 结论摘要

1. **图标全部可矢量化**：28 个线性图标 × 3 个状态（line / active / inverse）只用了 `path` / `circle` / `rect`，无渐变、滤镜、蒙版、位图，可 1:1 转成 Android VectorDrawable；转换成本主要在「图元 → `pathData`」和「`currentColor` → 着色」两件事。
2. **不要烘焙选中底片**：`active/` 变体自带 `#E6F2E9` + `#1E7A46` 的 24×24 圆角底片。Android 应拆成「去底片的双色 glyph（`_24_active`）+ 32dp 底片/ripple」，否则底片会随图标尺寸缩放、并和 Material 状态层叠加两次。PC 端本身也存在两套选中态（深色图标栏用白片+墨图标，浅色内容区用绿片+深绿图标），这条要按容器区分。
3. **矢量基线 24dp / 描边 1.5**：PC 端代码在 `size <= 22` 时把描边提到 1.7 做光学补偿（[brand-icons.tsx](../../../src/components/brand-icons.tsx#L11-L25)）。Android 侧建议按「视觉 1.5dp 恒定」换算：24dp 用 1.5、20dp 用 1.8、18dp 用 2.0（同一 24 视口），而不是照抄 1.7。
4. **启动图标需要补分层资产**：`app-icon.svg` 是全出血 24×24（黑底 + 双色字形），可拆成 adaptive icon 的 background（纯 `#1A1D1B`）+ foreground（字形，缩放到全出血原图的 75.6%，即 108dp 视口 `scale=3.4`、`translate=13.2 / 10.735`），并额外提供 Android 13 的 monochrome 层。仓库现有 PNG 只覆盖 16–1024 的桌面档，缺 48/72/96/144/192 与 108/162/216/324/432 两套。
5. **已完成决议：Android 用品牌绿作主强调**。浅色下图标/图形用 `#2E9E60`、正文与主按钮用 `#1E7A46`，深色下统一提亮为 `#4CBA7F`（深色主按钮配 `#101312` 字）；白底亮绿正文、绿底白字、`#E6F2E9` 底上的亮绿一律禁用。PC 端主强调继续收敛为中性灰 `#3f3f46`，这是**有意差异**：绿色只承载选中态、主按钮、焦点与品牌细节，中性灰继续承担大面积文字与边框。规则见 [§5](#5-绿色强调决议2026-12) 与 [03 §2.5](./03-design-tokens.md)。
6. **对比度硬约束**：`#2E9E60` 在白底只有 **3.40:1**，可作图标/图形，不可作正文文字；正文绿色必须用 `#1E7A46`（5.35:1）。`#A1A1AA` 在白底 2.56:1，只能用于 placeholder/disabled。
7. **资产缺口**：`public/brand/icons/svg/` 缺 `inverse/`（只有 PNG），且没有任何 Lottie / AnimatedVectorDrawable 素材，Ray 的 loading / thinking 动效必须由客户端按品牌参数重写。

## 3. 数值来源与置信度

本文所有数值都带来源标记，务必按标记区分：

| 标记 | 含义 |
| --- | --- |
| `[代码]` | 从本仓库源码 / 脚本 / 二进制实测得到，可直接依赖 |
| `[品牌]` | 来自 `assets/ray-brand-kit/USAGE.md`，是设计规范原文 |
| `[推断]` | 源码与品牌规范都没有定义，为安卓适配提出的建议值，**落地前需确认** |

已知的两处「代码与品牌规范不一致」，文档中一律并列写出，不擅自取一：

- 描边：品牌要求全程 1.5；代码在 ≤22px 时用 1.7。
- 墨色 / 底色：品牌 `#1A1D1B` / `#F6F7F3`；PC 最终文本 token `#18181b` / `#f7f7f8`。

## 4. 待确认项（需设计 / 双端评审）

1. ~~Android 强调色~~ **已决议（2026-12）**：Android 用品牌绿，PC 保留中性灰 `#3f3f46`，落地规则见 §5。
2. **深色主题完整配色**：品牌只定义了深色图标栏 `#171A18` 与反白 `#F4F6F2`，没有深色内容区层级。`values-night` 的 5 档底色（`#101312 / #171A18 / #1B201D / #202623 / #242A26`）为推断值。
3. **字号映射**：PC 正文 13px 直接映射 13sp 在手机上偏小，本文建议整体上浮一档（13px → 15sp）。是否接受与 PC「同一数值」还是「同一视觉层级」，需要拍板。
4. **选中底片圆角**：品牌底片是 24 网格内 rx=6（即 25%），PC 图标栏 32px 容器圆角 9px（28%）。Android 统一按 9dp / 32dp 还是 8dp，需确认。
5. **`teleai.png` 只有 48×48**：24dp 在 xxxhdpi 需要 72px，会糊。需要向供应商要矢量，或限制最大显示 16dp。

## 5. 绿色强调决议（2026-12）

用户已拍板：**安卓端以品牌绿为主强调**，追求移动端更强的品牌识别；PC 端主强调保持中性灰 `#3f3f46`。这是有意差异，两端共用同一套品牌资产与语义，差异只在强调色的载体。

### 5.1 取值（可直接落地）

| 用途 | 浅色 | 深色 | 资源 |
| --- | --- | --- | --- |
| 图标 / 图形 / 描边 / 装饰点 | `#2E9E60` | `#4CBA7F` | `@color/mf_accent` |
| 正文 / 可点击文本 / 主按钮填充 / 焦点环 | `#1E7A46` | `#4CBA7F` | `@color/mf_accent_deep` |
| 选中底 / tonal 容器 | `#E6F2E9` | `#1E2A23` | `@color/mf_accent_soft` |
| 主按钮上的文字 | `#FFFFFF` | `#101312` | `@color/mf_on_accent` |
| 焦点环（2dp 实线） | `#1E7A46` | `#4CBA7F` | `@color/mf_focus_ring` |
| 深色装饰（Ray 帽檐） | `#35A46C` | `#35A46C` | `@color/mf_accent_mid`（不承载文字/交互） |

对比度：`#1E7A46` 白底 5.35:1、`#2E9E60` 白底 3.40:1（仅图形）、`#4CBA7F` 深底 7.21:1、`#101312` 压 `#4CBA7F` 7.69:1、`#1E7A46` 压 `#E6F2E9` 4.64:1。

### 5.2 亮绿 `#2E9E60` 的禁用场景

1. 白底正文、链接、小字号标签（3.40:1）→ 用 `#1E7A46`。
2. 绿底白字按钮（3.40:1）→ 填充改 `#1E7A46`，或改 tonal 容器。
3. `#E6F2E9` 底上的文字或图标（2.95:1，连 3:1 都不到）→ 用 `#1E7A46`。
4. 深色底上的小图形（品牌禁止，亮度接近会糊）→ 用 `#4CBA7F`。
5. 大面积背景与整屏绿色（品牌明确禁止）。
6. 白底上的 `#4CBA7F`（2.43:1），只允许出现在深色容器。

### 5.3 双端并排不割裂

分工：**绿色只承载「状态与动作」，中性灰继续承载「结构与文字」**。

| 元素 | PC | Android |
| --- | --- | --- |
| 正文 / 标题 / 元信息 | `#18181b` / `#3f3f46` / `#71717a` | 同 PC，不着色 |
| 边框 / 分隔 / 卡片描边 | `#ececee` / `#f1f1f2` | 同 PC，不着色 |
| 未选中图标 | 中性灰 | `#5C6660`，不着色 |
| 选中项、主按钮、焦点 | 灰（侧栏局部绿） | 品牌绿 |
| 品牌细节（标记、Ray、欢迎页） | 绿 | 绿（同一资产） |

同屏配额：主按钮 ≤1 个；绿色状态容器 ≤3 个；不新增装饰性绿点。品牌规范「一屏绿色 ≤3、不做大面积绿背景」仍然有效——本决议把绿集中到状态与动作容器，不增加装饰绿，因此不突破「克制」原则；建议在下一次品牌物料更新时把「Android 主强调 = 品牌绿」写入 `USAGE.md`（当前该文件未改）。

实现侧：关闭 Material You 动态取色；`colorPrimary` / `colorOnPrimary` / `colorPrimaryContainer` / `colorOnPrimaryContainer` 显式指向 `mf_*` 资源，不要写进 `surface` / `background`。

## 6. 边界与不改动清单

- 未修改 `android/`（由安卓客户端工程师负责）。
- 未修改 `public/brand/` 内任何文件与 `/brand/...` 绝对路径约定。
- 未修改 `src/index.css`、`src/components/*` 等 PC 端样式与组件。
- 未修改 `scripts/export-brand-icons.mjs`；本文只描述它现有产出的覆盖范围与缺口。
- 未修改 `assets/ray-brand-kit/USAGE.md`；「Android 主强调 = 品牌绿」目前只记录在本目录，品牌物料更新时再回写。

## 7. 维护方式

1. 品牌资产变更 → `npm run brand:icons` 重新导出 → 核对 [01-icon-inventory.md](./01-icon-inventory.md) 的尺寸矩阵是否仍然完整。
2. 令牌变更 → 先改 [03-design-tokens.md](./03-design-tokens.md) 与 [tokens/mindflow-tokens.json](./tokens/mindflow-tokens.json)，再同步 `src/index.css` 与 Android `values/`，两端口径必须同一次评审。
3. 强调色调整 → 只动 Android `values/` 里的 `mf_accent*` / `mf_on_accent` / `mf_focus_ring`；PC 的 `--accent` 保持 `#3f3f46`，不要为了「两端一致」去改 PC 收敛层。
4. 新增图标 → 遵循 `assets/ray-brand-kit/icons/svg/<state>/<name>.svg` 的目录与命名（小写连字符、状态用目录区分），同时更新盘点表与命名映射表。
