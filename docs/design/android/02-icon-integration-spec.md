# 02 · Android 图标接入规格

面向 `android/` 工程的落地规格。**本文不写入 `android/` 目录**，样例放在 [samples/](./samples/)，由安卓客户端工程师拷入对应 `res/` 子目录。

## 1. 资源命名

规则：`ic_mf_<snake_name>_<size>.xml`

- 前缀 `ic_`：Android 工具链与 lint 的图标命名惯例。
- `mf_`：MindFlow 命名空间，避免与 Material / 第三方图标重名。
- 文件名沿用品牌资产原名，`-` 改 `_`（`ai-chat` → `ai_chat`）。
- 尺寸后缀只在**视口/描边不同**时区分；同一个 24dp 矢量可缩放到任意尺寸，不再为 32/48 复制文件。
- 选中态需要双色（深绿描边 + 品牌绿实心点），tint 无法保留两色，因此额外产出 `ic_mf_<snake_name>_24_active`（去掉底片、颜色绑定 `mf_accent_deep` / `mf_accent` 令牌），共 28 + 28 个矢量。

| 品牌文件 | Android 资源 | 品牌文件 | Android 资源 |
| --- | --- | --- | --- |
| `ai-chat` | `ic_mf_ai_chat_24` | `note` | `ic_mf_note_24` |
| `attachment` | `ic_mf_attachment_24` | `plus` | `ic_mf_plus_24` |
| `broken-link` | `ic_mf_broken_link_24` | `reading` | `ic_mf_reading_24` |
| `chevron` | `ic_mf_chevron_24` | `redo` | `ic_mf_redo_24` |
| `close` | `ic_mf_close_24` | `search` | `ic_mf_search_24` |
| `export` | `ic_mf_export_24` | `send` | `ic_mf_send_24` |
| `file-tree` | `ic_mf_file_tree_24` | `settings` | `ic_mf_settings_24` |
| `filter` | `ic_mf_filter_24` | `split` | `ic_mf_split_24` |
| `folder` | `ic_mf_folder_24` | `tag` | `ic_mf_tag_24` |
| `graph` | `ic_mf_graph_24` | `timelapse` | `ic_mf_timelapse_24` |
| `help` | `ic_mf_help_24` | `undo` | `ic_mf_undo_24` |
| `import` | `ic_mf_import_24` | `knowledge-base` | `ic_mf_knowledge_base_24` |
| `link` | `ic_mf_link_24` | `markdown` | `ic_mf_markdown_24` |
| `mindmap` | `ic_mf_mindmap_24` | `more` | `ic_mf_more_24` |

其他资源：

| 资源 | 名称 |
| --- | --- |
| 品牌标记（有底板，16–48dp） | `ic_mf_mark_24` / `ic_mf_mark_inverse_24` / `ic_mf_mark_mono_24` |
| 无底板字形（16–20dp） | `ic_mf_mark_glyph_24` / `ic_mf_mark_glyph_white_24` |
| Ray 头像 | `ic_mf_ray_avatar_24`（专用 24 版）/ `ic_mf_ray_avatar_128`（128 视口，40dp 起） |
| Ray 深色头像 | `ic_mf_ray_avatar_dark_128` |
| Ray 插画 | `img_mf_ray_empty` / `img_mf_ray_hero`（`drawable-nodpi`） |
| 供应商 | `ic_mf_provider_deepseek_24` … `ic_mf_provider_teleai_24` |

## 2. 目录放置

| 目录 | 放什么 | 说明 |
| --- | --- | --- |
| `res/drawable/` | 28 个 `ic_mf_*_24.xml`（线性）+ 28 个 `ic_mf_*_24_active.xml`（双色）+ `ic_mf_mark_*`、Ray 头像矢量、`mf_icon_chip_rail_32.xml` / `mf_icon_chip_soft_32.xml` | 全部为 VectorDrawable / shape，系统按密度自动缩放 |
| `res/drawable-nodpi/` | `img_mf_ray_empty.png`、`img_mf_ray_hero.png` | 插画不随密度放大，避免多份文件 |
| `res/mipmap-anydpi-v26/` | `ic_launcher.xml`、`ic_launcher_round.xml`（adaptive） | API 26+ |
| `res/mipmap-anydpi-v33/` | 带 `<monochrome>` 的 `ic_launcher.xml` | Android 13 主题图标 |
| `res/mipmap-mdpi`、`-hdpi`、`-xhdpi`、`-xxhdpi`、`-xxxhdpi` | `ic_launcher.png`（48/72/96/144/192） | API < 26 的 legacy 图标 |
| `res/values/` `res/values-night/` | `mf_colors.xml`、`mf_dimens.xml` | 颜色与尺寸令牌，见 [samples/values](./samples/values/mf_colors.xml) |
| `res/anim/` | `mf_ease.xml`（PathInterpolator） | 与 PC `cubic-bezier(0.22,1,0.36,1)` 对齐 |
| `res/color/` | `mf_icon_tint.xml` | 图标的 ColorStateList（normal / selected / disabled） |

