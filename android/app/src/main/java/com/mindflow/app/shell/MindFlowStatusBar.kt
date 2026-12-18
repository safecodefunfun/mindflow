package com.mindflow.app.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.PageView

/**
 * 底部状态栏，对齐 PC 端 `.statusbar`：
 * 左：导图显示节点数，文档显示词数 / 字符数；右：本地保存状态。
 */
@Composable
fun MindFlowStatusBar(
    view: PageView,
    words: Int,
    chars: Int,
    blocks: Int,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.divider),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(MindFlowTheme.sizes.statusBarHeight)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (view == PageView.Document) "$words 词 · $chars 字符" else "$blocks 个块",
                color = colors.faint,
                style = MindFlowTheme.typography.micro,
            )
            Spacer(Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier
                        .size(5.dp)
                        .background(colors.faint, CircleShape),
                )
                Text(
                    text = "内存数据 · 未持久化",
                    color = colors.faint,
                    style = MindFlowTheme.typography.micro,
                )
            }
        }
    }
}
