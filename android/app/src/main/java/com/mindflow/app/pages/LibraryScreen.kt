package com.mindflow.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.shell.IconTap
import com.mindflow.app.shell.ShellDestination
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowGhostButton
import com.mindflow.designsystem.component.MindFlowPrimaryButton
import com.mindflow.designsystem.component.MindFlowSegmentedControl
import com.mindflow.designsystem.component.SegmentOption
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.LibraryOps
import com.mindflow.core.model.LibrarySort
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 页面 / 文件夹导航弹窗的请求，实际状态由外壳持有。 */
sealed interface LibraryDialog {
    /** 名称类弹窗（新建 / 重命名），与删除 / 移动弹窗分开处理。 */
    sealed interface NameTarget : LibraryDialog

    data class NewFolder(val parentId: String?) : NameTarget
    data class RenameFolder(val folder: Folder) : NameTarget
    data class RenamePage(val page: Page) : NameTarget
    data class DeletePage(val page: Page) : LibraryDialog
    data class DeleteFolder(val folder: Folder) : LibraryDialog
    data class MovePage(val page: Page) : LibraryDialog
    data class MoveFolder(val folder: Folder) : LibraryDialog
}

private sealed interface LibraryRow {
    val depth: Int

    data class FolderRow(
        val folder: Folder,
        override val depth: Int,
        val expanded: Boolean,
        val count: Int,
    ) : LibraryRow

    data class DocRow(
        val page: Page,
        override val depth: Int,
    ) : LibraryRow
}

/**
 * 页面 / 文件夹导航。层级与默认排序对齐 PC `DocSidebar`：
 * 同一父级下文件夹在前、页面在后，均按中文标题排序。
 *
 * 排序只改变列表展示（名称 / 最近打开），不写回库，也不引入 PC 没有的
 * 手动顺序字段；删除与移动的语义见 `LibraryOps`。
 */
