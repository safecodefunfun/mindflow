package com.mindflow.app.shell

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mindflow.app.data.LibraryStore
import com.mindflow.app.data.TabsStore
import com.mindflow.app.search.SearchHit
import com.mindflow.app.search.SearchJump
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
 * 应用外壳、页面组织与本地库状态。
 *
 * 页面、块、文件夹、currentDocId、lastOpenedAt 存在同一份 [Library] 里，
 * 与 PC 端 `src/types.ts` 的契约一致；打开的标签是会话状态，单独保存在
 * [TabsStore] 中，对应 PC 的 `mindflow.tabs.v1`，不进入库文件或同步载荷。
 */
class MindFlowViewModel(application: Application) : AndroidViewModel(application) {

    private val store = LibraryStore(application)
    private val tabsStore = TabsStore(application)
    private var saveJob: Job? = null

    var library by mutableStateOf(store.load() ?: Library())
        private set

    var destination by mutableStateOf(ShellDestination.Notes)
        private set

    var settingsOpen by mutableStateOf(false)
        private set

    /** true 时内容列显示页面 / 文件夹列表，false 时显示当前标签页。 */
    var showLibrary by mutableStateOf(true)
        private set

    var tabs by mutableStateOf<List<String>>(emptyList())
        private set

    /**
     * 搜索命中后的临时高亮。只在内存里保存，切换页面 / 视图 / 回到列表即清空，
     * 不写进库文件，也不进入 `/sync-api` 载荷。
     */
    var searchJump by mutableStateOf<SearchJump?>(null)
        private set

    private var searchNonce = 0

    val pages: List<Page> get() = library.docs
    val folders: List<Folder> get() = library.folders
    val openPage: Page? get() = library.docs.firstOrNull { it.id == library.currentDocId }

    init {
        restoreSession()
        // 首次启动创建空库文件；从旧版本读入时也会把归一后的 v4 写回。
        store.save(library)
        tabsStore.save(tabs)
    }

    fun selectDestination(destination: ShellDestination) {
        this.destination = destination
        settingsOpen = false
        showLibrary = true
        searchJump = null
    }

    fun openSettings() {
        settingsOpen = true
    }

    fun closeSettings() {
        settingsOpen = false
    }

    /** 从标签页返回列表；不关闭标签。 */
    fun showLibraryScreen() {
        showLibrary = true
        settingsOpen = false
        searchJump = null
    }

