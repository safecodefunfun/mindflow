package com.mindflow.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.search.withHighlight
import com.mindflow.designsystem.theme.MindFlowColors
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 文档阅读模式。
 *
 * 按 PC `MarkdownReadingView` 的块语义渲染：标题、段落、列表、引用、
 * 代码块、分隔线与内联粗体 / 斜体 / 删除线 / 行内代码 / 链接。
 * 渲染只读，原始 Markdown 仍保存在 `Block.body`，切回编辑不会丢内容。
 * 图片、HTML、表格暂不支持，按普通段落处理。
 */
@Composable
fun MarkdownBody(
    markdown: String,
    modifier: Modifier = Modifier,
    highlightTerms: List<String> = emptyList(),
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    CompositionLocalProvider(LocalMarkdownHighlight provides highlightTerms) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            blocks.forEach { block ->
                when (block) {
                    is MarkdownBlock.Heading -> MarkdownHeading(block)
                    is MarkdownBlock.Paragraph -> MarkdownInlineText(
                        text = block.text,
                        style = MindFlowTheme.typography.body.copy(
                            color = MindFlowTheme.colors.ink2,
                            fontSize = 13.sp,
                            lineHeight = 22.sp,
                        ),
                    )
                    is MarkdownBlock.Code -> MarkdownCode(block.text)
                    is MarkdownBlock.Quote -> MarkdownQuote(block.lines)
                    is MarkdownBlock.Bullet -> MarkdownList(block.items, ordered = false)
                    is MarkdownBlock.Ordered -> MarkdownList(block.items, ordered = true)
                    MarkdownBlock.Rule -> Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MindFlowTheme.colors.divider),
                    )
                }
            }
        }
    }
}

/** 检索命中词，由 [MarkdownBody] 向下传递，避免每个渲染函数都加参数。 */
private val LocalMarkdownHighlight = staticCompositionLocalOf<List<String>> { emptyList() }

@Composable
private fun MarkdownHeading(block: MarkdownBlock.Heading) {
    val colors = MindFlowTheme.colors
    val style = when (block.level) {
        1 -> MindFlowTheme.typography.docTitle.copy(fontSize = 22.sp, lineHeight = 30.sp)
        2 -> MindFlowTheme.typography.brand.copy(fontSize = 18.sp, lineHeight = 26.sp)
        3 -> MindFlowTheme.typography.brand.copy(fontSize = 15.5.sp, lineHeight = 23.sp)
        4 -> MindFlowTheme.typography.brand.copy(fontSize = 14.sp, lineHeight = 21.sp)
        5 -> MindFlowTheme.typography.control.copy(fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
        else -> MindFlowTheme.typography.control.copy(
            fontWeight = FontWeight.SemiBold,
            color = colors.muted,
        )
    }
    Text(
        text = inlineMarkdown(block.text, colors, LocalMarkdownHighlight.current),
        style = style.copy(color = colors.ink),
        modifier = Modifier.padding(top = if (block.level <= 2) 6.dp else 2.dp),
    )
}

@Composable
private fun MarkdownInlineText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
) {
    Text(
        text = inlineMarkdown(text, MindFlowTheme.colors, LocalMarkdownHighlight.current),
        style = style,
    )
}
@Composable
private fun MarkdownCode(code: String) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.md)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface2)
            .border(1.dp, colors.border, shape)
            .padding(12.dp),
    ) {
        Text(
            text = code,
            color = colors.ink2,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            softWrap = false,
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        )
    }
}

@Composable
private fun MarkdownQuote(lines: List<String>) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        Box(
            Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(colors.borderStrong),
        )
        Spacer(Modifier.width(10.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            lines.forEach { line ->
                MarkdownInlineText(
                    text = line,
                    style = MindFlowTheme.typography.body.copy(
                        color = colors.muted,
                        fontStyle = FontStyle.Italic,
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                    ),
                )
            }
        }
    }
}

@Composable
private fun MarkdownList(items: List<String>, ordered: Boolean) {
    val colors = MindFlowTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEachIndexed { index, item ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (ordered) "${index + 1}." else "•",
                    color = colors.muted,
                    style = MindFlowTheme.typography.body.copy(
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                    ),
                    modifier = Modifier.width(if (ordered) 20.dp else 10.dp),
                )
                MarkdownInlineText(
                    text = item,
                    style = MindFlowTheme.typography.body.copy(
                        color = colors.ink2,
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                    ),
                )
            }
        }
    }
}

/** 行内 Markdown（粗体 / 斜体 / 删除线 / 行内代码 / 链接）；Ray 回答复用同一套解析。 */
internal fun inlineMarkdown(
    text: String,
    colors: MindFlowColors,
    terms: List<String>,
): AnnotatedString {
    val rendered = buildAnnotatedString {
        appendInline(text, colors)
    }
    if (terms.isEmpty()) return rendered
    return rendered.withHighlight(
        terms = terms,
        background = colors.accentSoft,
        foreground = colors.accentDeep,
    )
}

