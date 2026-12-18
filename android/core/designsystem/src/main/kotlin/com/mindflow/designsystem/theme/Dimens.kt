package com.mindflow.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 间距 token。与 PC 端 `src/index.css` 的 `--sp-*` 一一对应。
 * PC 端为 px，Android 按 1x 视口取同值 dp；视觉工程师校准后只改这里。
 */
@Immutable
data class MindFlowSpacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 6.dp,
    val md: Dp = 8.dp,
    val lg: Dp = 12.dp,
    val xl: Dp = 16.dp,
    val xxl: Dp = 22.dp,
)

/**
 * 圆角 token。对应 PC 端 `--r-*`：
 * xs 4 / sm 6 / md 8 / lg 10 / xl 12 / 2xl 16 / pill 999。
 */
@Immutable
data class MindFlowRadii(
    val xs: Dp = 4.dp,
    val sm: Dp = 6.dp,
    val md: Dp = 8.dp,
    val lg: Dp = 10.dp,
    val xl: Dp = 12.dp,
    val xxl: Dp = 16.dp,
    val pill: Dp = 999.dp,
)

/**
 * 尺寸 token。
 * 数值优先取自 PC 端既有结构：bottombar 60 / topbar 60 / tabbar 集成在
 * 34 的标签行 / statusbar 26 / 图标 24（设计基准）。
 * 触控项在 Android 上通过点击热区扩展到 48dp，视觉尺寸保持 PC 比例。
 */
@Immutable
data class MindFlowSizes(
    val bottomBarHeight: Dp = 60.dp,
    val bottomBarIconBox: Dp = 32.dp,
    val topBarHeight: Dp = 60.dp,
    val tabBarHeight: Dp = 34.dp,
    val statusBarHeight: Dp = 26.dp,
    val controlHeight: Dp = 28.dp,
    val iconXs: Dp = 16.dp,
    val iconSm: Dp = 18.dp,
    val iconMd: Dp = 20.dp,
    val iconLg: Dp = 24.dp,
    val iconXl: Dp = 32.dp,
    val touchTarget: Dp = 48.dp,
)

/**
 * 线宽 token。
 * - hairline：分隔线 / 容器描边，对应 PC 的 1px 边框
 * - icon：品牌图标描边 1.5，已写死在 vector 资源里，这里只做记录
 * - focusRing：焦点环 3px，对应 PC `--shadow-focus`
 */
@Immutable
data class MindFlowStrokes(
    val hairline: Dp = 1.dp,
    val icon: Float = 1.5f,
    val focusRing: Dp = 3.dp,
)
