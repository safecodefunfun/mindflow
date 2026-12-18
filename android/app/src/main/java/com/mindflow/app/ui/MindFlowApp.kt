package com.mindflow.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.data.Page
import com.mindflow.app.ui.adaptive.Breakpoint
import com.mindflow.app.ui.adaptive.FoldState
import com.mindflow.app.ui.adaptive.rememberWindowWidthDp
import com.mindflow.app.ui.components.AppBottomBar
import com.mindflow.app.ui.components.AppRail
import com.mindflow.app.ui.components.CompactTopBar
import com.mindflow.app.ui.panes.FoldHint
import com.mindflow.app.ui.panes.InspectorPane
import com.mindflow.app.ui.panes.KnowledgeBasePane
import com.mindflow.app.ui.panes.PageContentPane
import com.mindflow.app.ui.panes.PageListPane
import com.mindflow.app.ui.panes.RayPane
import com.mindflow.app.ui.theme.Bg
import com.mindflow.app.ui.theme.BorderStrong
import com.mindflow.app.ui.theme.Divider
import com.mindflow.app.ui.theme.Ink3
import com.mindflow.app.ui.theme.Surface
import com.mindflow.app.ui.theme.Surface3
import kotlinx.coroutines.launch

/**
 * 自适应外壳：
 * - Compact  < 600dp：底部导航 + 单栏 + 抽屉
 * - Medium   600–839dp：Rail + 页面列表 + 内容（双栏）
 * - Expanded 840–1199dp：Rail + 列表 + 内容 + 属性栏（三栏）
 * - Large    ≥ 1200dp：Rail 带文字 + 列表 + 导图/文档并排
 * - 折叠屏：FoldingFeature 分隔型铰链直接分栏（竖直 -> 左右，水平 -> 上下）
 */
@Composable
fun MindFlowApp(
    foldState: FoldState = FoldState(),
    breakpointOverride: Breakpoint? = null,
) {
    val state = rememberMindFlowState()
    val widthDp = rememberWindowWidthDp()
    val simulated = state.debugTier?.let { runCatching { Breakpoint.valueOf(it) }.getOrNull() }
    val breakpoint = breakpointOverride ?: simulated ?: Breakpoint.of(widthDp)
    // 手动模拟断点时不再叠加真实折叠状态，避免两个来源互相干扰
    val effectiveFold = if (breakpointOverride != null || simulated != null) FoldState() else foldState

    if (simulated != null) {
        // 断点模拟：把外壳约束到该档代表宽度，便于单台设备核对
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().background(Bg),
            contentAlignment = Alignment.TopCenter,
        ) {
            val target = minOf(maxWidth, simulated.representativeWidthDp.dp)
            Box(
                Modifier
                    .width(target)
                    .fillMaxHeight()
                    .border(1.dp, BorderStrong),
            ) {
                MindFlowShell(state, breakpoint, FoldState())
            }
            Text(
                text = "模拟 ${simulated.label} · ${simulated.representativeWidthDp}dp",
                fontSize = 10.sp,
                color = Ink3,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
            )
        }
    } else {
        MindFlowShell(state, breakpoint, effectiveFold)
    }
}

@Composable
private fun MindFlowShell(
    state: MindFlowState,
    breakpoint: Breakpoint,
    foldState: FoldState,
) {
    when {
        foldState.isSeparating && foldState.isVertical -> FoldColumnsLayout(state, foldState)
        foldState.isSeparating -> FoldRowsLayout(state, foldState)
        breakpoint == Breakpoint.Compact -> CompactLayout(state)
        breakpoint == Breakpoint.Medium -> MediumLayout(state)
        breakpoint == Breakpoint.Expanded -> ExpandedLayout(state)
        else -> LargeLayout(state)
    }
}

/* --------------------------- Compact --------------------------- */

@Composable
private fun CompactLayout(state: MindFlowState) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = Surface,
                modifier = Modifier.width(304.dp),
            ) {
                PageListPane(
                    state = state,
                    modifier = Modifier.fillMaxHeight(),
                    onPageClick = {
                        state.selectPage(it)
                        scope.launch { drawerState.close() }
                    },
                )
            }
        },
    ) {
        Scaffold(
            containerColor = Bg,
            topBar = {
                CompactTopBar(
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                )
            },
            bottomBar = {
                AppBottomBar(state.section) { state.section = it }
            },
        ) { inner ->
            Box(Modifier.fillMaxSize().padding(inner)) {
                SectionBody(state = state, page = state.currentPage, compact = true)
            }
        }
    }
}

/* --------------------------- Medium --------------------------- */

@Composable
private fun MediumLayout(state: MindFlowState) {
    AdaptiveRow {
        AppRail(section = state.section, onSection = { state.section = it }, expanded = false)
        VerticalDivider(color = Divider)
        PageListPane(state = state, modifier = Modifier.width(280.dp))
        VerticalDivider(color = Divider)
        SectionBody(state = state, page = state.currentPage, compact = false, modifier = Modifier.weight(1f))
    }
}

/* -------------------------- Expanded -------------------------- */

