package com.mindflow.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.theme.MindFlowTheme

/** §1.4：快捷 chip 高度 40dp。 */
private val QuickChipHeight: Dp = 40.dp

/**
 * 快捷 chip（空状态 / 问候语下的建议入口）。
 *
 * 对应 IMPROVEMENTS.md §1.4 的 `MindFlowQuickChip`，用于 §2.3 空状态
 * （`LibraryEmptyState` 的 2 个 chip）与 §2.6 Ray 问候语下的 3 个 chip：
 * - 高 40dp、圆角 `radii.lg`（10dp）、1dp `border`、**透明底**；
 * - 可选 18dp 图标（`sizes.iconSm`）+ 14sp 文字（`bodyLg`），文字 `ink2`。
 *
 * @param iconRes 图标资源，null 时只显示文字。
 */
@Composable
fun MindFlowQuickChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int? = null,
) {
    val colors = MindFlowTheme.colors
    val sizes = MindFlowTheme.sizes
    val spacing = MindFlowTheme.spacing
    val shape = RoundedCornerShape(MindFlowTheme.radii.lg)

    Row(
        modifier = modifier
            .height(QuickChipHeight)
            .clip(shape)
            .border(BorderStroke(MindFlowTheme.strokes.hairline, colors.border), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (iconRes != null) {
            BrandIcon(
                resId = iconRes,
                contentDescription = null,
                tint = colors.ink2,
                size = sizes.iconSm,
            )
            Spacer(Modifier.width(spacing.sm))
        }
        Text(
            text = text,
            style = MindFlowTheme.typography.bodyLg,
            color = colors.ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
