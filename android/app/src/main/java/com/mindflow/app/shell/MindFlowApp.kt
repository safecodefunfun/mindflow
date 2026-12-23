package com.mindflow.app.shell

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.mindflow.app.content.stats
import com.mindflow.app.pages.LibraryDeleteDialog
import com.mindflow.app.pages.LibraryDialog
import com.mindflow.app.pages.LibraryMoveDialog
import com.mindflow.app.pages.LibraryNameDialog
import com.mindflow.app.pages.LibraryScreen
import com.mindflow.app.pages.PageWorkspace
import com.mindflow.app.pages.KbScreen
import com.mindflow.app.pages.SearchScreen
import com.mindflow.app.screens.RayScreen
import com.mindflow.app.settings.SettingsScreen
import com.mindflow.app.settings.UserSettings
import com.mindflow.core.model.Folder
import com.mindflow.core.model.LibrarySort
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 应用外壳：内容区 + 底部导航。
 *
 * 与 PC 端 `App.tsx` 的结构对应：
 * Ribbon 改为底部导航；topbar / tabbar / statusbar 在内容列内；
 * 笔记与知识库共用页面 / 文件夹导航，Ray 保持独立入口；
 * 设置从顶栏齿轮进入，返回后回到进入前的页面。
 */
@Composable
fun MindFlowApp(
    viewModel: MindFlowViewModel,
    settings: UserSettings,
    onSettingsChange: (UserSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors

    BackHandler(
        enabled = viewModel.settingsOpen ||
            !viewModel.showLibrary ||
            viewModel.destination != ShellDestination.Notes,
    ) {
        when {
            viewModel.settingsOpen -> viewModel.closeSettings()
            !viewModel.showLibrary -> viewModel.showLibraryScreen()
            else -> viewModel.selectDestination(ShellDestination.Notes)
        }
    }

    Surface(modifier = modifier.fillMaxSize(), color = colors.surface) {
        Column(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .then(
                        // 设置页隐藏底栏，需要自己避开手势导航条；其余页面由底栏覆盖。
                        if (viewModel.settingsOpen) {
                            Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (viewModel.settingsOpen) {
                    SettingsScreen(
                        settings = settings,
                        onSettingsChange = onSettingsChange,
                        viewModel = viewModel,
                        modelSettings = viewModel.modelSettings,
                        onModelSettingsChange = viewModel::updateModelSettings,
                        onSelectModelProvider = viewModel::selectModelProvider,
                        onBack = viewModel::closeSettings,
                    )
                } else {
                    when (viewModel.destination) {
                        ShellDestination.Ray -> RayScreen(
                            messages = viewModel.rayMessages,
                            streaming = viewModel.rayStreaming,
                            error = viewModel.rayError,
                            notice = viewModel.rayNotice,
                            modelSettings = viewModel.modelSettings,
                            pageCount = viewModel.pages.size,
                            onAsk = viewModel::askRay,
                            onStop = viewModel::stopRay,
                            onRetry = viewModel::retryRay,
                            onOpenCitation = viewModel::openRayCitation,
                            onOpenSettings = viewModel::openSettings,
                            onDismissError = viewModel::dismissRayError,
                            onNoticeShown = viewModel::clearRayNotice,
                            modifier = Modifier.fillMaxSize(),
                            raySessions = viewModel.raySessions,
                            rayCurrentId = viewModel.rayCurrentId,
                            onNewRaySession = viewModel::newRaySession,
                            onSwitchRaySession = viewModel::switchRaySession,
                            onDeleteRaySession = viewModel::deleteRaySession,
                            rayScopeNotes = viewModel.rayScopeNotes,
                            rayScopeKbIds = viewModel.rayScopeKbIds,
                            onToggleRayScopeNotes = viewModel::toggleRayScopeNotes,
                            onToggleRayScopeKb = viewModel::toggleRayScopeKb,
                            onSetRayScopeAllKbs = viewModel::setRayScopeAllKbs,
                            kbList = viewModel.kbList,
                        )
                        ShellDestination.KnowledgeBase -> KbScreen(
                            viewModel = viewModel,
                            modifier = Modifier.fillMaxSize(),
                        )
                        ShellDestination.Notes -> LibraryShell(viewModel, viewModel.destination)
                    }
                }
            }

            // 分层（G3 / P0-3）：笔记页（导图 / 文档）显示浮动页面级胶囊、隐藏应用级底栏；
            // 列表页 / 知识库页 / Ray 页保留应用级底栏。设置页永远隐藏底栏（它自带返回）。
            val isNotePageOpen = viewModel.destination == ShellDestination.Notes &&
                !viewModel.showLibrary && viewModel.openPage != null
            if (!viewModel.settingsOpen && !isNotePageOpen) {
                MindFlowBottomBar(
                    selected = viewModel.destination,
                    onSelect = viewModel::selectDestination,
                )
            }
        }
    }
}

@Composable
private fun LibraryShell(
    viewModel: MindFlowViewModel,
    destination: ShellDestination,
) {
    val page = viewModel.openPage
    val showList = viewModel.showLibrary || page == null
    val tabs = remember(viewModel.tabs, viewModel.pages) {
        viewModel.tabs.mapNotNull { id -> viewModel.pages.firstOrNull { it.id == id } }
    }
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<LibraryDialog?>(null) }
    var collapsedFolders by remember { mutableStateOf<Set<String>>(emptySet()) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    // 查看排序只是界面状态：不写库、不进入同步载荷，重启后回到 PC 默认的名称排序。
    var sortMode by rememberSaveable { mutableStateOf(LibrarySort.Name) }

    // 页面级导航历史（G3 / P0-3）：与 collapsedFolders / sortMode 一样只属于
    // 本界面的本地状态——不写库、不进同步载荷、不进 ViewModel。
    // listSaver 把「index + 条目」存成 List<String>（首项是 index 字符串），
    // rememberSaveable 才能序列化自定义容器；进程重启后历史原样还原。
    val navHistory = rememberSaveable(saver = navHistorySaver) { NavHistory() }
    // 打开页面即入栈：selectPage 内部会同时更新 currentDocId 与 openPage，
    // 以「currentDocId 不再等于上次记录的 id」作为「发生了页面切换」的判据，
    // 避免在重组期间重复 visit 同一个 id。
    var lastVisitedId by rememberSaveable { mutableStateOf<String?>(null) }
    val currentId = viewModel.library.currentDocId.takeIf { it.isNotEmpty() }
    if (currentId != lastVisitedId) {
        lastVisitedId = currentId
        currentId?.let { navHistory.visit(it) }
    }
    // 浮动胶囊「阅读视图」按钮的选中态：G4 只切换界面层状态，
    // 等 PageWorkspace 暴露 reading 参数后再接通 DocumentPreview（见 onToggleReading）。
    var documentReading by rememberSaveable(page?.id) { mutableStateOf(true) }
    // 浮动胶囊两个下拉的展开态（标签列表 / 菜单），纯界面状态。
    var tabsExpanded by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var createExpanded by remember { mutableStateOf(false) }
    val listPageCount = viewModel.pages.size
    val showMessage: (String?) -> Unit = { message ->
        if (!message.isNullOrBlank()) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    // 检索页优先于外壳返回：按一次后退先回到进入搜索前的页面。
    BackHandler(enabled = searchOpen) { searchOpen = false }

    if (searchOpen) {
        SearchScreen(
            pages = viewModel.pages,
            onBack = { searchOpen = false },
            onOpenHit = { hit, query ->
                viewModel.openSearchHit(hit, query)
                searchOpen = false
            },
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        LibraryContent(
            viewModel = viewModel,
            destination = destination,
            page = page,
            showList = showList,
            tabs = tabs,
            collapsedFolders = collapsedFolders,
            listPageCount = listPageCount,
            navHistory = navHistory,
            tabsExpanded = tabsExpanded,
            menuExpanded = menuExpanded,
            createExpanded = createExpanded,
            onTabsExpandedChange = { tabsExpanded = it },
            onMenuExpandedChange = { menuExpanded = it },
            onCreateExpandedChange = { createExpanded = it },
            onGoBack = {
                // 浮动胶囊「←」：有上一页就回到上一页，没有就回列表页。
                val previous = navHistory.back()
                if (previous != null) viewModel.selectPage(previous) else viewModel.showLibraryScreen()
            },
            onGoForward = {
                val next = navHistory.forward()
                if (next != null) viewModel.selectPage(next)
            },
            onSearch = { searchOpen = true },
            onCreatePage = { view -> viewModel.createPage(view) },
            onShowTabs = { tabsExpanded = true },
            onMenu = { menuExpanded = true },
            onShowCreate = { createExpanded = true },
            reading = documentReading,
            onToggleReading = {
                // G4：先只切换界面层的 documentReading 状态并提示；
                // 等 PageWorkspace 暴露 reading 参数后再接通 DocumentPreview。
                documentReading = !documentReading
                Toast.makeText(
                    context,
                    if (documentReading) "已切换到阅读视图（编辑切换在文档页内）" else "已切换到编辑视图（切换在文档页内）",
                    Toast.LENGTH_SHORT,
                ).show()
            },
            onToggleFolder = { folderId ->
                collapsedFolders = if (folderId in collapsedFolders) {
                    collapsedFolders - folderId
                } else {
                    collapsedFolders + folderId
                }
            },
            onExpandFolder = { folderId -> collapsedFolders = collapsedFolders - folderId },
            onNewFolder = { parentId -> dialog = LibraryDialog.NewFolder(parentId) },
            onRenameFolder = { folder -> dialog = LibraryDialog.RenameFolder(folder) },
            onRenamePage = { target -> dialog = LibraryDialog.RenamePage(target) },
            sortMode = sortMode,
            onSortChange = { sortMode = it },
            onDeletePage = { target -> dialog = LibraryDialog.DeletePage(target) },
            onDeleteFolder = { target -> dialog = LibraryDialog.DeleteFolder(target) },
            onMovePage = { target -> dialog = LibraryDialog.MovePage(target) },
            onMoveFolder = { target -> dialog = LibraryDialog.MoveFolder(target) },
        )
    }

    LibraryNameDialog(
        dialog = dialog,
        onDismiss = { dialog = null },
        onCreateFolder = { name, parentId ->
            viewModel.createFolder(name, parentId)
            if (parentId != null) {
                collapsedFolders = collapsedFolders - parentId
            }
            viewModel.showLibraryScreen()
        },
        onRenameFolder = viewModel::renameFolder,
        onRenamePage = viewModel::renamePage,
    )

    LibraryDeleteDialog(
        dialog = dialog,
        folders = viewModel.folders,
        pages = viewModel.pages,
        onDismiss = { dialog = null },
        onDeletePage = { pageId ->
            dialog = null
            showMessage(viewModel.deletePage(pageId))
        },
        onDeleteFolder = { folderId ->
            dialog = null
            collapsedFolders = collapsedFolders - folderId
            showMessage(viewModel.deleteFolder(folderId))
        },
    )

    LibraryMoveDialog(
        dialog = dialog,
        folders = viewModel.folders,
        onDismiss = { dialog = null },
        onMovePage = { pageId, folderId ->
            dialog = null
            showMessage(viewModel.movePage(pageId, folderId))
        },
        onMoveFolder = { folderId, parentId ->
            dialog = null
            showMessage(viewModel.moveFolder(folderId, parentId))
            if (parentId != null) {
                collapsedFolders = collapsedFolders - parentId
            }
        },
    )
}

@Composable
private fun LibraryContent(
    viewModel: MindFlowViewModel,
    destination: ShellDestination,
    page: Page?,
    showList: Boolean,
    tabs: List<Page>,
    collapsedFolders: Set<String>,
    listPageCount: Int,
    navHistory: NavHistory,
    tabsExpanded: Boolean,
    menuExpanded: Boolean,
    createExpanded: Boolean,
    onTabsExpandedChange: (Boolean) -> Unit,
    onMenuExpandedChange: (Boolean) -> Unit,
    onCreateExpandedChange: (Boolean) -> Unit,
    onGoBack: () -> Unit,
    onGoForward: () -> Unit,
    onCreatePage: (PageView) -> Unit,
    onShowCreate: () -> Unit,
    onShowTabs: () -> Unit,
    onMenu: () -> Unit,
    reading: Boolean,
    onToggleReading: () -> Unit,
    onToggleFolder: (String) -> Unit,
    onExpandFolder: (String) -> Unit,
    onSearch: () -> Unit,
    onNewFolder: (String?) -> Unit,
    onRenameFolder: (Folder) -> Unit,
    onRenamePage: (Page) -> Unit,
    sortMode: LibrarySort,
    onSortChange: (LibrarySort) -> Unit,
    onDeletePage: (Page) -> Unit,
    onDeleteFolder: (Folder) -> Unit,
    onMovePage: (Page) -> Unit,
    onMoveFolder: (Folder) -> Unit,
) {
    val colors = MindFlowTheme.colors
    val isNotePage = !showList && page != null
    Column(Modifier.fillMaxSize()) {
        MindFlowTopBar(
            page = if (showList) null else page,
            listTitle = destination.label,
            onSwitchView = viewModel::switchPageView,
            onCreatePage = onCreatePage,
            onCreateFolder = { onNewFolder(null) },
            onSearch = onSearch,
            onSettings = viewModel::openSettings,
            onBack = viewModel::showLibraryScreen,
            canUndo = viewModel.canUndo,
            canRedo = viewModel.canRedo,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            // G4：阅读视图切换只在文档页露出（导图页没有阅读 / 编辑之分）。
            reading = reading,
            onToggleReading = onToggleReading,
            showReadingToggle = isNotePage && page?.view == PageView.Document,
        )
        // 标签栏 + 「导图 / 文档」切换。切换放在这一行右侧，
        // 给顶栏 18sp 标题让出宽度（IMPROVEMENTS.md §2.2）。
        if (tabs.isNotEmpty() || (!showList && page != null)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tabs.isNotEmpty()) {
                    MindFlowTabBar(
                        tabs = tabs,
                        activeId = viewModel.library.currentDocId.takeIf { it.isNotEmpty() },
                        onActivate = viewModel::selectPage,
                        onClose = viewModel::closeTab,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (!showList && page != null) {
                    MindFlowViewSwitch(
                        selected = page.view,
                        onSelect = viewModel::switchPageView,
                    )
                    Spacer(Modifier.width(MindFlowTheme.spacing.md))
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.divider),
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (showList) {
                LibraryScreen(
                    destination = destination,
                    pages = viewModel.pages,
                    folders = viewModel.folders,
                    activePageId = page?.id,
                    collapsedFolders = collapsedFolders,
                    sort = sortMode,
                    onSortChange = onSortChange,
                    onToggleFolder = onToggleFolder,
                    onOpenPage = viewModel::selectPage,
                    onCreatePage = { view, folderId ->
                        viewModel.createPage(view, folderId)
                        if (folderId != null) onExpandFolder(folderId)
                    },
                    onRequestNewFolder = { parentId -> onNewFolder(parentId) },
                    onRequestRenameFolder = onRenameFolder,
                    onRequestRenamePage = onRenamePage,
                    onRequestDeletePage = onDeletePage,
                    onRequestDeleteFolder = onDeleteFolder,
                    onRequestMovePage = onMovePage,
                    onRequestMoveFolder = onMoveFolder,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                page?.let { open ->
                    PageWorkspace(
                        page = open,
                        onTitleChange = viewModel::updateTitle,
                        onRootBodyChange = viewModel::updateRootBody,
                        onBlockTextChange = viewModel::updateBlockText,
                        onBlockBodyChange = viewModel::updateBlockBody,
                        onAddBlock = viewModel::addBlock,
                        onAddChild = viewModel::addChildBlock,
                        onToggleCollapsed = viewModel::toggleBlockCollapsed,
                        modifier = Modifier.fillMaxSize(),
                        searchJump = viewModel.searchJump,
                        onInsertBlock = viewModel::insertBlock,
                        onToggleTodo = viewModel::toggleTodoLine,
                        canUndo = viewModel.canUndo,
                        canRedo = viewModel.canRedo,
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                        onInsertMedia = { uri, _ -> viewModel.uploadNoteMedia(uri) },
                    )
                }
            }
            // 浮动页面级底栏（G3 / P0-3）：只在笔记页（导图 / 文档）浮在内容之上，
            // 与外层 Column 里的应用级底栏分层；列表页不显示。
            if (isNotePage) {
                MindFlowFloatBar(
                    canBack = navHistory.canBack,
                    canForward = navHistory.canForward,
                    tabCount = viewModel.tabs.size,
                    onBack = onGoBack,
                    onForward = onGoForward,
                    onSearch = onSearch,
                    onCreate = onShowCreate,
                    onTabs = onShowTabs,
                    onMenu = onMenu,
                )
                // 「＋」新建：导图 / 文档二选一（复用 viewModel.createPage）。
                FloatBarCreateMenu(
                    expanded = createExpanded,
                    onDismiss = { onCreateExpandedChange(false) },
                    onCreatePage = onCreatePage,
                )
                // 「⑨」标签列表：复用 MindFlowTabBar 的数据（tabs），
                // 点击切换、右侧关闭，与 MindFlowTabBar 同源。
                FloatBarTabsMenu(
                    expanded = tabsExpanded,
                    tabs = tabs,
                    activeId = viewModel.library.currentDocId.takeIf { it.isNotEmpty() },
                    onDismiss = { onTabsExpandedChange(false) },
                    onActivate = viewModel::selectPage,
                    onClose = viewModel::closeTab,
                )
                // 「☰」菜单：复用 MindFlowTopBar.MoreMenu 的条目（新建导图 / 文档 /
                // 文件夹 / 搜索 / 设置）。
                FloatBarMenu(
                    expanded = menuExpanded,
                    onDismiss = { onMenuExpandedChange(false) },
                    onCreatePage = onCreatePage,
                    onCreateFolder = { onNewFolder(null) },
                    onSearch = onSearch,
                    onSettings = viewModel::openSettings,
                )
            }
        }
        MindFlowStatusBar(
            leftText = statusText(
                showList = showList,
                page = page,
                listPageCount = listPageCount,
            ),
        )
    }
}

private fun statusText(
    showList: Boolean,
    page: Page?,
    listPageCount: Int,
): String {
    if (showList || page == null) return "$listPageCount 个页面"
    val stats = page.stats()
    return if (page.view == PageView.Document) {
        "${stats.words} 词 · ${stats.chars} 字符"
    } else {
        "${stats.blocks} 个块"
    }
}

/**
 * NavHistory 的 Saver：把「index + 条目」序列化成 List<String>（首项是 index 的字符串）。
 * rememberSaveable 存不了自定义容器，用 listSaver 配合 NavHistory.snapshot()/restore()
 * 让页面级历史在进程重启后原样还原（与 collapsedFolders / sortMode 同属界面本地状态）。
 */
private val navHistorySaver = listSaver<NavHistory, String>(
    save = { history -> history.snapshot() },
    restore = { snapshot -> NavHistory().apply { restore(snapshot) } },
)

/**
 * 浮动胶囊「＋」新建菜单：导图 / 文档二选一。
 * 视觉与 MindFlowTopBar.MoreMenu 的新建条目一致（raised 底 + 品牌图标）。
 */
@Composable
private fun FloatBarCreateMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onCreatePage: (PageView) -> Unit,
) {
    val colors = MindFlowTheme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(min = 160.dp)
            .background(colors.raised),
    ) {
        DropdownMenuItem(
            text = { Text("新建导图页面", color = colors.ink, style = MindFlowTheme.typography.control) },
            leadingIcon = {
                BrandIcon(BrandIcons.Mindmap, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
            },
            onClick = {
                onDismiss()
                onCreatePage(PageView.Map)
            },
        )
        DropdownMenuItem(
            text = { Text("新建文档页面", color = colors.ink, style = MindFlowTheme.typography.control) },
            leadingIcon = {
                BrandIcon(BrandIcons.Markdown, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
            },
            onClick = {
                onDismiss()
                onCreatePage(PageView.Document)
            },
        )
    }
}

/**
 * 浮动胶囊「⑨」标签列表：复用 MindFlowTabBar 的数据（tabs），
 * 每项显示页面标题，点击切换（selectPage），右侧带关闭按钮（closeTab）。
 * 与 MindFlowTabBar 同源，只是从顶部一行变成底部弹层（笔记页里给正文让出空间）。
 */
@Composable
private fun FloatBarTabsMenu(
    expanded: Boolean,
    tabs: List<Page>,
    activeId: String?,
    onDismiss: () -> Unit,
    onActivate: (String) -> Unit,
    onClose: (String) -> Unit,
) {
    val colors = MindFlowTheme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(min = 240.dp)
            .heightIn(max = 320.dp)
            .verticalScroll(rememberScrollState())
            .background(colors.raised),
    ) {
        tabs.forEach { tab ->
            val active = tab.id == activeId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = "切换到 ${tab.title.ifBlank { "未命名页面" }}") {
                        onDismiss()
                        onActivate(tab.id)
                    }
                    .padding(
                        horizontal = MindFlowTheme.spacing.md,
                        vertical = MindFlowTheme.spacing.sm,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MindFlowTheme.spacing.sm),
            ) {
                BrandIcon(
                    if (tab.view == PageView.Map) BrandIcons.Mindmap else BrandIcons.Markdown,
                    null,
                    tint = if (active) colors.accentDeep else colors.ink2,
                    size = MindFlowTheme.sizes.iconSm,
                )
                Text(
                    text = tab.title.ifBlank { "未命名页面" },
                    color = if (active) colors.accentDeep else colors.ink,
                    style = MindFlowTheme.typography.control,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                // 关闭按钮：与 MindFlowTabBar 的关闭按钮同一形态（方角小热区 + Close 图标）。
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clickable(
                            onClickLabel = "关闭标签页 ${tab.title.ifBlank { "未命名页面" }}",
                            onClick = {
                                onDismiss()
                                onClose(tab.id)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    BrandIcon(BrandIcons.Close, null, tint = colors.muted, size = MindFlowTheme.sizes.iconXs)
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(MindFlowTheme.strokes.hairline)
                    .background(colors.divider),
            )
        }
    }
}

/**
 * 浮动胶囊「☰」菜单：条目与 MindFlowTopBar.MoreMenu 等价
 * （新建导图 / 新建文档 / 新建文件夹 / 搜索 / 设置），不改动 MindFlowTopBar 的可见性。
 */
@Composable
private fun FloatBarMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onCreatePage: (PageView) -> Unit,
    onCreateFolder: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(min = 200.dp)
            .background(colors.raised),
    ) {
        DropdownMenuItem(
            text = { Text("新建导图页面", color = colors.ink, style = MindFlowTheme.typography.control) },
            leadingIcon = {
                BrandIcon(BrandIcons.Mindmap, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
            },
            onClick = {
                onDismiss()
                onCreatePage(PageView.Map)
            },
        )
        DropdownMenuItem(
            text = { Text("新建文档页面", color = colors.ink, style = MindFlowTheme.typography.control) },
            leadingIcon = {
                BrandIcon(BrandIcons.Markdown, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
            },
            onClick = {
                onDismiss()
                onCreatePage(PageView.Document)
            },
        )
        DropdownMenuItem(
            text = { Text("新建文件夹", color = colors.ink, style = MindFlowTheme.typography.control) },
            leadingIcon = {
                BrandIcon(BrandIcons.Folder, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
            },
            onClick = {
                onDismiss()
                onCreateFolder()
            },
        )
        DropdownMenuItem(
            text = { Text("搜索", color = colors.ink, style = MindFlowTheme.typography.control) },
            leadingIcon = {
                BrandIcon(BrandIcons.Search, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
            },
            onClick = {
                onDismiss()
                onSearch()
            },
        )
        DropdownMenuItem(
            text = { Text("设置", color = colors.ink, style = MindFlowTheme.typography.control) },
            leadingIcon = {
                BrandIcon(BrandIcons.Settings, null, tint = colors.ink2, size = MindFlowTheme.sizes.iconSm)
            },
            onClick = {
                onDismiss()
                onSettings()
            },
        )
    }
}