@Composable
private fun ExpandedLayout(state: MindFlowState) {
    val widthDp = rememberWindowWidthDp()
    // 840–999dp 只显示「列表 + 内容」双栏，属性栏改为可折叠；≥1000dp 才固定三栏
    val threePanes = widthDp >= 1000
    AdaptiveRow {
        AppRail(section = state.section, onSection = { state.section = it }, expanded = false)
        VerticalDivider(color = Divider)
        PageListPane(state = state, modifier = Modifier.width(272.dp))
        VerticalDivider(color = Divider)
        SectionBody(
            state = state,
            page = state.currentPage,
            compact = false,
            showInspectorToggle = state.section == NavSection.Pages && !threePanes,
            inspectorOpen = state.inspectorOpen,
            onToggleInspector = { state.inspectorOpen = !state.inspectorOpen },
            modifier = Modifier.weight(1f),
        )
        if (state.section == NavSection.Pages && (threePanes || state.inspectorOpen)) {
            VerticalDivider(color = Divider)
            InspectorPane(
                page = state.currentPage,
                blockId = state.selectedBlockId,
                modifier = Modifier.width(
                    when {
                        !threePanes -> 248.dp
                        widthDp >= 1040 -> 288.dp
                        else -> 240.dp
                    },
                ),
            )
        }
    }
}

/* --------------------------- Large ---------------------------- */

@Composable
private fun LargeLayout(state: MindFlowState) {
    AdaptiveRow {
        AppRail(section = state.section, onSection = { state.section = it }, expanded = true)
        VerticalDivider(color = Divider)
        PageListPane(state = state, modifier = Modifier.width(312.dp))
        VerticalDivider(color = Divider)
        SectionBody(
            state = state,
            page = state.currentPage,
            compact = false,
            splitContent = state.section == NavSection.Pages,
            modifier = Modifier.weight(1f),
        )
    }
}

/* ------------------------- 折叠屏分栏 ------------------------- */

@Composable
private fun FoldColumnsLayout(state: MindFlowState, fold: FoldState) {
    AdaptiveRow {
        AppRail(section = state.section, onSection = { state.section = it }, expanded = false)
        VerticalDivider(color = Divider)
        val listWidth = (fold.leftPaneWidthDp - 80).coerceIn(220, 380)
        PageListPane(state = state, modifier = Modifier.width(listWidth.dp))
        HingeBand(width = fold.hingeWidthDp.dp, vertical = true)
        SectionBody(state = state, page = state.currentPage, compact = false, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun FoldRowsLayout(state: MindFlowState, fold: FoldState) {
    AdaptiveRow {
        AppRail(section = state.section, onSection = { state.section = it }, expanded = false)
        VerticalDivider(color = Divider)
        Column(Modifier.weight(1f).fillMaxHeight()) {
            SectionBody(
                state = state,
                page = state.currentPage,
                compact = false,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            HingeBand(width = fold.hingeWidthDp.dp, vertical = false)
            FoldHint(
                text = "折叠屏已展开（水平铰链）：下半屏保留内容区，演示上下分屏占位。",
                modifier = Modifier.weight(0.8f).fillMaxWidth(),
            )
        }
    }
}

/** 铰链占位：真实设备上这里是被物理分隔的区域，内容不应跨过 */
@Composable
private fun HingeBand(width: androidx.compose.ui.unit.Dp, vertical: Boolean) {
    if (vertical) {
        Box(
            modifier = Modifier
                .width(width)
                .fillMaxHeight()
                .background(Surface3),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "铰链",
                fontSize = 9.sp,
                color = Ink3,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer { rotationZ = 90f },
            )
        }
    } else {
        Box(
            modifier = Modifier
                .height(width)
                .fillMaxWidth()
                .background(Surface3),
            contentAlignment = Alignment.Center,
        ) {
            Text("铰链", fontSize = 9.sp, color = Ink3)
        }
    }
}

/* --------------------------- 公共部分 -------------------------- */

/** 平板 / 大屏统一处理系统栏 Insets：整行内容避开状态栏与导航栏 */
@Composable
private fun AdaptiveRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            content()
        }
    }
}

@Composable
private fun SectionBody(
    state: MindFlowState,
    page: Page,
    compact: Boolean,
    splitContent: Boolean = false,
    showInspectorToggle: Boolean = false,
    inspectorOpen: Boolean = false,
    onToggleInspector: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    when (state.section) {
        NavSection.Pages -> PageContentPane(
            page = page,
            viewMode = state.viewMode,
            onViewMode = { state.viewMode = it },
            selectedBlockId = state.selectedBlockId,
            onSelectBlock = { state.selectedBlockId = it },
            compact = compact,
            split = splitContent,
            showInspectorToggle = showInspectorToggle,
            inspectorOpen = inspectorOpen,
            onToggleInspector = onToggleInspector,
            debugTier = state.debugTier,
            onDebugTier = { state.debugTier = it },
            modifier = modifier,
        )
        NavSection.Ray -> RayPane(modifier = modifier)
        NavSection.KnowledgeBase -> KnowledgeBasePane(modifier = modifier)
    }
}
