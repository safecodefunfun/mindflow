package com.mindflow.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.content.stats
import com.mindflow.app.search.NoteSearch
import com.mindflow.app.search.SearchJump
import com.mindflow.app.search.highlightedText
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowGhostButton
import com.mindflow.designsystem.component.MindFlowSegmentedControl
import com.mindflow.designsystem.component.SegmentOption
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Block
import com.mindflow.core.model.Page

/**
 * 文档视图。
 *
 * 默认进入 Markdown 阅读模式，按 PC 的块语义渲染；顶部「阅读 / 编辑」
 * 可切回原有编辑入口。标题、正文和页面结构仍写回同一份 Page / Block 数据，
 * 渲染不生成副本，因此阅读与编辑不会丢内容。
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
    searchJump: SearchJump? = null,
) {
    val colors = MindFlowTheme.colors
    val stats = page.stats()
    val focusManager = LocalFocusManager.current
    var reading by rememberSaveable(page.id) { mutableStateOf(true) }
    val highlightTerms = remember(searchJump?.query) {
        searchJump?.query?.let(NoteSearch::highlightTerms).orEmpty()
    }

    // 检索跳转总是落在阅读模式，避免落到编辑态看不到命中片段。
    LaunchedEffect(searchJump?.nonce) {
        if (searchJump != null) reading = true
    }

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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(5.dp).background(colors.faint, CircleShape))
                    Text(
                        text = if (reading) "文档视图 · Markdown 阅读" else "文档视图 · 编辑",
                        color = colors.muted,
                        style = MindFlowTheme.typography.micro,
                    )
                    Spacer(Modifier.weight(1f))
                    MindFlowSegmentedControl(
                        options = listOf(
                            SegmentOption(true, "阅读"),
                            SegmentOption(false, "编辑"),
                        ),
                        selected = reading,
                        onSelect = { reading = it },
                        height = 30.dp,
                    )
                }
                Spacer(Modifier.height(12.dp))

                if (reading) {
                    Text(
                        text = page.title.ifBlank { "未命名页面" },
                        color = colors.ink,
                        style = MindFlowTheme.typography.docTitle,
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
                    val body = page.root.body.orEmpty()
                    if (searchJump != null && searchJump.snippet.isNotBlank()) {
                        SearchHitCallout(
                            snippet = searchJump.snippet,
                            terms = highlightTerms,
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                    if (body.isBlank()) {
                        Text(
                            text = "正文为空。切换到「编辑」开始写 Markdown。",
                            color = colors.faint,
                            style = MindFlowTheme.typography.body,
                        )
                    } else {
                        MarkdownBody(markdown = body, highlightTerms = highlightTerms)
                    }
                    if (page.root.children.isNotEmpty()) {
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = "页面结构中有 ${stats.blocks - 1} 个文本块，切换到「编辑」查看或修改。",
                            color = colors.faint,
                            style = MindFlowTheme.typography.caption,
                        )
                    }
                } else {
                    EditableTitle(
                        title = page.title,
                        onTitleChange = onTitleChange,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${stats.words} 词 · ${stats.chars} 字符 · Markdown 原文",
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
                        placeholder = "开始写正文，支持 # 标题、- 列表、> 引用、``` 代码块…",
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
                                onTextChange = onBlockTextChange,
                                onBodyChange = onBlockBodyChange,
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
                }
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
    minHeight: Dp,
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
    onTextChange: (String, String) -> Unit,
    onBodyChange: (String, String) -> Unit,
    depth: Int = 0,
) {
    val colors = MindFlowTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = (depth * 14).dp),
    ) {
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
                    onValueChange = { onTextChange(block.id, it) },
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
                    onValueChange = { onBodyChange(block.id, it) },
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
        // 导图里新增的子节点同样出现在文档结构中，保持两视图同源。
        block.children.forEach { child ->
            BlockEditor(
                block = child,
                onTextChange = onTextChange,
                onBodyChange = onBodyChange,
                depth = depth + 1,
            )
        }
    }
}

/** 检索跳转后置顶显示的命中片段，高亮命中词。 */
@Composable
private fun SearchHitCallout(
    snippet: String,
    terms: List<String>,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.md)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.accentSoft)
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "检索命中片段",
            color = colors.accentDeep,
            style = MindFlowTheme.typography.micro.copy(
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.sp,
            ),
        )
        Text(
            text = highlightedText(
                text = snippet,
                terms = terms,
                background = colors.raised,
                foreground = colors.accentDeep,
            ),
            color = colors.ink2,
            style = MindFlowTheme.typography.caption,
        )
    }
}
