package com.mindflow.app.shell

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 底部导航：Ray / 知识库 / 笔记。
 *
 * 外观对齐移动端参考图：浅色 `surface` 底（深色主题为深色 `surface`），
 * 顶部 1dp 分隔线；三项等宽横排，每项图标在上（24dp）、标签在下（10.5sp），
 * 间距紧凑。选中项用品牌绿 `accentDeep`（图标 + 标签），未选中用 `muted`。
 *
 * 导航栏自身处理 `navigationBarsPadding()`：`surface` 背景延伸到系统手势区，
 * 内容列只占剩余高度，因此列表、导图、文档、Ray 与搜索页都不会被底栏遮挡。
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
                .height(1.dp)
                .background(colors.divider),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(MindFlowTheme.sizes.bottomBarHeight)
                .padding(horizontal = 8.dp),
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

@Composable
private fun RowScope.BottomBarItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    iconRes: Int,
) {
    val colors = MindFlowTheme.colors
    val tint = if (selected) colors.accentDeep else colors.muted
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(RoundedCornerShape(MindFlowTheme.radii.md))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BrandIcon(
            resId = iconRes,
            contentDescription = null,
            tint = tint,
            size = 24.dp,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = tint,
            style = MindFlowTheme.typography.navLabel,
            maxLines = 1,
        )
    }
}