不要新建 `res/drawable-24dp` 之类的伪密度目录；Android 没有 `-24dp` 限定符。

## 3. 尺寸梯度

| 场景 | 显示尺寸 | 资源 | 描边（视口单位） | 视觉描边 |
| --- | --- | --- | --- | --- |
| 列表项、菜单项（仅简单图形） | 16dp | 复用 `_24`，或另做专用 | 1.5 | 1.00dp（偏细） |
| 目录树、紧凑工具栏 | 18dp | 建议专用 `_18`（stroke 2.0） | 2.0 | 1.50dp |
| 次级工具栏、标签 | 20dp | 建议专用 `_20`（stroke 1.8） | 1.8 | 1.50dp |
| 主工具栏、图标栏（基准） | 24dp | `_24` | 1.5 | 1.50dp |
| 选中底片内图标 | 24dp | `_24` + `mf_icon_chip_*_32` | 1.5 | 1.50dp |
| 面板标题 | 32dp | `_24` 放大 | 1.5 | 2.00dp |
| 空状态 / 设置页 | 48dp | `_24` 放大 | 1.5 | 3.00dp |

依据：

- 品牌规定「描边统一 1.5，从 24 到 48 等比缩放，不做像素级加粗」`[品牌]`；24/32/48 直接用同一矢量即可。
- PC 代码在 `size <= 22` 时把描边写成 1.7（[brand-icons.tsx](../../../src/components/brand-icons.tsx#L11-L25)）。换算到 16px 只是 1.13px，属于「补偿缩小后的视觉变细」，并不是加粗。
- Android 若要「视觉 1.5dp 恒定」，18dp 需要 2.0、20dp 需要 1.8、16dp 需要 2.25（`1.5 × 24 / 显示尺寸`）。**这是推断值**，需与安卓客户端工程师确认是「保数值」还是「保视觉粗细」。
- 复杂图形（`graph`、`knowledge-base`、`note`、`mindmap`）不建议低于 18dp；16dp 只给 `plus` / `close` / `chevron` / `more` / `search` 这类简单形状 `[品牌]`。

## 4. 颜色与深浅色主题

### 4.1 三条硬规则

1. **未选中态用 tint，选中态用双色矢量**：`line` 图标 `strokeColor` 落地为品牌墨 `#1A1D1B` 兜底，实际着色交给 `app:tint="@color/mf_icon_tint"`（ColorStateList，随 `values-night` 切换）；选中态要保留「深绿描边 + 品牌绿实心点」的双色语义，单靠 tint 会把两色压成一色，因此改用 `ic_mf_*_24_active.xml`（颜色绑定令牌、不加 tint）。
2. **深色底不要直接放品牌绿 `#2E9E60`**：亮度接近会糊，深底一律用 `#4CBA7F` / `#35A46C` `[品牌]`。
3. **绿色只表达状态与动作**：Android 主强调用品牌绿（有意区别于 PC 中性灰，规则见 [03 §2.5](./03-design-tokens.md)），但只落在「选中态 / 主按钮 / 焦点 / 品牌细节」四类容器；主按钮每屏 ≤1、绿色状态容器 ≤3，不新增装饰绿点，不做大面积绿色背景 `[品牌]`。

### 4.2 日间 / 夜间对照（节选，完整表见 03）

| 用途 | 日间 | 夜间 `[推断]` | 备注 |
| --- | --- | --- | --- |
| 图标主色 | `#1A1D1B` | `#F4F6F2` | 品牌墨 / 反白 |
| 未选中图标 | `#5C6660` | `#A8B0A9` | 品牌 Ink 2 |
| 选中图标 | `#1E7A46` | `#4CBA7F` | 浅色底用深绿，深色底提亮 |
| 选中底片 | `#E6F2E9` | `#1E2A23` | 绿色 8%–12% 明度 |
| 主按钮填充 / 文字 | `#1E7A46` / `#FFFFFF` | `#4CBA7F` / `#101312` | 亮绿不可作填充配白字 |
| 焦点环 | `#1E7A46` | `#4CBA7F` | 2dp 实线 |
| 内容区背景 | `#F7F7F8` | `#101312` | PC 最终值 / 推断 |
| 卡片面 | `#FFFFFF` | `#171A18` | 与深色图标栏同色 |
| 分隔线 | `#F1F1F2` | `#222824` | |
| 深色图标栏 | `#171A18` | `#101312` | 夜间栏比内容底更深一档 |

### 4.3 图标着色状态

| 状态 | 颜色 | 说明 |
| --- | --- | --- |
| normal | `mf_icon_muted`（`#5C6660` / night `#A8B0A9`） | 品牌 Ink 2 |
| selected | `mf_accent_deep`（`#1E7A46` / night `#4CBA7F`） | 单色场景（底部导航等）用 tint；内容区选中用双色 `_24_active` |
| disabled | `mf_text_faint`（`#A1A1AA`） | 白底对比度 2.56:1，只允许用于禁用/占位 |
| on rail | `mf_rail_ink`（`#F4F6F2`） | 深色图标栏未选中 |
| on rail selected | `mf_ink`（`#1A1D1B`） | 白色底片之上 |

### 4.4 不要启用动态取色

Material You 动态取色会改写品牌绿与墨色，直接违背「单一墨色 + 单一绿色」`[品牌]`。在 `Theme.Material3.*` 中显式关闭 dynamic color，固定使用 `mf_*` 颜色。

### 4.5 主按钮与焦点（绿强调）

Android 主强调 = 品牌绿（决议与双端并排规则见 [03 §2.5](./03-design-tokens.md)）。绿色只进「动作与状态」容器，不进大面积面。

| 元素 | 浅色 | 深色 | 说明 |
| --- | --- | --- | --- |
| 主按钮填充 | `#1E7A46` | `#4CBA7F` | 每屏 ≤1 个 |
| 主按钮文字 | `#FFFFFF`（5.35:1） | `#101312`（7.69:1） | 禁止白字压 `#2E9E60` / `#4CBA7F` |
| 次级按钮（tonal） | `#E6F2E9` 底 + `#1E7A46` 字（4.64:1） | `#1E2A23` 底 + `#4CBA7F` 字（6.12:1） | 容器内不用亮绿 |
| 焦点环 | `#1E7A46` 2dp 实线 | `#4CBA7F` 2dp 实线 | 半透明绿不能作为唯一焦点指示 |
| 输入框激活描边 | `#1E7A46` 1.5dp | `#4CBA7F` 1.5dp | 与图标描边同一视觉重量 |

## 5. 选中态：拆底片，不烘焙

`active/` SVG 的 24×24 底片（`rect x=.75 y=.75 22.5×22.5 rx=6`，填充 `#E6F2E9`）不能直接进 Android 矢量：

- 底片会随图标缩放到 16/20dp，与 PC 的 32dp 容器不一致；
- 底片颜色写死，深色主题无法切换；
- 与 Material ripple / 状态层叠加后颜色会变脏。

正确做法：**未选中 glyph 用 tint 着色，选中 glyph 用双色矢量（`_24_active`），底片一律用独立 shape / ripple**。

| 容器 | 未选中 | 选中 | 尺寸 |
| --- | --- | --- | --- |
| 深色图标栏（对应 PC `.rail`） | 反白图标 `#F4F6F2` | 24dp 图标 + 32dp 白片（`#F4F6F2`，圆角 9）+ 墨色图标 | 项 48×48 起，触摸区 ≥48dp |
| 浅色内容区（侧栏列表） | `#5C6660` 图标（tint） | 24dp `_24_active` 双色图标（描边 `@color/mf_accent_deep` + 实心点 `@color/mf_accent`，不加 tint）+ 32dp 浅绿片（`#E6F2E9`，圆角 9） | 行高 40–48dp `[推断]`，触摸区 ≥48dp |
| 底部导航（Android 新增） | `#5C6660` | `#1E7A46` + Material indicator | 24dp 图标，48dp 目标 |

圆角取值存在两个来源：品牌底片 24 网格 `rx=6` → 32dp 时为 **8dp**（25%）；PC 图标栏容器实际写的是 **9px**（[src/index.css](../../../src/index.css#L11783-L11792)）。本文样例用 **9dp** 以贴近 PC 渲染结果，**待确认**（README §4 第 4 条）。

样例：[mf_icon_chip_rail_32.xml](./samples/drawable/mf_icon_chip_rail_32.xml)、[mf_icon_chip_soft_32.xml](./samples/drawable/mf_icon_chip_soft_32.xml)、双色选中图标 [ic_mf_folder_24_active.xml](./samples/drawable/ic_mf_folder_24_active.xml)。

## 6. 启动图标（adaptive + legacy）

### 6.1 分层与几何

`app-icon.svg` 是 24×24 全出血：满铺 `#1A1D1B`，字形为两段折线 + 两个实心端点，描边 2.1、圆角端点，右半 `#2E9E60`、左半 `#F4F6F2`。

| 层 | 内容 | 参数 |
| --- | --- | --- |
| background | 纯色 `@color/mf_brand_plate` = `#1A1D1B` | 不需要位图 |
| foreground | 只放字形（去掉底板） | 108×108 视口；`group scale=3.4`、`translateX=13.2`、`translateY=10.735`、`pivot=0,0` |
| monochrome | 同一字形合并为单色剪影 | 108×108 视口，同 transform，系统负责着色 |

换算依据 `[代码]`：

- 字形墨迹包围盒（含 2.1 描边与 1.7 实心点半径）：x `3.5–20.5`、y `7.15–18.3`，即 17.0 × 11.15；中心 `(12, 12.725)`。
- 24 → 108 的等比系数是 4.5。直接用 4.5 会让字形宽 76.5dp，超出 72dp 可见区被裁切。
- 取 `scale=3.4` 时墨迹距中心最大半径约 32.4dp，落在 33dp（66dp 安全区半径）内；字形宽 57.8dp，占 108 的 53.5%，也在 61.1% 安全区内。
- 居中：`translateX = 54 - 12×3.4 = 13.2`；`translateY = 54 - 12.725×3.4 = 10.735`。
- 等价说法：**foreground 相对全出血原图缩到 75.6%**（3.4 / 4.5）。

### 6.2 密度档位

| 用途 | mdpi | hdpi | xhdpi | xxhdpi | xxxhdpi |
| --- | --- | --- | --- | --- | --- |
| legacy `ic_launcher.png`（正方形、含 27.5% 圆角） | 48 | 72 | 96 | 144 | 192 |
| adaptive background/foreground（如需位图） | 108 | 162 | 216 | 324 | 432 |
| Play 商店 | — | — | — | — | 512（现有 `app-icon-512.png` 已合规） |

legacy 档用 `mark.svg` 的几何（底板 21.2 / 24、rx 6.6）或给 `app-icon.svg` 加 **边长 27.5% 的圆角**（6.6/24），避免旧启动器显示成硬边黑方块。**该圆角比例为推断**，需设计确认。

### 6.3 样例文件

- [ic_launcher.xml](./samples/mipmap-anydpi-v26/ic_launcher.xml)
- [ic_launcher_foreground.xml](./samples/drawable/ic_launcher_foreground.xml)
- [ic_launcher_monochrome.xml](./samples/drawable/ic_launcher_monochrome.xml)

## 7. VectorDrawable 转换规则

| SVG 写法 | VectorDrawable 处理 |
| --- | --- |
| 根节点 `viewBox="0 0 24 24"` + `stroke-width="1.5"` | `<vector android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">`；描边下沉到每个 `<path>` |
| `stroke="currentColor"` | `android:strokeColor="#FF1A1D1B"` + 视图层 `app:tint`；不可保留 `currentColor` |
| `stroke-linecap / linejoin` 在根节点 | 每个 `<path>` 单独写 `android:strokeLineCap="round"` `android:strokeLineJoin="round"`（不支持继承） |
| `<circle cx cy r>` | 两条 A 弧的闭合路径，例如 `M10.6,5a5.6,5.6 0 1,0 0,11.2a5.6,5.6 0 1,0 0,-11.2Z` |
| `<rect rx>` | 4 段圆角弧 + 4 段直线；圆角半径按原值保留（如 `rx=2` 就是 2 个视口单位） |
| `<g transform>` | `<group android:translateX/Y android:scaleX/Y android:pivotX/Y>`；stroke 随 group 缩放，注意最小可见线宽 |
| `fill="none"` | `android:fillColor="#00000000"` |
| `fill="currentColor"`（实心点） | `android:fillColor="#FF1A1D1B"`，或同色的 tint 通道 |
| 小数位 | `pathData` 保留 2 位小数即可（品牌坐标本身就是 1–2 位） |
| 方向性图标 | `chevron` / `undo` / `redo` / `import` / `export` / `send` 加 `android:autoMirrored="true"`（RTL 自动镜像） |

转换后必须校验：

1. 24dp 下描边视觉仍为 1.5dp（用 `@1x` 截图量像素）。
2. 圆角端点没有被 `strokeLineCap` 默认值（butt）改成方角。
3. 实心点（`more`、`graph`、`settings`）不出现描边外扩。
4. 图标在 24dp 的 20×20 有效区内，四周留白 2dp `[品牌]`。

## 8. 动效

| 场景 | PC 参数 `[代码]` | Android 落地 |
| --- | --- | --- |
| 图标/文字色变、底色变化 | `0.14s` / `0.15s`，`--ease` | `140ms`，`@anim/mf_ease` |
| 菜单/弹层出现 | `0.18s`，位移 -4px + 透明度 | `180ms`，`translationY(-4dp)` + alpha |
| 面板展开/收起 | `0.44s`（PC 桌面专属） | `300ms`（`--dur-slow`） |
| chevron 旋转 | `0.15s` | `150ms`，`rotation 0/90/180` |
| Ray 加载 | 三个点透明度 0.28→1，周期 **1.3s**，间隔 **0.18s** `[品牌]` | `ObjectAnimator` / `AnimatedVectorDrawable`，周期 1300ms、stagger 180ms |
| Ray 思考 | 右侧三点依次上浮 1.5px，周期 **2s** `[品牌]` | 周期 2000ms，`translationY -1.5dp` 循环 |

必须尊重系统「移除动画」：读取 `Settings.Global.ANIMATOR_DURATION_SCALE`，为 0 时直接切终态。PC 用 `data-reduce-motion` 做同一件事（[src/index.css](../../../src/index.css#L15418-L15422)）。

## 9. 视觉走查清单（图标 / 令牌相关）

| # | 检查项 | 通过标准 |
| --- | --- | --- |
| 1 | 24dp 辨识度 | 单色背景下 1 秒内能认出语义，端点不糊 |
| 2 | 描边一致 | 同屏 24dp 图标线宽相同；18/20dp 不出现「比 24dp 还粗」 |
| 3 | 底片 | 选中底片 32dp 居中、圆角一致，无二次叠加变色 |
| 4 | 深浅色 | 每个图标在 `values` / `values-night` 下都可读；深底无 `#2E9E60` 小图形 |
| 5 | 对比度 | 图标 ≥3:1；正文 ≥4.5:1；绿色正文只用 `#1E7A46` |
| 6 | 触摸区 | 所有可点图标 ≥48dp，图标本身仍 24dp |
| 7 | 系统字号 | 200% 字号下图标与文字不重叠，按钮不裁切 |
| 8 | 启动图标 | 圆形 / 圆角方形 / squircle 三种遮罩下字形完整，无裁切 |
| 9 | RTL | 方向性图标镜像，非方向性图标不镜像 |
| 10 | 动效 | 关闭动画后无残留位移；Ray 呼吸节奏与 PC 一致 |

## 10. 对 PC 端的影响

- 本文档与样例均为新增文件，**未改动** `public/brand` 路径约定、`src/index.css` 与任何 PC 组件。
- 「描边 1.7 vs 1.5」「选中底片 8 vs 9」两条差异只是记录现状，未修改 PC 实现；若最终统一，需要 PC 前端同步评审。
