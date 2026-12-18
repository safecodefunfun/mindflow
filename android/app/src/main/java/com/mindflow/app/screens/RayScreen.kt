package com.mindflow.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.pages.inlineMarkdown
import com.mindflow.app.ray.ModelSettings
import com.mindflow.app.ray.RayCitation
import com.mindflow.app.ray.RayMessage
import com.mindflow.app.shell.IconTap
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Ray 问答页。交互与 PC `src/components/RayView.tsx` 对齐：
 *
 * - 空状态：品牌头像 + 说明 + 输入卡；
 * - 会话：用户气泡在右、Ray 回答在左，回答内联 `[n]` 可点击；
 * - 引用：回答下方列出「笔记 · 页面 · 节点」，点击回到对应页面 / 节点并高亮；
 * - 生成中：「生成中…」+ 停止按钮；失败：回答正文显示错误原因并给出「重试」；
 * - 未配置模型 / 请求失败：顶部横幅说明原因并提供「去设置」。
 */
@Composable
fun RayScreen(
    messages: List<RayMessage>,
    streaming: Boolean,
    error: String?,
    notice: String?,
    modelSettings: ModelSettings,
    pageCount: Int,
    onAsk: (String) -> Unit,
    onStop: () -> Unit,
    onRetry: (String) -> Unit,
    onOpenCitation: (RayCitation, String) -> Unit,
    onOpenSettings: () -> Unit,
    onDismissError: () -> Unit,
    onNoticeShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val listState = rememberLazyListState()
    val lastLength = messages.lastOrNull()?.content?.length ?: 0

    LaunchedEffect(messages.size, lastLength, streaming) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex)
    }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(2400)
            onNoticeShown()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // 与笔记 / 知识库共用的顶栏结构：品牌字形 + 页面名 + 顶栏齿轮设置入口。
        RayTopBar(onOpenSettings = onOpenSettings)

        if (error != null) {
            RayBanner(
                message = error,
                onOpenSettings = onOpenSettings,
                onDismiss = onDismissError,
            )
        }

        if (messages.isEmpty() && !streaming) {
            RayHome(
                pageCount = pageCount,
                modelReady = modelSettings.isConfigured(),
                modifier = Modifier.weight(1f),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = 14.dp,
                    bottom = 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(messages) { message ->
                    if (message.isUser) {
                        RayUserMessage(message)
                    } else {
                        RayAnswerMessage(
                            message = message,
                            streaming = streaming && message.id == messages.lastOrNull()?.id,
                            onRetry = { onRetry(message.id) },
                            onCite = { citation ->
                                onOpenCitation(citation, message.question.orEmpty())
                            },
                        )
                    }
                }
            }
        }

        if (notice != null) {
            Text(
                text = notice,
                color = colors.muted,
                style = MindFlowTheme.typography.caption,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }

        RayComposer(
            streaming = streaming,
            modelSettings = modelSettings,
            pageCount = pageCount,
            onAsk = onAsk,
            onStop = onStop,
            onOpenSettings = onOpenSettings,
        )
    }
}

/** Ray 顶栏：与笔记 / 知识库一致，右侧齿轮是全局设置入口。 */
@Composable
private fun RayTopBar(onOpenSettings: () -> Unit) {
    val colors = MindFlowTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(MindFlowTheme.sizes.topBarHeight)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BrandImage(
                resId = BrandAssets.MarkGlyph,
                contentDescription = null,
                size = 16.dp,
            )
            Text(
                text = "Ray",
                color = colors.ink,
                style = MindFlowTheme.typography.label,
                modifier = Modifier.weight(1f),
            )
            IconTap(onClick = onOpenSettings, description = "设置") {
                BrandIcon(
                    resId = BrandIcons.Settings,
                    contentDescription = null,
                    tint = colors.ink2,
                    size = 18.dp,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
    }
}

@Composable
private fun RayBanner(
    message: String,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface2)
            .border(1.dp, colors.border)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(6.dp).background(colors.danger, CircleShape))
        Text(
            text = message,
            color = colors.ink2,
            style = MindFlowTheme.typography.caption.copy(lineHeight = 18.sp),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "去设置",
            color = colors.accentDeep,
            style = MindFlowTheme.typography.control,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onOpenSettings)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
        Text(
            text = "关闭",
            color = colors.muted,
            style = MindFlowTheme.typography.micro,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun RayHome(
    pageCount: Int,
    modelReady: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val dark = colors.background.luminance() < 0.5f
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(colors.surface2)
                .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(5.dp).background(colors.faint, CircleShape))
            Text(
                text = if (pageCount > 0) "已连接 $pageCount 篇笔记" else "还没有可检索的笔记",
                color = colors.muted,
                style = MindFlowTheme.typography.micro,
            )
        }
        Spacer(Modifier.height(20.dp))
        BrandImage(
            resId = if (dark) BrandAssets.RayAvatarDark else BrandAssets.RayAvatar,
            contentDescription = null,
            size = 64.dp,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Ray",
                color = colors.ink,
                style = MindFlowTheme.typography.brand.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
            )
            Text(
                text = "copilot",
                color = colors.faint,
                style = MindFlowTheme.typography.caption,
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (modelReady) {
                "基于笔记内容回答，并在句末标注 [编号] 引用；点击引用可回到对应页面或节点。"
            } else {
                "还没有配置模型。请先到「设置 → 模型」填写服务商、模型名与 API Key。"
            },
            color = colors.muted,
            style = MindFlowTheme.typography.caption.copy(lineHeight = 19.sp),
            modifier = Modifier.widthIn(max = 380.dp),
        )
    }
}

