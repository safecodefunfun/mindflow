package com.mindflow.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.designsystem.theme.MindFlowTheme

data class SegmentOption<T>(val value: T, val label: String)

/**
 * 分段切换。对应 PC 端 `.view-switch`：
 * 中性底 + 1px 描边 + 选中项白色浮起；不把选中项做成品牌绿，
 * 绿色只留给品牌标记与 Ray。
 *
 * 与 PC 的差异：PC 高度 22–28px，Android 触控目标提高，
 * 默认 32dp 高，可通过 [height] / [contentPadding] 调整。
 */
@Composable
fun <T> MindFlowSegmentedControl(
    options: List<SegmentOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    equalWidth: Boolean = false,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    val shape = RoundedCornerShape(radii.md)

    Row(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(colors.surface2)
            .border(BorderStroke(MindFlowTheme.strokes.hairline, colors.border), shape)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val active = option.value == selected
            Box(
                modifier = Modifier
                    .then(
                        if (equalWidth) {
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        } else {
                            Modifier
                        },
                    )
                    .height(height - 4.dp)
                    .clip(RoundedCornerShape(radii.sm))
                    .then(
                        if (active) {
                            Modifier
                                .shadow(1.dp, RoundedCornerShape(radii.sm))
                                .background(colors.raised)
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelect(option.value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.label,
                    color = if (active) colors.ink else colors.muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }
        }
    }
}