    fun createPage(view: PageView, folderId: String? = null) {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val title = uniqueTitle(if (view == PageView.Map) "未命名导图" else "未命名文档")
        val parentFolder = folderId?.takeIf { candidate ->
            library.folders.any { it.id == candidate }
        }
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
            folderId = parentFolder,
            lastOpenedAt = now,
            updatedAt = now,
        )
        library = library.copy(
            docs = library.docs + page,
            currentDocId = id,
            updatedAt = now,
        )
        updateTabs(tabs + id)
        destination = ShellDestination.Notes
        settingsOpen = false
        showLibrary = false
        saveNow()
    }

    fun createFolder(name: String, parentId: String? = null) {
        val value = name.trim().take(MAX_FOLDER_NAME_LENGTH)
        if (value.isEmpty()) return
        val parent = parentId?.takeIf { candidate ->
            library.folders.any { it.id == candidate }
        }
        val now = System.currentTimeMillis()
        val uniqueName = uniqueFolderName(value, parent)
        val folder = Folder(
            id = UUID.randomUUID().toString(),
            name = uniqueName,
            parentId = parent,
            createdAt = now,
        )
        library = library.copy(
            folders = library.folders + folder,
            updatedAt = now,
        )
        saveNow()
    }

    fun renameFolder(folderId: String, name: String) {
        val folder = library.folders.firstOrNull { it.id == folderId } ?: return
        val value = name.trim().take(MAX_FOLDER_NAME_LENGTH)
        if (value.isEmpty() || value == folder.name) return
        val uniqueName = uniqueFolderName(value, folder.parentId, exceptId = folderId)
        val now = System.currentTimeMillis()
        library = library.copy(
            folders = library.folders.map {
                if (it.id == folderId) it.copy(name = uniqueName) else it
            },
            updatedAt = now,
        )
        saveNow()
    }

    fun renamePage(pageId: String, title: String) {
        val page = library.docs.firstOrNull { it.id == pageId } ?: return
        val value = title.trim().take(MAX_TITLE_LENGTH)
        if (value.isEmpty() || value == page.title) return
        val now = System.currentTimeMillis()
        library = library.copy(
            docs = library.docs.map {
                if (it.id == pageId) {
                    it.copy(
                        title = value,
                        root = it.root.copy(text = value),
                        updatedAt = now,
                    )
                } else {
                    it
                }
            },
            updatedAt = now,
        )
        saveNow()
    }

    fun selectPage(pageId: String) {
        if (library.docs.none { it.id == pageId }) return
        val now = System.currentTimeMillis()
        if (pageId !in tabs) {
            updateTabs(tabs + pageId)
        }
        library = library.copy(
            docs = library.docs.map { item ->
                if (item.id == pageId) item.copy(lastOpenedAt = now) else item
            },
            currentDocId = pageId,
            updatedAt = now,
        )
        destination = ShellDestination.Notes
        settingsOpen = false
        showLibrary = false
        searchJump = null
        saveNow()
    }

    /**
     * 关闭标签。当前标签关闭后激活相邻标签；全部关闭时回到列表，
     * currentDocId 写为空，与「最近打开」/ 重启恢复保持一致。
     */
    fun closeTab(pageId: String) {
        val index = tabs.indexOf(pageId)
        if (index < 0) return
        searchJump = null
        val remaining = tabs.filterNot { it == pageId }
        updateTabs(remaining)
        if (library.currentDocId != pageId) return

        val now = System.currentTimeMillis()
        val nextId = remaining.getOrNull(index) ?: remaining.lastOrNull()
        library = library.copy(
            currentDocId = nextId.orEmpty(),
            updatedAt = now,
        )
        destination = ShellDestination.Notes
        showLibrary = nextId == null
        saveNow()
    }

    /** 切换同一页面的导图 / 文档视图，只改 page.view，不复制页面数据。 */
    fun switchPageView(view: PageView) {
        val page = openPage ?: return
        searchJump = null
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

    /** 折叠 / 展开导图节点的子节点；只对确实有子节点的块生效。 */
    fun toggleBlockCollapsed(blockId: String) {
        updateOpenPage(immediate = true) { page ->
            page.copy(
                root = page.root.updateBlock(blockId) { block ->
                    if (block.children.isEmpty()) block else block.copy(collapsed = !block.collapsed)
                },
            )
        }
    }

    /** 在指定节点下追加子节点并返回新 id，导图会立刻进入该节点的编辑态。 */
    fun addChildBlock(parentId: String): String? {
        val page = openPage ?: return null
        if (page.root.findBlock(parentId) == null) return null
        val id = UUID.randomUUID().toString()
        val block = Block(id = id, text = "", body = "")
        updateOpenPage(immediate = true) { current ->
            current.copy(
                root = current.root.updateBlock(parentId) { parent ->
                    parent.copy(children = parent.children + block, collapsed = false)
                },
            )
        }
        return id
    }

    /**
     * 从搜索结果跳到页面：节点命中切到导图并展开祖先链，
     * 文档命中切到文档阅读模式；随后写入一次性的 [SearchJump] 供高亮使用。
     */
    fun openSearchHit(hit: SearchHit, query: String) {
        if (library.docs.none { it.id == hit.docId }) return
        selectPage(hit.docId)
        val nodeId = hit.nodeId
        val wantView = if (nodeId != null) PageView.Map else PageView.Document
        updateOpenPage(immediate = true) { page ->
            val root = if (nodeId != null) {
                val (expanded, found) = page.root.expandPathTo(nodeId)
                if (found) expanded else page.root
            } else {
                page.root
            }
            page.copy(view = wantView, root = root)
        }
        searchNonce += 1
        searchJump = SearchJump(
            query = query.trim(),
            nodeId = nodeId,
            snippet = hit.snippet,
            nonce = searchNonce,
        )
    }

    /** Activity onStop / onCleared 时兜底，避免防抖窗口内的最后一笔输入丢失。 */
    fun flush() {
        saveJob?.cancel()
        saveJob = null
        store.save(library)
        tabsStore.save(tabs)
    }

    override fun onCleared() {
        flush()
        super.onCleared()
    }

    private fun restoreSession() {
        val pageIds = library.docs.map { it.id }.toSet()
        val stored = tabsStore.load()
        var valid = (stored ?: listOfNotNull(library.currentDocId.takeIf { it in pageIds }))
            .filter { it in pageIds }
            .distinct()

        // 与 PC 的 readTabIds 对齐：存过标签但全部失效时，回退到当前文档。
        if (stored != null && stored.isNotEmpty() && valid.isEmpty()) {
            valid = listOfNotNull(library.currentDocId.takeIf { it in pageIds })
        }
        // 标签写入与库写入是两个存储；标签为空但当前页仍有效时保留当前页，避免竞态丢标签。
        if (stored != null && stored.isEmpty() && valid.isEmpty()) {
            valid = listOfNotNull(library.currentDocId.takeIf { it in pageIds })
        }

        tabs = valid
        if (valid.isEmpty()) {
            showLibrary = true
            if (library.currentDocId.isNotEmpty()) {
                library = library.copy(currentDocId = "")
            }
        } else {
            showLibrary = false
            if (library.currentDocId !in valid) {
                library = library.copy(currentDocId = valid.first())
            }
        }
    }

    private fun updateOpenPage(
        immediate: Boolean = false,
        transform: (Page) -> Page,
    ) {
        val id = library.currentDocId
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

    private fun updateTabs(next: List<String>) {
        tabs = next
        tabsStore.save(next)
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

    private fun uniqueFolderName(
        base: String,
        parentId: String?,
        exceptId: String? = null,
    ): String {
        val used = library.folders
            .filter { it.parentId == parentId && it.id != exceptId }
            .map { it.name }
            .toSet()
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

    private fun Block.findBlock(id: String): Block? {
        if (this.id == id) return this
        children.forEach { child ->
            val found = child.findBlock(id)
            if (found != null) return found
        }
        return null
    }

    /**
     * 展开从根到 [targetId] 的祖先链，返回新树与是否命中。
     * 命中节点本身不改折叠状态，只保证它可见。
     */
    private fun Block.expandPathTo(targetId: String): Pair<Block, Boolean> {
        if (id == targetId) return this to true
        children.forEach { child ->
            val (updated, found) = child.expandPathTo(targetId)
            if (found) {
                return copy(
                    collapsed = false,
                    children = children.map { if (it.id == child.id) updated else it },
                ) to true
            }
        }
        return this to false
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 250L
        const val MAX_TITLE_LENGTH = 200
        const val MAX_BLOCK_TEXT_LENGTH = 500
        const val MAX_FOLDER_NAME_LENGTH = 80
    }
}
