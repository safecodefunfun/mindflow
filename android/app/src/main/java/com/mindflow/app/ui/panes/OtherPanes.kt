@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.mindflow.app.ui.panes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.data.Page
import com.mindflow.app.ui.components.BrandMark
import com.mindflow.app.ui.theme.Accent
import com.mindflow.app.ui.theme.AccentDeep
import com.mindflow.app.ui.theme.AccentSoft
import com.mindflow.app.ui.theme.Bg
import com.mindflow.app.ui.theme.Border
import com.mindflow.app.ui.theme.Danger
import com.mindflow.app.ui.theme.DangerSoft
import com.mindflow.app.ui.theme.Divider
import com.mindflow.app.ui.theme.DocBlue
import com.mindflow.app.ui.theme.DocBlueSoft
import com.mindflow.app.ui.theme.Ink
import com.mindflow.app.ui.theme.Ink2
import com.mindflow.app.ui.theme.Ink3
import com.mindflow.app.ui.theme.Success
import com.mindflow.app.ui.theme.SuccessSoft
import com.mindflow.app.ui.theme.Surface
import com.mindflow.app.ui.theme.Surface2
import com.mindflow.app.ui.theme.Surface3
import com.mindflow.app.ui.theme.Warn
import com.mindflow.app.ui.theme.WarnSoft

/** 底部状态栏：入链、块数、字数、保存状态（与 Web 端一致） */
@Composable
fun StatusBar(page: Page, compact: Boolean) {
    Column(Modifier.fillMaxWidth().background(Surface)) {
        HorizontalDivider(color = Divider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 14.dp else 20.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusItem("↩ ${page.inboundLinks} 入链")
            StatusItem("${page.blocks.size} 块")
            if (!compact) StatusItem("${page.wordCount} 字")
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(5.dp)
                    .background(Success, RoundedCornerShape(999.dp)),
            )
            Text("已保存", fontSize = 10.sp, color = Ink3)
        }
    }
}

@Composable
private fun StatusItem(text: String) {
    Text(text, fontSize = 10.sp, color = Ink3)
}

