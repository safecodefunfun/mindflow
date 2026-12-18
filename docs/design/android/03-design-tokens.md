# 03 · 跨端设计令牌表（PC → Android）

## 1. 提取方法与生效顺序

PC 端令牌全部集中在 [src/index.css](../../../src/index.css)，但文件里有 **4 个 `:root` 主题层**，按顺序覆盖：

| 行号 | 主题层 | 作用 |
| --- | --- | --- |
| [L1-L80](../../../src/index.css#L1-L80) | 基础层 | 首版配色（紫色 accent）+ 间距 / 字号 / 动效 / 圆角 |
| [L5799-L5842](../../../src/index.css#L5799-L5842) | Obsidian 风格浅色层 | 覆盖颜色、圆角、阴影 |
| [L9379-L9412](../../../src/index.css#L9379-L9412) | ima 视觉层 | 换成绿色 accent、大圆角，`--header-h: 52px` |
| [L12338-L12377](../../../src/index.css#L12338-L12377) | 设计系统收敛层 | **最终生效**：中性冷灰 + 灰 accent，重置圆角与阴影 |

因此：

- 颜色 / 圆角 / 阴影以 **L12338 层**为准；
- 间距 `--sp-*`、字号 `--fs-*`、动效 `--dur-*` / `--ease` **只有 L1 定义过**，后续层未覆盖，按 L1 取值；
- 绿色只保留在局部作用域：侧栏 `--sb-accent*`（[L14069-L14074](../../../src/index.css#L14069-L14074)）与品牌资产。
- 布局尺寸（图标栏、顶栏、侧栏、画布节点）散落在规则里与 [src/lib/layout.ts](../../../src/lib/layout.ts) 中，按实际选择器取值。

PC 端 `--ui-scale`（0.9 / 1 / 1.1 / 1.2）是整体 `zoom`（[src/lib/ui-settings.ts](../../../src/lib/ui-settings.ts#L1-L70)），Android 对应系统字体缩放，**不要**再实现一套应用内缩放。

## 2. 颜色

### 2.1 中性色（最终生效）`[代码]`

| PC 令牌 | 值 | 来源 | Android 资源 | Android 日间 | 夜间 `[推断]` |
| --- | --- | --- | --- | --- | --- |
| `--bg` | `#f7f7f8` | L12340 | `@color/mf_bg` | `#F7F7F8` | `#101312` |
| `--surface` | `#ffffff` | L12341 | `@color/mf_surface` | `#FFFFFF` | `#171A18` |
| `--surface-2` | `#f7f7f8` | L12342 | `@color/mf_surface_2` | `#F7F7F8` | `#1B201D` |
| `--surface-3` | `#f1f1f2` | L12343 | `@color/mf_surface_3` | `#F1F1F2` | `#202623` |
| `--surface-hover` | `#efeff0` | L12344 | `@color/mf_surface_hover` | `#EFEFF0` | `#242A26` |
| `--ink` | `#18181b` | L12345 | `@color/mf_ink` | `#1A1D1B` ⚠ | `#F4F6F2` |
| `--ink-2` | `#3f3f46` | L12346 | `@color/mf_ink_secondary` | `#3F3F46` | `#CFD6CF` |
| `--ink-3` | `#52525b` | L12347 | `@color/mf_ink_tertiary` | `#52525B` | `#A8B0A9` |
| `--muted` | `#71717a` | L12348 | `@color/mf_text_muted` | `#71717A` | `#8C948D` |
| `--faint` | `#a1a1aa` | L12349 | `@color/mf_text_faint` | `#A1A1AA` | `#6F776F` |
| `--border` | `#ececee` | L12350 | `@color/mf_border` | `#ECECEE` | `#2A312C` |
| `--border-strong` | `#dedee1` | L12351 | `@color/mf_border_strong` | `#DEDEE1` | `#343C36` |
| `--divider` | `#f1f1f2` | L12352 | `@color/mf_divider` | `#F1F1F2` | `#222824` |

⚠ `--ink` 的 PC 值是 `#18181b`，品牌墨是 `#1A1D1B`，两者每通道差 ≤3/255。Android 建议图标与文字统一用品牌 `#1A1D1B`；若要求与 PC 逐像素一致则文字保 `#18181B`、图标用 `#1A1D1B`。**待确认**。

### 2.2 品牌色 `[品牌]`

| Token | 值 | 用途 | Android 资源 | 备注 |
| --- | --- | --- | --- | --- |
| Ink | `#1A1D1B` | 图标、标题、Ray 头部 | `@color/mf_ink` | |
| Ink 2 | `#5C6660` | 次级文字、未选中图标 | `@color/mf_icon_muted` | 与 PC `--ink-2` 不同，专用于图标 |
| Surface | `#F6F7F3` | 浅色内容区背景 | `@color/mf_brand_surface` | PC 实际已改为 `#F7F7F8`，仅品牌物料用 |
| Hairline | `#E3E7E0` | 分隔线、描边容器 | `@color/mf_brand_hairline` | |
| Rail | `#171A18` | 深色图标栏 | `@color/mf_rail` | 夜间内容面同色 |
| Green | `#2E9E60` | 标记右半、Ray 帽冠、强调点 | `@color/mf_accent` | 仅图形，不作正文 |
| Green deep | `#1E7A46` | 激活态描边、帽檐 | `@color/mf_accent_deep` | 浅底上的绿色文字用它 |
| Green light | `#4CBA7F` | 深色底帽子 | `@color/mf_accent_light` | 深底专用 |
| Green mid | `#35A46C` | 深色底帽檐 | `@color/mf_accent_mid` | 品牌 §6 深底两档 |
| Green tint | `#E6F2E9` | 激活底片、光晕 | `@color/mf_accent_soft` | |
| Green tint 2 | `#F3F9F4` | 更浅的选中底 | `@color/mf_accent_tint` | 侧栏局部 token `[代码]` |
| Green line | `#CFE6D6` | 选中描边 | `@color/mf_accent_line` | 侧栏局部 token `[代码]` |

### 2.3 语义色 `[代码]`

| PC 令牌 | 值 | Android 资源 | 说明 |
| --- | --- | --- | --- |
| `--danger` | `#d92d20` | `@color/mf_danger` | 错误态 |
| `--danger-soft` | `#fef2f2` | `@color/mf_danger_soft` | 错误背景 |
| `--success` | `#1e7a46` | `@color/mf_success` | 与 brand green deep 同值 |
| `--warn` | `#b45309` | `@color/mf_warn` | 提醒 |
| `--map` | `#52525b` | `@color/mf_map` | 图谱默认 |
| `--md` | `#71717a` | `@color/mf_markdown` | Markdown 类型色 |

### 2.4 对比度实测 `[代码]`

| 前景 / 背景 | 比值 | 结论 |
| --- | --- | --- |
| `#18181b` / `#ffffff` | 17.72:1 | 正文 OK |
| `#3f3f46` / `#ffffff` | 10.44:1 | 正文 OK |
| `#71717a` / `#ffffff` | 4.83:1 | 正文刚过 AA |
| `#a1a1aa` / `#ffffff` | **2.56:1** | 不可作正文，仅 disabled/placeholder |
| `#2e9e60` / `#ffffff` | **3.40:1** | 可作图标（≥3:1），**不可作正文** |
| `#1e7a46` / `#ffffff` | 5.35:1 | 绿色正文用这一档 |
| `#1e7a46` / `#e6f2e9` | 4.64:1 | 选中态文字 OK |
| `#2e9e60` / `#e6f2e9` | **2.95:1** | 绿点装饰可以，文字不行 |
| `#f4f6f2` / `#171a18` | 16.13:1 | 深色栏 OK |
| `#4cba7f` / `#171a18` | 7.21:1 | 深底绿色 OK |
| `#5c6660` / `#f6f7f3` | 5.54:1 | 品牌 Ink 2 OK |

## 3. 间距

| PC 令牌 | 值 | 来源 | Android | 典型用途 |
| --- | --- | --- | --- | --- |
| `--sp-1` | 4px | L52 | `4dp` | 图标与文字间隙、紧凑内边距 |
| `--sp-2` | 6px | L53 | `6dp` | 图标栏项间距、行内 gap |
| `--sp-3` | 8px | L54 | `8dp` | 按钮内边距、列表行纵向 |
| `--sp-4` | 12px | L55 | `12dp` | 卡片内边距、区块间距 |
| `--sp-5` | 16px | L56 | `16dp` | 页面主间距、移动端左右安全边距 |
| `--sp-6` | 22px | L57 | `20dp` / `22dp` | 大区块留白；Android 建议取 20dp 对齐 4dp 网格 `[推断]` |

实际组件里的关键值 `[代码]`：

| 组件 | PC 值 | 来源 | Android 建议 |
| --- | --- | --- | --- |
| 图标栏内边距 | `10px 0 10px` | L11737 | `8dp 0 8dp` |
| 图标栏品牌区下留白 | `14px` | L11746 | `12dp` |
| 图标栏项间距 | `6px` | L11760 | `6dp` |
| 图标栏项内边距 | `5px 0 4px` | L11770 | 由 48dp 触摸区决定 |
| 侧栏内边距 | `12px 10px 10px` | L14077 | `12dp 12dp` |
| 侧栏宽度 | `252px` | L14068-L14078 | 见 §8 |
| 顶部栏高度 | `52px` | L9412 | `56dp`（含状态栏由系统处理）`[推断]` |

## 4. 字号

PC 令牌 `[代码]`（L58-L63）与 Android 映射。PC 正文 13px 在手机上偏小，Android 建议整体上浮约 15%，**属推断值**。

| PC 令牌 | PC 值 | Android 资源 | Android 值 | 行高 | 用途 |
| --- | --- | --- | --- | --- | --- |
| `--fs-2xs` | 10px | `@dimen/mf_text_2xs` | `11sp` | 15dp | 角标、辅助说明 |
| `--fs-xs` | 11px | `@dimen/mf_text_xs` | `12sp` | 17dp | 次级标签、元信息 |
| `--fs-sm` | 12px | `@dimen/mf_text_sm` | `13sp` | 18dp | 列表副标题、按钮 |
| `--fs-md` | 12.5px | `@dimen/mf_text_md` | `14sp` | 20dp | 列表主文本 |
| `--fs-base` | 13px | `@dimen/mf_text_base` | `15sp` | 21dp | 正文默认 |
| `--fs-lg` | 14.5px | `@dimen/mf_text_lg` | `16sp` | 23dp | 输入框、卡片标题 |
| （图标栏标签 9.5px） | 9.5px | `@dimen/mf_text_rail_label` | `11sp` | 12dp | 桌面端密度专属，移动端不建议采用 |
| （大标题） | 24–40px | — | `24/28/32sp` | — | 设置页 / 空状态标题 `[推断]` |

若要求与 PC「同数值」而非「同层级」，直接 1:1 用 px→sp（13px → 13sp），但需接受移动端可读性下降。**待确认**（README §4.3）。

导图画布节点字号来自 [src/lib/layout.ts](../../../src/lib/layout.ts#L21-L36) `[代码]`：

| 层级 | PC 字号 / 行高 | 圆角 | Android 字号 / 行高 `[推断]` |
| --- | --- | --- | --- |
| 根节点 | 18 / 26，weight 600 | 10 | `20sp / 26dp`，`sans-serif-medium` |
| 一级 | 16 / 24，weight 500 | 8 | `18sp / 24dp`，medium |
| 二级 | 14 / 22 | 8 | `16sp / 22dp` |
| 三级 | 13 / 20 | 7 | `15sp / 20dp` |
| 四级及以下 | 12 / 19 | 7 | `14sp / 19dp` |

字体：PC 用 `-apple-system, BlinkMacSystemFont, Segoe UI, PingFang SC, Hiragino Sans GB, Microsoft YaHei, sans-serif`（L73-L75）。Android 用系统默认 `sans-serif`（Roboto + Noto Sans CJK），**不要打包字体**，避免包体与字重不一致；中黑用 `sans-serif-medium`，标题字距可保留 `-0.01em`（[L5138-L5140](../../../src/index.css#L5138-L5140)）。

## 5. 圆角

| PC 令牌 | 值 | 来源 | Android | 用途 |
| --- | --- | --- | --- | --- |
| `--r-xs` | 4px | L12364 | `4dp` | 小标签 |
| `--r-sm` | 6px | L12365 | `6dp` | 按钮、输入框 |
| `--r-md` | 8px | L12366 | `8dp` | 列表项、卡片 |
| `--r-lg` | 10px | L12367 | `10dp` | 面板、节点卡 |
| `--r-xl` | 12px | L12368 | `12dp` | 弹层 |
| `--r-2xl` | 16px | L12369 | `16dp` | 模态 |
| `--r-pill` | 999px | L12370 | `@dimen/mf_radius_pill`（>50%） | 胶囊 |
| 图标栏选中片 | 9px / 32px | L11789 | `9dp` | 与品牌 8dp 有 1dp 差异，待确认 |
| 品牌激活底片 | 6 / 24 = 25% | `active/*.svg` | 32dp 时 8dp | 见 02 §5 |

Material3 组件（BottomSheet / NavigationBar）的最低圆角是 12–28dp；为保持 PC「克制小圆角」的观感，不要套用 M3 默认大圆角，直接覆盖 `shapeAppearance`。

## 6. 线宽 / 描边

| 项目 | PC 值 | 来源 | Android |
| --- | --- | --- | --- |
| 品牌图标描边 | 1.5（24 网格） | `[品牌]` / SVG | `1.5` 视口单位 @24dp |
| 小尺寸图标描边 | 1.7（size ≤ 22） | [brand-icons.tsx L19](../../../src/components/brand-icons.tsx#L19) | 见 02 §3 换算表 |
| 导图连线 | 1.6，opacity 0.9 | [MindMapCanvas.tsx L397](../../../src/components/MindMapCanvas.tsx#L397) | `1.6dp`，alpha 230 |
| 导图连线颜色 | 5 档灰 `#a7a49c` `#b3b0a8` `#c0bdb5` `#9c988f` `#cfccc4` | [layout.ts L7-L9](../../../src/lib/layout.ts#L7-L9) | `@color/mf_edge_1..5` |
| 分隔线 | 1px | `--divider` 规则 | `1dp`；如需真正的发丝线用 `1px` |
| 品牌字形描边 | 2.1（24 网格） | `mark.svg` | `2.1` @24dp，@108dp 启动图标为 7.14 |

## 7. 动效

| PC 令牌 | 值 | 来源 | Android |
| --- | --- | --- | --- |
| `--dur-fast` | `0.14s` | L66 | `140ms` |
| `--dur` | `0.18s` | L67 | `180ms` |
| `--dur-slow` | `0.3s` | L68 | `300ms` |
| `--ease` | `cubic-bezier(0.22, 1, 0.36, 1)` | L69 | `PathInterpolator(0.22f, 1f, 0.36f, 1f)` → `@anim/mf_ease` |
| （行内过渡主导值） | `0.15s ease`（出现 65 次） | 全文 | 用 `140ms` + `mf_ease` 替代 `ease` |
| 面板展开/收起 | `0.44s` | L556、L571 | `300ms` |
| 菜单出现 | `0.18s`，`translateY(-4px)` | L5124-L5130 | `180ms`，`-4dp` |
| Ray 加载 | 周期 1.3s，间隔 0.18s | `[品牌]` §5.4 | `1300ms` / `180ms` |
| Ray 思考 | 周期 2s，上浮 1.5px | `[品牌]` §5.4 | `2000ms` / `-1.5dp` |

Material 标准缓动是 `(0.2, 0, 0, 1)`；品牌用自己的 `(0.22, 1, 0.36, 1)`，Android 统一覆盖，不要混用两套。

## 8. 布局尺寸与窗口适配

| 项目 | PC 值 | 来源 | Android 建议 |
| --- | --- | --- | --- |
| 深色图标栏宽度 | `56px` | L11733 | `56dp`（视觉）；若用 M3 NavigationRail 容器 80dp，则内部 32dp 底片居中 |
| 图标栏项宽 / 触摸高 | `48px` 宽，内容高约 `54px`（5 + 32 + 3 + 标签 10.5 + 4） | L11769 | `48dp × 48dp` 起，最小 48dp |
| 图标栏图标容器 | `32 × 32`，圆角 9 | L11783-L11792 | `32dp`，圆角 9dp |
| 顶部栏 | `52px` | L9412 | `56dp` + 系统状态栏 |
| 侧栏 | `252px` | L14068-L14078 | 手机改为抽屉/底部面板；平板 `240–280dp` 固定栏 |
| 导图根节点内边距 | `20 / 14` | layout.ts | `20dp / 14dp` |
| 导图兄弟间距 | `22 / 14 / 11` | layout.ts | 同值（画布内为逻辑像素，缩放由 gesture 控制） |
| 导图层间距 | `92 / 62 / 50` | layout.ts | 同值 |

PC 断点（`max-width`）实测：`1200 / 1080 / 1000 / 980 / 900 / 860 / 760 / 720 / 620 / 600 / 560 / 520 / 480 / 400`。Android 不用断点，改用窗口尺寸类：

| Android 尺寸类 | 宽度 | 对应 PC 断点 | 布局 |
| --- | --- | --- | --- |
| Compact | < 600dp | ≤ 720 | 底部导航 + 单栏，侧栏抽屉 |
| Medium | 600–839dp | 760–900 | 图标栏 + 列表 + 主区（三栏） |
| Expanded | ≥ 840dp | ≥ 900 | 同 PC 三栏 + 笔记面板 |

## 9. 阴影 / 层级

| PC 令牌 | 值 | Android 建议 |
| --- | --- | --- |
| `--shadow-1` | `0 1px 2px rgba(20,20,30,0.05)` | `elevation 1dp` |
| `--shadow-2` | `0 4px 14px -10px rgba(24,24,27,0.16)` | `elevation 3dp` |
| `--shadow-pop` | `0 10px 30px -14px rgba(24,24,27,0.16)` | `elevation 6dp` |
| `--shadow-menu` | `0 12px 32px -18px rgba(24,24,27,0.18)` | `elevation 8dp` |
| `--shadow-modal` | `0 28px 64px -28px rgba(24,24,27,0.24)` | `elevation 16dp` |
| `--shadow-focus` | `0 0 0 3px rgba(24,24,27,0.10)` | 焦点态用 3dp 描边或 `rippleColor` |

Android 的 elevation 阴影比 CSS 更「实」，且负 spread 无法表达。深色主题优先用 **色调层级（surface 提亮）** 表达高度，不用阴影。

## 10. 明确未从代码中得到 / 待确认

| 项 | 状态 |
| --- | --- |
| 深色主题完整配色 | PC 无 `prefers-color-scheme`，也无主题开关；`values-night` 全部为推断 |
| Android 正文字号 | PC 13px 直接映射偏小，上浮方案为推断 |
| 绿色 vs 灰色 accent | PC 最终值为灰，品牌与侧栏为绿；需产品拍板 |
| 选中底片圆角 8 / 9 | 品牌 8dp、PC 9dp，两者不一致 |
| 图标 18/20dp 描边补偿 | 品牌要求 1.5，PC 用 1.7；Android 取值需确认 |
| 动效时长对移动端的体感 | PC 0.44s 面板动画在手机上偏慢，已建议 0.3s |
| 安全区 / 状态栏配色 | 无 PC 参照；建议浅色 `#F7F7F8` + 深色图标，深色 `#101312` + 浅色图标 |
