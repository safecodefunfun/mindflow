package com.mindflow.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.mindflow.designsystem.theme.MindFlowTheme

/** §1.4：抽屉宽度占屏 78%。 */
private const val DrawerWidthFraction = 0.78f

/** §1.4：抽屉与遮罩的缓动时长 220ms。 */
private const val DrawerAnimMillis = 220

/**
 * 左侧滑入抽屉。
 *
 * 对应 IMPROVEMENTS.md §1.4 的 `MindFlowDrawer`，用于 §2.2 页面树抽屉与
 * §2.6 Ray 会话历史抽屉：
 * - 宽度为屏幕的 78%，底色 `background`，从左侧滑入；
 * - 遮罩 `scrimSoft`，点击遮罩触发 [onDismiss]；
 * - 进出场均为 220ms `FastOutSlowInEasing`（滑入 + 淡入）。
 *
 * 组件自身不处理返回键，调用方需要用 `BackHandler` 兜底。
 */
@Composable
fun MindFlowDrawer(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MindFlowTheme.colors

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val drawerWidth = maxWidth * DrawerWidthFraction

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = tween(DrawerAnimMillis)),
            exit = fadeOut(animationSpec = tween(DrawerAnimMillis)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.scrimSoft)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(
                animationSpec = tween(DrawerAnimMillis, easing = FastOutSlowInEasing),
                initialOffsetX = { -it },
            ),
            exit = slideOutHorizontally(
                animationSpec = tween(DrawerAnimMillis, easing = FastOutSlowInEasing),
                targetOffsetX = { -it },
            ),
        ) {
            Column(
                modifier = Modifier
                    .width(drawerWidth)
                    .fillMaxHeight()
                    .background(colors.background),
                content = content,
            )
        }
    }
}
