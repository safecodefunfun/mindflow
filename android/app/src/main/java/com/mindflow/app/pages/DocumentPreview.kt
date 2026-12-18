package com.mindflow.app.pages

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.content.stats
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Block
import com.mindflow.core.model.Page

/**
 * 文档视图（阶段一只读预览）。
 *
 * 对齐 PC 端文档视图的阅读节奏：窄列、大标题、正文段落、底部「页面结构」。
 * 正文来自同一页面的根块 body，与导图视图共享数据。
 */
@Composable
fun DocumentPreview(page: Page, modifier: Modifier = Modifier) {
    val colors = MindFlowTheme.colors
    val stats = page.stats()
    val paragraphs = (page.root.body ?: "")
        .split(Regex("\\n\\s*\\n"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(5.dp).background(colors.brandGreen, CircleShape))
                    Text(
                        text = "文档视图 · 只读预览",
                        color = colors.muted,
                        style = MindFlowTheme.typography.micro,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = page.title,
                    color = colors.ink,
                    style = MindFlowTheme.typography.docTitle,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${stats.words} 词 · ${stats.chars} 字符 · 只读预览",
                    color = colors.faint,
                    style = MindFlowTheme.typography.caption,
                )
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.divider),
                )
                Spacer(Modifier.height(18.dp))

                paragraphs.forEach { paragraph ->
                    Text(
                        text = paragraph,
                        color = colors.ink2,
                        style = MindFlowTheme.typography.body,
                    )
                    Spacer(Modifier.height(14.dp))
                }

                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.divider),
                )
                Spacer(Modifier.height(14.dp))
                PageOutline(blocks = page.root.children)
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun PageOutline(blocks: List<Block>) {
    val colors = MindFlowTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "页面结构",
            color = colors.faint,
            style = MindFlowTheme.typography.micro.copy(fontWeight = FontWeight.Medium, letterSpacing = 1.sp),
        )
        Spacer(Modifier.height(2.dp))
        blocks.forEach { block ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(5.dp)
                        .background(colors.faint, CircleShape),
                )
                Text(
                    text = block.text,
                    color = colors.ink2,
                    style = MindFlowTheme.typography.control,
                )
            }
        }
        if (blocks.isEmpty()) {
            Text(
                text = "这个页面还没有块。阶段二可以在导图视图里添加。",
                color = colors.faint,
                style = MindFlowTheme.typography.caption,
            )
        }
    }
}
