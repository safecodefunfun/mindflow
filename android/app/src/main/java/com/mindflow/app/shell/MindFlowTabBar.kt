package com.mindflow.app.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView

/**
 * 标签栏。PC 端支持多标签 / 分屏；阶段一先保留单标签外壳，
 * 视觉与 PC 的 `.tabbar` 对齐（26px 标签高、surface3 选中底）。
 */
@Composable
fun MindFlowTabBar(
    page: Page,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(MindFlowTheme.sizes.tabBarHeight)
            .background(colors.surface)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .height(28.dp)
                .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                .background(colors.surface3)
                .padding(start = 8.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BrandIcon(
                resId = if (page.view == PageView.Map) BrandIcons.Mindmap else BrandIcons.Markdown,
                contentDescription = null,
                tint = colors.ink2,
                size = 16.dp,
            )
            Text(
                text = page.title.ifBlank { "未命名页面" },
                color = colors.ink,
                style = MindFlowTheme.typography.control,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(MindFlowTheme.radii.xs))
                    .clickable(onClickLabel = "关闭标签页", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                BrandIcon(
                    resId = BrandIcons.Close,
                    contentDescription = null,
                    tint = colors.muted,
                    size = 12.dp,
                )
            }
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(colors.divider),
    )
}