/** Expanded 断点的第三栏：块详情 / 关系 / 失效引用 */
@Composable
fun InspectorPane(
    page: Page,
    blockId: String?,
    modifier: Modifier = Modifier,
) {
    val block = page.blocks.flatMap { listOf(it) + it.children }.firstOrNull { it.id == blockId }
    Surface(color = Surface2, modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text("块详情", style = MaterialTheme.typography.titleSmall, color = Ink)
            Text("当前断点追加的上下文栏", fontSize = 10.sp, color = Ink3, modifier = Modifier.padding(top = 2.dp))

            Surface(
                color = Surface,
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Border),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        text = block?.text ?: "未选中块",
                        style = MaterialTheme.typography.titleSmall,
                        color = Ink,
                    )
                    Text(
                        text = block?.body ?: "在导图中轻点任意块，这里显示块的属性与关系。",
                        fontSize = 11.sp,
                        color = Ink3,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            SectionLabel("属性")
            PropertyRow("类型", if (block?.children?.isNotEmpty() == true) "分支块" else "文本块")
            PropertyRow("所在页面", page.title)
            PropertyRow("子块", "${block?.children?.size ?: 0}")
            PropertyRow("入链", "${page.inboundLinks}")

            SectionLabel("关系")
            RelationRow(Icons.Outlined.NorthEast, "出链", "移动端适配方案 · 四档断点", DocBlue, DocBlueSoft)
            RelationRow(Icons.Outlined.SouthWest, "入链", "产品路线图", Success, SuccessSoft)

            SectionLabel("失效引用")
            Surface(
                color = DangerSoft,
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Danger.copy(alpha = 0.2f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.BrokenImage, contentDescription = null, tint = Danger, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("1 个引用目标已删除", fontSize = 11.sp, color = Danger, fontWeight = FontWeight.Medium)
                        Text("来自「Q1 目标」", fontSize = 10.sp, color = Ink3)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 10.sp,
        color = Ink3,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun PropertyRow(key: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(key, fontSize = 11.sp, color = Ink3)
        Text(
            value,
            fontSize = 11.sp,
            color = Ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

@Composable
private fun RelationRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String,
    title: String,
    color: Color,
    soft: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .background(Surface, RoundedCornerShape(8.dp))
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .background(soft, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(tag, fontSize = 9.sp, color = Ink3)
            Text(title, fontSize = 11.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Ray 入口占位页 */
@Composable
fun RayPane(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Bg)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(34.dp)
                    .background(AccentSoft, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = Accent, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Ray", style = MaterialTheme.typography.titleLarge, color = Ink)
                Text("带着引用回答问题", fontSize = 11.sp, color = Ink3)
            }
        }

        Row(
            modifier = Modifier.padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Pill("知识库：全部", AccentDeep, AccentSoft)
            Pill("模型：local", Ink2, Surface3)
        }

        Text(
            "快捷提问",
            fontSize = 11.sp,
            color = Ink3,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
        )
        listOf(
            "总结本周新增的页面" to "检索 4 个页面",
            "移动端为什么要分四档断点？" to "命中 6 个片段",
            "找出所有失效引用" to "1 条待处理",
            "把会议纪要整理成待办" to "来自 2 个页面",
        ).forEach { (question, hint) ->
            Surface(
                color = Surface,
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Divider),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.SmartToy, contentDescription = null, tint = Ink3, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text(question, fontSize = 12.sp, color = Ink)
                        Text(hint, fontSize = 10.sp, color = Ink3)
                    }
                    Text("→", fontSize = 13.sp, color = Accent)
                }
            }
        }

        Surface(
            color = Surface,
            shape = RoundedCornerShape(10.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Border),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("问点什么…（占位输入）", fontSize = 12.sp, color = Ink3, modifier = Modifier.weight(1f))
                Text("发送", fontSize = 11.sp, color = Accent)
            }
        }
        Text(
            "会话历史按今天 / 过去 30 天 / 更早分组（骨架阶段未接入）",
            fontSize = 10.sp,
            color = Ink3,
            modifier = Modifier.padding(top = 14.dp),
        )
    }
}

/** 知识库入口占位页 */
@Composable
fun KnowledgeBasePane(modifier: Modifier = Modifier) {
    var tab by remember { mutableStateOf(0) }
    Column(modifier = modifier.fillMaxSize().background(Bg)) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandMark(size = 22)
                Spacer(Modifier.width(8.dp))
                Text("知识库", style = MaterialTheme.typography.titleLarge, color = Ink)
            }
            Row(
                modifier = Modifier.padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("资料库", "AI 问答", "关联内容").forEachIndexed { index, label ->
                    Surface(
                        color = if (tab == index) AccentSoft else Surface,
                        shape = RoundedCornerShape(999.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (tab == index) Accent.copy(alpha = 0.35f) else Border,
                        ),
                        modifier = Modifier.clickable { tab = index },
                    ) {
                        Text(
                            label,
                            fontSize = 11.sp,
                            color = if (tab == index) AccentDeep else Ink3,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = Divider)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp)) {
            listOf(
                Triple("移动端适配方案.pdf", "PDF · 18 页 · 已索引", Icons.Outlined.InsertDriveFile),
                Triple("本地优先软件.md", "Markdown · 2,140 字 · 已索引", Icons.Outlined.Description),
                Triple("团队周会 12-17.docx", "Word · 解析中", Icons.Outlined.FolderCopy),
                Triple("mindflow 设计稿链接", "网页 · 未索引", Icons.Outlined.Link),
            ).forEach { (title, meta, icon) ->
                Surface(
                    color = Surface,
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Divider),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .background(Surface3, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(icon, contentDescription = null, tint = Ink3, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, fontSize = 12.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(meta, fontSize = 10.sp, color = Ink3)
                        }
                    }
                }
            }
            Surface(
                color = WarnSoft,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.MenuBook, contentDescription = null, tint = Warn, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("资料导入与本地索引为占位内容，未接入解析逻辑。", fontSize = 10.sp, color = Warn)
                }
            }
        }
    }
}

/** 大屏时右侧栏的占位提示（用于折叠屏分栏说明） */
@Composable
fun FoldHint(text: String, modifier: Modifier = Modifier) {
    Surface(color = Surface2, modifier = modifier) {
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            Text(text, fontSize = 11.sp, color = Ink3)
        }
    }
}
