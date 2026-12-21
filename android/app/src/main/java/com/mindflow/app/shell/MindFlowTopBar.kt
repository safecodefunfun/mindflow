package com.mindflow.app.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowSegmentedControl
import com.mindflow.designsystem.component.SegmentOption
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView

/**
 * 顶栏。对齐 PC 端 `.topbar`：
 * 品牌字形 + 页面名 + 视图切换 + 右侧操作。
 *
 * Android 窄屏取舍：
 * - 只保留「导图 / 文档」分段切换和设置；
 * - 新建入口收进 `+` 菜单，避免顶栏放不下；
 * - 点击热区按触控放大到 40dp，视觉尺寸仍按 PC 比例。
 */
@Composable
fun MindFlowTopBar(
    page: Page?,
    listTitle: String,
    onSwitchView: (PageView) -> Unit,
    onCreatePage: (PageView) -> Unit,
    onCreateFolder: () -> Unit,
    onSearch: () -> Unit,
    onProfile: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(MindFlowTheme.sizes.topBarHeight)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BrandImage(
                resId = BrandAssets.MarkGlyph,
                contentDescription = null,
                size = 16.dp,
            )
            Text(
                text = page?.title?.ifBlank { "未命名页面" } ?: listTitle,
                color = colors.ink,
                style = MindFlowTheme.typography.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            if (page != null) {
                MindFlowSegmentedControl(
                    options = listOf(
                        SegmentOption(PageView.Map, "导图"),
                        SegmentOption(PageView.Document, "文档"),
                    ),
                    selected = page.view,
                    onSelect = onSwitchView,
                )
            }

            NewPageMenu(onCreatePage = onCreatePage, onCreateFolder = onCreateFolder)
            IconTap(onClick = onSearch, description = "搜索") {
                BrandIcon(
                    resId = BrandIcons.Search,
                    contentDescription = null,
                    tint = colors.ink2,
                    size = 18.dp,
                )
            }
            IconTap(onClick = onProfile, description = "我的") {
                Text(
                    text = "👤",
                    color = colors.ink2,
                    style = MindFlowTheme.typography.control,
                )
            }
            IconTap(onClick = onSettings, description = "设置") {
                BrandIcon(
                    resId = BrandIcons.Settings,
                    contentDescription = null,
                    tint = colors.ink2,
                    size = 18.dp,
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.divider),
        )
    }
}

@Composable
private fun NewPageMenu(
    onCreatePage: (PageView) -> Unit,
    onCreateFolder: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconTap(onClick = { expanded = true }, description = "新建页面") {
            BrandIcon(
                resId = BrandIcons.Plus,
                contentDescription = null,
                tint = colors.ink2,
                size = 18.dp,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 180.dp)
                .background(colors.raised),
        ) {
            DropdownMenuItem(
                text = { Text("新建导图页面", color = colors.ink, style = MindFlowTheme.typography.control) },
                leadingIcon = {
                    BrandIcon(BrandIcons.Mindmap, null, tint = colors.ink2, size = 18.dp)
                },
                onClick = {
                    expanded = false
                    onCreatePage(PageView.Map)
                },
            )
            DropdownMenuItem(
                text = { Text("新建文档页面", color = colors.ink, style = MindFlowTheme.typography.control) },
                leadingIcon = {
                    BrandIcon(BrandIcons.Markdown, null, tint = colors.ink2, size = 18.dp)
                },
                onClick = {
                    expanded = false
                    onCreatePage(PageView.Document)
                },
            )
            DropdownMenuItem(
                text = { Text("新建文件夹", color = colors.ink, style = MindFlowTheme.typography.control) },
                leadingIcon = {
                    BrandIcon(BrandIcons.Folder, null, tint = colors.ink2, size = 18.dp)
                },
                onClick = {
                    expanded = false
                    onCreateFolder()
                },
            )
        }
    }
}

/** 40dp 的方形点击热区，PC 顶栏图标按钮为 28–32px。 */
@Composable
fun IconTap(
    onClick: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(MindFlowTheme.radii.md))
            .clickable(onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
