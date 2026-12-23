package com.mindflow.app.pages

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.kb.KbIngest
import com.mindflow.app.kb.KbMeta
import com.mindflow.app.kb.KbSearch
import com.mindflow.app.kb.KbSource
import com.mindflow.app.kb.KbSourceKind
import com.mindflow.app.kb.KbSourceStatus
import com.mindflow.app.shell.IconTap
import com.mindflow.app.shell.MindFlowViewModel
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.component.MindFlowCircleIconButton
import com.mindflow.designsystem.component.MindFlowGhostButton
import com.mindflow.designsystem.component.MindFlowPrimaryButton
import com.mindflow.designsystem.component.MindFlowTextChipRow
import com.mindflow.designsystem.theme.MindFlowTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 资料库（知识库 → 资料库页签）。
 *
 * 与 PC `KnowledgeBaseView` 的资料库页签对齐：导入本地文件 / 网页链接 / 粘贴文本，
 * 列出资料与解析状态，点开查看正文，删除资料；顶部搜索框直接验证 BM25 检索。
 *
 * 数据落在 `filesDir/kb/`，与 PC 的 IndexedDB 记录同字段，因此可以随 `/sync-api`
 * 在 Windows / Linux / Android 之间同步。
 */
@Composable
fun KbScreen(
    viewModel: MindFlowViewModel,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val context = LocalContext.current
    val sources = viewModel.kbSources
    val meta = viewModel.kbMeta

    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<KbSearch.KbHit>>(emptyList()) }
    var addOpen by remember { mutableStateOf(false) }
    var pasteOpen by remember { mutableStateOf(false) }
    var urlOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<KbSource?>(null) }
    var pendingDelete by remember { mutableStateOf<KbSource?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var typeFilter by remember { mutableStateOf(KbTypeFilter.All) }
    var kbNameAction by remember { mutableStateOf<KbNameAction?>(null) }
    var kbNameInput by remember { mutableStateOf("") }
    var confirmDeleteKb by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.importKbFile(uri)
        }
    }

    // 检索输入防抖 200ms，与 PC 的即时检索手感一致
    LaunchedEffect(query) {
        if (query.isBlank()) {
            hits = emptyList()
            return@LaunchedEffect
        }
        delay(200)
        hits = withContext(Dispatchers.Default) { viewModel.searchKb(query) }
    }

    // ViewModel 的一次性提示（导入结果 / 解析失败原因）
    LaunchedEffect(viewModel.kbMessage) {
        message = viewModel.kbMessage
        if (message != null) viewModel.clearKbMessage()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        KbHeader(
            name = meta.name,
            count = sources.size,
            kbList = viewModel.kbList,
            currentId = viewModel.kbCurrentId,
            onSelectKb = viewModel::selectKb,
            onCreateKb = {
                kbNameInput = ""
                kbNameAction = KbNameAction.Create
            },
            onRenameKb = {
                kbNameInput = meta.name
                kbNameAction = KbNameAction.Rename
            },
            onDeleteKb = { confirmDeleteKb = true },
            onSettings = viewModel::openSettings,
        )

        KbSearchBox(
            query = query,
            onQueryChange = { query = it },
            onClear = { query = "" },
        )

        if (query.isBlank()) {
            KbTypeFilterRow(
                selected = typeFilter,
                onSelect = { typeFilter = it },
                sources = sources,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                query.isNotBlank() -> KbHitList(
                    query = query,
                    hits = hits,
                    onOpenSource = { sourceId ->
                        preview = sources.firstOrNull { it.id == sourceId }
                    },
                )

                sources.isEmpty() -> KbEmptyState(
                    onPickFile = { picker.launch(arrayOf("*/*")) },
                    onPaste = { pasteOpen = true },
                    onUrl = { urlOpen = true },
                )

                else -> {
                    val visible = typeFilter.apply(sources)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(MindFlowTheme.spacing.md),
                    ) {
                        items(visible, key = { it.id }) { source ->
                            KbSourceRow(
                                source = source,
                                chunkCount = viewModel.chunksOf(source.id),
                                onOpen = { preview = source },
                                onDelete = { pendingDelete = source },
                            )
                        }
                        item {
                            Text(
                                text = "资料正文与片段随账户同步到服务器；未登录时只保存在本机。",
                                color = colors.faint,
                                style = MindFlowTheme.typography.caption.copy(lineHeight = 16.sp),
                                modifier = Modifier.padding(
                                    top = MindFlowTheme.spacing.sm,
                                    start = 4.dp,
                                ),
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            message?.let { text ->
                Text(
                    text = text,
                    color = if (text.contains("失败") || text.contains("无法")) colors.danger else colors.ink2,
                    style = MindFlowTheme.typography.caption.copy(lineHeight = 17.sp),
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            MindFlowPrimaryButton(
                text = if (viewModel.kbBusy) "导入中…" else "添加资料",
                enabled = !viewModel.kbBusy,
                onClick = { addOpen = true },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (addOpen) {
        KbAddDialog(
            onDismiss = { addOpen = false },
            onPickFile = {
                addOpen = false
                picker.launch(arrayOf("*/*"))
            },
            onPaste = {
                addOpen = false
                pasteOpen = true
            },
            onUrl = {
                addOpen = false
                urlOpen = true
            },
        )
    }

    if (pasteOpen) {
        KbPasteDialog(
            onDismiss = { pasteOpen = false },
            onImport = { title, text ->
                pasteOpen = false
                viewModel.importKbText(title, text)
            },
        )
    }

    if (urlOpen) {
        KbUrlDialog(
            onDismiss = { urlOpen = false },
            onImport = { url ->
                urlOpen = false
                viewModel.importKbUrl(url)
            },
        )
    }

    preview?.let { source ->
        KbPreviewDialog(source = source, onDismiss = { preview = null })
    }

    pendingDelete?.let { source ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除资料", style = MindFlowTheme.typography.brand) },
            text = {
                Text(
                    text = "确定删除「${source.title}」？该资料的检索片段会一起删除，且不可撤销。",
                    color = colors.ink2,
                    style = MindFlowTheme.typography.control.copy(lineHeight = 20.sp),
                )
            },
            confirmButton = {
                Text(
                    text = "删除",
                    color = colors.danger,
                    style = MindFlowTheme.typography.control,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            message = viewModel.deleteKbSource(source.id)
                            pendingDelete = null
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            },
            dismissButton = {
                Text(
                    text = "取消",
                    color = colors.muted,
                    style = MindFlowTheme.typography.control,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { pendingDelete = null }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            },
            containerColor = colors.surface,
        )
    }

    // 新建 / 重命名知识库（对应 PC 的 CreateKbModal / KbSidebar 重命名）
    kbNameAction?.let { action ->
        AlertDialog(
            onDismissRequest = { kbNameAction = null },
            title = {
                Text(
                    text = if (action == KbNameAction.Create) "新建知识库" else "重命名知识库",
                    style = MindFlowTheme.typography.titleMd,
                )
            },
            text = {
                BasicTextField(
                    value = kbNameInput,
                    onValueChange = { kbNameInput = it.take(40) },
                    singleLine = true,
                    textStyle = MindFlowTheme.typography.bodyLg.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.accentDeep),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(MindFlowTheme.radii.lg))
                        .background(colors.surfaceSunken)
                        .border(
                            1.dp,
                            colors.surfaceSunkenBorder,
                            RoundedCornerShape(MindFlowTheme.radii.lg),
                        )
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    decorationBox = { inner ->
                        if (kbNameInput.isEmpty()) {
                            Text(
                                text = "知识库名称",
                                color = colors.faint,
                                style = MindFlowTheme.typography.bodyLg,
                            )
                        }
                        inner()
                    },
                )
            },
            confirmButton = {
                Text(
                    text = "确定",
                    color = if (kbNameInput.isBlank()) colors.faint else colors.accentDeep,
                    style = MindFlowTheme.typography.control,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                        .clickable(enabled = kbNameInput.isNotBlank()) {
                            val name = kbNameInput.trim()
                            when (action) {
                                KbNameAction.Create -> viewModel.createKb(name)
                                KbNameAction.Rename -> viewModel.renameKb(viewModel.kbCurrentId, name)
                            }
                            kbNameAction = null
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            },
            dismissButton = {
                Text(
                    text = "取消",
                    color = colors.muted,
                    style = MindFlowTheme.typography.control,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                        .clickable { kbNameAction = null }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            },
            containerColor = colors.surface,
        )
    }

    if (confirmDeleteKb) {
        AlertDialog(
            onDismissRequest = { confirmDeleteKb = false },
            title = { Text("删除知识库", style = MindFlowTheme.typography.titleMd) },
            text = {
                Text(
                    text = "确定删除「${meta.name}」？该库的资料、检索片段与问答记录会一起删除，且不可撤销。",
                    color = colors.ink2,
                    style = MindFlowTheme.typography.bodyLg,
                )
            },
            confirmButton = {
                Text(
                    text = "删除",
                    color = colors.danger,
                    style = MindFlowTheme.typography.control,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                        .clickable {
                            message = viewModel.deleteKb(viewModel.kbCurrentId)
                            confirmDeleteKb = false
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            },
            dismissButton = {
                Text(
                    text = "取消",
                    color = colors.muted,
                    style = MindFlowTheme.typography.control,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                        .clickable { confirmDeleteKb = false }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            },
            containerColor = colors.surface,
        )
    }
}

/** 知识库重命名 / 新建弹窗的动作。 */
private enum class KbNameAction { Create, Rename }

/** 资料类型筛选（IMPROVEMENTS.md §2.7）。 */
private enum class KbTypeFilter(val label: String) {
    All("全部"),
    Text("文本"),
    Doc("文档"),
    Image("图片"),
    Url("网页"),
    ;

    fun apply(sources: List<KbSource>): List<KbSource> = when (this) {
        All -> sources
        Text -> sources.filter { it.kind == KbSourceKind.TEXT || it.kind == KbSourceKind.TXT || it.kind == KbSourceKind.MD }
        Doc -> sources.filter { it.kind == KbSourceKind.PDF || it.kind == KbSourceKind.DOCX }
        Image -> sources.filter { it.kind == KbSourceKind.IMAGE }
        Url -> sources.filter { it.kind == KbSourceKind.URL }
    }
}

/** 类型筛选行：纯文字 chip，选中 `accentDeep`（§3.7）。 */
@Composable
private fun KbTypeFilterRow(
    selected: KbTypeFilter,
    onSelect: (KbTypeFilter) -> Unit,
    sources: List<KbSource>,
) {
    val options = remember(sources) {
        val kinds = sources.map { it.kind }.toSet()
        buildList {
            add(KbTypeFilter.All)
            if (kinds.any { it == KbSourceKind.TEXT || it == KbSourceKind.TXT || it == KbSourceKind.MD }) {
                add(KbTypeFilter.Text)
            }
            if (kinds.any { it == KbSourceKind.PDF || it == KbSourceKind.DOCX }) {
                add(KbTypeFilter.Doc)
            }
            if (kinds.contains(KbSourceKind.IMAGE)) add(KbTypeFilter.Image)
            if (kinds.contains(KbSourceKind.URL)) add(KbTypeFilter.Url)
        }
    }
    if (options.size <= 1) return
    MindFlowTextChipRow(
        options = options.map { it to it.label },
        selected = selected,
        onSelect = onSelect,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

/**
 * 知识库顶栏（IMPROVEMENTS.md §2.7）。
 *
 * 标题点击展开知识库切换菜单：列出全部知识库、新建 / 重命名 / 删除当前库。
 * 对应 PC 的 `KbSidebar`（多知识库列表 + 新建 / 重命名 / 删除）。
 */
@Composable
private fun KbHeader(
    name: String,
    count: Int,
    kbList: List<KbMeta>,
    currentId: String,
    onSelectKb: (String) -> Unit,
    onCreateKb: () -> Unit,
    onRenameKb: () -> Unit,
    onDeleteKb: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(MindFlowTheme.sizes.topBarHeight)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(MindFlowTheme.radii.lg))
                    .background(colors.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                BrandIcon(
                    resId = BrandIcons.KnowledgeBase,
                    contentDescription = null,
                    tint = colors.accentDeep,
                    size = 19.dp,
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(MindFlowTheme.radii.md))
                        .clickable { menuOpen = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = name,
                            color = colors.ink,
                            style = MindFlowTheme.typography.titleLg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "$count 条资料 · 本地索引，可随账户同步",
                            color = colors.muted,
                            style = MindFlowTheme.typography.caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BrandIcon(
                        resId = BrandIcons.Chevron,
                        contentDescription = null,
                        tint = colors.faint,
                        size = 14.dp,
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    modifier = Modifier
                        .widthIn(min = 200.dp)
                        .background(colors.raised),
                ) {
                    kbList.forEach { item ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = item.name,
                                    color = if (item.id == currentId) colors.accentDeep else colors.ink,
                                    style = MindFlowTheme.typography.control,
                                )
                            },
                            trailingIcon = {
                                if (item.id == currentId) {
                                    BrandIcon(
                                        resId = BrandIcons.Reading,
                                        contentDescription = null,
                                        tint = colors.accentDeep,
                                        size = 16.dp,
                                    )
                                }
                            },
                            onClick = {
                                menuOpen = false
                                onSelectKb(item.id)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("新建知识库", color = colors.ink, style = MindFlowTheme.typography.control) },
                        leadingIcon = {
                            BrandIcon(BrandIcons.Plus, null, tint = colors.ink2, size = 16.dp)
                        },
                        onClick = {
                            menuOpen = false
                            onCreateKb()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("重命名当前库", color = colors.ink, style = MindFlowTheme.typography.control) },
                        leadingIcon = {
                            BrandIcon(BrandIcons.Markdown, null, tint = colors.ink2, size = 16.dp)
                        },
                        onClick = {
                            menuOpen = false
                            onRenameKb()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("删除当前库", color = colors.danger, style = MindFlowTheme.typography.control) },
                        leadingIcon = {
                            BrandIcon(BrandIcons.Close, null, tint = colors.danger, size = 16.dp)
                        },
                        onClick = {
                            menuOpen = false
                            onDeleteKb()
                        },
                    )
                }
            }
            MindFlowCircleIconButton(onClick = onSettings, contentDescription = "设置") {
                BrandIcon(
                    resId = BrandIcons.Settings,
                    contentDescription = null,
                    tint = colors.ink2,
                    size = 20.dp,
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.divider),
        )
    }
}

@Composable
private fun KbSearchBox(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.lg)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(shape)
            .background(colors.surfaceSunken)
            .border(1.dp, colors.surfaceSunkenBorder, shape)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BrandIcon(
            resId = BrandIcons.Search,
            contentDescription = null,
            tint = colors.faint,
            size = 16.dp,
        )
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = "搜索资料内容（验证 BM25 检索）",
                    color = colors.faint,
                    style = MindFlowTheme.typography.bodyLg,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MindFlowTheme.typography.bodyLg.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accentDeep),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            IconTap(onClick = onClear, description = "清除") {
                BrandIcon(
                    resId = BrandIcons.Close,
                    contentDescription = null,
                    tint = colors.muted,
                    size = 16.dp,
                )
            }
        }
    }
}

@Composable
private fun KbSourceRow(
    source: KbSource,
    chunkCount: Int,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MindFlowTheme.radii.lg))
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MindFlowTheme.sizes.rowMd)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(MindFlowTheme.sizes.thumbSm)
                    .clip(RoundedCornerShape(MindFlowTheme.radii.lg))
                    .background(colors.surfaceSunken),
                contentAlignment = Alignment.Center,
            ) {
                BrandIcon(
                    resId = kindIcon(source.kind),
                    contentDescription = null,
                    tint = colors.muted,
                    size = 20.dp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = source.title,
                    color = colors.ink,
                    style = MindFlowTheme.typography.titleMd.copy(fontSize = 14.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(KbIngest.kindLabel(source.kind))
                        append(" · ")
                        append(if (source.status == KbSourceStatus.DONE) "$chunkCount 个片段" else statusLabel(source.status))
                        source.parsedAt?.let {
                            append(" · ")
                            append(SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(it)))
                        }
                    },
                    color = colors.muted,
                    style = MindFlowTheme.typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconTap(onClick = onDelete, description = "删除资料") {
                BrandIcon(
                    resId = BrandIcons.More,
                    contentDescription = null,
                    tint = colors.faint,
                    size = 16.dp,
                )
            }
        }
        source.warning?.let { warning ->
            Text(
                text = warning,
                color = colors.warn,
                style = MindFlowTheme.typography.caption.copy(lineHeight = 16.sp),
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
            )
        }
        source.error?.let { error ->
            Text(
                text = error,
                color = colors.danger,
                style = MindFlowTheme.typography.caption.copy(lineHeight = 16.sp),
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.rowDivider),
        )
    }
}

@Composable
private fun KbHitList(
    query: String,
    hits: List<KbSearch.KbHit>,
    onOpenSource: (String) -> Unit,
) {
    val colors = MindFlowTheme.colors
    if (hits.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "没有命中「$query」的片段",
                color = colors.muted,
                style = MindFlowTheme.typography.control,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "试试资料里的其它关键词。",
                color = colors.faint,
                style = MindFlowTheme.typography.micro,
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                text = "命中 ${hits.size} 个片段",
                color = colors.faint,
                style = MindFlowTheme.typography.micro,
                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
            )
        }
        items(hits, key = { it.chunk.id }) { hit ->
            val shape = RoundedCornerShape(MindFlowTheme.radii.lg)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.surface)
                    .border(1.dp, colors.border, shape)
                    .clickable { onOpenSource(hit.source.id) }
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = hit.source.title,
                        color = colors.ink,
                        style = MindFlowTheme.typography.control,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "%.2f".format(hit.score),
                        color = colors.faint,
                        style = MindFlowTheme.typography.micro,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = hit.snippet,
                    color = colors.ink2,
                    style = MindFlowTheme.typography.caption.copy(lineHeight = 18.sp),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun KbEmptyState(
    onPickFile: () -> Unit,
    onPaste: () -> Unit,
    onUrl: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BrandImage(
            resId = BrandAssets.RayEmpty,
            contentDescription = null,
            size = 120.dp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "资料库还是空的",
            color = colors.ink,
            style = MindFlowTheme.typography.emptyTitle.copy(fontSize = 17.sp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "导入 PDF、Word、Markdown、文本、图片或网页链接，\n导入后即可用 Ray 带着引用回答问题。",
            color = colors.muted,
            style = MindFlowTheme.typography.caption.copy(lineHeight = 19.sp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MindFlowGhostButton(text = "粘贴文本", onClick = onPaste)
            MindFlowGhostButton(text = "网页链接", onClick = onUrl)
            MindFlowPrimaryButton(text = "选择文件", onClick = onPickFile)
        }
    }
}

@Composable
private fun KbAddDialog(
    onDismiss: () -> Unit,
    onPickFile: () -> Unit,
    onPaste: () -> Unit,
    onUrl: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加资料", style = MindFlowTheme.typography.brand) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "支持 PDF / Word / Markdown / 文本 / 图片 / 网页链接；原文件会按账户上传到文件服务。",
                    color = colors.muted,
                    style = MindFlowTheme.typography.caption.copy(lineHeight = 18.sp),
                )
                MindFlowPrimaryButton(text = "从文件导入", onClick = onPickFile, modifier = Modifier.fillMaxWidth())
                MindFlowGhostButton(text = "粘贴文本", onClick = onPaste, modifier = Modifier.fillMaxWidth())
                MindFlowGhostButton(text = "网页链接", onClick = onUrl, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {},
        dismissButton = {
            Text(
                text = "取消",
                color = colors.muted,
                style = MindFlowTheme.typography.control,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        },
        containerColor = colors.surface,
    )
}

@Composable
private fun KbPasteDialog(
    onDismiss: () -> Unit,
    onImport: (String, String) -> Unit,
) {
    val colors = MindFlowTheme.colors
    var title by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("粘贴文本", style = MindFlowTheme.typography.brand) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KbField(value = title, placeholder = "标题（可留空）", onValueChange = { title = it })
                KbField(
                    value = text,
                    placeholder = "粘贴正文内容…",
                    onValueChange = { text = it },
                    singleLine = false,
                    minHeight = 120.dp,
                )
            }
        },
        confirmButton = {
            Text(
                text = "导入",
                color = if (text.isBlank()) colors.faint else colors.accentDeep,
                style = MindFlowTheme.typography.control,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = text.isNotBlank()) { onImport(title, text) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        },
        dismissButton = {
            Text(
                text = "取消",
                color = colors.muted,
                style = MindFlowTheme.typography.control,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        },
        containerColor = colors.surface,
    )
}

@Composable
private fun KbUrlDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    val colors = MindFlowTheme.colors
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("网页链接", style = MindFlowTheme.typography.brand) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                KbField(
                    value = url,
                    placeholder = "https://…",
                    onValueChange = { url = it },
                    keyboardType = KeyboardType.Uri,
                )
                Text(
                    text = "抓取受目标站点跨域限制；失败时仍会保留标题与链接并给出提示。",
                    color = colors.faint,
                    style = MindFlowTheme.typography.micro.copy(lineHeight = 15.sp),
                )
            }
        },
        confirmButton = {
            Text(
                text = "导入",
                color = if (url.isBlank()) colors.faint else colors.accentDeep,
                style = MindFlowTheme.typography.control,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = url.isNotBlank()) { onImport(url) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        },
        dismissButton = {
            Text(
                text = "取消",
                color = colors.muted,
                style = MindFlowTheme.typography.control,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        },
        containerColor = colors.surface,
    )
}

@Composable
private fun KbPreviewDialog(
    source: KbSource,
    onDismiss: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = source.title,
                    color = colors.ink,
                    style = MindFlowTheme.typography.brand,
                )
                Text(
                    text = "${KbIngest.kindLabel(source.kind)} · ${statusLabel(source.status)}",
                    color = colors.faint,
                    style = MindFlowTheme.typography.micro,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .height(320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = source.text?.takeIf { it.isNotBlank() } ?: "（没有可显示的正文）",
                    color = colors.ink2,
                    style = MindFlowTheme.typography.caption.copy(lineHeight = 19.sp),
                )
            }
        },
        confirmButton = {
            Text(
                text = "关闭",
                color = colors.accentDeep,
                style = MindFlowTheme.typography.control,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        },
        containerColor = colors.surface,
    )
}

@Composable
private fun KbField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean = true,
    minHeight: androidx.compose.ui.unit.Dp = 0.dp,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.md)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (minHeight > 0.dp) Modifier.height(minHeight) else Modifier)
            .clip(shape)
            .background(colors.surface2)
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                color = colors.faint,
                style = MindFlowTheme.typography.control,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = MindFlowTheme.typography.control.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.accentDeep),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun kindIcon(kind: String): Int = when (kind) {
    "pdf", "docx" -> BrandIcons.Markdown
    "image" -> BrandIcons.Attachment
    "url" -> BrandIcons.Link
    else -> BrandIcons.Markdown
}

private fun statusLabel(status: String): String = when (status) {
    KbSourceStatus.QUEUED -> "排队中"
    KbSourceStatus.PARSING -> "解析中"
    KbSourceStatus.DONE -> "已解析"
    KbSourceStatus.FAILED -> "解析失败"
    else -> status
}
