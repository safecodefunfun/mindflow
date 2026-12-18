package com.mindflow.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowGhostButton
import com.mindflow.designsystem.component.MindFlowPrimaryButton
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView

/**
 * 笔记一级入口的空状态。对齐 PC 端「没有打开的页面」空状态：
 * Ray 空状态插画 + 标题 + 说明 + 两个创建入口。
 */
@Composable
fun EmptyPagesScreen(
    pages: List<Page>,
    onCreatePage: (PageView) -> Unit,
    onOpenPage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 460.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandImage(
                resId = BrandAssets.RayEmpty,
                contentDescription = null,
                size = null,
                modifier = Modifier.width(200.dp),
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = "没有打开的页面",
                color = colors.ink,
                style = MindFlowTheme.typography.emptyTitle,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "从最近打开选择一个页面，或新建导图页面 / 文档页面开始。" +
                    "页面会自动保存在本机，重启后可以继续编辑。",
                color = colors.muted,
                style = MindFlowTheme.typography.body.copy(lineHeight = 21.sp),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            Column(
                modifier = Modifier.widthIn(max = 240.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MindFlowPrimaryButton(
                    text = "新建导图页面",
                    onClick = { onCreatePage(PageView.Map) },
                    modifier = Modifier.fillMaxWidth(),
                    leading = {
                        BrandIcon(
                            resId = BrandIcons.Mindmap,
                            contentDescription = null,
                            tint = colors.onAccent,
                            size = 18.dp,
                        )
                    },
                )
                MindFlowGhostButton(
                    text = "新建文档页面",
                    onClick = { onCreatePage(PageView.Document) },
                    modifier = Modifier.fillMaxWidth(),
                    leading = {
                        BrandIcon(
                            resId = BrandIcons.Markdown,
                            contentDescription = null,
                            tint = colors.ink2,
                            size = 18.dp,
                        )
                    },
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "页面、块与最近打开会自动保存到应用私有目录。",
                color = colors.faint,
                style = MindFlowTheme.typography.micro,
                textAlign = TextAlign.Center,
            )

            if (pages.isNotEmpty()) {
                Spacer(Modifier.height(24.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.divider),
                )
                Spacer(Modifier.height(14.dp))
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = "最近打开",
                        color = colors.faint,
                        style = MindFlowTheme.typography.micro.copy(letterSpacing = 1.sp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        pages.sortedByDescending { it.lastOpenedAt ?: it.updatedAt }
                            .take(8)
                            .forEach { page ->
                                RecentPageChip(page = page, onClick = { onOpenPage(page.id) })
                            }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentPageChip(page: Page, onClick: () -> Unit) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.sm)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrandIcon(
            resId = if (page.view == PageView.Map) BrandIcons.Mindmap else BrandIcons.Markdown,
            contentDescription = null,
            tint = colors.ink3,
            size = 16.dp,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = page.title.ifBlank { "未命名页面" },
            color = colors.ink3,
            style = MindFlowTheme.typography.control,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
