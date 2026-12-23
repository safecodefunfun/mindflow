package com.mindflow.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme

/** §1.4：输入区最小高 96dp（无对应尺寸令牌，集中在此声明）。 */
private val ComposerMinHeight: Dp = 96.dp

/** §1.4：底部工具行高 40dp。 */
private val ComposerToolRowHeight: Dp = 40.dp

/** §1.4：发送按钮直径 36dp。 */
private val ComposerSendSize: Dp = 36.dp

/**
 * 大圆角输入区。
 *
 * 对应 IMPROVEMENTS.md §1.4 的 `MindFlowComposer`，用于 §2.6 Ray 输入区
 * （`RayComposer`）：
 * - 圆角 `radii.inputWell`（24dp）、底色 `surfaceSunken`、1dp `surfaceSunkenBorder` 描边；
 * - 最小高 96dp，底部 40dp 工具行；
 * - 发送按钮 36dp 圆形，`accentDeep` 底 + `onAccent` 图标，禁用时降级为
 *   `surface3` / `faint`；
 * - 占位文字 14sp（`bodyLg`）/ `faint`，输入文字 14sp / `ink`。
 *
 * @param leading 工具行左侧插槽（如附件、范围选择器）。
 * @param trailing 工具行右侧、发送按钮之前的插槽。
 */
@Composable
fun MindFlowComposer(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    sendEnabled: Boolean = true,
    leading: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = MindFlowTheme.colors
    val spacing = MindFlowTheme.spacing
    val shape = RoundedCornerShape(MindFlowTheme.radii.inputWell)

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = ComposerMinHeight)
            .clip(shape)
            .background(colors.surfaceSunken)
            .border(BorderStroke(MindFlowTheme.strokes.hairline, colors.surfaceSunkenBorder), shape)
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        // 输入区在滚动容器里高度无界，用 SpaceBetween 把工具行压到 96dp 底边，
        // 避免 weight 在无界高度下退化为 0。
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            textStyle = MindFlowTheme.typography.bodyLg.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.accentDeep),
            decorationBox = { innerTextField ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MindFlowTheme.typography.bodyLg,
                            color = colors.faint,
                        )
                    }
                    innerTextField()
                }
            },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ComposerToolRowHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            leading?.invoke(this)
            Spacer(Modifier.weight(1f))
            trailing?.invoke(this)
            Box(
                modifier = Modifier
                    .size(ComposerSendSize)
                    .clip(CircleShape)
                    .background(if (sendEnabled) colors.accentDeep else colors.surface3)
                    .clickable(
                        enabled = sendEnabled,
                        role = Role.Button,
                        onClick = onSend,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                BrandIcon(
                    resId = BrandIcons.Send,
                    contentDescription = "发送",
                    tint = if (sendEnabled) colors.onAccent else colors.faint,
                    size = MindFlowTheme.sizes.iconSm,
                )
            }
        }
    }
}
