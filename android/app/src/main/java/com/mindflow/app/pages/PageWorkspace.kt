package com.mindflow.app.pages

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView

/**
 * 页面工作区：同一份 [Page] 根据 `view` 渲染导图或文档。
 * 切换视图只改 `page.view`，不改页面数据。
 */
@Composable
fun PageWorkspace(page: Page, modifier: Modifier = Modifier) {
    when (page.view) {
        PageView.Map -> MapPreview(page = page, modifier = modifier.fillMaxSize())
        PageView.Document -> DocumentPreview(page = page, modifier = modifier.fillMaxSize())
    }
}
