package com.mindflow.app.pages

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView

/**
 * 页面工作区：同一份 [Page] 根据 `view` 渲染导图或文档。
 * 切换视图只改 `page.view`，不改页面数据；两种视图的编辑都写回同一棵块树。
 */
@Composable
fun PageWorkspace(
    page: Page,
    onTitleChange: (String) -> Unit,
    onRootBodyChange: (String) -> Unit,
    onBlockTextChange: (String, String) -> Unit,
    onBlockBodyChange: (String, String) -> Unit,
    onAddBlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (page.view) {
        PageView.Map -> MapPreview(
            page = page,
            onTitleChange = onTitleChange,
            onBlockTextChange = onBlockTextChange,
            onAddBlock = onAddBlock,
            modifier = modifier.fillMaxSize(),
        )

        PageView.Document -> DocumentPreview(
            page = page,
            onTitleChange = onTitleChange,
            onRootBodyChange = onRootBodyChange,
            onBlockTextChange = onBlockTextChange,
            onBlockBodyChange = onBlockBodyChange,
            onAddBlock = onAddBlock,
            modifier = modifier.fillMaxSize(),
        )
    }
}
