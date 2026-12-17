package com.mindflow.app.ui.adaptive

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo

/**
 * 四档断点，与架构方案一致：
 * Compact < 600dp、Medium 600–839dp、Expanded 840–1199dp、Large ≥ 1200dp。
 */
enum class Breakpoint(val label: String, val minWidthDp: Int, val representativeWidthDp: Int) {
    Compact("Compact", 0, 411),
    Medium("Medium", 600, 720),
    Expanded("Expanded", 840, 960),
    Large("Large", 1200, 1280);

    companion object {
        fun of(widthDp: Int): Breakpoint = entries.last { widthDp >= it.minWidthDp }
    }
}

/** 折叠屏状态：只处理会分隔窗口的折叠特征（半折叠 / 铰链） */
data class FoldState(
    val isSeparating: Boolean = false,
    val isVertical: Boolean = false,
    val hingeWidthDp: Int = 0,
    val hingeStartDp: Int = 0,
) {
    /** 分栏模式下左侧列表可用的宽度（铰链左侧区域） */
    val leftPaneWidthDp: Int get() = hingeStartDp
}

/** 把 WindowLayoutInfo 里的 FoldingFeature 转换成布局可用的 dp 信息 */
fun WindowLayoutInfo.toFoldState(density: Float): FoldState {
    val feature = displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
        ?: return FoldState()
    if (!feature.isSeparating) return FoldState()
    val vertical = feature.orientation == FoldingFeature.Orientation.VERTICAL
    val widthDp = if (vertical) {
        (feature.bounds.width() / density).toInt()
    } else {
        (feature.bounds.height() / density).toInt()
    }
    return FoldState(
        isSeparating = true,
        isVertical = vertical,
        hingeWidthDp = widthDp,
        hingeStartDp = (feature.bounds.left / density).toInt(),
    )
}

/** 当前窗口可用宽度（多窗口 / 分屏下 screenWidthDp 就是窗口宽度） */
@Composable
fun rememberWindowWidthDp(): Int = LocalConfiguration.current.screenWidthDp

@Composable
fun rememberBreakpoint(): Breakpoint = Breakpoint.of(rememberWindowWidthDp())
