package com.mindflow.app.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.mindflow.app.content.SampleContent
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView

/**
 * 应用外壳状态。
 *
 * 阶段一只保存在内存里，进程被杀后回到空状态；这样不会让用户误以为
 * 骨架已经具备本地持久化。阶段二接入库存储后，把 pages / openPageId
 * 替换为 repository 的 Flow，页面本身不需要改。
 */
class MindFlowViewModel : ViewModel() {

    var destination by mutableStateOf(ShellDestination.Notes)
        private set

    var pages by mutableStateOf<List<Page>>(emptyList())
        private set

    var openPageId by mutableStateOf<String?>(null)
        private set

    var settingsOpen by mutableStateOf(false)
        private set

    val openPage: Page?
        get() = pages.firstOrNull { it.id == openPageId }

    fun selectDestination(destination: ShellDestination) {
        this.destination = destination
        settingsOpen = false
    }

    fun openSettings() {
        settingsOpen = true
    }

    fun closeSettings() {
        settingsOpen = false
    }

    fun createPage(view: PageView) {
        val page = SampleContent.createPage(view, pages.size + 1)
        pages = pages + page
        openPageId = page.id
        destination = ShellDestination.Notes
        settingsOpen = false
    }

    fun selectPage(pageId: String) {
        if (pages.none { it.id == pageId }) return
        openPageId = pageId
        destination = ShellDestination.Notes
        settingsOpen = false
    }

    fun closePage() {
        openPageId = null
    }

    /** 切换同一页面的导图 / 文档视图，不复制页面数据。 */
    fun switchPageView(view: PageView) {
        val id = openPageId ?: return
        pages = pages.map { page ->
            if (page.id == id) page.copy(view = view) else page
        }
    }
}
