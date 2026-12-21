package com.mindflow.app.shell

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.mindflow.app.auth.AuthScreen
import com.mindflow.app.auth.AuthStore
import com.mindflow.app.auth.ProfileScreen
import com.mindflow.app.content.stats
import com.mindflow.app.pages.LibraryDeleteDialog
import com.mindflow.app.pages.LibraryDialog
import com.mindflow.app.pages.LibraryMoveDialog
import com.mindflow.app.pages.LibraryNameDialog
import com.mindflow.app.pages.LibraryScreen
import com.mindflow.app.pages.PageWorkspace
import com.mindflow.app.pages.SearchScreen
import com.mindflow.app.screens.RayScreen
import com.mindflow.app.settings.SettingsScreen
import com.mindflow.app.settings.UserSettings
import com.mindflow.core.model.Folder
import com.mindflow.core.model.LibrarySort
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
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
    val context = LocalContext.current
    val authStore = remember { AuthStore(context) }

    // 认证门：未登录显示登录/注册页
    var isLoggedIn by rememberSaveable { mutableStateOf(authStore.loadSession() != null) }
    var profileOpen by rememberSaveable { mutableStateOf(false) }

    if (!isLoggedIn) {
        AuthScreen(
            authStore = authStore,
            onAuthSuccess = { isLoggedIn = true },
            modifier = modifier,
        )
        return
    }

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
                if (profileOpen) {
                    ProfileScreen(
                        authStore = authStore,
                        onLogout = {
                            authStore.logout()
                            isLoggedIn = false
                        },
                        onBack = { profileOpen = false },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (viewModel.settingsOpen) {
                    SettingsScreen(
                        settings = settings,
                        onSettingsChange = onSettingsChange,
                        modelSettings = viewModel.modelSettings,
                        onModelSettingsChange = viewModel::updateModelSettings,
                        onSelectModelProvider = viewModel::selectModelProvider,
                        onBack = viewModel::closeSettings,
                        sessionUser = authStore.loadSession()?.username,
                        onLogout = {
                            authStore.logout()
                            isLoggedIn = false
                        },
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
                        )
                        ShellDestination.KnowledgeBase,
                        ShellDestination.Notes -> LibraryShell(viewModel, viewModel.destination, onProfileClick = { profileOpen = true })
                    }
                }
            }

            if (!viewModel.settingsOpen) {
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
    onProfileClick: () -> Unit,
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
            onToggleFolder = { folderId ->
                collapsedFolders = if (folderId in collapsedFolders) {
                    collapsedFolders - folderId
                } else {
                    collapsedFolders + folderId
                }
            },
            onSearch = { searchOpen = true },
            onProfileClick = onProfileClick,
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
    onToggleFolder: (String) -> Unit,
    onExpandFolder: (String) -> Unit,
    onSearch: () -> Unit,
    onProfileClick: () -> Unit,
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
    Column(Modifier.fillMaxSize()) {
        MindFlowTopBar(
            page = if (showList) null else page,
            listTitle = destination.label,
            onSwitchView = viewModel::switchPageView,
            onCreatePage = { view -> viewModel.createPage(view) },
            onCreateFolder = { onNewFolder(null) },
            onSearch = onSearch,
            onProfile = onProfileClick,
            onSettings = viewModel::openSettings,
        )
        if (tabs.isNotEmpty()) {
            MindFlowTabBar(
                tabs = tabs,
                activeId = viewModel.library.currentDocId.takeIf { it.isNotEmpty() },
                onActivate = viewModel::selectPage,
                onClose = viewModel::closeTab,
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
                    )
                }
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
