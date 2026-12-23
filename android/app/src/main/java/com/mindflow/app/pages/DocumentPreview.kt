package com.mindflow.app.pages

import androidx.compose.foundation.BorderStroke
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.content.stats
import com.mindflow.app.notes.BlockGroup
import com.mindflow.app.notes.BlockType
import com.mindflow.app.notes.NoteMedia
import com.mindflow.app.search.NoteSearch
import com.mindflow.app.search.SearchJump
import com.mindflow.app.search.highlightedText
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowCircleIconButton
import com.mindflow.designsystem.component.MindFlowGhostButton
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Block
import com.mindflow.core.model.Page
import kotlinx.coroutines.launch

/**
 * 文档视图。
 *
 * 默认进入 Markdown 阅读模式，按 PC 的块语义渲染；顶部「阅读 / 编辑」
 * 可切回原有编辑入口。标题、正文和页面结构仍写回同一份 Page / Block 数据，
 * 渲染不生成副本，因此阅读与编辑不会丢内容。
 *
 * 对应 IMPROVEMENTS.md §2.5 / §3.3（F3 `/` 块菜单）/ §3.4（F4 格式工具条）。
 *
 * @param onInsertBlock 插入一个块类型；第二个参数是当前聚焦块的 id，
 *   没有聚焦块（焦点在根正文或尚未聚焦）时传 `null`，由调用方决定插入位置。
 * @param onToggleTodo 阅读态点击任务列表项时回调，参数是原始行内容
 *   （如 `- [ ] 待办`），由调用方在正文里定位并取反。
 * @param canUndo / [canRedo] / [onUndo] / [onRedo] 浮动工具条的撤销 / 重做：
 *   可用性由 ViewModel 的 canUndo/canRedo 驱动，撤销 / 重做动作本身在
 *   ViewModel（undo()/redo()），本条只负责透传。
 * @param onInsertMedia 用户在浮动工具条点了「图片 / 附件」并选好文件后回调
 *   `(uri, isImage)`；上传由上层完成（PageWorkspace → MindFlowApp →
 *   ViewModel.uploadNoteMedia），本函数拿到 URL 后在光标处插入对应的
 *   Markdown（`![alt](url)` / `[name](url)`）。失败时 Toast 提示，不静默。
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
    onInsertBlock: (BlockType, String?) -> Unit = { _, _ -> },
    onToggleTodo: (String) -> Unit = {},
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onInsertMedia: suspend (Uri, Boolean) -> Result<String> = { _, _ ->
        Result.failure(IllegalStateException("未接入文件上传"))
    },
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

    // ---- 格式工具条 / `/` 块菜单的状态 ------------------------------------
    // 可编辑正文不止一处（根正文 + 每个文本块的正文），工具条需要知道「当前
    // 编辑的是哪一处」以及它的选区，所以每个输入框把自己的读写句柄登记到
    // handles，并在获得焦点时把自己设为 activeFieldId。
    val handles = remember(page.id) { HashMap<String, BodyFieldHandle>() }
    var activeFieldId by rememberSaveable(page.id) { mutableStateOf(ROOT_BODY_FIELD) }
    var slashMenu by remember(page.id) { mutableStateOf<SlashMenuState?>(null) }

    // 当前聚焦的正文输入框 id（null = 没有正文输入框聚焦）。用它推导
    // 「是否有输入框聚焦」：聚焦后浮动工具条接管、文档内工具条隐藏，
    // 避免两套工具条同时出现。用 id 而不是共享布尔，是为了焦点在多个
    // 输入框之间移动时不会卡在 true（旧框失焦先报 false 会把布尔清掉）。
    var focusedFieldId by rememberSaveable(page.id) { mutableStateOf<String?>(null) }

    // 图片 / 附件选择器：DocumentPreview 只负责「选文件 → 回调上层」，
    // 上传由 onInsertMedia（ViewModel.uploadNoteMedia）完成，成功后拿到 URL
    // 再拼成 Markdown 插回当前聚焦字段的光标处。
    val mediaScope = rememberCoroutineScope()
    val context = LocalContext.current
    var pendingMediaIsImage by remember(page.id) { mutableStateOf(true) }

    /** 把一次编辑分发给保存回调，并顺带维护 `/` 菜单的查询串。 */
    fun handleBodyEdit(
        fieldId: String,
        previous: TextFieldValue,
        next: TextFieldValue,
        persist: (String) -> Unit,
    ) {
        persist(next.text)
        val open = slashMenu
        if (open == null) {
            // 只在「刚敲下一个字符」时判定，避免粘贴 / 光标移动误触发。
            if (next.text.length == previous.text.length + 1) {
                val at = next.selection.start - 1
                if (at >= 0 && at < next.text.length && next.text[at] == '/') {
                    slashMenu = SlashMenuState(fieldId, at, "")
                }
            }
            return
        }
        if (open.fieldId != fieldId) return
        if (open.anchor + 1 > next.text.length) {
            slashMenu = null
            return
        }
        val caret = next.selection.start.coerceIn(open.anchor + 1, next.text.length)
        val query = next.text.substring(open.anchor + 1, caret)
        // 查询串里出现空白 / 换行说明用户已经离开 `/xxx`，收起菜单。
        slashMenu = if (query.any { it.isWhitespace() }) null else open.copy(query = query)
    }

    fun applyFormat(action: FormatAction) {
        val handle = handles[activeFieldId] ?: handles[ROOT_BODY_FIELD] ?: return
        val current = handle.read()
        val next = if (action.linePrefix) {
            toggleLinePrefix(current, action.before)
        } else {
            wrapSelection(current, action.before, action.after, action.placeholder)
        }
        handle.write(next)
    }

    fun pickBlock(type: BlockType) {
        val state = slashMenu
        val handle = state?.let { handles[it.fieldId] }
        if (state != null && handle != null && state.anchor >= 0) {
            val current = handle.read()
            val end = (state.anchor + 1 + state.query.length).coerceAtMost(current.text.length)
            if (state.anchor < current.text.length && current.text[state.anchor] == '/') {
                val text = current.text.removeRange(state.anchor, end)
                handle.write(TextFieldValue(text, TextRange(state.anchor)))
            }
        }
        slashMenu = null
        focusManager.clearFocus()
        onInsertBlock(type, activeFieldId.takeIf { it != ROOT_BODY_FIELD })
    }

    /** 待办：切换光标所在行的 `- [ ] ` 前缀（有则去、无则加）。 */
    fun applyTodo() {
        val handle = handles[activeFieldId] ?: handles[ROOT_BODY_FIELD] ?: return
        handle.write(NoteMedia.insertLinePrefixAt(handle.read(), NoteMedia.todoSnippet()))
    }

    /** 标签：插入 `# ` 文本（不建标签索引，与 PC 一致）。 */
    fun applyTag() {
        val handle = handles[activeFieldId] ?: handles[ROOT_BODY_FIELD] ?: return
        handle.write(NoteMedia.insertAt(handle.read(), NoteMedia.tagSnippet("")))
    }

    /** 把上层上传成功后回调的 markdown 插回当前聚焦字段的光标处。 */
    fun insertMediaMarkdown(markdown: String) {
        val handle = handles[activeFieldId] ?: handles[ROOT_BODY_FIELD] ?: return
        handle.write(NoteMedia.insertAt(handle.read(), markdown))
    }

    // 文件选择器：拿到 Uri 后调用上层的 suspend 上传，Result 回传 URL。
    // 上传在 ViewModel 里走 Dispatchers.IO（A-02），这里只做结果处理。
    val mediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val isImage = pendingMediaIsImage
        val name = uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.substringAfterLast(':')
            ?.takeIf { it.isNotBlank() }
            ?: if (isImage) "图片" else "附件"
        mediaScope.launch {
            val result = onInsertMedia(uri, isImage)
            result
                .onSuccess { url ->
                    val markdown = if (isImage) {
                        NoteMedia.imageMarkdown(name, url)
                    } else {
                        NoteMedia.attachmentMarkdown(name, url)
                    }
                    insertMediaMarkdown(markdown)
                }
                .onFailure { error ->
                    Toast.makeText(
                        context,
                        error.message ?: "上传失败",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
        }
    }

    // 起系统文件选择器：图片限定 image 类型，附件接受任意文件。
    // 注意：注释里不要写 image 斜杠星号，Kotlin 的块注释可嵌套，会把后面整段吞掉。
    fun pickMedia(isImage: Boolean) {
        pendingMediaIsImage = isImage
        mediaPicker.launch(if (isImage) arrayOf("image/*") else arrayOf("*/*"))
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
                    // §2.5：阅读 / 编辑切换用 40dp 圆形按钮，选中态 accentSoft 底片。
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        MindFlowCircleIconButton(
                            onClick = { reading = true },
                            contentDescription = "阅读",
                            containerColor = if (reading) colors.accentSoft else colors.surfaceSunken,
                        ) {
                            BrandIcon(
                                resId = BrandIcons.Reading,
                                contentDescription = null,
                                tint = if (reading) colors.accentDeep else colors.ink2,
                                size = MindFlowTheme.sizes.iconMd,
                            )
                        }
                        MindFlowCircleIconButton(
                            onClick = { reading = false },
                            contentDescription = "编辑",
                            containerColor = if (!reading) colors.accentSoft else colors.surfaceSunken,
                        ) {
                            BrandIcon(
                                resId = BrandIcons.Markdown,
                                contentDescription = null,
                                tint = if (!reading) colors.accentDeep else colors.ink2,
                                size = MindFlowTheme.sizes.iconMd,
                            )
                        }
                    }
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
                        MarkdownBody(
                            markdown = body,
                            highlightTerms = highlightTerms,
                            onToggleTodo = onToggleTodo,
                        )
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
                    Spacer(Modifier.height(14.dp))

                    // §3.4 格式工具条：编辑态顶部，横向可滚动；末尾 `+` 打开块菜单。
                    // 聚焦输入框后隐藏——此时由键盘上方的浮动工具条接管，
                    // 两套工具条不同时出现。
                    if (focusedFieldId == null) {
                        Box(Modifier.fillMaxWidth()) {
                            FormatToolbar(
                                onAction = { action -> applyFormat(action) },
                                onOpenBlocks = {
                                    slashMenu = SlashMenuState(activeFieldId, -1, "")
                                },
                            )
                            SlashBlockMenu(
                                expanded = slashMenu != null,
                                query = slashMenu?.query.orEmpty(),
                                onQueryChange = { value ->
                                    slashMenu = slashMenu?.copy(query = value)
                                },
                                onDismiss = { slashMenu = null },
                                onPick = { type -> pickBlock(type) },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))

                    BodyField(
                        fieldId = ROOT_BODY_FIELD,
                        value = page.root.body.orEmpty(),
                        placeholder = "开始写正文，支持 # 标题、- 列表、> 引用、``` 代码块…",
                        textStyle = MindFlowTheme.typography.bodyLg.copy(color = colors.ink2),
                        minHeight = 140.dp,
                        handles = handles,
                        onActivate = { activeFieldId = it },
                        onValueChange = { previous, next ->
                            handleBodyEdit(
                                fieldId = ROOT_BODY_FIELD,
                                previous = previous,
                                next = next,
                                persist = onRootBodyChange,
                            )
                        },
                        onFocusChanged = { focused ->
                            if (focused) focusedFieldId = ROOT_BODY_FIELD
                            else if (focusedFieldId == ROOT_BODY_FIELD) focusedFieldId = null
                        },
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
                                handles = handles,
                                onActivate = { activeFieldId = it },
                                onBodyEdit = { fieldId, previous, next ->
                                    handleBodyEdit(
                                        fieldId = fieldId,
                                        previous = previous,
                                        next = next,
                                        persist = { onBlockBodyChange(fieldId, it) },
                                    )
                                },
                                onFieldFocusChanged = { fieldId, focused ->
                                    if (focused) focusedFieldId = fieldId
                                    else if (focusedFieldId == fieldId) focusedFieldId = null
                                },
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

        // 键盘感知的浮动格式工具条：只在编辑态且有正文输入框聚焦时出现。
        // align(BottomCenter) 定位，imePadding 由 MindFlowFormatBar 内部应用，
        // 键盘弹出时自动顶到键盘上沿；放在滚动 Column 之外，不会被滚走。
        if (!reading && focusedFieldId != null) {
            MindFlowFormatBar(
                canUndo = canUndo,
                canRedo = canRedo,
                onUndo = onUndo,
                onRedo = onRedo,
                onTodo = { applyTodo() },
                onTag = { applyTag() },
                onImage = { pickMedia(isImage = true) },
                onAttachment = { pickMedia(isImage = false) },
                onAction = { action -> applyFormat(action) },
                onOpenBlocks = {
                    slashMenu = SlashMenuState(activeFieldId, -1, "")
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/** 根正文的字段 id；块正文字段 id 直接用块 id，两者不会冲突。 */
private const val ROOT_BODY_FIELD = "root-body"

/**
 * 一处可编辑正文的读写句柄。
 *
 * 工具条与 `/` 块菜单在事件回调里通过它拿到当前 [TextFieldValue]（含选区）
 * 并写回，写回时同步调用保存回调，保持原有的防抖保存语义不变。
 */
private class BodyFieldHandle(
    val read: () -> TextFieldValue,
    val write: (TextFieldValue) -> Unit,
)

/** `/` 块菜单的打开状态；[anchor] 为 -1 表示由工具栏 `+` 打开，无需删字符。 */
private data class SlashMenuState(
    val fieldId: String,
    val anchor: Int,
    val query: String,
)

/**
 * 格式工具条。对应 IMPROVEMENTS.md §3.4（F4）。
 *
 * 横向可滚动，按钮 34dp 高、`surfaceSunken` 底、`radii.sm` 圆角；
 * 末尾分隔线后是 `+` 按钮，用于打开 `/` 块菜单。
 */
@Composable
private fun FormatToolbar(
    onAction: (FormatAction) -> Unit,
    onOpenBlocks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FormatAction.entries.forEach { action ->
            FormatToolButton(
                label = action.label,
                emphasis = action.emphasis,
                linkIcon = action.linkIcon,
                onClick = { onAction(action) },
            )
        }
        Box(
            Modifier
                .width(1.dp)
                .height(20.dp)
                .background(colors.divider),
        )
        Box(
            modifier = Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(radii.sm))
                .background(colors.accentSoft)
                .clickable(role = Role.Button, onClick = onOpenBlocks)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            BrandIcon(
                resId = BrandIcons.Plus,
                contentDescription = "插入块",
                tint = colors.accentDeep,
                size = 16.dp,
            )
        }
    }
}

@Composable
private fun FormatToolButton(
    label: String,
    emphasis: FormatEmphasis,
    linkIcon: Boolean,
    onClick: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    val style = MindFlowTheme.typography.control.copy(
        color = colors.ink2,
        fontWeight = when (emphasis) {
            FormatEmphasis.Bold -> FontWeight.Bold
            else -> FontWeight.Medium
        },
        fontStyle = if (emphasis == FormatEmphasis.Italic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = if (emphasis == FormatEmphasis.Strike) {
            TextDecoration.LineThrough
        } else {
            TextDecoration.None
        },
    )
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(radii.sm))
            .background(colors.surfaceSunken)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (linkIcon) {
            BrandIcon(
                resId = BrandIcons.Link,
                contentDescription = "链接",
                tint = colors.ink2,
                size = 16.dp,
            )
        } else {
            Text(text = label, style = style)
        }
    }
}

/**
 * `/` 块菜单。对应 IMPROVEMENTS.md §3.3（F3）。
 *
 * 内容来自 [BlockType.filter]，按 [BlockGroup] 分组；宽 ≤ 320dp、
 * 最高 60% 屏高，超出部分由 `DropdownMenu` 内部滚动。
 */
@Composable
private fun SlashBlockMenu(
    expanded: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onPick: (BlockType) -> Unit,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    val configuration = LocalConfiguration.current
    val maxHeight = (configuration.screenHeightDp * 0.6f).dp
    val items = remember(query) { BlockType.filter(query) }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(min = 240.dp, max = 320.dp)
            .heightIn(max = maxHeight),
        shape = RoundedCornerShape(radii.lg),
        containerColor = colors.surface,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BrandIcon(
                resId = BrandIcons.Search,
                contentDescription = null,
                tint = colors.faint,
                size = 14.dp,
            )
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MindFlowTheme.typography.bodyLg.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accentDeep),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp),
                decorationBox = { innerTextField ->
                    Box {
                        if (query.isEmpty()) {
                            Text(
                                text = "搜索块类型…",
                                color = colors.faint,
                                style = MindFlowTheme.typography.bodyLg,
                            )
                        }
                        innerTextField()
                    }
                },
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.divider),
        )

        if (items.isEmpty()) {
            Text(
                text = "没有匹配的块类型",
                color = colors.faint,
                style = MindFlowTheme.typography.caption,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            )
        }

        BlockGroup.entries.forEach { group ->
            val groupItems = items.filter { it.group == group }
            if (groupItems.isEmpty()) return@forEach
            Text(
                text = group.label,
                color = colors.faint,
                style = MindFlowTheme.typography.micro.copy(
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.sp,
                ),
                modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 4.dp),
            )
            groupItems.forEach { type ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = type.label,
                                color = colors.ink,
                                style = MindFlowTheme.typography.bodyLg,
                            )
                            Text(
                                text = type.description,
                                color = colors.faint,
                                style = MindFlowTheme.typography.caption,
                            )
                        }
                    },
                    onClick = { onPick(type) },
                )
            }
        }
    }
}

