package com.mindflow.app.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.component.MindFlowCircleIconButton
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView

/**
 * 顶栏。
 *
 * 对应 IMPROVEMENTS.md §2.2（配合 §1.3 的 `titleLg` 与 §1.4 的
 * `MindFlowCircleIconButton`）：
 * - 高度 `sizes.topBarHeight`（64dp），底部 1dp `divider`；
 * - 左侧：列表页（[page] 为 null）显示品牌字形 `BrandAssets.MarkGlyph`（16dp）；
 *   导图 / 文档页改为圆形返回按钮，点击触发 [onBack]；
 * - 标题 `typography.titleLg`（18sp SemiBold `ink`），单行省略，占满剩余宽度；
 * - 右侧：搜索、设置、更多（`+` 收进「更多」菜单）三个 40dp 圆形按钮，
 *   底色 `surfaceSunken`、图标 20dp `ink2`；
 * - 「导图 / 文档」分段切换本轮仍保留在顶栏，但改为紧凑样式（28dp 高、
 *   11sp 文字、`surfaceSunken` 容器底），避免挤压标题。
 *
 * @param onBack 导图 / 文档页返回上一页（列表）的回调，默认空实现。
 * @param reading 当前是否为阅读视图（文档页），驱动「阅读视图」按钮的选中态。
 * @param onToggleReading 切换阅读 / 编辑视图的回调（文档页）。
 * @param showReadingToggle 是否显示「阅读视图」按钮：只在文档页显示，
 *                          导图页不显示（Obsidian 把它放在顶栏右上角常驻，
 *                          对应差距分析文档的 G4 / P1-1）。
 */