@Composable
fun LibraryScreen(
    destination: ShellDestination,
    pages: List<Page>,
    folders: List<Folder>,
    activePageId: String?,
    collapsedFolders: Set<String>,
    sort: LibrarySort,
    onSortChange: (LibrarySort) -> Unit,
    onToggleFolder: (String) -> Unit,
    onOpenPage: (String) -> Unit,
    onCreatePage: (PageView, String?) -> Unit,
    onRequestNewFolder: (String?) -> Unit,
    onRequestRenameFolder: (Folder) -> Unit,
    onRequestRenamePage: (Page) -> Unit,
    onRequestDeletePage: (Page) -> Unit,
    onRequestDeleteFolder: (Folder) -> Unit,
    onRequestMovePage: (Page) -> Unit,
    onRequestMoveFolder: (Folder) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val collator = remember {
        val raw = Collator.getInstance(Locale.CHINA)
        Comparator<String> { a, b -> raw.compare(a, b) }
    }

    val rows = remember(pages, folders, collapsedFolders, sort, collator) {
        buildRows(
            parentId = null,
            depth = 0,
            docs = pages,
            folders = folders,
            collapsed = collapsedFolders,
            sort = sort,
            collator = collator,
        )
    }
    val recent = remember(pages) {
        pages
            .sortedByDescending { it.lastOpenedAt ?: it.updatedAt }
            .take(6)
    }
    val canDeletePage = pages.size > 1

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        if (pages.isEmpty() && folders.isEmpty()) {
            LibraryEmptyState(
                destination = destination,
                onCreatePage = { view -> onCreatePage(view, null) },
                onRequestNewFolder = { onRequestNewFolder(null) },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 12.dp,
                    bottom = 24.dp,
                ),
            ) {
                item {
                    LibraryHeader(
                        destination = destination,
                        pageCount = pages.size,
                        sort = sort,
                        onSortChange = onSortChange,
                        onRequestNewFolder = { onRequestNewFolder(null) },
                    )
                }

                if (recent.isNotEmpty()) {
                    item {
                        RecentPages(
                            pages = recent,
                            onOpenPage = onOpenPage,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                    }
                }

                items(rows, key = { row ->
                    when (row) {
                        is LibraryRow.FolderRow -> "folder-${row.folder.id}"
                        is LibraryRow.DocRow -> "doc-${row.page.id}"
                    }
                }) { row ->
                    when (row) {
                        is LibraryRow.FolderRow -> FolderRow(
                            row = row,
                            onToggle = { onToggleFolder(row.folder.id) },
                            onRequestNewFolder = onRequestNewFolder,
                            onRequestRenameFolder = onRequestRenameFolder,
                            onCreatePage = onCreatePage,
                            onRequestMove = { onRequestMoveFolder(row.folder) },
                            onRequestDelete = { onRequestDeleteFolder(row.folder) },
                        )
                        is LibraryRow.DocRow -> DocRow(
                            page = row.page,
                            depth = row.depth,
                            active = row.page.id == activePageId,
                            canDelete = canDeletePage,
                            onClick = { onOpenPage(row.page.id) },
                            onRequestRename = { onRequestRenamePage(row.page) },
                            onRequestMove = { onRequestMovePage(row.page) },
                            onRequestDelete = { onRequestDeletePage(row.page) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryHeader(
    destination: ShellDestination,
    pageCount: Int,
    sort: LibrarySort,
    onSortChange: (LibrarySort) -> Unit,
    onRequestNewFolder: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = if (destination == ShellDestination.KnowledgeBase) "知识库页面" else "全部页面",
                    color = colors.ink,
                    style = MindFlowTheme.typography.brand,
                )
                Text(
                    text = "$pageCount 个页面",
                    color = colors.faint,
                    style = MindFlowTheme.typography.caption,
                )
            }
            Spacer(Modifier.weight(1f))
            MindFlowGhostButton(
                text = "新建文件夹",
                onClick = onRequestNewFolder,
                leading = {
                    BrandIcon(
                        resId = BrandIcons.Folder,
                        contentDescription = null,
                        tint = colors.ink2,
                        size = 16.dp,
                    )
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "排序",
                color = colors.faint,
                style = MindFlowTheme.typography.micro.copy(letterSpacing = 1.sp),
            )
            Spacer(Modifier.weight(1f))
            MindFlowSegmentedControl(
                options = listOf(
                    SegmentOption(LibrarySort.Name, "名称"),
                    SegmentOption(LibrarySort.Recent, "最近打开"),
                ),
                selected = sort,
                onSelect = onSortChange,
                height = 28.dp,
            )
        }
    }
}

@Composable
private fun RecentPages(
    pages: List<Page>,
    onOpenPage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "最近打开",
            color = colors.faint,
            style = MindFlowTheme.typography.micro.copy(letterSpacing = 1.sp),
        )
        Spacer(Modifier.height(7.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            pages.forEach { page ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                        .background(colors.surface)
                        .border(1.dp, colors.border, RoundedCornerShape(MindFlowTheme.radii.sm))
                        .clickable { onOpenPage(page.id) }
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BrandIcon(
                        resId = if (page.view == PageView.Map) BrandIcons.Mindmap else BrandIcons.Markdown,
                        contentDescription = null,
                        tint = colors.ink3,
                        size = 15.dp,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = page.title.ifBlank { "未命名页面" },
                        color = colors.ink3,
                        style = MindFlowTheme.typography.control,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 160.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderRow(
    row: LibraryRow.FolderRow,
    onToggle: () -> Unit,
    onRequestNewFolder: (String?) -> Unit,
    onRequestRenameFolder: (Folder) -> Unit,
    onCreatePage: (PageView, String?) -> Unit,
    onRequestMove: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
            .padding(end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clickable(onClick = onToggle)
                .padding(start = (8 + row.depth * 14).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            BrandIcon(
                resId = BrandIcons.Chevron,
                contentDescription = null,
                tint = colors.muted,
                size = 13.dp,
                modifier = Modifier.rotate(if (row.expanded) 90f else 0f),
            )
            BrandIcon(
                resId = BrandIcons.Folder,
                contentDescription = null,
                tint = colors.ink2,
                size = 18.dp,
            )
            Text(
                text = row.folder.name,
                color = colors.ink,
                style = MindFlowTheme.typography.control,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (row.count > 0) {
                Text(
                    text = row.count.toString(),
                    color = colors.faint,
                    style = MindFlowTheme.typography.micro,
                )
            }
        }
        FolderMenu(
            folder = row.folder,
            onRequestRename = onRequestRenameFolder,
            onRequestNewFolder = onRequestNewFolder,
            onCreatePage = onCreatePage,
            onRequestMove = onRequestMove,
            onRequestDelete = onRequestDelete,
        )
    }
}

@Composable
private fun FolderMenu(
    folder: Folder,
    onRequestRename: (Folder) -> Unit,
    onRequestNewFolder: (String?) -> Unit,
    onCreatePage: (PageView, String?) -> Unit,
    onRequestMove: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconTap(
            onClick = { expanded = true },
            description = "文件夹操作",
            modifier = Modifier.size(36.dp),
        ) {
            BrandIcon(
                resId = BrandIcons.More,
                contentDescription = null,
                tint = colors.muted,
                size = 16.dp,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 180.dp)
                .background(colors.raised),
        ) {
            DropdownMenuItem(
                text = { Text("重命名", color = colors.ink, style = MindFlowTheme.typography.control) },
                onClick = {
                    expanded = false
                    onRequestRename(folder)
                },
            )
            DropdownMenuItem(
                text = { Text("新建子文件夹", color = colors.ink, style = MindFlowTheme.typography.control) },
                onClick = {
                    expanded = false
                    onRequestNewFolder(folder.id)
                },
            )
            DropdownMenuItem(
                text = { Text("新建导图页面", color = colors.ink, style = MindFlowTheme.typography.control) },
                onClick = {
                    expanded = false
                    onCreatePage(PageView.Map, folder.id)
                },
            )
            DropdownMenuItem(
                text = { Text("新建文档页面", color = colors.ink, style = MindFlowTheme.typography.control) },
                onClick = {
                    expanded = false
                    onCreatePage(PageView.Document, folder.id)
                },
            )
            DropdownMenuItem(
                text = { Text("移动到…", color = colors.ink, style = MindFlowTheme.typography.control) },
                onClick = {
                    expanded = false
                    onRequestMove()
                },
            )
            DropdownMenuItem(
                text = { Text("删除文件夹", color = colors.danger, style = MindFlowTheme.typography.control) },
                onClick = {
                    expanded = false
                    onRequestDelete()
                },
            )
        }
    }
}

@Composable
private fun DocRow(
    page: Page,
    depth: Int,
    active: Boolean,
    canDelete: Boolean,
    onClick: () -> Unit,
    onRequestRename: () -> Unit,
    onRequestMove: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
            .background(if (active) colors.surface3 else colors.background)
            .padding(end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clickable(onClick = onClick)
                .padding(start = (8 + depth * 14 + 20).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BrandIcon(
                resId = if (page.view == PageView.Map) BrandIcons.Mindmap else BrandIcons.Markdown,
                contentDescription = null,
                tint = colors.ink2,
                size = 18.dp,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = page.title.ifBlank { "未命名页面" },
                    color = colors.ink,
                    style = MindFlowTheme.typography.control,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${listTime(page.updatedAt)} · ${docSummary(page)}",
                    color = colors.faint,
                    style = MindFlowTheme.typography.micro,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box {
            IconTap(
                onClick = { menuExpanded = true },
                description = "页面操作",
                modifier = Modifier.size(36.dp),
            ) {
                BrandIcon(
                    resId = BrandIcons.More,
                    contentDescription = null,
                    tint = colors.muted,
                    size = 16.dp,
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                modifier = Modifier
                    .widthIn(min = 140.dp)
                    .background(colors.raised),
            ) {
                DropdownMenuItem(
                    text = { Text("重命名", color = colors.ink, style = MindFlowTheme.typography.control) },
                    onClick = {
                        menuExpanded = false
                        onRequestRename()
                    },
                )
                DropdownMenuItem(
                    text = { Text("移动到…", color = colors.ink, style = MindFlowTheme.typography.control) },
                    onClick = {
                        menuExpanded = false
                        onRequestMove()
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (canDelete) "删除页面" else "删除页面（至少保留一个）",
                            color = if (canDelete) colors.danger else colors.faint,
                            style = MindFlowTheme.typography.control,
                        )
                    },
                    enabled = canDelete,
                    onClick = {
                        menuExpanded = false
                        onRequestDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(
    destination: ShellDestination,
    onCreatePage: (PageView) -> Unit,
    onRequestNewFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val isKnowledgeBase = destination == ShellDestination.KnowledgeBase
    Column(
        modifier = modifier
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BrandImage(
            resId = BrandAssets.RayEmpty,
            contentDescription = null,
            size = null,
            modifier = Modifier.width(190.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (isKnowledgeBase) "知识库还没有页面" else "还没有页面",
            color = colors.ink,
            style = MindFlowTheme.typography.emptyTitle,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "新建导图或文档页面，内容会自动保存在本机。",
            color = colors.muted,
            style = MindFlowTheme.typography.body.copy(lineHeight = 21.sp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Column(
            modifier = Modifier.widthIn(max = 240.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MindFlowPrimaryButton(
                text = "新建导图页面",
                onClick = { onCreatePage(PageView.Map) },
                modifier = Modifier.fillMaxWidth(),
                leading = {
                    BrandIcon(
                        resId = BrandIcons.Mindmap,
                        contentDescription = null,
                        tint = colors.onAccent,
                        size = 18.dp,
                    )
                },
            )
            MindFlowGhostButton(
                text = "新建文档页面",
                onClick = { onCreatePage(PageView.Document) },
                modifier = Modifier.fillMaxWidth(),
                leading = {
                    BrandIcon(
                        resId = BrandIcons.Markdown,
                        contentDescription = null,
                        tint = colors.ink2,
                        size = 18.dp,
                    )
                },
            )
            MindFlowGhostButton(
                text = "新建文件夹",
                onClick = onRequestNewFolder,
                modifier = Modifier.fillMaxWidth(),
                leading = {
                    BrandIcon(
                        resId = BrandIcons.Folder,
                        contentDescription = null,
                        tint = colors.ink2,
                        size = 18.dp,
                    )
                },
            )
        }
    }
}

@Composable
fun LibraryNameDialog(
    dialog: LibraryDialog?,
    onDismiss: () -> Unit,
    onCreateFolder: (String, String?) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onRenamePage: (String, String) -> Unit,
) {
    val target = dialog as? LibraryDialog.NameTarget ?: return
    val colors = MindFlowTheme.colors
    val title = when (target) {
        is LibraryDialog.NewFolder -> "新建文件夹"
        is LibraryDialog.RenameFolder -> "重命名文件夹"
        is LibraryDialog.RenamePage -> "重命名页面"
    }
    val initial = when (target) {
        is LibraryDialog.NewFolder -> ""
        is LibraryDialog.RenameFolder -> target.folder.name
        is LibraryDialog.RenamePage -> target.page.title
    }
    val confirmLabel = if (target is LibraryDialog.NewFolder) "创建" else "保存"
    val maxLength = if (target is LibraryDialog.RenamePage) 200 else 80
    var value by remember(target) { mutableStateOf(initial) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val submit = {
        val name = value.trim()
        if (name.isNotEmpty()) {
            when (target) {
                is LibraryDialog.NewFolder -> onCreateFolder(name, target.parentId)
                is LibraryDialog.RenameFolder -> onRenameFolder(target.folder.id, name)
                is LibraryDialog.RenamePage -> onRenamePage(target.page.id, name)
            }
            onDismiss()
        }
    }

    LaunchedEffect(target) {
        runCatching { focusRequester.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                text = title,
                color = colors.ink,
                style = MindFlowTheme.typography.brand,
            )
        },
        text = {
            BasicTextField(
                value = value,
                onValueChange = { value = it.take(maxLength) },
                textStyle = MindFlowTheme.typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accentDeep),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        submit()
                        focusManager.clearFocus()
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .clip(RoundedCornerShape(MindFlowTheme.radii.md))
                    .background(colors.surface2)
                    .border(1.dp, colors.border, RoundedCornerShape(MindFlowTheme.radii.md))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            Text(
                                text = "名称",
                                color = colors.faint,
                                style = MindFlowTheme.typography.body,
                            )
                        }
                        inner()
                    }
                },
            )
        },
        confirmButton = {
            TextButton(onClick = submit, enabled = value.isNotBlank()) {
                Text(
                    text = confirmLabel,
                    color = if (value.isNotBlank()) colors.accentDeep else colors.faint,
                    style = MindFlowTheme.typography.control,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "取消",
                    color = colors.muted,
                    style = MindFlowTheme.typography.control,
                )
            }
        },
    )
}

/**
 * 删除页面 / 文件夹的二次确认。
 *
 * 与 PC 一致，文件夹删除后内容上移到父级而不是级联删除；弹窗写明影响数量，
 * 并说明备份文件不受影响。页面至少保留一个，菜单项在只剩一页时禁用。
 */
@Composable
fun LibraryDeleteDialog(
    dialog: LibraryDialog?,
    folders: List<Folder>,
    pages: List<Page>,
    onDismiss: () -> Unit,
    onDeletePage: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
) {
    val pageTarget = dialog as? LibraryDialog.DeletePage
    val folderTarget = dialog as? LibraryDialog.DeleteFolder
    if (pageTarget == null && folderTarget == null) return
    val colors = MindFlowTheme.colors
    val impact = remember(folderTarget?.folder?.id, folders, pages) {
        folderTarget?.let { LibraryOps.folderImpact(folders, pages, it.folder.id) }
    }
    val title = if (pageTarget != null) "删除页面" else "删除文件夹"
    val body = when {
        pageTarget != null -> buildString {
            append("删除页面「")
            append(pageTarget.page.title.ifBlank { LibraryOps.UNTITLED_PAGE })
            append("」？页面内容会从本机库中移除，其他页面里引用它的节点会变成普通节点。此操作无法撤销。")
        }
        impact == null || impact.isEmpty -> "删除文件夹「${folderTarget?.folder?.name}」？"
        else -> "文件夹「${folderTarget?.folder?.name}」内有 ${impact.pages} 个页面、" +
            "${impact.folders} 个子文件夹。删除后这些内容会上移到上一级，不会被删除；" +
            "备份文件也不受影响。"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                text = title,
                color = colors.ink,
                style = MindFlowTheme.typography.brand,
            )
        },
        text = {
            Text(
                text = body,
                color = colors.ink2,
                style = MindFlowTheme.typography.body.copy(lineHeight = 21.sp),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (pageTarget != null) {
                        onDeletePage(pageTarget.page.id)
                    } else {
                        folderTarget?.let { onDeleteFolder(it.folder.id) }
                    }
                },
            ) {
                Text(
                    text = "删除",
                    color = colors.danger,
                    style = MindFlowTheme.typography.control,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "取消",
                    color = colors.muted,
                    style = MindFlowTheme.typography.control,
                )
            }
        },
    )
}

/** 移动页面 / 文件夹：列出根目录与全部文件夹，文件夹自身及其子级不出现在目标里。 */
@Composable
fun LibraryMoveDialog(
    dialog: LibraryDialog?,
    folders: List<Folder>,
    onDismiss: () -> Unit,
    onMovePage: (String, String?) -> Unit,
    onMoveFolder: (String, String?) -> Unit,
) {
    val pageTarget = dialog as? LibraryDialog.MovePage
    val folderTarget = dialog as? LibraryDialog.MoveFolder
    if (pageTarget == null && folderTarget == null) return
    val colors = MindFlowTheme.colors
    val comparator = remember {
        val raw = Collator.getInstance(Locale.CHINA)
        Comparator<String> { a, b -> raw.compare(a, b) }
    }
    val excludeId = folderTarget?.folder?.id
    val options = remember(folders, excludeId, comparator) {
        LibraryOps.folderOptions(folders, excludeId, comparator)
    }
    val currentFolderId = pageTarget?.page?.folderId ?: folderTarget?.folder?.parentId
    val targetName = pageTarget?.page?.title ?: folderTarget?.folder?.name.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                text = if (pageTarget != null) "移动页面" else "移动文件夹",
                color = colors.ink,
                style = MindFlowTheme.typography.brand,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "把「$targetName」移动到",
                    color = colors.faint,
                    style = MindFlowTheme.typography.micro,
                )
                Spacer(Modifier.height(6.dp))
                MoveTargetRow(
                    name = LibraryOps.ROOT_LABEL,
                    depth = 0,
                    current = currentFolderId == null,
                    onClick = {
                        if (pageTarget != null) {
                            onMovePage(pageTarget.page.id, null)
                        } else {
                            folderTarget?.let { onMoveFolder(it.folder.id, null) }
                        }
                    },
                )
                options.forEach { option ->
                    MoveTargetRow(
                        name = option.folder.name,
                        depth = option.depth + 1,
                        current = option.folder.id == currentFolderId,
                        onClick = {
                            if (pageTarget != null) {
                                onMovePage(pageTarget.page.id, option.folder.id)
                            } else {
                                folderTarget?.let { onMoveFolder(it.folder.id, option.folder.id) }
                            }
                        },
                    )
                }
                if (options.isEmpty()) {
                    Text(
                        text = "还没有其它文件夹，只能移动到根目录。",
                        color = colors.faint,
                        style = MindFlowTheme.typography.micro,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "取消",
                    color = colors.muted,
                    style = MindFlowTheme.typography.control,
                )
            }
        },
    )
}

@Composable
private fun MoveTargetRow(
    name: String,
    depth: Int,
    current: Boolean,
    onClick: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
            .clickable(onClick = onClick)
            .padding(start = (8 + depth * 14).dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BrandIcon(
            resId = BrandIcons.Folder,
            contentDescription = null,
            tint = if (current) colors.accentDeep else colors.ink3,
            size = 17.dp,
        )
        Text(
            text = name,
            color = colors.ink,
            style = MindFlowTheme.typography.control,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (current) {
            Text(
                text = "当前位置",
                color = colors.accentDeep,
                style = MindFlowTheme.typography.micro,
            )
        }
    }
}

private fun buildRows(
    parentId: String?,
    depth: Int,
    docs: List<Page>,
    folders: List<Folder>,
    collapsed: Set<String>,
    sort: LibrarySort,
    collator: Comparator<String>,
): List<LibraryRow> {
    val childFolders = LibraryOps.sortedFolders(folders.filter { it.parentId == parentId }, collator)
    val childDocs = LibraryOps.sortedPages(docs.filter { it.folderId == parentId }, sort, collator)
    val result = ArrayList<LibraryRow>()
    childFolders.forEach { folder ->
        val expanded = folder.id !in collapsed
        val directDocs = docs.count { it.folderId == folder.id }
        val subFolders = folders.count { it.parentId == folder.id }
        result += LibraryRow.FolderRow(
            folder = folder,
            depth = depth,
            expanded = expanded,
            count = directDocs + subFolders,
        )
        if (expanded) {
            result += buildRows(
                parentId = folder.id,
                depth = depth + 1,
                docs = docs,
                folders = folders,
                collapsed = collapsed,
                sort = sort,
                collator = collator,
            )
        }
    }
    childDocs.forEach { page ->
        result += LibraryRow.DocRow(page = page, depth = depth)
    }
    return result
}

private fun listTime(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val date = Date(timestamp)
    val now = Date()
    val sameDay = SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(date) ==
        SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(now)
    return if (sameDay) {
        SimpleDateFormat("HH:mm", Locale.CHINA).format(date)
    } else {
        SimpleDateFormat("M/d", Locale.CHINA).format(date)
    }
}

private fun docSummary(page: Page): String {
    if (page.view == PageView.Document) {
        val text = (page.root.body ?: "")
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("[#>*`~\\-\\[\\]()!]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return text.take(30).ifEmpty { "还没有内容" }
    }
    var count = 0
    fun visit(block: Block) {
        count += 1
        block.children.forEach(::visit)
    }
    visit(page.root)
    return if (count > 1) "$count 个节点" else "空白导图"
}