private val INLINE_TOKEN = Regex(
    "`[^`\\n]+`" +
        "|\\*\\*[^*\\n]+\\*\\*" +
        "|__[^_\\n]+__" +
        "|~~[^~\\n]+~~" +
        "|\\*[^*\\n]+\\*" +
        "|_[^_\\n]+_" +
        "|\\[[^\\]\\n]+]\\([^)\\s]+\\)",
)

private val LINK_TOKEN = Regex("^\\[([^\\]]+)]\\(([^)]+)\\)$")

private fun AnnotatedString.Builder.appendInline(text: String, colors: MindFlowColors) {
    var cursor = 0
    INLINE_TOKEN.findAll(text).forEach { match ->
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("`") -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    background = colors.surface2,
                    color = colors.ink,
                ),
            ) {
                append(token.substring(1, token.length - 1))
            }

            token.startsWith("**") || token.startsWith("__") -> withStyle(
                SpanStyle(fontWeight = FontWeight.Bold),
            ) {
                appendInline(token.substring(2, token.length - 2), colors)
            }

            token.startsWith("~~") -> withStyle(
                SpanStyle(textDecoration = TextDecoration.LineThrough),
            ) {
                appendInline(token.substring(2, token.length - 2), colors)
            }

            token.startsWith("*") || token.startsWith("_") -> withStyle(
                SpanStyle(fontStyle = FontStyle.Italic),
            ) {
                appendInline(token.substring(1, token.length - 1), colors)
            }

            token.startsWith("[") -> {
                val link = LINK_TOKEN.matchEntire(token)
                val label = link?.groupValues?.getOrNull(1) ?: token
                val url = link?.groupValues?.getOrNull(2)
                if (url != null && isSafeLink(url)) {
                    withLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = colors.accentDeep,
                                    textDecoration = TextDecoration.Underline,
                                ),
                            ),
                        ),
                    ) {
                        appendInline(label, colors)
                    }
                } else {
                    withStyle(
                        SpanStyle(
                            color = colors.accentDeep,
                            textDecoration = TextDecoration.Underline,
                        ),
                    ) {
                        appendInline(label, colors)
                    }
                }
            }

            else -> append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}

private fun isSafeLink(url: String): Boolean =
    url.startsWith("https://") ||
        url.startsWith("http://") ||
        url.startsWith("mailto:")

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class Code(val text: String) : MarkdownBlock
    data class Quote(val lines: List<String>) : MarkdownBlock
    data class Bullet(val items: List<String>) : MarkdownBlock
    data class Ordered(val items: List<String>) : MarkdownBlock
    data object Rule : MarkdownBlock
}

private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
private val RULE = Regex("^ {0,3}([-*_])(?:\\s*\\1){2,}\\s*$")
private val BULLET = Regex("^\\s*[-*+]\\s+(.*)$")
private val ORDERED = Regex("^\\s*\\d+[.)]\\s+(.*)$")

private fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    val lines = markdown.replace("\r\n", "\n").lines()
    val blocks = ArrayList<MarkdownBlock>()
    var index = 0
    while (index < lines.size) {
        val line = lines[index]
        if (line.isBlank()) {
            index += 1
            continue
        }
        if (line.startsWith("```")) {
            val code = ArrayList<String>()
            index += 1
            while (index < lines.size && !lines[index].startsWith("```")) {
                code += lines[index]
                index += 1
            }
            if (index < lines.size) index += 1
            blocks += MarkdownBlock.Code(code.joinToString("\n"))
            continue
        }
        val heading = HEADING.matchEntire(line)
        if (heading != null) {
            blocks += MarkdownBlock.Heading(
                level = heading.groupValues[1].length,
                text = heading.groupValues[2],
            )
            index += 1
            continue
        }
        if (RULE.matches(line)) {
            blocks += MarkdownBlock.Rule
            index += 1
            continue
        }
        if (line.startsWith(">")) {
            val quoted = ArrayList<String>()
            while (index < lines.size && lines[index].startsWith(">")) {
                quoted += lines[index].removePrefix(">").removePrefix(" ").trimEnd()
                index += 1
            }
            blocks += MarkdownBlock.Quote(quoted)
            continue
        }
        if (BULLET.matches(line)) {
            val items = ArrayList<String>()
            while (index < lines.size && BULLET.matches(lines[index])) {
                items += BULLET.matchEntire(lines[index])!!.groupValues[1]
                index += 1
            }
            blocks += MarkdownBlock.Bullet(items)
            continue
        }
        if (ORDERED.matches(line)) {
            val items = ArrayList<String>()
            while (index < lines.size && ORDERED.matches(lines[index])) {
                items += ORDERED.matchEntire(lines[index])!!.groupValues[1]
                index += 1
            }
            blocks += MarkdownBlock.Ordered(items)
            continue
        }

        val paragraph = ArrayList<String>()
        while (index < lines.size && lines[index].isNotBlank() && !startsBlock(lines[index])) {
            paragraph += lines[index].trim()
            index += 1
        }
        blocks += MarkdownBlock.Paragraph(paragraph.joinToString(" "))
    }
    return blocks
}

private fun startsBlock(line: String): Boolean =
    line.startsWith("```") ||
        HEADING.matches(line) ||
        RULE.matches(line) ||
        line.startsWith(">") ||
        BULLET.matches(line) ||
        ORDERED.matches(line)
