package com.mindflow.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.content.stats
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowGhostButton
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Block
import com.mindflow.core.model.Page

/**
 * 文档视图。
 *
 * 标题写回 `Page.title` / `root.text`，正文写回 `root.body`，页面结构里的
 * 每一行写回对应 `Block.text` / `Block.body`。与导图视图共享同一份数据。
 */
@Composable
fun DocumentPreview(
    page: Page,
    onTitleChange: (String) -> Unit,
    onRootBodyChange: (String) -> Unit,
    onBlockTextChange: (String, String) -> Unit,
    onBlockBodyChange: (String, String) -> Unit,
    onAddBlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val stats = page.stats()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(5.dp).background(colors.faint, CircleShape))
                    Text(
                        text = "文档视图 · 可直接编辑",
                        color = colors.muted,
                        style = MindFlowTheme.typography.micro,
                    )
                }
                Spacer(Modifier.height(12.dp))

                EditableTitle(
                    title = page.title,
                    onTitleChange = onTitleChange,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${stats.words} 词 · ${stats.chars} 字符 · 自动保存",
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

                EditableParagraph(
                    value = page.root.body.orEmpty(),
                    onValueChange = onRootBodyChange,
                    placeholder = "开始写正文…",
                    textStyle = MindFlowTheme.typography.body.copy(color = colors.ink2),
                    minHeight = 140.dp,
                )

                Spacer(Modifier.height(22.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.divider),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "页面结构",
                    color = colors.faint,
                    style = MindFlowTheme.typography.micro.copy(
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.sp,
                    ),
                )
                Spacer(Modifier.height(6.dp))

                if (page.root.children.isEmpty()) {
                    Text(
                        text = "这个页面还没有文本块。",
                        color = colors.faint,
                        style = MindFlowTheme.typography.caption,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    page.root.children.forEach { block ->
                        BlockEditor(
                            block = block,
                            onTextChange = { onBlockTextChange(block.id, it) },
                            onBodyChange = { onBlockBodyChange(block.id, it) },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                MindFlowGhostButton(
                    text = "添加文本块",
                    onClick = {
                        focusManager.clearFocus()
                        onAddBlock()
                    },
                    leading = {
                        BrandIcon(
                            resId = BrandIcons.Plus,
                            contentDescription = null,
                            tint = colors.ink2,
                            size = 16.dp,
                        )
                    },
                )
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun EditableTitle(
    title: String,
    onTitleChange: (String) -> Unit,
) {
    val colors = MindFlowTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val style = MindFlowTheme.typography.docTitle.copy(color = colors.ink)

    Column(Modifier.fillMaxWidth()) {
        BasicTextField(
            value = title,
            onValueChange = onTitleChange,
            textStyle = style,
            cursorBrush = SolidColor(colors.accentDeep),
            singleLine = true,
            interactionSource = interactionSource,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { innerTextField ->
                Box {
                    if (title.isEmpty()) {
                        Text(
                            text = "未命名页面",
                            color = colors.faint,
                            style = style,
                        )
                    }
                    innerTextField()
                }
            },
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (focused) 2.dp else 1.dp)
                .background(if (focused) colors.focusRing else colors.divider),
        )
    }
}

@Composable
private fun EditableParagraph(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    textStyle: TextStyle,
    minHeight: androidx.compose.ui.unit.Dp,
) {
    val colors = MindFlowTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = textStyle,
        cursorBrush = SolidColor(colors.accentDeep),
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight),
        decorationBox = { innerTextField ->
            Box {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.faint,
                        style = textStyle,
                    )
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun BlockEditor(
    block: Block,
    onTextChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
) {
    val colors = MindFlowTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .padding(top = 7.dp)
                    .size(5.dp)
                    .background(colors.faint, CircleShape),
            )
            Column(Modifier.weight(1f)) {
                BasicTextField(
                    value = block.text,
                    onValueChange = onTextChange,
                    textStyle = MindFlowTheme.typography.control.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.accentDeep),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { innerTextField ->
                        Box {
                            if (block.text.isEmpty()) {
                                Text(
                                    text = "文本块",
                                    color = colors.faint,
                                    style = MindFlowTheme.typography.control,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                Spacer(Modifier.height(2.dp))
                EditableParagraph(
                    value = block.body.orEmpty(),
                    onValueChange = onBodyChange,
                    placeholder = "正文（可选）",
                    textStyle = MindFlowTheme.typography.body.copy(
                        color = colors.ink2,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                    ),
                    minHeight = 30.dp,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.divider),
        )
    }
}
