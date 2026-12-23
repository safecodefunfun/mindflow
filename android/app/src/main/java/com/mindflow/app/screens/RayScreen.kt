package com.mindflow.app.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.kb.KbMeta
import com.mindflow.app.pages.inlineMarkdown
import com.mindflow.app.ray.ModelSettings
import com.mindflow.app.ray.RayCitation
import com.mindflow.app.ray.RayMessage
import com.mindflow.app.ray.RaySession
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowCircleIconButton
import com.mindflow.designsystem.component.MindFlowComposer
import com.mindflow.designsystem.component.MindFlowQuickChip
import com.mindflow.designsystem.theme.MindFlowTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Ray 问答页。交互与 PC `src/components/RayView.tsx` 对齐：
 *
 * - 空状态：问候语 + 3 个快捷 chip + 输入卡；
 * - 会话：用户气泡在右、Ray 回答在左，回答内联 `[n]` 可点击；
 * - 引用：回答下方列出「笔记 · 页面 · 节点」，点击回到对应页面 / 节点并高亮；
 * - 生成中：「生成中…」+ 停止按钮；失败：回答正文显示错误原因并给出「重试」；
 * - 未配置模型 / 请求失败：顶部横幅说明原因并提供「去设置」。
 *
 * 本轮改造（WO-4）对应 `IMPROVEMENTS.md`：
 * - §2.6 顶栏：左侧 40dp 圆形按钮开会话抽屉、标题 `titleLg`、右侧 40dp 设置按钮；
 * - §2.6 空状态：问候语 `docTitle` 26sp + 3 个 `MindFlowQuickChip`（只填入输入框）；
 * - §2.6 消息气泡：用户消息右对齐 `accentSoft` 底、圆角 16dp（左上 4dp）；
 * - §3 F5 / §3.8 检索范围选择器：笔记 + 各知识库，全部取消时禁止发送；
 * - §3 F5 / §3.10 会话历史抽屉：见 `RaySessionDrawer.kt`；
 * - §3.5 输入区：按 §1.4 的 `MindFlowComposer` 规范重做。
 *
 * 新增参数都带默认值，未接线的调用方（旧签名）行为不变。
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
    /** 会话列表（新→旧）。对应 §3 F5 的多会话。 */
    raySessions: List<RaySession> = emptyList(),
    /** 当前会话 id。 */
    rayCurrentId: String = "",
    /** 新建会话（抽屉里的 `+`）。 */
    onNewRaySession: () -> Unit = {},
    /** 切换到指定会话。 */
    onSwitchRaySession: (String) -> Unit = {},
    /** 删除指定会话（抽屉里二次确认后触发）。 */
    onDeleteRaySession: (String) -> Unit = {},
    /** 检索范围是否包含笔记。 */
    rayScopeNotes: Boolean = true,
    /** 检索范围包含的知识库 id。 */
    rayScopeKbIds: Set<String> = emptySet(),
    /** 切换「笔记」范围。 */
    onToggleRayScopeNotes: () -> Unit = {},
    /** 切换某个知识库范围。 */
    onToggleRayScopeKb: (String) -> Unit = {},
    /** 全选 / 全不选知识库。 */
    onSetRayScopeAllKbs: (Boolean) -> Unit = {},
    /** 知识库列表，用于范围选择器。 */
    kbList: List<KbMeta> = emptyList(),
) {
    val colors = MindFlowTheme.colors
    val listState = rememberLazyListState()
    val lastLength = messages.lastOrNull()?.content?.length ?: 0
    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    // 输入框状态提升到页面级：空状态的快捷 chip 只负责「填入」，不直接发送。
    var input by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(messages.size, lastLength, streaming) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex)
    }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(2400)
            onNoticeShown()
        }
    }
    // 抽屉打开时拦截返回键（MindFlowDrawer 自身不处理）。
    BackHandler(enabled = drawerOpen) { drawerOpen = false }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background),
        ) {
            RayTopBar(
                onOpenSessions = { drawerOpen = true },
                onOpenSettings = onOpenSettings,
            )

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
                    onFillQuestion = { input = it },
                    modifier = Modifier.weight(1f),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(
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
                value = input,
                onValueChange = { input = it },
                streaming = streaming,
                modelSettings = modelSettings,
                pageCount = pageCount,
                scopeNotes = rayScopeNotes,
                scopeKbIds = rayScopeKbIds,
                kbList = kbList,
                onToggleScopeNotes = onToggleRayScopeNotes,
                onToggleScopeKb = onToggleRayScopeKb,
                onSetScopeAllKbs = onSetRayScopeAllKbs,
                onAsk = onAsk,
                onStop = onStop,
                onOpenSettings = onOpenSettings,
            )
        }

        RaySessionDrawer(
            visible = drawerOpen,
            sessions = raySessions,
            currentId = rayCurrentId,
            onDismiss = { drawerOpen = false },
            onNewSession = {
                onNewRaySession()
                drawerOpen = false
            },
            onSelect = { id ->
                onSwitchRaySession(id)
                drawerOpen = false
            },
            onDelete = onDeleteRaySession,
        )
    }
}

