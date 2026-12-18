package com.mindflow.app.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mindflow.app.content.stats
import com.mindflow.app.pages.LibraryDialog
import com.mindflow.app.pages.LibraryNameDialog
import com.mindflow.app.pages.LibraryScreen
import com.mindflow.app.pages.PageWorkspace
import com.mindflow.app.screens.RayEmptyScreen
import com.mindflow.app.settings.SettingsScreen
import com.mindflow.app.settings.UserSettings
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 应用外壳：深色图标栏 + 内容列。
 *
 * 与 PC 端 `App.tsx` 的结构对应：
 * Ribbon -> 图标栏；topbar / tabbar / statusbar 在内容列内；
 * 笔记与知识库共用页面 / 文件夹导航，Ray 保持独立入口。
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
        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            MindFlowRail(
                selected = viewModel.destination,
                settingsOpen = viewModel.settingsOpen,
                onSelect = viewModel::selectDestination,
                onSettings = viewModel::openSettings,
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(colors.surface),
            ) {
                if (viewModel.settingsOpen) {
                    SettingsScreen(
                        settings = settings,
                        onSettingsChange = onSettingsChange,
                        onBack = viewModel::closeSettings,
                    )
                } else {
                    when (viewModel.destination) {
                        ShellDestination.Ray -> RayEmptyScreen()
                        ShellDestination.KnowledgeBase,
                        ShellDestination.Notes -> LibraryShell(viewModel, viewModel.destination)
                    }
                }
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
    var dialog by remember { mutableStateOf<LibraryDialog?>(null) }
    var collapsedFolders by remember { mutableStateOf<Set<String>>(emptySet()) }
    val listPageCount = viewModel.pages.size

    Column(Modifier.fillMaxSize()) {
        MindFlowTopBar(
            page = if (showList) null else page,
            listTitle = destination.label,
            onSwitchView = viewModel::switchPageView,
            onCreatePage = { view -> viewModel.createPage(view) },
            onCreateFolder = { dialog = LibraryDialog.NewFolder(null) },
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
                    onToggleFolder = { folderId ->
                        collapsedFolders = if (folderId in collapsedFolders) {
                            collapsedFolders - folderId
                        } else {
                            collapsedFolders + folderId
                        }
                    },
                    onOpenPage = viewModel::selectPage,
                    onCreatePage = { view, folderId ->
                        viewModel.createPage(view, folderId)
                        if (folderId != null) {
                            collapsedFolders = collapsedFolders - folderId
                        }
                    },
                    onRequestNewFolder = { parentId ->
                        dialog = LibraryDialog.NewFolder(parentId)
                    },
                    onRequestRenameFolder = { folder ->
                        dialog = LibraryDialog.RenameFolder(folder)
                    },
                    onRequestRenamePage = { target ->
                        dialog = LibraryDialog.RenamePage(target)
                    },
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
                        modifier = Modifier.fillMaxSize(),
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
