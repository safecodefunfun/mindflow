# 01 · Icon 资产盘点与转换判定

盘点对象：`public/brand`（运行期唯一来源，361 个文件）与 `assets/ray-brand-kit`（设计交付物料，384 个文件）。
`public/brand` 与 kit 的 SVG 内容完全一致，唯一差异是 **`public/brand/icons/svg/` 没有 `inverse/` 目录**（运行期反白图标只有 PNG）。

## 1. 目录与数量总览 `[代码]`

| 分组 | 路径 | 文件数 | 格式 | 说明 |
| --- | --- | --- | --- | --- |
| 图标 · SVG | `public/brand/icons/svg/` 的 `line`、`active` | 28 + 28 | SVG 24×24 | 反白版仅在 kit：`assets/ray-brand-kit/icons/svg/inverse`（28） |
| 图标 · PNG | `public/brand/icons/png/{24,32,48}/{line,active,inverse}` | 28 × 3 × 3 = 252 | PNG-24 + Alpha，8bit RGBA | 24/32/48 三档，无 16/36/72/96/144/192 |
| Logo · SVG | `public/brand/logo/svg/` | 8 | SVG | mark / inverse / mono / glyph / glyph-white / lockup×2 / app-icon |
| Logo · PNG | `public/brand/logo/png/` | 16 | PNG RGBA | mark 24/32/48/128/256、inverse 128、mono 128、app-icon 16/24/32/48/64/128/256/512/1024 |
| Ray · SVG | `public/brand/ray/svg/` | 7 | SVG（24 / 128 / 320×210 / 480×280 视口） | avatar / avatar-dark / avatar-24 / thinking / loading / empty / hero |
| Ray · PNG | `public/brand/ray/png/` | 15 | PNG RGBA | avatar 24/64/128/256/512、dark 64/128/256/512、thinking 128/256、loading 128/256、empty 640×420、hero 960×560 |
| 供应商 Logo | `public/brand/providers/` | 7 | 6 SVG + 1 PNG | deepseek / zhipu / kimi / qwen / openai / custom 为 SVG，`teleai.png` 为 48×48 PNG |

合计：`public/brand` 361 = 56 + 252 + 24 + 22 + 7；kit 384 = 84 + 252 + 24 + 22 + `index.html` + `USAGE.md`。

