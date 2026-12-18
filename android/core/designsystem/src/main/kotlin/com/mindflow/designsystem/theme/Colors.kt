package com.mindflow.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * MindFlow 语义颜色。
 *
 * 来源：PC 端 `src/index.css` 文件末尾「设计系统收敛层」的 `:root` token
 * （该层覆盖此前所有历史主题）。Android 端不直接复用 CSS 变量，
 * 而是把同名 token 映射成 Kotlin 语义色，便于 Compose 读取与视觉工程师校准。
 *
 * 命名约定：
 * - `background` / `surface*` 对应 CSS `--bg` / `--surface*`
 * - `ink` / `ink2` / `ink3` / `muted` / `faint` 对应 `--ink*` / `--muted` / `--faint`
 * - `border` / `borderStrong` / `divider` 对应同名 CSS token
 * - `accent*` 对应 PC 端当前的中性强调色（#3F3F46），不是品牌绿
 * - `brandGreen*` 来自 `assets/ray-brand-kit/USAGE.md`，只用于品牌标记、Ray 与状态点缀
 *
 * 深色档位在 PC 端尚无对应实现，按同一套中性色阶推导；
 * 视觉校准以「浅色档完全对齐 PC、深色档保持同层级对比」为原则。
 */
@Immutable
data class MindFlowColors(
    val background: Color,
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    val surfaceHover: Color,
    /** 浮起表面：浅色为纯白，深色比 surface 亮一档，用于分段控件选中项与节点卡片。 */
    val raised: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val muted: Color,
    val faint: Color,
    val border: Color,
    val borderStrong: Color,
    val divider: Color,
    val accent: Color,
    val accentSoft: Color,
    val rail: Color,
    val railInk: Color,
    val railInkActive: Color,
    val brandGreen: Color,
    val brandGreenDeep: Color,
    val brandGreenLight: Color,
    val brandGreenTint: Color,
    val danger: Color,
    val success: Color,
    val warn: Color,
    val scrim: Color,
)

/** 浅色：逐项对应 PC 端 index.css 设计系统收敛层。 */
val MindFlowLightColors = MindFlowColors(
    background = Color(0xFFF7F7F8),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF7F7F8),
    surface3 = Color(0xFFF1F1F2),
    surfaceHover = Color(0xFFEFEFF0),
    raised = Color(0xFFFFFFFF),
    ink = Color(0xFF18181B),
    ink2 = Color(0xFF3F3F46),
    ink3 = Color(0xFF52525B),
    muted = Color(0xFF71717A),
    faint = Color(0xFFA1A1AA),
    border = Color(0xFFECECEE),
    borderStrong = Color(0xFFDEDEE1),
    divider = Color(0xFFF1F1F2),
    accent = Color(0xFF3F3F46),
    accentSoft = Color(0xFFF4F4F5),
    rail = Color(0xFF171A18),
    railInk = Color(0xFFF4F6F2),
    railInkActive = Color(0xFF1A1D1B),
    brandGreen = Color(0xFF2E9E60),
    brandGreenDeep = Color(0xFF1E7A46),
    brandGreenLight = Color(0xFF4CBA7F),
    brandGreenTint = Color(0xFFE6F2E9),
    danger = Color(0xFFD92D20),
    success = Color(0xFF15803D),
    warn = Color(0xFFB45309),
    scrim = Color(0x66171718),
)

/**
 * 深色：PC 端暂无深色主题，此档为 Android 新增。
 * 保持与浅色档相同的层级：背景 < 表面 < 浮起表面，描边只比表面亮一档；
 * 品牌绿按 USAGE.md 的深底规则提亮（#4CBA7F / #35A46C）。
 */
val MindFlowDarkColors = MindFlowColors(
    background = Color(0xFF121413),
    surface = Color(0xFF191C1A),
    surface2 = Color(0xFF1E211F),
    surface3 = Color(0xFF242825),
    surfaceHover = Color(0xFF2A2E2B),
    raised = Color(0xFF2A2E2B),
    ink = Color(0xFFF4F6F2),
    ink2 = Color(0xFFC9CEC8),
    ink3 = Color(0xFFA8AFA8),
    muted = Color(0xFF8F978F),
    faint = Color(0xFF6F776F),
    border = Color(0xFF2B302C),
    borderStrong = Color(0xFF3A403B),
    divider = Color(0xFF232724),
    accent = Color(0xFFE7EAE5),
    accentSoft = Color(0xFF222623),
    rail = Color(0xFF0E100F),
    railInk = Color(0xFFF4F6F2),
    railInkActive = Color(0xFF1A1D1B),
    brandGreen = Color(0xFF4CBA7F),
    brandGreenDeep = Color(0xFF35A46C),
    brandGreenLight = Color(0xFF4CBA7F),
    brandGreenTint = Color(0xFF1D2A22),
    danger = Color(0xFFF97066),
    success = Color(0xFF6BCB8B),
    warn = Color(0xFFF0B429),
    scrim = Color(0x99000000),
)