@Composable
fun MindFlowTopBar(
    page: Page?,
    listTitle: String,
    onSwitchView: (PageView) -> Unit,
    onCreatePage: (PageView) -> Unit,
    onCreateFolder: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    reading: Boolean = true,
    onToggleReading: () -> Unit = {},
    showReadingToggle: Boolean = false,
) {
    val colors = MindFlowTheme.colors
    val sizes = MindFlowTheme.sizes
    val spacing = MindFlowTheme.spacing

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(sizes.topBarHeight)
                .padding(horizontal = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            TopBarLeading(page = page, onBack = onBack)

            Text(
                text = page?.title?.ifBlank { "未命名页面" } ?: listTitle,
                color = colors.ink,
                style = MindFlowTheme.typography.titleLg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            if (page != null) {
                // 导图 / 文档页：撤销 / 重做是高频操作，直接露出；
                // 搜索与设置收进「更多」，避免 18sp 标题被挤成省略号。
                // 「导图 / 文档」切换已移到标签栏右侧（见 MindFlowApp），给标题让出宽度。
                if (showReadingToggle) {
                    // G4：阅读视图切换（Obsidian 顶栏右上角「书」图标）。
                    // 视觉与 DocumentPreview 内部的阅读 / 编辑按钮同一套：
                    // 选中态 accentSoft 底 + accentDeep 图标，未选中 surfaceSunken + ink2。
                    // 注意：DocumentPreview 的 reading 目前是自己的本地状态，
                    // PageWorkspace 尚未暴露 reading 参数，本按钮先只切换界面层状态。
                    TopBarAction(
                        onClick = onToggleReading,
                        description = if (reading) "切换到编辑视图" else "切换到阅读视图",
                        containerColor = if (reading) colors.accentSoft else colors.surfaceSunken,
                    ) {
                        BrandIcon(
                            BrandIcons.Reading,
                            null,
                            tint = if (reading) colors.accentDeep else colors.ink2,
                            size = sizes.iconMd,
                        )
                    }
                }
                TopBarAction(
                    onClick = onUndo,
                    description = "撤销",
                    enabled = canUndo,
                ) {
                    BrandIcon(
                        BrandIcons.Undo,
                        null,
                        tint = if (canUndo) colors.ink2 else colors.faint,
                        size = sizes.iconMd,
                    )
                }
                TopBarAction(
                    onClick = onRedo,
                    description = "重做",
                    enabled = canRedo,
                ) {
                    BrandIcon(
                        BrandIcons.Redo,
                        null,
                        tint = if (canRedo) colors.ink2 else colors.faint,
                        size = sizes.iconMd,
                    )
                }
            } else {
                TopBarAction(onClick = onSearch, description = "搜索") {
                    BrandIcon(BrandIcons.Search, null, tint = colors.ink2, size = sizes.iconMd)
                }
                TopBarAction(onClick = onSettings, description = "设置") {
                    BrandIcon(BrandIcons.Settings, null, tint = colors.ink2, size = sizes.iconMd)
                }
            }

            MoreMenu(
                showSearchAndSettings = page != null,
                onCreatePage = onCreatePage,
                onCreateFolder = onCreateFolder,
                onSearch = onSearch,
                onSettings = onSettings,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(MindFlowTheme.strokes.hairline)
                .background(colors.divider),
        )
    }
}

/**
 * 顶栏左侧：列表页是品牌字形（不可点，仅作识别），导图 / 文档页是返回按钮。
 *
 * 返回图标用 `BrandIcons.Chevron` 旋转 180°（品牌图标集里没有独立的 arrow-left）。
 */
@Composable
private fun TopBarLeading(page: Page?, onBack: () -> Unit) {
    if (page == null) {
        BrandImage(
            resId = BrandAssets.MarkGlyph,
            contentDescription = null,
            size = MindFlowTheme.sizes.iconXs,
        )
    } else {
        MindFlowCircleIconButton(
            onClick = onBack,
            contentDescription = "返回",
            iconSize = MindFlowTheme.sizes.iconMd,
        ) {
            BrandIcon(
                resId = BrandIcons.Chevron,
                contentDescription = null,
                tint = MindFlowTheme.colors.ink2,
                size = MindFlowTheme.sizes.iconMd,
                modifier = Modifier.rotate(180f),
            )
        }
    }
}

/**
 * 「导图 / 文档」视图切换。
 *
 * 对应 IMPROVEMENTS.md §2.2：从顶栏移到标签栏右侧，避免 18sp 标题被挤压。
 * 分段容器形态保留「同一页面两种视图」的语义：28dp 高、11sp 文字、
 * `surfaceSunken` 容器底；选中项 `accentSoft` 底 + `accentDeep` 文字，
 * 未选中 `muted`；tint 与底色 150ms 过渡。
 */
@Composable
fun MindFlowViewSwitch(
    selected: PageView,
    onSelect: (PageView) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.md)
    val options = listOf(
        PageView.Map to "导图",
        PageView.Document to "文档",
    )
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(shape)
            .background(colors.surfaceSunken)
            .border(MindFlowTheme.strokes.hairline, colors.border, shape)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (view, label) ->
            val active = view == selected
            val contentColor by animateColorAsState(
                targetValue = if (active) colors.accentDeep else colors.muted,
                animationSpec = tween(durationMillis = 150),
                label = "topBarSegmentContent",
            )
            val containerColor by animateColorAsState(
                targetValue = if (active) colors.accentSoft else Color.Transparent,
                animationSpec = tween(durationMillis = 150),
                label = "topBarSegmentContainer",
            )
            Box(
                modifier = Modifier
                    .height(24.dp)
                    .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                    .background(containerColor)
                    .clickable { onSelect(view) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = contentColor,
                    fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 「更多」入口：新建页面 / 新建文件夹，导图 / 文档页再把搜索与设置收进来。
 *
 * 对应 IMPROVEMENTS.md §2.2：顶栏右侧最多两个圆形按钮，其余收进菜单，
 * 保证 18sp 标题有足够的显示宽度。
 */
@Composable
private fun MoreMenu(
    showSearchAndSettings: Boolean,
    onCreatePage: (PageView) -> Unit,
    onCreateFolder: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        TopBarAction(onClick = { expanded = true }, description = "更多") {
            BrandIcon(BrandIcons.More, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconMd)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 200.dp)
                .background(colors.raised),
        ) {
            if (showSearchAndSettings) {
                DropdownMenuItem(
                    text = { Text("搜索", color = colors.ink, style = MindFlowTheme.typography.control) },
                    leadingIcon = {
                        BrandIcon(BrandIcons.Search, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
                    },
                    onClick = {
                        expanded = false
                        onSearch()
                    },
                )
                DropdownMenuItem(
                    text = { Text("设置", color = colors.ink, style = MindFlowTheme.typography.control) },
                    leadingIcon = {
                        BrandIcon(BrandIcons.Settings, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
                    },
                    onClick = {
                        expanded = false
                        onSettings()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("新建导图页面", color = colors.ink, style = MindFlowTheme.typography.control) },
                leadingIcon = {
                    BrandIcon(BrandIcons.Mindmap, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
                },
                onClick = {
                    expanded = false
                    onCreatePage(PageView.Map)
                },
            )
            DropdownMenuItem(
                text = { Text("新建文档页面", color = colors.ink, style = MindFlowTheme.typography.control) },
                leadingIcon = {
                    BrandIcon(BrandIcons.Markdown, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
                },
                onClick = {
                    expanded = false
                    onCreatePage(PageView.Document)
                },
            )
            DropdownMenuItem(
                text = { Text("新建文件夹", color = colors.ink, style = MindFlowTheme.typography.control) },
                leadingIcon = {
                    BrandIcon(BrandIcons.Folder, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
                },
                onClick = {
                    expanded = false
                    onCreateFolder()
                },
            )
        }
    }
}

/** 顶栏圆形图标按钮：40dp 圆、`surfaceSunken` 底、图标 20dp `ink2`（§1.4）。 */
@Composable
private fun TopBarAction(
    onClick: () -> Unit,
    description: String,
    enabled: Boolean = true,
    containerColor: Color? = null,
    content: @Composable () -> Unit,
) {
    MindFlowCircleIconButton(
        onClick = onClick,
        contentDescription = description,
        iconSize = MindFlowTheme.sizes.iconMd,
        enabled = enabled,
        containerColor = containerColor,
    ) {
        content()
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
