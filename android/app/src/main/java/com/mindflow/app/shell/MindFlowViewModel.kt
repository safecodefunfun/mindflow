package com.mindflow.app.shell

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mindflow.app.data.LibraryStore
import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.Library
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 应用外壳与本地库状态。
 *
 * 页面、块、文件夹、currentDocId、lastOpenedAt 都存在同一份 [Library] 里，
 * 与 PC 端 `src/types.ts` 的契约一致。所有修改先更新内存状态，再异步落盘；
 * 文本输入使用 250ms 防抖，结构性操作（新建 / 打开 / 关闭 / 切换视图）立即写盘。
 */
class MindFlowViewModel(application: Application) : AndroidViewModel(application) {

    private val store = LibraryStore(application)
    private var saveJob: Job? = null

    var library by mutableStateOf(store.load() ?: Library())
        private set

    var destination by mutableStateOf(ShellDestination.Notes)
        private set

    var settingsOpen by mutableStateOf(false)
        private set

    val pages: List<Page> get() = library.docs
    val folders: List<Folder> get() = library.folders
    val openPage: Page? get() = library.docs.firstOrNull { it.id == library.currentDocId }

    init {
        // 首次启动创建空库文件；从旧版本读入时也会把归一后的 v4 写回。
        store.save(library)
    }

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
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val title = uniqueTitle(if (view == PageView.Map) "未命名导图" else "未命名文档")
        val root = Block(
            id = "$id-root",
            text = title,
            body = if (view == PageView.Document) "" else null,
        )
        val page = Page(
            id = id,
            title = title,
            view = view,
            root = root,
            lastOpenedAt = now,
            updatedAt = now,
        )
        library = library.copy(
            docs = library.docs + page,
            currentDocId = id,
            updatedAt = now,
        )
        destination = ShellDestination.Notes
        settingsOpen = false
        saveNow()
    }

    fun selectPage(pageId: String) {
        if (library.docs.none { it.id == pageId }) return
        val now = System.currentTimeMillis()
        library = library.copy(
            docs = library.docs.map { page ->
                if (page.id == pageId) page.copy(lastOpenedAt = now) else page
            },
            currentDocId = pageId,
            updatedAt = now,
        )
        destination = ShellDestination.Notes
        settingsOpen = false
        saveNow()
    }

    fun closePage() {
        if (library.currentDocId.isEmpty()) return
        library = library.copy(
            currentDocId = "",
            updatedAt = System.currentTimeMillis(),
        )
        saveNow()
    }

    /** 切换同一页面的导图 / 文档视图，只改 page.view，不复制页面数据。 */
    fun switchPageView(view: PageView) {
        val page = openPage ?: return
        if (page.view == view) return
        updateOpenPage(immediate = true) { it.copy(view = view) }
    }

    /** 顶栏 / 导图根节点 / 文档大标题共用的页面标题。 */
    fun updateTitle(title: String) {
        val value = title.take(MAX_TITLE_LENGTH)
        updateOpenPage { page ->
            page.copy(
                title = value,
                root = page.root.copy(text = value),
            )
        }
    }

    /** 文档视图的正文，保存在 Page.root.body（与 PC v4 一致）。 */
    fun updateRootBody(body: String) {
        updateOpenPage { page ->
            page.copy(root = page.root.copy(body = body))
        }
    }

    fun updateBlockText(blockId: String, text: String) {
        val value = text.take(MAX_BLOCK_TEXT_LENGTH)
        updateOpenPage { page ->
            page.copy(root = page.root.updateBlock(blockId) { it.copy(text = value) })
        }
    }

    fun updateBlockBody(blockId: String, body: String) {
        updateOpenPage { page ->
            page.copy(root = page.root.updateBlock(blockId) { it.copy(body = body) })
        }
    }

    /** 在根块下追加一个文本块；导图与文档同时可见。 */
    fun addBlock() {
        val page = openPage ?: return
        val now = System.currentTimeMillis()
        val block = Block(
            id = UUID.randomUUID().toString(),
            text = "新文本块",
            body = "",
        )
        library = library.copy(
            docs = library.docs.map { item ->
                if (item.id == page.id) {
                    item.copy(
                        root = item.root.copy(children = item.root.children + block),
                        updatedAt = now,
                    )
                } else {
                    item
                }
            },
            updatedAt = now,
        )
        saveNow()
    }

    /** Activity onStop / onCleared 时兜底，避免防抖窗口内的最后一笔输入丢失。 */
    fun flush() {
        saveJob?.cancel()
        saveJob = null
        store.save(library)
    }

    override fun onCleared() {
        flush()
        super.onCleared()
    }

    private fun updateOpenPage(
        immediate: Boolean = false,
        transform: (Page) -> Page,
    ) {        val id = library.currentDocId
        if (id.isEmpty()) return
        var changed = false
        val docs = library.docs.map { page ->
            if (page.id != id) {
                page
            } else {
                changed = true
                transform(page).copy(updatedAt = System.currentTimeMillis())
            }
        }
        if (!changed) return
        library = library.copy(
            docs = docs,
            updatedAt = System.currentTimeMillis(),
        )
        if (immediate) saveNow() else scheduleSave()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            store.save(library)
        }
    }

    private fun saveNow() {
        saveJob?.cancel()
        saveJob = null
        store.save(library)
    }

    private fun uniqueTitle(base: String): String {
        val used = library.docs.map { it.title.trim() }.toSet()
        if (base !in used) return base
        var index = 2
        while ("$base $index" in used) index += 1
        return "$base $index"
    }

    private fun Block.updateBlock(id: String, transform: (Block) -> Block): Block {
        if (this.id == id) return transform(this)
        val updatedChildren = children.map { it.updateBlock(id, transform) }
        return if (updatedChildren == children) this else copy(children = updatedChildren)
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 250L
        const val MAX_TITLE_LENGTH = 200
        const val MAX_BLOCK_TEXT_LENGTH = 500
    }
}