/** §2.6：Ray 顶栏 —— 左侧圆形按钮开会话抽屉，标题 `titleLg`，右侧圆形设置按钮。 */
@Composable
private fun RayTopBar(onOpenSessions: () -> Unit, onOpenSettings: () -> Unit) {
    val colors = MindFlowTheme.colors
    val sizes = MindFlowTheme.sizes
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(sizes.topBarHeight)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MindFlowCircleIconButton(
                onClick = onOpenSessions,
                contentDescription = "会话历史",
            ) {
                BrandIcon(
                    resId = BrandIcons.More,
                    contentDescription = null,
                    tint = colors.ink2,
                    size = sizes.iconMd,
                )
            }
            Text(
                text = "Ray",
                color = colors.ink,
                style = MindFlowTheme.typography.titleLg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            MindFlowCircleIconButton(
                onClick = onOpenSettings,
                contentDescription = "设置",
            ) {
                BrandIcon(
                    resId = BrandIcons.Settings,
                    contentDescription = null,
                    tint = colors.ink2,
                    size = sizes.iconMd,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
    }
}

/** §2.6：错误 / 提示横幅 —— pill 高 28dp、`surfaceSunken` 底、6dp 圆点 + `caption` 11sp。 */
@Composable
private fun RayBanner(
    message: String,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val pill = RoundedCornerShape(MindFlowTheme.radii.pill)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(28.dp)
                .clip(pill)
                .background(colors.surfaceSunken)
                .clickable(role = Role.Button, onClick = onOpenSettings)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(6.dp).background(colors.accent, CircleShape))
            Text(
                text = message,
                color = colors.ink2,
                style = MindFlowTheme.typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text = "去设置",
                color = colors.accentDeep,
                style = MindFlowTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
        Text(
            text = "关闭",
            color = colors.muted,
            style = MindFlowTheme.typography.caption,
            modifier = Modifier
                .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
}

/** 空状态的 3 个快捷 chip：点击只把问题填进输入框，不直接发送。 */
private val RAY_SUGGESTIONS = listOf(
    Triple("问问我的笔记", "帮我梳理一下我的笔记里都讲了什么？", BrandIcons.AiChat),
    Triple("总结当前页面", "总结当前页面", BrandIcons.Reading),
    Triple("生成思维导图", "把当前页面整理成思维导图大纲", BrandIcons.Mindmap),
)

/** §2.6：空状态 —— 问候语 `docTitle` 26sp + 3 个 `MindFlowQuickChip`。 */
@Composable
private fun RayHome(
    pageCount: Int,
    modelReady: Boolean,
    onFillQuestion: (String) -> Unit,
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
                .clip(RoundedCornerShape(MindFlowTheme.radii.pill))
                .background(colors.surface2)
                .border(
                    BorderStroke(MindFlowTheme.strokes.hairline, colors.border),
                    RoundedCornerShape(MindFlowTheme.radii.pill),
                )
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
        Text(
            text = "你好，我是 Ray",
            color = colors.ink,
            style = MindFlowTheme.typography.docTitle.copy(fontWeight = FontWeight.Normal),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (modelReady) {
                "基于笔记内容回答，并在句末标注 [编号] 引用；点击引用可回到对应页面或节点。"
            } else {
                "还没有配置模型。请先到「设置 → 模型」填写服务商、模型名与 API Key。"
            },
            color = colors.muted,
            style = MindFlowTheme.typography.bodyLg.copy(lineHeight = 20.sp),
            modifier = Modifier.widthIn(max = 380.dp),
        )
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RAY_SUGGESTIONS.forEach { (label, prompt, icon) ->
                MindFlowQuickChip(
                    text = label,
                    iconRes = icon,
                    onClick = { onFillQuestion(prompt) },
                )
            }
        }
    }
}

/** §2.6：用户消息右对齐 `accentSoft` 底、圆角 16dp（左上 4dp）。 */
@Composable
private fun RayUserMessage(message: RayMessage) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(
        topStart = MindFlowTheme.radii.xs,
        topEnd = MindFlowTheme.radii.xxl,
        bottomEnd = MindFlowTheme.radii.xxl,
        bottomStart = MindFlowTheme.radii.xxl,
    )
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
                .clip(shape)
                .background(colors.accentSoft)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        )
    }
}

