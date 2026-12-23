package com.mindflow.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * MindFlow 语义颜色。
 *
 * 来源：
 * - 中性色（正文、边框、表面、未选中图标）继续对齐 PC 端 `src/index.css`
 *   的最终收敛层；
 * - 强调色按 Android 设计令牌 1.1.0：`mf_accent` / `mf_accent_deep` /
 *   `mf_accent_soft` / `mf_on_accent` / `mf_focus_ring`。Android 端以品牌绿
 *   作为唯一强调色，不再沿用 PC 当前的中性 accent。
 *
 * 使用边界：
 * - 绿色只用于选中态、主按钮（每屏最多一个）、焦点环和品牌细节；
 * - 正文、边框、未选中图标继续使用 `ink*` / `border*` / `muted` 等中性色；
 * - 不使用亮绿做正文，也不做大面积绿色背景。
 */
@Immutable
data class MindFlowColors(
    val background: Color,
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    val surfaceHover: Color,
    /** 浮起表面：浅色为纯白，深色比 surface 亮一档，用于节点卡片等。 */
    val raised: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val muted: Color,
    val faint: Color,
    val border: Color,
    val borderStrong: Color,
    val divider: Color,
    /** `mf_accent`：品牌绿，选中态与品牌细节。 */
    val accent: Color,
    /** `mf_accent_deep`：主按钮、焦点环、选中态文字。 */
    val accentDeep: Color,
    /** `mf_accent_soft`：选中态底片，由容器绘制。 */
    val accentSoft: Color,
    /** `mf_on_accent`：主按钮上的文字 / 图标颜色。 */
    val onAccent: Color,
    /** `mf_focus_ring`：焦点环颜色，直接取 accent_deep。 */
    val focusRing: Color,
    val rail: Color,
    val railInk: Color,
    val danger: Color,
    val success: Color,
    val warn: Color,
    val scrim: Color,
    /**
     * 下沉表面：输入区 / 搜索框 / 分段容器底。
     * 对应 IMPROVEMENTS.md §1.1，浅色 `#F1F1F3`、深色 `#2C302D`。
     */
    val surfaceSunken: Color = Color(0xFFF1F1F3),
    /** 输入区描边。对应 §1.1，浅色 `#E4E4E7`、深色 `#3E443F`。 */
    val surfaceSunkenBorder: Color = Color(0xFFE4E4E7),
    /** 列表行分隔线。对应 §1.1，浅色 `#F1F1F2`、深色 `#3A403B`。 */
    val rowDivider: Color = Color(0xFFF1F1F2),
    /** 抽屉遮罩。对应 §1.1，浅色 `#2E000000`、深色 `#33000000`。 */
    val scrimSoft: Color = Color(0x2E000000),
)

/** 浅色：中性色对齐 PC，强调色按 Android 令牌 1.1.0。 */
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
    accent = Color(0xFF2E9E60),
    accentDeep = Color(0xFF1E7A46),
    accentSoft = Color(0xFFE6F2E9),
    onAccent = Color(0xFFFFFFFF),
    focusRing = Color(0xFF1E7A46),
    rail = Color(0xFF171A18),
    railInk = Color(0xFFF4F6F2),
    danger = Color(0xFFD92D20),
    success = Color(0xFF15803D),
    warn = Color(0xFFB45309),
    scrim = Color(0x66171718),
    surfaceSunken = Color(0xFFF1F1F3),
    surfaceSunkenBorder = Color(0xFFE4E4E7),
    rowDivider = Color(0xFFF1F1F2),
    scrimSoft = Color(0x2E000000),
)

/**
 * 深色：中性色按同一层级推导；品牌绿按深底规则提亮为
 * `#4CBA7F` / `#35A46C`，底片用 `#1D2A22`，主按钮文字用深色。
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
    accent = Color(0xFF4CBA7F),
    accentDeep = Color(0xFF4CBA7F),
    accentSoft = Color(0xFF1E2A23),
    onAccent = Color(0xFF101312),
    focusRing = Color(0xFF4CBA7F),
    rail = Color(0xFF0E100F),
    railInk = Color(0xFFF4F6F2),
    danger = Color(0xFFF97066),
    success = Color(0xFF6BCB8B),
    warn = Color(0xFFF0B429),
    scrim = Color(0x99000000),
    surfaceSunken = Color(0xFF2C302D),
    surfaceSunkenBorder = Color(0xFF3E443F),
    rowDivider = Color(0xFF3A403B),
    scrimSoft = Color(0x33000000),
)
