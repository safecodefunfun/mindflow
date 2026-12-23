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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.theme.MindFlowTheme

/** §1.4：文字 chip 行高 40dp。 */
private val TextChipRowHeight: Dp = 40.dp

/**
 * 纯文字筛选 chip 行。
 *
 * 对应 IMPROVEMENTS.md §1.4 的 `MindFlowTextChipRow`，用于 §2.3 列表排序、
 * §2.7 知识库类型筛选（全部 / 文本 / 文档 / 图片 / 网页）：
 * - 行高 40dp，文字 15sp（`brand`），**无容器、无描边**；
 * - 选中项 `accentDeep` + SemiBold，未选中项 `muted` + Normal；
 * - 可横向滚动。
 *
 * @param options `value to label` 列表，顺序即展示顺序。
 */
@Composable
fun <T> MindFlowTextChipRow(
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
            .height(TextChipRowHeight)
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            Box(
                modifier = Modifier
                    .height(TextChipRowHeight)
                    .clickable(role = Role.Tab, onClick = { onSelect(value) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MindFlowTheme.typography.brand.copy(
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (active) colors.accentDeep else colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = spacing.lg),
                )
            }
        }
    }
}
