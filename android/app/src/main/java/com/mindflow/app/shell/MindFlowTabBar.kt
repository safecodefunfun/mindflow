package com.mindflow.app.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView

/**
 * 多标签栏。对齐 PC 的 `TabBar`：
 * 标签顺序即打开顺序，点击切换，关闭后激活相邻标签。
 * PC 还支持前进 / 后退与分屏，本阶段只做多标签。
 */
@Composable
fun MindFlowTabBar(
    tabs: List<Page>,
    activeId: String?,
    onActivate: (String) -> Unit,
    onClose: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(MindFlowTheme.sizes.tabBarHeight)
            .background(colors.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEach { page ->
            val active = page.id == activeId
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .widthIn(max = 190.dp)
                    .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                    .background(if (active) colors.surface3 else Color.Transparent)
                    .clickable(onClickLabel = "切换到 ${page.title.ifBlank { "未命名页面" }}") {
                        onActivate(page.id)
                    }
                    .padding(start = 8.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BrandIcon(
                    resId = if (page.view == PageView.Map) BrandIcons.Mindmap else BrandIcons.Markdown,
                    contentDescription = null,
                    tint = if (active) colors.ink2 else colors.muted,
                    size = 16.dp,
                )
                Text(
                    text = page.title.ifBlank { "未命名页面" },
                    color = if (active) colors.ink else colors.ink3,
                    style = MindFlowTheme.typography.control,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 140.dp),
                )
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(MindFlowTheme.radii.xs))
                        .clickable(onClickLabel = "关闭标签页") { onClose(page.id) },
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
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(colors.divider),
    )
}
