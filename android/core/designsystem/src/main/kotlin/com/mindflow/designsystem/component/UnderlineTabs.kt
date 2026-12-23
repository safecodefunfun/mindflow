package com.mindflow.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.theme.MindFlowTheme

/** §1.4：下划线页签行高 44dp。 */
private val UnderlineTabsHeight: Dp = 44.dp

/** §1.4：选中下划线粗细 3dp。 */
private val UnderlineThickness: Dp = 3.dp

/**
 * 下划线页签。
 *
 * 对应 IMPROVEMENTS.md §1.4 的 `MindFlowUnderlineTabs`，用于 §2.5 文档页
 * 「阅读 / 编辑」切换等场景：
 * - 行高 44dp，文字 14sp（`bodyLg`），可横向滚动；
 * - 选中项 `ink` + SemiBold，底部 3dp 圆角下划线用 `accentDeep`；
 * - 未选中项 `muted` + Normal，无下划线。
 *
 * @param options `value to label` 列表，顺序即展示顺序。
 */
@Composable
fun <T> MindFlowUnderlineTabs(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val spacing = MindFlowTheme.spacing

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(UnderlineTabsHeight)
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            Box(
                modifier = Modifier
                    .height(UnderlineTabsHeight)
                    .clickable(role = Role.Tab, onClick = { onSelect(value) })
                    .drawBehind {
                        if (!active) return@drawBehind
                        val thickness = UnderlineThickness.toPx()
                        drawRoundRect(
                            color = colors.accentDeep,
                            topLeft = Offset(0f, size.height - thickness),
                            size = Size(size.width, thickness),
                            cornerRadius = CornerRadius(thickness / 2f, thickness / 2f),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MindFlowTheme.typography.bodyLg,
                    color = if (active) colors.ink else colors.muted,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = spacing.xl),
                )
            }
        }
    }
}
