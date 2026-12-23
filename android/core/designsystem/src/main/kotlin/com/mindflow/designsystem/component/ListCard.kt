package com.mindflow.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 列表卡片容器。
 *
 * 对应 IMPROVEMENTS.md §1.4 的 `MindFlowListCard`，用于 §2.9 搜索结果卡片
 * （`SearchResultCard`）等「浮起表面 + 细描边」的列表项：
 * - 圆角 `radii.xl`（12dp）、底色 `raised`、1dp `border` 描边；
 * - 内边距 `spacing.lg`（12dp）；
 * - 卡片间距与 16dp 页边距由调用方负责（§1.4 的「卡片间距 8dp」）。
 *
 * @param onClick 为 null 时卡片不可点击（纯展示）。
 */
@Composable
fun MindFlowListCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MindFlowTheme.colors
    val spacing = MindFlowTheme.spacing
    val shape = RoundedCornerShape(MindFlowTheme.radii.xl)

    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.raised)
            .border(BorderStroke(MindFlowTheme.strokes.hairline, colors.border), shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(spacing.lg),
        content = content,
    )
}