@Composable
private fun RayUserMessage(message: RayMessage) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Text(
            text = message.content,
            color = colors.ink,
            style = MindFlowTheme.typography.body.copy(fontSize = 13.sp, lineHeight = 21.sp),
            modifier = Modifier
                .widthIn(max = 480.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface2)
                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun RayAnswerMessage(
    message: RayMessage,
    streaming: Boolean,
    onRetry: () -> Unit,
    onCite: (RayCitation) -> Unit,
) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BrandImage(
            resId = BrandAssets.RayAvatar24,
            contentDescription = null,
            size = 24.dp,
            modifier = Modifier.padding(top = 2.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            if (message.failed) {
                Text(
                    text = message.content,
                    color = colors.danger,
                    style = MindFlowTheme.typography.body.copy(fontSize = 12.5.sp, lineHeight = 20.sp),
                )
            } else {
                RayAnswer(
                    content = message.content,
                    citations = message.citations,
                    streaming = streaming,
                    onCite = onCite,
                )
            }

            if (message.citations.isNotEmpty() && !streaming) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    message.citations.forEach { citation ->
                        CitationChip(citation = citation, onClick = { onCite(citation) })
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = formatRayTime(message.createdAt),
                    color = colors.faint,
                    style = MindFlowTheme.typography.micro,
                )
                if (streaming) {
                    Text(
                        text = "生成中…",
                        color = colors.muted,
                        style = MindFlowTheme.typography.micro,
                    )
                } else {
                    Text(
                        text = if (message.failed) "重试" else "重新生成",
                        color = colors.muted,
                        style = MindFlowTheme.typography.micro,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CitationChip(citation: RayCitation, onClick: () -> Unit) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(colors.surface2)
            .border(1.dp, colors.border, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = citation.n.toString(),
            color = colors.accentDeep,
            style = MindFlowTheme.typography.micro.copy(fontWeight = FontWeight.SemiBold),
        )
        Text(
            text = "笔记 · ${citation.title}",
            color = colors.muted,
            style = MindFlowTheme.typography.micro,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 200.dp),
        )
    }
}

/**
 * 回答正文。按行渲染标题 / 列表（同 PC `AnswerContent`），
 * 行内 `[n]` 变成可点击引用；流式阶段只显示纯文本，避免解析抖动。
 */
@Composable
private fun RayAnswer(
    content: String,
    citations: List<RayCitation>,
    streaming: Boolean,
    onCite: (RayCitation) -> Unit,
) {
    val colors = MindFlowTheme.colors
    val style = MindFlowTheme.typography.body.copy(
        color = colors.ink2,
        fontSize = 13.sp,
        lineHeight = 21.sp,
    )
    if (streaming) {
        Text(
            text = content.ifBlank { "正在思考…" },
            color = if (content.isBlank()) colors.faint else colors.ink2,
            style = style,
        )
        return
    }
    val byNumber = remember(citations) { citations.associateBy { it.n } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        content.split('\n').forEach { line ->
            when {
                line.isBlank() -> Spacer(Modifier.height(2.dp))
                HEADING.matches(line) -> {
                    val level = HEADING.matchEntire(line)?.groupValues?.get(1)?.length ?: 1
                    Text(
                        text = rayLine(
                            text = HEADING.matchEntire(line)?.groupValues?.get(2).orEmpty(),
                            citations = byNumber,
                            onCite = onCite,
                        ),
                        color = colors.ink,
                        style = style.copy(
                            fontSize = when (level) {
                                1 -> 16.sp
                                2 -> 15.sp
                                3 -> 14.sp
                                else -> 13.5.sp
                            },
                            fontWeight = FontWeight.SemiBold,
                        ),
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                BULLET.containsMatchIn(line) -> Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("•", color = colors.muted, style = style)
                    Text(
                        text = rayLine(
                            text = line.replaceFirst(BULLET, ""),
                            citations = byNumber,
                            onCite = onCite,
                        ),
                        color = colors.ink2,
                        style = style,
                    )
                }

                ORDERED.containsMatchIn(line) -> Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = (ORDERED.find(line)?.groupValues?.get(1) ?: "1") + ".",
                        color = colors.muted,
                        style = style,
                    )
                    Text(
                        text = rayLine(
                            text = line.replaceFirst(ORDERED, ""),
                            citations = byNumber,
                            onCite = onCite,
                        ),
                        color = colors.ink2,
                        style = style,
                    )
                }

                else -> Text(
                    text = rayLine(line, byNumber, onCite),
                    color = colors.ink2,
                    style = style,
                )
            }
        }
    }
}

private val HEADING = Regex("^(#{1,4})\\s+(.*)$")
private val BULLET = Regex("^\\s*[-*+]\\s+")
private val ORDERED = Regex("^\\s*(\\d+)[.)]\\s+")
private val CITATION = Regex("\\[(\\d{1,2})]")

/** 把一行文本拆成「Markdown 片段 + 引用链接」，与 PC 的 inline 渲染一致。 */
@Composable
private fun rayLine(
    text: String,
    citations: Map<Int, RayCitation>,
    onCite: (RayCitation) -> Unit,
): AnnotatedString {
    val colors = MindFlowTheme.colors
    return buildAnnotatedString {
        var cursor = 0
        CITATION.findAll(text).forEach { match ->
            if (match.range.first > cursor) {
                append(inlineMarkdown(text.substring(cursor, match.range.first), colors, emptyList()))
            }
            val n = match.groupValues[1].toIntOrNull() ?: 0
            val citation = citations[n]
            if (citation == null) {
                withStyle(SpanStyle(color = colors.faint)) { append("[${match.groupValues[1]}]") }
            } else {
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "ray-cite-$n",
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = colors.accentDeep,
                                background = colors.accentSoft,
                            ),
                        ),
                        linkInteractionListener = { onCite(citation) },
                    ),
                ) {
                    append("[$n]")
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            append(inlineMarkdown(text.substring(cursor), colors, emptyList()))
        }
    }
}