/** §2.6：Ray 消息左对齐、无底片（头像 + 文字）。 */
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
                            .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/** §2.6：引用 chip —— `surfaceSunken` pill。 */
@Composable
private fun CitationChip(citation: RayCitation, onClick: () -> Unit) {
    val colors = MindFlowTheme.colors
    val pill = RoundedCornerShape(MindFlowTheme.radii.pill)
    Row(
        modifier = Modifier
            .clip(pill)
            .background(colors.surfaceSunken)
            .border(BorderStroke(MindFlowTheme.strokes.hairline, colors.surfaceSunkenBorder), pill)
            .clickable(role = Role.Button, onClick = onClick)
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

/**
 * §3.5：Ray 输入区，按 §1.4 的 `MindFlowComposer` 规范重做。
 *
 * - 24dp 圆角、`surfaceSunken` 底 + `surfaceSunkenBorder` 描边、最小高 96dp；
 * - 工具行左侧：模型 chip（pill 高 32dp、1dp 描边、未配置时 `warn` 圆点）+ 范围 chip；
 * - 工具行右侧：36dp 圆形发送按钮（`accentDeep`，由 `MindFlowComposer` 内置）；
 * - 生成中：`MindFlowComposer` 的发送按钮置灰，`trailing` 槽位显示
 *   36dp「停止」按钮（`danger` 描边 + `danger` 方块）。
 *
 * 检索范围全部取消时禁止发送，并在输入区下方给出 `warn` 提示（与 PC 一致）。
 */
@Composable
private fun RayComposer(
    value: String,
    onValueChange: (String) -> Unit,
    streaming: Boolean,
    modelSettings: ModelSettings,
    pageCount: Int,
    scopeNotes: Boolean,
    scopeKbIds: Set<String>,
    kbList: List<KbMeta>,
    onToggleScopeNotes: () -> Unit,
    onToggleScopeKb: (String) -> Unit,
    onSetScopeAllKbs: (Boolean) -> Unit,
    onAsk: (String) -> Unit,
    onStop: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val focusManager = LocalFocusManager.current
    val ready = modelSettings.isConfigured()
    val scopeSelected = scopeNotes || scopeKbIds.isNotEmpty()
    val canSend = value.isNotBlank() && !streaming && scopeSelected

    fun submit() {
        if (!canSend) return
        val question = value
        onValueChange("")
        focusManager.clearFocus()
        onAsk(question)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MindFlowComposer(
            value = value,
            onValueChange = onValueChange,
            placeholder = when {
                streaming -> "正在生成，可先停止…"
                !scopeSelected -> "请先选择检索范围（笔记或知识库）"
                else -> "有问题尽管问 Ray"
            },
            onSend = { submit() },
            sendEnabled = canSend,
            modifier = Modifier.fillMaxWidth(),
            leading = {
                RayModelChip(
                    modelSettings = modelSettings,
                    ready = ready,
                    onClick = onOpenSettings,
                )
                RayScopeChip(
                    pageCount = pageCount,
                    notes = scopeNotes,
                    kbIds = scopeKbIds,
                    kbList = kbList,
                    onToggleNotes = onToggleScopeNotes,
                    onToggleKb = onToggleScopeKb,
                    onSetAllKbs = onSetScopeAllKbs,
                )
            },
            trailing = {
                if (streaming) RayStopButton(onClick = onStop)
            },
        )
        if (!scopeSelected) {
            Text(
                text = "未选择检索范围：Ray 需要至少一篇笔记或一个知识库才能回答。",
                color = colors.warn,
                style = MindFlowTheme.typography.caption,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** §3.5：模型 chip —— pill 高 32dp、1dp 描边，未配置时前置 `warn` 圆点。 */
@Composable
private fun RayModelChip(
    modelSettings: ModelSettings,
    ready: Boolean,
    onClick: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val pill = RoundedCornerShape(MindFlowTheme.radii.pill)
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(pill)
            .border(BorderStroke(MindFlowTheme.strokes.hairline, colors.border), pill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!ready) {
            Box(Modifier.size(6.dp).background(colors.warn, CircleShape))
        }
        Text(
            text = if (ready) modelSettings.describe() else "未配置模型",
            color = colors.muted,
            style = MindFlowTheme.typography.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 150.dp),
        )
        BrandIcon(
            resId = BrandIcons.Chevron,
            contentDescription = null,
            tint = colors.faint,
            size = 10.dp,
        )
    }
}

/**
 * §3 F5 / §3.8：检索范围 chip + 下拉菜单。
 *
 * chip 文案：`笔记 · 4 篇` / `笔记 + 2 个知识库` / `2 个知识库` / `未选择范围`；
 * 菜单项：一个「笔记」开关 + 每个知识库一个开关 + 底部「全选 / 全不选」。
 */
@Composable
private fun RayScopeChip(
    pageCount: Int,
    notes: Boolean,
    kbIds: Set<String>,
    kbList: List<KbMeta>,
    onToggleNotes: () -> Unit,
    onToggleKb: (String) -> Unit,
    onSetAllKbs: (Boolean) -> Unit,
) {
    val colors = MindFlowTheme.colors
    val pill = RoundedCornerShape(MindFlowTheme.radii.pill)
    var open by remember { mutableStateOf(false) }
    val kbSelected = kbIds.size
    val label = when {
        notes && kbSelected > 0 -> "笔记 + $kbSelected 个知识库"
        notes -> "笔记 · $pageCount 篇"
        kbSelected > 0 -> "$kbSelected 个知识库"
        else -> "未选择范围"
    }
    val empty = !notes && kbSelected == 0

    Box {
        Row(
            modifier = Modifier
                .height(32.dp)
                .clip(pill)
                .border(
                    BorderStroke(
                        MindFlowTheme.strokes.hairline,
                        if (empty) colors.warn else colors.border,
                    ),
                    pill,
                )
                .clickable(role = Role.Button) { open = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BrandIcon(
                resId = if (kbSelected > 0) BrandIcons.KnowledgeBase else BrandIcons.Note,
                contentDescription = null,
                tint = if (empty) colors.warn else colors.muted,
                size = 12.dp,
            )
            Text(
                text = label,
                color = if (empty) colors.warn else colors.muted,
                style = MindFlowTheme.typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp),
            )
            BrandIcon(
                resId = BrandIcons.Chevron,
                contentDescription = null,
                tint = colors.faint,
                size = 10.dp,
            )
        }

        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.width(260.dp),
        ) {
            DropdownMenuItem(
                text = {
                    ScopeMenuLabel(
                        title = "笔记",
                        subtitle = "$pageCount 篇可检索",
                    )
                },
                onClick = onToggleNotes,
                trailingIcon = { ScopeSwitch(checked = notes) },
            )
            kbList.forEach { kb ->
                DropdownMenuItem(
                    text = {
                        ScopeMenuLabel(
                            title = kb.name,
                            subtitle = "${kb.sourceCount} 条资料",
                        )
                    },
                    onClick = { onToggleKb(kb.id) },
                    trailingIcon = { ScopeSwitch(checked = kb.id in kbIds) },
                )
            }
            if (kbList.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.rowDivider))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = "全选",
                        color = colors.accentDeep,
                        style = MindFlowTheme.typography.control,
                        modifier = Modifier
                            .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                            .clickable { onSetAllKbs(true) }
                            .padding(vertical = 6.dp),
                    )
                    Text(
                        text = "全不选",
                        color = colors.muted,
                        style = MindFlowTheme.typography.control,
                        modifier = Modifier
                            .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                            .clickable { onSetAllKbs(false) }
                            .padding(vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScopeMenuLabel(title: String, subtitle: String) {
    val colors = MindFlowTheme.colors
    Column {
        Text(
            text = title,
            color = colors.ink,
            style = MindFlowTheme.typography.control,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            color = colors.faint,
            style = MindFlowTheme.typography.micro,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 菜单项右侧开关。点击由整行 `DropdownMenuItem` 处理，这里只负责显示。 */
@Composable
private fun ScopeSwitch(checked: Boolean) {
    val colors = MindFlowTheme.colors
    Switch(
        checked = checked,
        onCheckedChange = null,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onAccent,
            checkedTrackColor = colors.accentDeep,
            uncheckedThumbColor = colors.surface,
            uncheckedTrackColor = colors.surface3,
        ),
    )
}

/** §3.5：生成中的「停止」按钮 —— 36dp 圆形、`danger` 描边 + `danger` 方块。 */
@Composable
private fun RayStopButton(onClick: () -> Unit) {
    val colors = MindFlowTheme.colors
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .border(BorderStroke(MindFlowTheme.strokes.hairline, colors.danger), CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.danger),
        )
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
