@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.mindflow.app.ui.panes

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewSidebar
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.data.DemoData
import com.mindflow.app.data.Page
import com.mindflow.app.data.PageView
import com.mindflow.app.ui.components.BreakpointMenu
import com.mindflow.app.ui.map.MindMapBoard
import com.mindflow.app.ui.theme.Accent
import com.mindflow.app.ui.theme.AccentDeep
import com.mindflow.app.ui.theme.AccentSoft
import com.mindflow.app.ui.theme.Border
import com.mindflow.app.ui.theme.Divider
import com.mindflow.app.ui.theme.DocBlue
import com.mindflow.app.ui.theme.DocBlueSoft
import com.mindflow.app.ui.theme.Ink
import com.mindflow.app.ui.theme.Ink2
import com.mindflow.app.ui.theme.Ink3
import com.mindflow.app.ui.theme.MapPurple
import com.mindflow.app.ui.theme.MapPurpleSoft
import com.mindflow.app.ui.theme.Surface
import com.mindflow.app.ui.theme.Surface3

/**
 * 页面内容面板：页面标题 + 导图 / 文档切换 + 视图本体 + 状态栏。
 * split = true（Large 断点）时导图与文档并排展示。
 */
@Composable
fun PageContentPane(
    page: Page,
    viewMode: PageView,
    onViewMode: (PageView) -> Unit,
    selectedBlockId: String?,
    onSelectBlock: (String?) -> Unit,
    compact: Boolean,
    split: Boolean,
    showInspectorToggle: Boolean = false,
    inspectorOpen: Boolean = false,
    onToggleInspector: () -> Unit = {},
    debugTier: String?,
    onDebugTier: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var debugMenuOpen by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxSize().background(Surface)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (compact) 16.dp else 24.dp, end = 10.dp, top = if (compact) 10.dp else 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = page.folder,
                    fontSize = 11.sp,
                    color = Ink3,
                )
                Text(" / ", fontSize = 11.sp, color = Ink3)
                Text(page.updated, fontSize = 11.sp, color = Ink3)
                Spacer(Modifier.weight(1f))
                if (split) {
                    Pill(text = "Large 断点 · 导图 + 文档并排", color = AccentDeep, background = AccentSoft)
                    Spacer(Modifier.width(6.dp))
                }
                if (showInspectorToggle) {
                    IconButton(onClick = onToggleInspector, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (inspectorOpen) {
                                Icons.Filled.ViewSidebar
                            } else {
                                Icons.Outlined.ViewSidebar
                            },
                            contentDescription = "属性面板",
                            tint = if (inspectorOpen) Accent else Ink3,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                IconButton(onClick = { debugMenuOpen = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.Tune, contentDescription = "布局调试", tint = Ink3, modifier = Modifier.size(17.dp))
                }
                Box {
                    BreakpointMenu(
                        expanded = debugMenuOpen,
                        current = debugTier,
                        onDismiss = { debugMenuOpen = false },
                        onSelect = { onDebugTier(it); debugMenuOpen = false },
                    )
                }
                IconButton(onClick = {}, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "更多", tint = Ink3, modifier = Modifier.size(18.dp))
                }
            }
            Text(
                text = page.title,
                style = if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge,
                color = Ink,
                modifier = Modifier.padding(top = 2.dp),
            )
            Row(
                modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!split) {
                    SingleChoiceSegmentedButtonRow {
                        PageView.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = viewMode == mode,
                                onClick = { onViewMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index, PageView.entries.size),
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = AccentSoft,
                                    activeContentColor = AccentDeep,
                                    activeBorderColor = Accent.copy(alpha = 0.4f),
                                    inactiveContainerColor = Surface,
                                    inactiveContentColor = Ink3,
                                    inactiveBorderColor = Border,
                                ),
                                icon = {
                                    Icon(
                                        imageVector = if (mode == PageView.Map) Icons.Outlined.AccountTree else Icons.Outlined.Article,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                },
                            ) {
                                Text(mode.label, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill("导图", MapPurple, MapPurpleSoft, Icons.Outlined.AccountTree)
                        Pill("文档", DocBlue, DocBlueSoft, Icons.Outlined.Article)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("↩ ${page.inboundLinks} 入链", Ink2, Surface3)
                    Pill("${page.blocks.size} 块", Ink2, Surface3)
                }
            }
        }
        HorizontalDivider(color = Divider)

        if (split) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                MindMapBoard(
                    page = page,
                    selectedBlockId = selectedBlockId,
                    onSelectBlock = onSelectBlock,
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.VerticalDivider(color = Divider)
                DocumentPane(
                    page = page,
                    compact = false,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            when (viewMode) {
                PageView.Map -> MindMapBoard(
                    page = page,
                    selectedBlockId = selectedBlockId,
                    onSelectBlock = onSelectBlock,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                PageView.Document -> DocumentPane(
                    page = page,
                    compact = compact,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }

        // 手机端不绘制应用状态栏，只保留系统状态栏；平板/大屏保留底部信息条
        if (!compact) {
            StatusBar(page = page)
        }
    }
}

@Composable
fun Pill(
    text: String,
    color: androidx.compose.ui.graphics.Color,
    background: androidx.compose.ui.graphics.Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Row(
        modifier = Modifier
            .background(background, RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, fontSize = 10.sp, color = color)
    }
}

/** 文档视图占位：格式工具条 + 窄列排版 + 字数 */
@Composable
fun DocumentPane(page: Page, compact: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize().background(Surface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                Icons.Outlined.FormatBold to "加粗",
                Icons.Outlined.FormatItalic to "斜体",
                Icons.Outlined.FormatStrikethrough to "删除线",
                Icons.Outlined.Code to "代码",
                Icons.Outlined.FormatListBulleted to "列表",
                Icons.Outlined.FormatQuote to "引用",
                Icons.Outlined.Link to "链接",
                Icons.Outlined.Bolt to "块菜单",
            ).forEach { (icon, label) ->
                IconButton(onClick = {}, modifier = Modifier.size(30.dp)) {
                    Icon(icon, contentDescription = label, tint = Ink3, modifier = Modifier.size(16.dp))
                }
            }
        }
        HorizontalDivider(color = Divider)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (compact) 18.dp else 28.dp, vertical = 18.dp),
        ) {
            Text(
                text = page.title,
                style = MaterialTheme.typography.titleLarge,
                color = Ink,
                modifier = Modifier.widthIn(max = 640.dp),
            )
            Text(
                text = "${page.updated} · ${page.wordCount} 字 · 已保存",
                fontSize = 11.sp,
                color = Ink3,
                modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
            )
            DemoData.documentParagraphs.forEachIndexed { index, paragraph ->
                Text(
                    text = paragraph,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Ink2,
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .padding(bottom = 14.dp),
                )
                if (index == 0) {
                    Surface(
                        color = Surface3,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.padding(bottom = 14.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Box(
                                Modifier
                                    .width(3.dp)
                                    .height(34.dp)
                                    .background(Accent, RoundedCornerShape(2.dp)),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "引用块只保存目标地址，内容实时取自目标页面。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Ink2,
                            )
                        }
                    }
                }
            }
            DemoData.documentBullets.forEach { bullet ->
                Row(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        Modifier
                            .padding(top = 8.dp)
                            .size(4.dp)
                            .background(MapPurple, RoundedCornerShape(999.dp)),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(bullet, style = MaterialTheme.typography.bodyLarge, color = Ink2)
                }
            }
            Surface(
                color = Surface3,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .padding(top = 12.dp)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
            ) {
                Text(
                    text = "val breakpoint = Breakpoint.of(windowWidthDp)",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = Ink2,
                    modifier = Modifier.padding(12.dp),
                )
            }
            Text(
                text = "正文为占位内容，用于核对窄列行宽与滚动。",
                fontSize = 11.sp,
                color = Ink3,
                modifier = Modifier.padding(top = 16.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Surface)
                .padding(horizontal = 18.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            Text("${page.wordCount} 字 · ${page.wordCount / 3} 字符", fontSize = 10.sp, color = Ink3)
        }
    }
}
