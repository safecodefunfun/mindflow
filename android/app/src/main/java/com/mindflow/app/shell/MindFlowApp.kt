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
import androidx.compose.ui.Modifier
import com.mindflow.app.content.stats
import com.mindflow.app.pages.EmptyPagesScreen
import com.mindflow.app.pages.PageWorkspace
import com.mindflow.app.screens.KnowledgeBaseEmptyScreen
import com.mindflow.app.screens.RayEmptyScreen
import com.mindflow.app.settings.SettingsScreen
import com.mindflow.app.settings.UserSettings
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.PageView

/**
 * 应用外壳：深色图标栏 + 内容列。
 *
 * 与 PC 端 `App.tsx` 的结构对应：
 * Ribbon -> 图标栏；topbar / tabbar / statusbar 在内容列内；
 * 笔记（notes）是唯一带顶栏与状态栏的一级入口，
 * Ray 与知识库各自是独立内容页。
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
            viewModel.openPage != null ||
            viewModel.destination != ShellDestination.Notes,
    ) {
        when {
            viewModel.settingsOpen -> viewModel.closeSettings()
            viewModel.openPage != null -> viewModel.closePage()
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
                        ShellDestination.KnowledgeBase -> KnowledgeBaseEmptyScreen()
                        ShellDestination.Notes -> NotesShell(viewModel)
                    }
                }
            }
        }
    }
}

@Composable
private fun NotesShell(viewModel: MindFlowViewModel) {
    val page = viewModel.openPage
    val stats = page?.stats()
    Column(Modifier.fillMaxSize()) {
        MindFlowTopBar(
            page = page,
            onSwitchView = viewModel::switchPageView,
            onCreatePage = viewModel::createPage,
            onSettings = viewModel::openSettings,
        )
        if (page != null) {
            MindFlowTabBar(page = page, onClose = viewModel::closePage)
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (page == null) {
                EmptyPagesScreen(
                    pages = viewModel.pages,
                    onCreatePage = viewModel::createPage,
                    onOpenPage = viewModel::selectPage,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                PageWorkspace(
                    page = page,
                    onTitleChange = viewModel::updateTitle,
                    onRootBodyChange = viewModel::updateRootBody,
                    onBlockTextChange = viewModel::updateBlockText,
                    onBlockBodyChange = viewModel::updateBlockBody,
                    onAddBlock = viewModel::addBlock,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        MindFlowStatusBar(
            view = page?.view ?: PageView.Map,
            words = stats?.words ?: 0,
            chars = stats?.chars ?: 0,
            blocks = stats?.blocks ?: 0,
        )
    }
}
