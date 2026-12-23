package com.mindflow.app.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 底部导航：Ray / 知识库 / 笔记。
 *
 * 对应 IMPROVEMENTS.md §2.1（配合 §1.2 的 `sizes.navIndicatorWidth/Height`）：
 * - 三项等宽 `weight(1f)` 横排，整项可点；
 * - 选中项：图标 22dp `accentDeep` + **`accentSoft` 40×28dp pill 底片**
 *   （`sizes.navIndicatorWidth` × `sizes.navIndicatorHeight`，圆角 14dp）；
 *   标签 10.5sp `accentDeep` + `FontWeight.Medium`；
 * - 未选中：图标 22dp `muted`，无底片；
 * - 底片与 tint 用 `animateColorAsState`（150ms），底片显隐用
 *   `animateFloatAsState` 控制 alpha；
 * - 保留顶部 1dp `divider` 分隔线与 `navigationBarsPadding()`：`surface` 背景
 *   延伸到系统手势区，内容列只占剩余高度，因此列表、导图、文档、Ray 与搜索页
 *   都不会被底栏遮挡。
 *
 * 设置入口不在这里，仍在顶栏齿轮。
 */
@Composable
fun MindFlowBottomBar(
    selected: ShellDestination,
    onSelect: (ShellDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
            .navigationBarsPadding(),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(MindFlowTheme.strokes.hairline)
                .background(colors.divider),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(MindFlowTheme.sizes.bottomBarHeight)
                .padding(horizontal = MindFlowTheme.spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomBarItem(
                label = "Ray",
                selected = selected == ShellDestination.Ray,
                onClick = { onSelect(ShellDestination.Ray) },
                iconRes = BrandIcons.AiChat,
            )
            BottomBarItem(
                label = "知识库",
                selected = selected == ShellDestination.KnowledgeBase,
                onClick = { onSelect(ShellDestination.KnowledgeBase) },
                iconRes = BrandIcons.KnowledgeBase,
            )
            BottomBarItem(
                label = "笔记",
                selected = selected == ShellDestination.Notes,
                onClick = { onSelect(ShellDestination.Notes) },
                iconRes = BrandIcons.Note,
            )
        }
    }
}

/**
 * 单个底栏项。选中态的 `accentSoft` 底片始终占位（`sizes.navIndicatorWidth` ×
 * `sizes.navIndicatorHeight`），只让 alpha 在 0/1 之间过渡，因此切换选中项时
 * 图标不会上下跳动。
 */
@Composable
private fun RowScope.BottomBarItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    iconRes: Int,
) {
    val colors = MindFlowTheme.colors
    val sizes = MindFlowTheme.sizes
    val animationSpec = tween<Color>(durationMillis = 150)

    val tint by animateColorAsState(
        targetValue = if (selected) colors.accentDeep else colors.muted,
        animationSpec = animationSpec,
        label = "bottomBarItemTint",
    )
    val indicatorColor by animateColorAsState(
        targetValue = colors.accentSoft,
        animationSpec = animationSpec,
        label = "bottomBarIndicatorColor",
    )
    val indicatorAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "bottomBarIndicatorAlpha",
    )

    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(RoundedCornerShape(MindFlowTheme.radii.md))
            .clickable(onClick = onClick)
            .padding(vertical = MindFlowTheme.spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .width(sizes.navIndicatorWidth)
                .height(sizes.navIndicatorHeight)
                .clip(RoundedCornerShape(14.dp))
                .background(indicatorColor.copy(alpha = indicatorAlpha)),
            contentAlignment = Alignment.Center,
        ) {
            BrandIcon(
                resId = iconRes,
                contentDescription = null,
                tint = tint,
                size = 22.dp,
            )
        }
        Spacer(Modifier.height(MindFlowTheme.spacing.xxs))
        Text(
            text = label,
            color = tint,
            style = MindFlowTheme.typography.navLabel,
            fontWeight = if (selected) FontWeight.Medium else null,
            maxLines = 1,
        )
    }
}
