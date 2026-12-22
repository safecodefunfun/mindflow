package com.mindflow.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 主按钮（每屏最多一个）。按 Android 令牌 1.1.0 使用 `mf_accent_deep`
 * 作为容器色、`mf_on_accent` 作为文字色，不使用亮绿做大面积背景。
 * PC 高度 28px，Android 提高触控高度到 36dp。
 */
@Composable
fun MindFlowPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = MindFlowTheme.colors
    Button(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        enabled = enabled,
        shape = RoundedCornerShape(MindFlowTheme.radii.pill),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.accentDeep,
            contentColor = colors.onAccent,
            disabledContainerColor = colors.surface3,
            disabledContentColor = colors.faint,
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            leading?.invoke()
            Text(text = text, fontSize = 12.sp)
        }
    }
}

/**
 * 次按钮。对应 PC 端 `.ghost-btn`：白底细描边、墨色文字。
 * [danger] 为真时用危险色描边与文字（如「退出登录」）。
 */
@Composable
fun MindFlowGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = MindFlowTheme.colors
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        enabled = enabled,
        shape = RoundedCornerShape(MindFlowTheme.radii.md),
        border = BorderStroke(1.dp, if (danger) colors.danger.copy(alpha = 0.35f) else colors.border),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = colors.surface,
            contentColor = if (danger) colors.danger else colors.ink2,
            disabledContainerColor = colors.surface2,
            disabledContentColor = colors.faint,
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            leading?.invoke()
            Text(text = text, fontSize = 12.sp)
        }
    }
}
