package com.mindflow.app.pages

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mindflow.app.notes.BlockType
import com.mindflow.app.search.SearchJump
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView

/**
 * 页面工作区：同一份 [Page] 根据 `view` 渲染导图或文档。
 * 切换视图只改 `page.view`，不改页面数据；两种视图的编辑都写回同一棵块树。
 *
 * [searchJump] 是检索命中的一次性状态：节点命中把导图居中到节点并高亮，
 * 文档命中在阅读模式顶部显示命中片段；切页即失效，不写回页面。
 */
@Composable
fun PageWorkspace(
    page: Page,
    onTitleChange: (String) -> Unit,
    onRootBodyChange: (String) -> Unit,
    onBlockTextChange: (String, String) -> Unit,
    onBlockBodyChange: (String, String) -> Unit,
    onAddBlock: () -> Unit,
    onAddChild: (String) -> String?,
    onToggleCollapsed: (String) -> Unit,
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
    when (page.view) {
        PageView.Map -> MapPreview(
            page = page,
            onTitleChange = onTitleChange,
            onBlockTextChange = onBlockTextChange,
            onAddBlock = onAddBlock,
            onAddChild = onAddChild,
            onToggleCollapsed = onToggleCollapsed,
            modifier = modifier.fillMaxSize(),
            focusNodeId = searchJump?.nodeId,
            highlightQuery = searchJump?.query,
            highlightSnippet = searchJump?.snippet,
            focusNonce = searchJump?.nonce ?: 0,
        )

        PageView.Document -> DocumentPreview(
            page = page,
            onTitleChange = onTitleChange,
            onRootBodyChange = onRootBodyChange,
            onBlockTextChange = onBlockTextChange,
            onBlockBodyChange = onBlockBodyChange,
            onAddBlock = onAddBlock,
            modifier = modifier.fillMaxSize(),
            searchJump = searchJump,
            onInsertBlock = onInsertBlock,
            onToggleTodo = onToggleTodo,
            canUndo = canUndo,
            canRedo = canRedo,
            onUndo = onUndo,
            onRedo = onRedo,
            onInsertMedia = onInsertMedia,
        )
    }
}