@Composable
private fun RayComposer(
    streaming: Boolean,
    modelSettings: ModelSettings,
    pageCount: Int,
    onAsk: (String) -> Unit,
    onStop: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val focusManager = LocalFocusManager.current
    var input by rememberSaveable { mutableStateOf("") }
    val ready = modelSettings.isConfigured()
    val canSend = input.isNotBlank() && !streaming

    fun submit() {
        if (!canSend) return
        val question = input
        input = ""
        focusManager.clearFocus()
        onAsk(question)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface2)
                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (input.isEmpty()) {
                Text(
                    text = if (streaming) "正在生成，可先停止…" else "有问题尽管问 Ray",
                    color = colors.faint,
                    style = MindFlowTheme.typography.body.copy(fontSize = 13.sp),
                )
            }
            BasicTextField(
                value = input,
                onValueChange = { input = it },
                textStyle = MindFlowTheme.typography.body.copy(
                    color = colors.ink,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                ),
                cursorBrush = SolidColor(colors.accentDeep),
                enabled = !streaming,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .background(if (ready) colors.accent else colors.warn, CircleShape),
                )
                Text(
                    text = if (ready) modelSettings.describe() else "未配置模型",
                    color = colors.muted,
                    style = MindFlowTheme.typography.micro,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 170.dp),
                )
                BrandIcon(
                    resId = BrandIcons.Chevron,
                    contentDescription = null,
                    tint = colors.muted,
                    size = 9.dp,
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BrandIcon(
                    resId = BrandIcons.Note,
                    contentDescription = null,
                    tint = colors.muted,
                    size = 11.dp,
                )
                Text(
                    text = "笔记 · $pageCount 篇",
                    color = colors.muted,
                    style = MindFlowTheme.typography.micro,
                )
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (canSend || streaming) colors.accentDeep else colors.surface3)
                    .clickable(enabled = streaming || canSend) {
                        if (streaming) onStop() else submit()
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (streaming) {
                    Box(
                        Modifier
                            .size(11.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.onAccent),
                    )
                } else {
                    BrandIcon(
                        resId = BrandIcons.Send,
                        contentDescription = null,
                        tint = if (canSend) colors.onAccent else colors.faint,
                        size = 16.dp,
                    )
                }
            }
        }
    }
}

/** 与 PC `formatTime` 一致：今天显示「今天 HH:mm」，否则「yyyy-MM-dd HH:mm」。 */
private fun formatRayTime(value: Long): String {
    if (value <= 0L) return "—"
    val date = Date(value)
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { time = date }
    val sameDay = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    val pattern = if (sameDay) "HH:mm" else "yyyy-MM-dd HH:mm"
    val text = SimpleDateFormat(pattern, Locale.CHINA).format(date)
    return if (sameDay) "今天 $text" else text
}
