@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.mindflow.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.ui.NavSection
import com.mindflow.app.ui.adaptive.Breakpoint
import com.mindflow.app.ui.theme.Accent
import com.mindflow.app.ui.theme.AccentSoft
import com.mindflow.app.ui.theme.Ink
import com.mindflow.app.ui.theme.Ink3
import com.mindflow.app.ui.theme.MapPurple
import com.mindflow.app.ui.theme.Surface

/** 品牌标识：与 Web 端一致的紫色渐变方块 + 树形节点 */
@Composable
fun BrandMark(size: Int = 28) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size / 3.2f).dp))
            .background(Brush.linearGradient(listOf(Accent, MapPurple))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.AccountTree,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size((size * 0.62f).dp),
        )
    }
}

@Composable
private fun sectionIcon(section: NavSection) = when (section) {
    NavSection.Ray -> Icons.Outlined.AutoAwesome
    NavSection.KnowledgeBase -> Icons.Outlined.MenuBook
    NavSection.Pages -> Icons.Outlined.AccountTree
}

/** 平板 / 大屏使用的左侧导航栏，expanded = true 时显示文字标签（Large 断点） */
@Composable
fun AppRail(
    section: NavSection,
    onSection: (NavSection) -> Unit,
    expanded: Boolean,
    modifier: Modifier = Modifier,
) {
    val railWidth = if (expanded) 108.dp else 80.dp
    Surface(color = Surface, modifier = modifier.fillMaxHeight()) {
        Column(
            modifier = Modifier
                .width(railWidth)
                .fillMaxHeight()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandMark(size = 30)
            Spacer(Modifier.height(18.dp))
            NavSection.entries.forEach { item ->
                RailItem(
                    label = item.label,
                    selected = section == item,
                    onClick = { onSection(item) },
                    icon = { tint ->
                        Icon(
                            imageVector = sectionIcon(item),
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(21.dp),
                        )
                    },
                    expanded = expanded,
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {}) {
                Icon(Icons.Outlined.Settings, contentDescription = "设置", tint = Ink3, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = {}) {
                Icon(Icons.Outlined.HelpOutline, contentDescription = "帮助", tint = Ink3, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun RailItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit,
    expanded: Boolean,
) {
    Column(
        modifier = Modifier
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .width(if (expanded) 92.dp else 64.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) AccentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon(if (selected) Accent else Ink3)
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            color = if (selected) Accent else Ink3,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/** 手机端底部导航 */
@Composable
fun AppBottomBar(section: NavSection, onSection: (NavSection) -> Unit) {
    NavigationBar(containerColor = Surface, tonalElevation = 0.dp) {
        NavSection.entries.forEach { item ->
            NavigationBarItem(
                selected = section == item,
                onClick = { onSection(item) },
                icon = {
                    Icon(
                        imageVector = sectionIcon(item),
                        contentDescription = item.label,
                        modifier = Modifier.size(21.dp),
                    )
                },
                label = { Text(item.label, fontSize = 11.sp) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Accent,
                    selectedTextColor = Accent,
                    indicatorColor = AccentSoft,
                    unselectedIconColor = Ink3,
                    unselectedTextColor = Ink3,
                ),
            )
        }
    }
}

/** Compact 顶部栏：品牌 + 抽屉入口 + 搜索；断点调试放在内容区标题行 */
@Composable
fun CompactTopBar(onOpenDrawer: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Surface)) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = "页面列表", tint = Ink)
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(size = 22)
                    Spacer(Modifier.width(8.dp))
                    Text("MindFlow", style = MaterialTheme.typography.titleMedium, color = Ink)
                }
            },
            actions = {
                IconButton(onClick = {}) {
                    Icon(Icons.Outlined.Search, contentDescription = "搜索", tint = Ink3)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Surface),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** 断点模拟菜单：方便在单台设备上核对四档布局 */
@Composable
fun BreakpointMenu(
    expanded: Boolean,
    current: String?,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("跟随窗口宽度") },
            onClick = { onSelect(null) },
            trailingIcon = { if (current == null) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp)) },
        )
        Breakpoint.entries.forEach { tier ->
            DropdownMenuItem(
                text = { Text("${tier.label} · ${tier.minWidthDp}dp+") },
                onClick = { onSelect(tier.name) },
                trailingIcon = { if (current == tier.name) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp)) },
            )
        }
    }
}
