package com.mindflow.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowPrimaryButton
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * Ray 首页空状态。PC 端 Ray 页有检索范围、模型选择与快捷提问；
 * 阶段一只保留品牌形象、说明与入口，明确标注后续阶段，
 * 不提供点了没有结果的假按钮。
 */
@Composable
fun RayEmptyScreen(modifier: Modifier = Modifier) {
    val colors = MindFlowTheme.colors
    val dark = colors.background.luminance() < 0.5f
    CenteredPlaceholder(modifier = modifier) {
        BrandImage(
            resId = if (dark) BrandAssets.RayAvatarDark else BrandAssets.RayAvatar,
            contentDescription = null,
            size = 64.dp,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Ray · 知识库问答",
            color = colors.ink,
            style = MindFlowTheme.typography.emptyTitle,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "带着引用回答问题。知识库导入、BM25 检索与流式回答将在阶段三接入。",
            color = colors.muted,
            style = MindFlowTheme.typography.body.copy(lineHeight = 21.sp),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        StageTag("阶段三接入")
    }
}

/** 知识库一级入口的空状态，文案与 PC 端「还没有知识库」保持一致。 */
@Composable
fun KnowledgeBaseEmptyScreen(modifier: Modifier = Modifier) {
    val colors = MindFlowTheme.colors
    CenteredPlaceholder(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .background(colors.brandGreenTint, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            BrandIcon(
                resId = BrandIcons.KnowledgeBase,
                contentDescription = null,
                tint = colors.brandGreenDeep,
                size = 26.dp,
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "还没有知识库",
            color = colors.ink,
            style = MindFlowTheme.typography.emptyTitle,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "新建一个知识库，导入 PDF / Word / Markdown / 网页或粘贴文本，Ray 会带引用回答。" +
                "资料导入与本地索引将在阶段三接入。",
            color = colors.muted,
            style = MindFlowTheme.typography.body.copy(lineHeight = 21.sp),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        MindFlowPrimaryButton(
            text = "新建知识库（阶段三）",
            onClick = {},
            enabled = false,
            leading = {
                BrandIcon(
                    resId = BrandIcons.Plus,
                    contentDescription = null,
                    tint = colors.faint,
                    size = 16.dp,
                )
            },
        )
    }
}

@Composable
private fun CenteredPlaceholder(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = MindFlowTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surface)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 460.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            content()
        }
    }
}

@Composable
private fun StageTag(text: String) {
    val colors = MindFlowTheme.colors
    Box(
        modifier = Modifier
            .background(colors.surface2, RoundedCornerShape(999.dp))
            .border(1.dp, colors.border, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            color = colors.faint,
            style = MindFlowTheme.typography.micro,
        )
    }
}
