package com.mindflow.app.ui.panes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.ImportExport
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.data.DemoData
import com.mindflow.app.data.Page
import com.mindflow.app.data.PageView
import com.mindflow.app.ui.MindFlowState
import com.mindflow.app.ui.components.BrandMark
import com.mindflow.app.ui.theme.Accent
import com.mindflow.app.ui.theme.AccentTint
import com.mindflow.app.ui.theme.Divider
import com.mindflow.app.ui.theme.Ink
import com.mindflow.app.ui.theme.Ink2
import com.mindflow.app.ui.theme.Ink3
import com.mindflow.app.ui.theme.Surface
import com.mindflow.app.ui.theme.Surface3

/**
 * 页面列表面板：库名 / 搜索 / 文件夹 / 页面。
 * 手机端放在抽屉里，平板与大屏固定在左侧，宽度由调用方决定。
 */
@Composable
fun PageListPane(
    state: MindFlowState,
    modifier: Modifier = Modifier,
    onPageClick: (Page) -> Unit = { state.selectPage(it) },
) {
    var query by remember { mutableStateOf("") }
    val expandedFolders = remember { mutableStateMapOf("项目" to true, "阅读" to true, "归档" to true, "未分组" to true) }
    val filtered = state.pages.filter { it.title.contains(query, ignoreCase = true) }

    Surface(color = Surface, modifier = modifier.fillMaxHeight()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrandMark(size = 24)
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(DemoData.VaultName, style = MaterialTheme.typography.titleSmall, color = Ink)
                    Text("本地优先 · 已同步", fontSize = 10.sp, color = Ink3)
                }
                IconButton(onClick = { state.createPage() }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.Add, contentDescription = "新建页面", tint = Ink3, modifier = Modifier.size(19.dp))
                }
            }

            SearchField(query = query, onQueryChange = { query = it })

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 8.dp),
            ) {
                state.folders.forEach { folder ->
                    val folderPages = filtered.filter { it.id in folder.pageIds }
                    if (folderPages.isEmpty() && query.isNotEmpty()) return@forEach
                    item(key = "folder-${folder.name}") {
                        FolderRow(
                            name = folder.name,
                            count = folderPages.size,
                            expanded = expandedFolders[folder.name] != false,
                            onToggle = { expandedFolders[folder.name] = expandedFolders[folder.name] == false },
                        )
                    }
                    if (expandedFolders[folder.name] != false) {
                        items(folderPages, key = { it.id }) { page ->
                            PageRow(
                                page = page,
                                selected = state.section == com.mindflow.app.ui.NavSection.Pages && page.id == state.selectedPageId,
                                onClick = { onPageClick(page) },
                            )
                        }
                    }
                }
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            "没有匹配的页面",
                            fontSize = 12.sp,
                            color = Ink3,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = Divider)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FooterAction(Icons.Outlined.ImportExport, "导入导出", Modifier.weight(1f))
                FooterAction(Icons.Outlined.Search, "全局搜索", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Surface3)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = Ink3, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(7.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text("搜索页面", fontSize = 12.sp, color = Ink3)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = Ink),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun FolderRow(name: String, count: Int, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (expanded) Icons.Outlined.FolderOpen else Icons.Outlined.Folder,
            contentDescription = null,
            tint = Ink3,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(name, fontSize = 12.sp, color = Ink2, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text("$count", fontSize = 10.sp, color = Ink3)
        Icon(
            imageVector = if (expanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = Ink3,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun PageRow(page: Page, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AccentTint else Surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (page.view == PageView.Map) Icons.Outlined.AccountTree else Icons.Outlined.Article,
            contentDescription = page.view.label,
            tint = if (selected) Accent else Ink3,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = page.title,
                fontSize = 13.sp,
                color = if (selected) Accent else Ink,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${page.blocks.size} 个顶层块 · ${page.updated}",
                fontSize = 10.sp,
                color = Ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (page.inboundLinks > 0) {
            Text(
                text = "↩${page.inboundLinks}",
                fontSize = 10.sp,
                color = Ink3,
            )
        }
    }
}

@Composable
private fun FooterAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable {}
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = label, tint = Ink3, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 11.sp, color = Ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