/**
 * 可编辑正文。
 *
 * 用 [TextFieldValue] 而不是 `String`，才能拿到选区并把格式工具条 / `/` 菜单的
 * 改写写回；保存回调仍然只收 `String`，与改造前一致。
 */
@Composable
private fun BodyField(
    fieldId: String,
    value: String,
    placeholder: String,
    textStyle: TextStyle,
    handles: MutableMap<String, BodyFieldHandle>,
    onActivate: (String) -> Unit,
    onValueChange: (TextFieldValue, TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = 0.dp,
    onFocusChanged: (Boolean) -> Unit = {},
) {
    val colors = MindFlowTheme.colors
    var field by remember(fieldId) { mutableStateOf(TextFieldValue(value)) }
    val interactionSource = remember(fieldId) { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()

    // 外部值变化（切页 / 插入块 / 撤销）时同步；输入过程中不覆盖，避免打断光标。
    LaunchedEffect(value) {
        if (!focused && value != field.text) {
            field = TextFieldValue(value, TextRange(value.length))
        }
    }
    LaunchedEffect(focused) {
        if (focused) onActivate(fieldId)
        onFocusChanged(focused)
    }
    SideEffect {
        handles[fieldId] = BodyFieldHandle(
            read = { field },
            write = { next ->
                val previous = field
                field = next
                onValueChange(previous, next)
            },
        )
    }

    BasicTextField(
        value = field,
        onValueChange = { next ->
            val previous = field
            field = next
            onValueChange(previous, next)
        },
        textStyle = textStyle,
        cursorBrush = SolidColor(colors.accentDeep),
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .then(if (minHeight > 0.dp) Modifier.heightIn(min = minHeight) else Modifier),
        decorationBox = { innerTextField ->
            Box {
                if (field.text.isEmpty()) {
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

/**
 * 用标记包裹选区；没有选区时插入 [placeholder] 并选中它。
 * 对应 PC `NoteEditor.tsx:299` 的 `wrapSelection`。
 */
internal fun wrapSelection(
    value: TextFieldValue,
    before: String,
    after: String = before,
    placeholder: String = "文本",
): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(start, text.length)
    val selected = text.substring(start, end).ifEmpty { placeholder }
    val nextText = text.substring(0, start) + before + selected + after + text.substring(end)
    val selectionStart = start + before.length
    return TextFieldValue(
        text = nextText,
        selection = TextRange(selectionStart, selectionStart + selected.length),
    )
}

/**
 * 切换光标所在行的行首标记（标题 / 列表 / 引用）；已有则去掉。
 * 对应 PC `NoteEditor.tsx:317` 的 `togglePrefix`。
 */
internal fun toggleLinePrefix(value: TextFieldValue, prefix: String): TextFieldValue {
    val text = value.text
    val caret = value.selection.max.coerceIn(0, text.length)
    val lineStart = if (caret == 0) 0 else text.lastIndexOf('\n', caret - 1) + 1
    val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
    val line = text.substring(lineStart, lineEnd)
    val nextLine = if (line.startsWith(prefix)) line.removePrefix(prefix) else prefix + line
    val delta = nextLine.length - line.length
    val nextText = text.substring(0, lineStart) + nextLine + text.substring(lineEnd)
    val nextCaret = (caret + delta).coerceIn(lineStart, lineStart + nextLine.length)
    return TextFieldValue(text = nextText, selection = TextRange(nextCaret))
}

/** 文本块在编辑态的视觉类型：普通 / 代码 / 引用。 */
private enum class BlockVisual { Plain, Code, Quote }

private fun blockVisualOf(body: String?): BlockVisual {
    val text = body?.trimStart().orEmpty()
    return when {
        text.startsWith("```") -> BlockVisual.Code
        text.startsWith(">") -> BlockVisual.Quote
        else -> BlockVisual.Plain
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
    // §2.5：docTitle 26sp Medium，行高 36sp。
    val style = MindFlowTheme.typography.docTitle.copy(
        color = colors.ink,
        fontWeight = FontWeight.Medium,
        lineHeight = 36.sp,
    )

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
private fun BlockEditor(
    block: Block,
    onTextChange: (String, String) -> Unit,
    handles: MutableMap<String, BodyFieldHandle>,
    onActivate: (String) -> Unit,
    onBodyEdit: (String, TextFieldValue, TextFieldValue) -> Unit,
    onFieldFocusChanged: (String, Boolean) -> Unit,
    depth: Int = 0,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    var focused by remember(block.id) { mutableStateOf(false) }
    val visual = blockVisualOf(block.body)
    val shape = RoundedCornerShape(radii.lg)
    val barColor = when {
        focused -> colors.accentDeep
        visual != BlockVisual.Plain -> colors.border
        else -> Color.Transparent
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = (depth * 14).dp),
    ) {
        // §2.5：块间距 10dp；聚焦块左侧 2dp accentDeep 竖条 + accentSoft 底片；
        // 代码块 / 引用块圆角 radii.lg、底 surfaceSunken、左侧 2dp border。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(shape)
                .background(
                    when {
                        focused -> colors.accentSoft
                        visual != BlockVisual.Plain -> colors.surfaceSunken
                        else -> Color.Transparent
                    },
                )
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(barColor),
            )
            Column(Modifier.weight(1f)) {
                BlockTitleField(
                    block = block,
                    onTextChange = { onTextChange(block.id, it) },
                    onFocusChanged = { focused = it },
                )
                Spacer(Modifier.height(2.dp))
                BodyField(
                    fieldId = block.id,
                    value = block.body.orEmpty(),
                    placeholder = "正文（可选）",
                    textStyle = MindFlowTheme.typography.bodyLg.copy(
                        color = colors.ink2,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                    ),
                    minHeight = 30.dp,
                    handles = handles,
                    onActivate = onActivate,
                    // 同步「哪个输入框在聚焦」给 focusedFieldId：浮动工具条的
                    // 显隐与文档内工具条的隐藏都依赖它。
                    onFocusChanged = {
                        focused = it
                        onFieldFocusChanged(block.id, it)
                    },
                    onValueChange = { previous, next ->
                        onBodyEdit(block.id, previous, next)
                    },
                )
            }
        }
        // 导图里新增的子节点同样出现在文档结构中，保持两视图同源。
        block.children.forEach { child ->
            BlockEditor(
                block = child,
                onTextChange = onTextChange,
                handles = handles,
                onActivate = onActivate,
                onBodyEdit = onBodyEdit,
                onFieldFocusChanged = onFieldFocusChanged,
                depth = depth + 1,
            )
        }
    }
}

/** 文本块标题（单行）；聚焦时点亮整块的 accentSoft 底片。 */
@Composable
private fun BlockTitleField(
    block: Block,
    onTextChange: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
) {
    val colors = MindFlowTheme.colors
    val interactionSource = remember(block.id) { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) { onFocusChanged(focused) }

    BasicTextField(
        value = block.text,
        onValueChange = onTextChange,
        textStyle = MindFlowTheme.typography.control.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.accentDeep),
        singleLine = true,
        interactionSource = interactionSource,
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
