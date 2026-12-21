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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.designsystem.theme.MindFlowTheme

data class SegmentOption<T>(val value: T, val label: String)

/**
 * 分段切换。容器保持中性底 + 1px 描边，选中项用 `mf_accent_soft` 底片 +
 * `mf_accent_deep` 文字：绿色只出现在选中态，不铺满整条控件。
 *
 * 与 PC 的差异：PC 高度 22–28px，Android 触控目标提高，
 * 默认 32dp 高，可通过 [height] 调整。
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
                            Modifier.background(colors.accentSoft)
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelect(option.value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.label,
                    color = if (active) colors.accentDeep else colors.muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }
        }
    }
}
