package com.mindflow.app.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.search.withHighlight
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowColors
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 文档阅读模式。
 *
 * 按 PC `MarkdownReadingView` 的块语义渲染：标题、段落、列表（含嵌套与任务
 * 列表）、引用、代码块、分隔线、表格、图片与内联粗体 / 斜体 / 删除线 /
 * 行内代码 / 链接。渲染只读，原始 Markdown 仍保存在 `Block.body`，切回编辑
 * 不会丢内容。对应 IMPROVEMENTS.md §2.5。
 *
 * 图片不引入 Coil / Glide：块级图片渲染成带边框的占位卡片 + 链接文字，
 * 点击交给系统浏览器；行内图片渲染成可点击的链接文字。
 *
 * @param onToggleTodo 点击任务列表项时回调，参数是**原始行内容**
 *   （如 `- [ ] 待办`），由调用方在正文里定位该行并取反 `[ ]` / `[x]`。
 *   同一行内容重复时调用方需自行决定取哪一处。
 */
@Composable
fun MarkdownBody(
    markdown: String,
    modifier: Modifier = Modifier,
    highlightTerms: List<String> = emptyList(),
    onToggleTodo: (String) -> Unit = {},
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
                    is MarkdownBlock.ListBlock -> MarkdownList(block.items, onToggleTodo)
                    MarkdownBlock.Rule -> Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MindFlowTheme.colors.divider),
                    )
                    is MarkdownBlock.Table -> MarkdownTable(block)
                    is MarkdownBlock.Image -> MarkdownImageCard(block)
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
    modifier: Modifier = Modifier,
) {
    Text(
        text = inlineMarkdown(text, MindFlowTheme.colors, LocalMarkdownHighlight.current),
        style = style,
        modifier = modifier,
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

/**
 * 列表。嵌套层级按 [MarkdownListItem.depth] 缩进（每层 14dp）；
 * 任务列表项（`- [ ]` / `- [x]`）渲染成可点击的方框，点击回调 [onToggleTodo]。
 */
@Composable
private fun MarkdownList(
    items: List<MarkdownListItem>,
    onToggleTodo: (String) -> Unit,
) {
    val colors = MindFlowTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (item.depth * 14).dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (item.todo != null) {
                    TodoCheckbox(
                        checked = item.todo,
                        onClick = { onToggleTodo(item.raw) },
                    )
                } else {
                    Text(
                        text = item.marker,
                        color = colors.muted,
                        style = MindFlowTheme.typography.body.copy(
                            fontSize = 13.sp,
                            lineHeight = 21.sp,
                        ),
                        modifier = Modifier.width(if (item.ordered) 20.dp else 10.dp),
                    )
                }
                MarkdownInlineText(
                    text = item.text,
                    style = MindFlowTheme.typography.body.copy(
                        color = if (item.todo == true) colors.faint else colors.ink2,
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                        textDecoration = if (item.todo == true) {
                            TextDecoration.LineThrough
                        } else {
                            TextDecoration.None
                        },
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 任务列表方框；勾选态用 accentDeep 底 + 白色对勾，点击回调由调用方写回正文。 */
@Composable
private fun TodoCheckbox(
    checked: Boolean,
    onClick: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .padding(top = 3.dp)
            .size(16.dp)
            .clip(shape)
            .background(if (checked) colors.accentDeep else Color.Transparent)
            .border(1.5.dp, if (checked) colors.accentDeep else colors.borderStrong, shape)
            .clickable(role = Role.Checkbox, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Canvas(Modifier.size(9.dp)) {
                val path = Path().apply {
                    moveTo(0f, size.height * 0.55f)
                    lineTo(size.width * 0.35f, size.height * 0.9f)
                    lineTo(size.width, size.height * 0.15f)
                }
                drawPath(
                    path = path,
                    color = colors.onAccent,
                    style = Stroke(
                        width = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

/**
 * 表格。连续 `|…|` 行解析成表头 + 数据行，等宽分列；
 * 表头 `surfaceSunken` 底，行间 `rowDivider`，列间 `border` 竖线。
 */
@Composable
private fun MarkdownTable(table: MarkdownBlock.Table) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    val shape = RoundedCornerShape(radii.md)
    val columns = maxOf(
        table.header.size,
        table.rows.maxOfOrNull { it.size } ?: 0,
    ).coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, colors.border, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceSunken),
        ) {
            repeat(columns) { index ->
                TableCell(
                    text = table.header.getOrNull(index).orEmpty(),
                    header = true,
                    showDivider = index < columns - 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        table.rows.forEach { row ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.rowDivider),
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                repeat(columns) { index ->
                    TableCell(
                        text = row.getOrNull(index).orEmpty(),
                        header = false,
                        showDivider = index < columns - 1,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TableCell(
    text: String,
    header: Boolean,
    showDivider: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    Box(
        modifier = modifier.drawBehind {
            if (!showDivider) return@drawBehind
            drawLine(
                color = colors.border,
                start = Offset(size.width, 0f),
                end = Offset(size.width, size.height),
                strokeWidth = 1.dp.toPx(),
            )
        },
    ) {
        MarkdownInlineText(
            text = text,
            style = MindFlowTheme.typography.body.copy(
                color = if (header) colors.ink else colors.ink2,
                fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
            ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
        )
    }
}

/**
 * 块级图片。不引入图片加载库：渲染成带边框的占位卡片 + 链接文字，
 * 点击交给系统浏览器打开原图地址。
 */
@Composable
private fun MarkdownImageCard(image: MarkdownBlock.Image) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    val uriHandler = LocalUriHandler.current
    val shape = RoundedCornerShape(radii.lg)
    val clickable = isSafeLink(image.url)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceSunken)
            .border(1.dp, colors.surfaceSunkenBorder, shape)
            .clickable(enabled = clickable, role = Role.Button) {
                runCatching { uriHandler.openUri(image.url) }
            }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(radii.sm))
                .background(colors.surface2)
                .border(1.dp, colors.border, RoundedCornerShape(radii.sm)),
            contentAlignment = Alignment.Center,
        ) {
            BrandIcon(
                resId = BrandIcons.Attachment,
                contentDescription = null,
                tint = colors.muted,
                size = 18.dp,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = image.alt.ifBlank { "图片" },
                color = colors.ink,
                style = MindFlowTheme.typography.bodyLg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = image.url,
                color = colors.accentDeep,
                style = MindFlowTheme.typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 行内 Markdown（粗体 / 斜体 / 删除线 / 行内代码 / 链接 / 图片）；Ray 回答复用同一套解析。 */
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
        "|!\\[[^\\]\\n]*]\\([^)\\s]+\\)" +
        "|\\[[^\\]\\n]+]\\([^)\\s]+\\)",
)

private val LINK_TOKEN = Regex("^\\[([^\\]]+)]\\(([^)]+)\\)$")
private val IMAGE_TOKEN = Regex("^!\\[([^\\]]*)]\\(([^)]+)\\)$")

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

            token.startsWith("![") -> {
                val link = IMAGE_TOKEN.matchEntire(token)
                val label = link?.groupValues?.getOrNull(1).orEmpty().ifBlank { "图片" }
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
                        appendInline("图片 · $label", colors)
                    }
                } else {
                    withStyle(
                        SpanStyle(
                            color = colors.accentDeep,
                            textDecoration = TextDecoration.Underline,
                        ),
                    ) {
                        appendInline("图片 · $label", colors)
                    }
                }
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

/**
 * 列表项。
 *
 * @param marker 展示用的标记（`•` 或 `1.`）。
 * @param depth 缩进层级，每 2 个空格算一层，用于嵌套列表缩进。
 * @param todo null 表示普通列表项；true / false 表示任务列表的已完成 / 未完成。
 * @param raw 原始行内容（如 `- [ ] 待办`），点击任务框时原样回传给 `onToggleTodo`。
 */
private data class MarkdownListItem(
    val text: String,
    val marker: String,
    val depth: Int,
    val ordered: Boolean,
    val todo: Boolean?,
    val raw: String,
)

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class Code(val text: String) : MarkdownBlock
    data class Quote(val lines: List<String>) : MarkdownBlock
    data class ListBlock(val items: List<MarkdownListItem>) : MarkdownBlock
    data object Rule : MarkdownBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data class Image(val alt: String, val url: String) : MarkdownBlock
}

private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
private val RULE = Regex("^ {0,3}([-*_])(?:\\s*\\1){2,}\\s*$")
private val BULLET = Regex("^(\\s*)[-*+]\\s+(.*)$")
private val ORDERED = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
private val TODO = Regex("^\\[([ xX])]\\s*(.*)$")
private val IMAGE_ONLY = Regex("^!\\[([^\\]]*)]\\(([^)\\s]+)\\)$")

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
        // 表格：连续以 `|` 开头的行；第二行是分隔行才算表格，否则退回段落。
        if (line.trimStart().startsWith("|")) {
            val rawLines = ArrayList<String>()
            while (index < lines.size && lines[index].trimStart().startsWith("|")) {
                rawLines += lines[index]
                index += 1
            }
            val cells = rawLines.map(::splitTableRow)
            if (cells.size >= 2 && isDelimiterRow(cells[1])) {
                blocks += MarkdownBlock.Table(cells[0], cells.drop(2))
            } else {
                blocks += MarkdownBlock.Paragraph(rawLines.joinToString(" ") { it.trim() })
            }
            continue
        }
        // 块级图片：整行只有一张图片时渲染成占位卡片。
        val imageOnly = IMAGE_ONLY.matchEntire(line.trim())
        if (imageOnly != null) {
            blocks += MarkdownBlock.Image(imageOnly.groupValues[1], imageOnly.groupValues[2])
            index += 1
            continue
        }
        if (BULLET.matches(line) || ORDERED.matches(line)) {
            val items = ArrayList<MarkdownListItem>()
            while (index < lines.size) {
                val current = lines[index]
                val bullet = BULLET.matchEntire(current)
                val ordered = ORDERED.matchEntire(current)
                if (bullet == null && ordered == null) break
                val indent = bullet?.groupValues?.get(1) ?: ordered!!.groupValues[1]
                val raw = if (bullet != null) bullet.groupValues[2] else ordered!!.groupValues[3]
                val todoMatch = TODO.matchEntire(raw)
                val todo = todoMatch?.let { it.groupValues[1].trim().lowercase() == "x" }
                val text = todoMatch?.groupValues?.get(2) ?: raw
                val number = ordered?.groupValues?.get(2)?.toIntOrNull()
                items += MarkdownListItem(
                    text = text,
                    marker = if (number != null) "$number." else "•",
                    depth = (indent.length / 2).coerceAtMost(6),
                    ordered = ordered != null,
                    todo = todo,
                    raw = current.trimEnd(),
                )
                index += 1
            }
            blocks += MarkdownBlock.ListBlock(items)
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

private fun splitTableRow(line: String): List<String> =
    line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

private fun isDelimiterRow(cells: List<String>): Boolean =
    cells.isNotEmpty() && cells.all { cell ->
        val value = cell.trim()
        value.isNotEmpty() && value.count { it == '-' } >= 1 && value.trim(':').all { it == '-' }
    }

private fun startsBlock(line: String): Boolean =
    line.startsWith("```") ||
        HEADING.matches(line) ||
        RULE.matches(line) ||
        line.startsWith(">") ||
        line.trimStart().startsWith("|") ||
        IMAGE_ONLY.matches(line.trim()) ||
        BULLET.matches(line) ||
        ORDERED.matches(line)
