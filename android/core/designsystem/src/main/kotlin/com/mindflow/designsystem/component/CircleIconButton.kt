package com.mindflow.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 圆形图标按钮。
 *
 * 对应 IMPROVEMENTS.md §1.4 的 `MindFlowCircleIconButton`，服务于 §2.2 顶栏
 * （列表页 `FileTree`、搜索、更多）与 §2.4 导图操作条：
 * - 视觉尺寸 [size] 默认 40dp，正圆、`surfaceSunken` 底、**无描边**；
 * - 触控热区固定为 `sizes.touchTarget`（48dp），视觉尺寸不变；
 * - 图标 20dp、颜色 `ink2`，由 [content] 内的 `BrandIcon` 决定。
 *
 * @param containerColor 容器底色，null 时取 `MindFlowTheme.colors.surfaceSunken`。
 * @param iconSize 内容约束尺寸，默认 20dp（`sizes.iconMd`）。
 * @param enabled 禁用时整体降到 45% 透明度且不响应点击（顶栏撤销 / 重做用）。
 */
@Composable
fun MindFlowCircleIconButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    containerColor: Color? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val touchTarget = MindFlowTheme.sizes.touchTarget
    val desc = contentDescription

    Box(
        modifier = modifier
            .size(touchTarget)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(
                if (desc != null) {
                    Modifier.semantics { this.contentDescription = desc }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(containerColor ?: colors.surfaceSunken)
                .then(if (enabled) Modifier else Modifier.alpha(0.45f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.size(iconSize),
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
        }
    }
}