导出链路：`npm run brand:icons` → [scripts/export-brand-icons.mjs](../../../scripts/export-brand-icons.mjs#L33-L109)，把 kit 的 `icons/svg/{line,active,inverse}` 栅格化成 24/32/48 并同时写入 `public/brand` 与 kit；线性图的 `currentColor` 在栅格化前被替换为 `#1A1D1B`（[L46-L48](../../../scripts/export-brand-icons.mjs#L46-L48)）。

## 2. 图标清单（28 个）`[代码]` + `[品牌]`

「图元」列是 SVG 实际使用的元素；VectorDrawable 只支持 `<path>`，因此出现 `circle` / `rect` 的图标需要做图元 → `pathData` 的机械转换。

| # | 文件名 | 中文 | 典型用途 | line 图元 | active 额外内容 | Android 判定 |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | `file-tree` | 文件树 | 侧栏视图切换 | path1 + circle2 | 底片 + 2 绿点 | 矢量（circle→path ×2） |
| 2 | `folder` | 文件夹 | 知识库目录 | path1 + circle1 | 底片 + 绿点 | 矢量（circle→path） |
| 3 | `markdown` | Markdown 文档 | 文档节点 / 文件项 | rect1 + path2 | 底片 | 矢量（rect→path） |
| 4 | `mindmap` | 思维导图 | 新建导图 / 导图视图 | path1 + circle3 | 底片 + 3 绿点 | 矢量（circle→path ×3） |
| 5 | `knowledge-base` | 知识库 | 图标栏一级入口 | rect1 + path2 + circle1 | 底片 + 绿点 | 矢量（rect→path） |
| 6 | `note` | 笔记 | 图标栏一级入口 | path3 + circle1 | 底片 + 绿点 | 矢量（circle→path） |
| 7 | `ai-chat` | AI 问答 | Ray 入口 / 提问框 | path2 | 底片 + 绿色星点 | 矢量（纯 path，直转） |
| 8 | `search` | 搜索 | 全局搜索 / 栏内搜索 | circle1 + path1 | 底片 | 矢量（circle→path） |
| 9 | `filter` | 筛选 | 列表 / 图谱筛选 | path1 | 底片 | 矢量（纯 path，直转） |
| 10 | `tag` | 标签 | 标签管理 | path1 + circle1 | 底片 + 绿点 | 矢量（circle→path） |
| 11 | `link` | 引用 / 链接 | 双向链接 | path2 | 底片 | 矢量（纯 path，直转） |
| 12 | `broken-link` | 失效引用 | 删除节点的占位 | path3 | 底片 | 矢量（纯 path，直转） |
| 13 | `graph` | 关系图谱 | 图标栏一级入口 | path1 + circle3 | 底片 + 3 绿点 | 矢量（circle→path ×3） |
| 14 | `settings` | 设置 | 图标栏底部 | path1 + circle3 | 底片 + 3 绿点 | 矢量（circle→path ×3） |
| 15 | `help` | 帮助 | 帮助中心 / 快捷键 | path2 + circle1 | 底片 + 绿点 | 矢量（circle→path） |
| 16 | `plus` | 新建 | 新建按钮 / 目录树 | path1 | 底片 | 矢量（纯 path，直转） |
| 17 | `import` | 导入 | 导入文件 / 仓库 | path2 | 底片 | 矢量（纯 path，直转） |
| 18 | `export` | 导出 | 导出 PDF / Markdown | path2 | 底片 | 矢量（纯 path，直转） |
| 19 | `split` | 分屏 | 双栏预览 | rect1 + path1 | 底片 + 内部分隔线 | 矢量（rect→path） |
| 20 | `reading` | 阅读模式 | 沉浸阅读 | path2 | 底片 | 矢量（纯 path，直转） |
| 21 | `undo` | 撤销 | 编辑器工具栏 | path2 | 底片 | 矢量（纯 path，直转） |
| 22 | `redo` | 重做 | 编辑器工具栏 | path2 | 底片 | 矢量（纯 path，直转） |
| 23 | `send` | 发送 | 提问框提交 | path2 | 底片 | 矢量（纯 path，直转） |
| 24 | `attachment` | 附件 | 提问框上传 | path1 | 底片 | 矢量（纯 path，直转） |
| 25 | `more` | 更多 | 溢出菜单 | circle3 | 底片 + 3 绿点 | 矢量（circle→path ×3） |
| 26 | `close` | 关闭 | 标签页 / 面板 | path1 | 底片 | 矢量（纯 path，直转） |
| 27 | `chevron` | 折叠 / 展开 | 目录树 / 折叠块 | path1 | 底片 | 矢量（纯 path，直转）；只有向右一版，靠旋转复用 |
| 28 | `timelapse` | 时光动画 | 笔记成长回放 | circle1 + path1 | 底片 | 矢量（circle→path）；**无动画素材**，见 §5 |

统计：14 个纯 path 直转；14 个需要 `rect` / `circle` → `pathData`。全部 28 个都没有渐变、滤镜、蒙版、`<use>`、位图嵌入，也没有需要保留的 `stroke-dasharray`。

### 2.1 状态矩阵 `[代码]`

| 状态 | SVG | PNG 24 / 32 / 48 | 用色 | Android 对应 |
| --- | --- | --- | --- | --- |
| `line` | 28（`currentColor`） | 28 / 28 / 28 | 由 CSS 继承；位图固化为 `#1A1D1B` | `mf_ic_<name>_24` + `app:tint` |
| `active` | 28（写死 `#1E7A46` 描边 + `#E6F2E9` 底片，部分含 `#2E9E60` 实心点） | 28 / 28 / 28 | 深绿描边 + 浅绿底片 + 品牌绿实心点 | 拆成双色 glyph（`ic_mf_*_24_active`，去掉底片）+ 底片/ripple，见 02 §5 |
| `inverse` | 仅 kit 28（`#F4F6F2`） | 28 / 28 / 28 | 反白 | 深色容器用 `mf_ic_<name>_24` + `app:tint=@color/mf_rail_ink`，或直接用 `inverse` 矢量 |

`chevron` 的旋转复用规则 `[品牌]`：展开 90°、收起 0°、返回 180°（[USAGE.md §4.3](../../../assets/ray-brand-kit/USAGE.md)）。Android 侧用 `rotation` 属性或 `ObjectAnimator` 旋转，不要导出四个方向的图标。

## 3. Logo 资产 `[代码]`

| 文件 | 视口 / 尺寸 | 用色 | 用途 | Android 判定 |
| --- | --- | --- | --- | --- |
| `mark.svg` | 24×24，底板 21.2、rx 6.6 | `#1A1D1B` + `#F4F6F2` + `#2E9E60` | 浅色界面 / 文档页眉 | 矢量可用；**启动图标 legacy 档建议以它为几何源** |
| `mark-inverse.svg` | 24×24 | `#171A18` 底 + `#F4F6F2` + `#4CBA7F` | 深色图标栏、标题栏 | 矢量可用 |
| `mark-mono.svg` | 24×24 | `#1A1D1B` + `#F4F6F2` | 单色印刷 | 矢量可用；可作 monochrome 层参考 |
| `mark-glyph.svg` / `-white.svg` | 24×24，无底板 | 墨 / 白 + 绿 | 16–20px 极小位置（PC 顶栏 16px） | 矢量可用；小尺寸唯一推荐 |
| `lockup-mindflow.svg` | 171×40 | 墨 + 白 + 绿，含 `transform` | 启动页 / 关于页 | 含 group transform，可转但需展开矩阵；建议保持 PNG/WebP |
| `lockup-ray.svg` | 120×56 | 墨 + 绿 + `#6E776F` | 欢迎页 / 助手面板头 | 同上 |
| `app-icon.svg` | 24×24 全出血 | `#1A1D1B` 满铺 + 双色字形 | macOS / Windows / 启动器 | **adaptive icon 的几何源**（见 02 §6） |
| `app-icon-{16…1024}.png` | 9 档 | RGBA | 桌面 / 商店 | 512 档符合 Play 商店要求（正方形、32bit、无圆角） |

## 4. Ray 与供应商资产

### 4.1 Ray `[代码]` `[品牌]`

| 文件 | 视口 | 图元 | 建议 |
| --- | --- | --- | --- |
| `ray-avatar.svg` | 128×128 | rect5 + path1 | 40dp / 64dp / 128dp 可用矢量（rect→path） |
| `ray-avatar-dark.svg` | 128×128 | rect6 + path1 | 深色底用；绿色提亮为 `#4CBA7F` / `#35A46C` |
| `ray-avatar-24.svg` | 24×24 | rect3 + circle2 + path1 | **≤24dp 必须用这一版**，不要缩 128 版 `[品牌]` |
| `ray-thinking.svg` / `ray-loading.svg` | 128×128 | rect3 + path3 + circle3 / rect3 + circle3，含 `opacity` | 静态帧可矢量化；动效需代码实现 |
| `ray-empty.svg` | 320×210 | rect12 + path3 + `stroke-dasharray` | 插画，建议位图（同 PC：`ray-empty-640.png`） |
| `ray-hero.svg` | 480×280 | rect11 + circle5 + path4 | 插画，建议位图；现最大 960×560，Android 全宽需重导出 |

### 4.2 供应商 Logo `[代码]`

| 文件 | 格式 | 风险 |
| --- | --- | --- |
| `deepseek.svg` / `zhipu.svg` / `kimi.svg` / `qwen.svg` | SVG，1–2 个 path，品牌专色（`#4D6BFE` / `#3859FF` / `#1783FF` / `#082dff`） | 第三方商标，**不要重绘/改色**；可转 VD，但禁止 tint |
| `openai.svg` / `custom.svg` | SVG，`currentColor` | 跟随主题色；可矢量化 |
| `teleai.png` | 48×48 PNG | **唯一栅格、且分辨率不足**：24dp@xxxhdpi 需 72px。建议索取矢量或限制 ≤16dp |

## 5. 判定标准与资产缺口

### 5.1 可以转 VectorDrawable 的依据 `[代码]`

- 元素只有 `path` / `circle` / `rect`（以及 logo 里的 `g`），无 `linearGradient` / `radialGradient` / `filter` / `clipPath` / `mask` / `<image>` / `<use>`。
- 描边为常量 1.5（active 与 inverse 无覆盖），端点为 `round`，无 `stroke-dasharray`（仅 `ray-empty` / `ray-hero` 插画有虚线）。
- `active` 的底片是单个圆角矩形，可无损转为 shape / ripple 背景。

### 5.2 需要位图（或必须补矢量）的部分

| 资产 | 原因 | 建议 |
| --- | --- | --- |
| `ray-empty` / `ray-hero` | 插画，元素多、含虚线与浅色光晕 | 位图，`drawable-nodpi`，按 `wrap_content` + `adjustViewBounds` |
| `lockup-*` | 含文字与 group transform，缩放后字重偏差 | 位图 2x/3x，或等待矢量文字方案 |
| `teleai.png` | 只有 48×48 | 索取矢量；否则 ≤16dp |
| 启动图标 PNG 档 | 现有 16–1024 不含 Android 密度档 | 由脚本或 Android Studio Image Asset 按 02 §6 生成 |

### 5.3 缺口清单（需上游补或客户端自建）

1. `public/brand/icons/svg/inverse/` 缺失 —— 深色容器要么用 kit 的 SVG，要么改为「line 矢量 + tint」。
2. 位图只有 24/32/48，**没有 36 / 72 / 96 / 144 / 192 / 432**；Android 若走位图必须补，走矢量则不受影响。
3. 无 adaptive icon 分层（background / foreground / monochrome），只有全出血方图。
4. 无 Lottie JSON、无 AnimatedVectorDrawable：Ray 的加载（1.3s 周期、0.18s 间隔）与思考（2s 周期、上浮 1.5px）`[品牌]` 必须用代码实现。
5. 无 16px 专用图标；品牌建议 16 只用于形状简单的图标 `[品牌]`，复杂图标（`graph` / `knowledge-base` / `note`）不要降到 16。
