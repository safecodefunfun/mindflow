package com.mindflow.app.shell

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import java.io.IOException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mindflow.app.auth.AuthStore
import com.mindflow.app.data.LibraryStore
import com.mindflow.app.data.LibraryTransfer
import com.mindflow.app.data.TabsStore
import com.mindflow.app.data.UndoStack
import com.mindflow.app.kb.KbIngest
import com.mindflow.app.kb.KbSearch
import com.mindflow.app.kb.KbSource
import com.mindflow.app.kb.KbSourceKind
import com.mindflow.app.kb.KbSourceStatus
import com.mindflow.app.kb.KbStore
import com.mindflow.app.kb.KbUpload
import com.mindflow.app.notes.BlockType
import com.mindflow.app.notes.NoteMode
import com.mindflow.app.notes.NoteModeStore
import com.mindflow.app.sync.SyncClient
import com.mindflow.app.sync.SyncEngine
import com.mindflow.app.sync.SyncPayload
import com.mindflow.app.sync.SyncSettings
import com.mindflow.app.sync.SyncStatus
import com.mindflow.app.sync.SyncStore
import com.mindflow.app.sync.VAULT_ID
import com.mindflow.app.sync.VaultCodec
import com.mindflow.app.ray.ModelClient
import com.mindflow.app.ray.ModelError
import com.mindflow.app.ray.ModelErrorKind
import com.mindflow.app.ray.ModelProvider
import com.mindflow.app.ray.ModelSettings
import com.mindflow.app.ray.ModelSettingsStore
import com.mindflow.app.ray.RayCitation
import com.mindflow.app.ray.RayMessage
import com.mindflow.app.ray.RayPrompt
import com.mindflow.app.ray.RaySession
import com.mindflow.app.ray.RaySessionStore
import com.mindflow.app.ray.RayStore
import com.mindflow.app.ray.StreamHandle
import com.mindflow.app.search.NoteSearch
import com.mindflow.app.search.SearchHit
import com.mindflow.app.search.SearchJump
import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.Library
import com.mindflow.core.model.LibraryOps
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private val modelStore = ModelSettingsStore(application)
    private val rayStore = RayStore(application)
    private val noteModeStore = NoteModeStore(application)
    private var saveJob: Job? = null
    private var rayJob: Job? = null
    private var rayHandle: StreamHandle? = null

    /**
     * 撤销 / 重做栈。语义与 PC `src/App.tsx` 的 `commit()` / `undo()` / `redo()` 一致：
     * 80 步上限、700ms 内同页同键合并、按页面隔离。
     */
    private val undoStack = UndoStack()

    /** 是否存在可撤销记录（顶栏撤销按钮的启用态）。 */
    var canUndo by mutableStateOf(false)
        private set

    /** 是否存在可重做记录（顶栏重做按钮的启用态）。 */
    var canRedo by mutableStateOf(false)
        private set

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

    /**
     * 子节点创建模式（创造 / 流动 / 自由）。与 PC `src/lib/note-mode.ts` 对齐，
     * 默认「流动」；只影响新增子节点时的交互，不改变已有数据。
     */
    var nodeMode by mutableStateOf(noteModeStore.load())
        private set

    /** 模型配置（地址 / 模型名 / apiKey）。密钥来自应用私有目录，不写日志、不进库。 */
    var modelSettings by mutableStateOf(modelStore.load())
        private set

    /** Ray 会话：跨进程保留，最多 200 条。 */
    var rayMessages by mutableStateOf(rayStore.load())
        private set

    var rayStreaming by mutableStateOf(false)
        private set

    /** 最近一次失败原因（也用于「未配置模型」提示），界面顶部横幅显示。 */
    var rayError by mutableStateOf<String?>(null)
        private set

    /** 一次性提示，例如「已停止生成」。 */
    var rayNotice by mutableStateOf<String?>(null)
        private set

    // ---------- Ray 多会话与检索范围 ----------

    private val raySessionStore = RaySessionStore(application)

    /** 全部 Ray 会话，按更新时间倒序。 */
    var raySessions by mutableStateOf<List<RaySession>>(emptyList())
        private set

    /** 当前会话 id。 */
    var rayCurrentId by mutableStateOf("")
        private set

    /** 检索范围：是否包含笔记（导图 / 文档）。 */
    var rayScopeNotes by mutableStateOf(true)
        private set

    /** 检索范围：选中的知识库 id；空集表示不检索任何知识库。 */
    var rayScopeKbIds by mutableStateOf<Set<String>>(emptySet())
        private set

    private var searchNonce = 0

    // ---------- 服务器同步 ----------

    private val syncStore = SyncStore(application)
    private val syncEngine = SyncEngine()
    private val authStore = AuthStore(application)
    private var autoSyncJob: Job? = null
    private var autoSyncPollJob: Job? = null

    /** 同步设置（服务器地址 / 令牌 / 自动同步 / 设备 id），只存本机。 */
    var syncSettings by mutableStateOf(syncStore.load())
        private set

    /** 最近一次同步的状态，设置页「同步状态」展示。 */
    var syncStatus by mutableStateOf(SyncStatus())
        private set

    var syncRunning by mutableStateOf(false)
        private set

    /** 一次性同步提示（Toast 用）。 */
    var syncMessage by mutableStateOf<String?>(null)
        private set

    /**
     * 实际使用的同步服务器地址。
     *
     * Android 没有 PC 的同源 `/sync-api`，所以设置里是相对路径（默认值）时
     * 回退到账户服务器；这样登录后不需要再手填一次地址。
     */
    val syncServer: String
        get() {
            val configured = SyncClient.normalizeBase(syncSettings.baseUrl)
            if (configured.startsWith("http://") || configured.startsWith("https://")) return configured
            return SyncClient.normalizeBase(authStore.serverBase())
        }

    val syncConfigured: Boolean get() = syncServer.isNotEmpty()

    // ---------- 资料库 ----------

    private val kbStore = KbStore(application)

    /** 默认知识库元信息（`kbId = "default"`）。 */
    var kbMeta by mutableStateOf(kbStore.defaultKb())
        private set

    /** 当前知识库下的资料列表。 */
    var kbSources by mutableStateOf(kbStore.sources(kbStore.defaultKb().id))
        private set

    var kbBusy by mutableStateOf(false)
        private set

    /** 资料库的一次性提示（导入结果 / 解析失败原因）。 */
    var kbMessage by mutableStateOf<String?>(null)
        private set

    /** 全部知识库（多库），按创建时间升序。 */
    var kbList by mutableStateOf(kbStore.metas())
        private set

    /** 当前选中的知识库 id；删除后自动回落到第一个。 */
    var kbCurrentId by mutableStateOf(kbStore.defaultKb().id)
        private set

    val pages: List<Page> get() = library.docs
    val folders: List<Folder> get() = library.folders
    val openPage: Page? get() = library.docs.firstOrNull { it.id == library.currentDocId }

    init {
        restoreSession()
        initRaySessions()
        // 首次启动创建空库文件；从旧版本读入时也会把归一后的 v4 写回。
        store.save(library)
        tabsStore.save(tabs)
        // 与 PC 一致：启动后补一次自动同步
        scheduleAutoSync(2500)
        startAutoSyncPoll()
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
        recordUndo(UndoStack.LIBRARY_SCOPE)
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
        recordUndo(UndoStack.LIBRARY_SCOPE)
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
        recordUndo(folderId)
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
        recordUndo(pageId)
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

    /**
     * 删除页面。与 PC 的 `deleteDocument` 一样至少保留一个页面，
     * 并同步清理标签与 `currentDocId`；返回给界面展示的提示文案。
     */
    fun deletePage(pageId: String): String? {
        if (library.docs.size <= 1) return "至少保留一个页面"
        val page = library.docs.firstOrNull { it.id == pageId } ?: return null
        recordUndo(pageId)
        val result = LibraryOps.deletePage(
            library = library,
            pageId = pageId,
            tabs = tabs,
            now = System.currentTimeMillis(),
        ) ?: return null
        library = result.library
        updateTabs(result.tabs)
        searchJump = null
        // 列表视图保持列表；工作区里删的是当前页时跟随 nextCurrent。
        showLibrary = showLibrary || result.library.currentDocId.isEmpty()
        saveNow()
        return "已删除页面「${page.title.ifBlank { LibraryOps.UNTITLED_PAGE }}」"
    }

    /**
     * 删除文件夹。与 PC 的 `deleteFolder` 一致：子文件夹与页面上移到父级，
     * 不级联删除内容；备份文件从不作为删除对象。
     */
    fun deleteFolder(folderId: String): String? {
        val folder = library.folders.firstOrNull { it.id == folderId } ?: return null
        recordUndo(folderId)
        val impact = LibraryOps.folderImpact(library.folders, library.docs, folderId)
        val next = LibraryOps.deleteFolder(
            library = library,
            folderId = folderId,
            now = System.currentTimeMillis(),
        ) ?: return null
        library = next
        saveNow()
        return if (impact.isEmpty) {
            "已删除文件夹「${folder.name}」"
        } else {
            "已删除文件夹「${folder.name}」，${impact.pages} 个页面与 ${impact.folders} 个子文件夹已上移到上一级"
        }
    }

    /** 移动页面；不存在的目标文件夹回退到根目录，id 与标签保持不变。 */
    fun movePage(pageId: String, folderId: String?): String? {
        recordUndo(pageId)
        val next = LibraryOps.movePage(
            library = library,
            pageId = pageId,
            folderId = folderId,
            now = System.currentTimeMillis(),
        ) ?: return "页面已在目标位置"
        library = next
        saveNow()
        return "已移动到${LibraryOps.folderPath(next.folders, folderId)}"
    }

    /** 移动文件夹；禁止移动到自身或子级，重名自动追加序号。 */
    fun moveFolder(folderId: String, parentId: String?): String? {
        if (!LibraryOps.canMoveFolder(library.folders, folderId, parentId)) {
            return "不能把文件夹移动到自身或子文件夹里"
        }
        recordUndo(folderId)
        val next = LibraryOps.moveFolder(
            library = library,
            folderId = folderId,
            parentId = parentId,
            now = System.currentTimeMillis(),
        ) ?: return "文件夹已在目标位置"
        library = next
        saveNow()
        return if (parentId == null) "文件夹已移到根目录" else "文件夹已移动"
    }

    // ---------- 库文件导入导出 ----------

    /** 导出 `.mindflow.json`（无信封 v4 库，与 PC 导出一致）。 */
    fun exportLibraryJson(): String = LibraryTransfer.exportJson(library)

    /** 导出 Markdown 库 zip（每页一个 `.md`，目录即文件夹）。 */
    fun exportVaultZip(): ByteArray = LibraryTransfer.exportVaultZip(library)

    /**
     * 导入库文件（`.mindflow.json` / `.zip`）。
     * [merge] 为 true 时保留现有内容并追加，false 时覆盖。
     * 返回给界面展示的提示文案。
     */
    fun importLibrary(bytes: ByteArray, merge: Boolean): String {
        val incoming = runCatching {
            val text = bytes.toString(Charsets.UTF_8)
            LibraryTransfer.parseJson(text) ?: LibraryTransfer.parseVaultZip(bytes)
        }.getOrNull() ?: return "无法识别的库文件"
        recordUndo(UndoStack.LIBRARY_SCOPE)
        library = if (merge) {
            LibraryTransfer.merge(library, incoming)
        } else {
            LibraryTransfer.replace(library, incoming)
        }
        // 导入后撤销栈与标签都失效：页面 id 可能已经重分配。
        undoStack.clear()
        syncUndoFlags()
        restoreSession()
        saveNow()
        return if (merge) {
            "已合并 ${incoming.docs.size} 个页面"
        } else {
            "已覆盖为 ${incoming.docs.size} 个页面"
        }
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
        updateOpenPage(key = "title") { page ->
            page.copy(
                title = value,
                root = page.root.copy(text = value),
            )
        }
    }

    /** 文档视图的正文，保存在 Page.root.body（与 PC v4 一致）。 */
    fun updateRootBody(body: String) {
        updateOpenPage(key = "body") { page ->
            page.copy(root = page.root.copy(body = body))
        }
    }

    fun updateBlockText(blockId: String, text: String) {
        val value = text.take(MAX_BLOCK_TEXT_LENGTH)
        updateOpenPage(key = "block-text:$blockId") { page ->
            page.copy(root = page.root.updateBlock(blockId) { it.copy(text = value) })
        }
    }

    fun updateBlockBody(blockId: String, body: String) {
        updateOpenPage(key = "block-body:$blockId") { page ->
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
        recordUndo(page.id)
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
        updateOpenPage(immediate = true, key = "collapse:$blockId") { page ->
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

    // ---------- 节点模式与笔记关联 ----------

    /** 切换子节点创建模式；只影响后续新增节点的交互，不改动已有数据。 */
    fun updateNodeMode(mode: NoteMode) {
        if (nodeMode == mode) return
        nodeMode = mode
        noteModeStore.save(mode)
    }

    /**
     * 把导图节点关联到一篇已有笔记（写 `Block.noteId`）。
     * 与 PC 的 `linkNodeToNote` 一致：标题跟随笔记标题，点击节点打开该页面。
     * 传 `null` 表示解除关联，节点退化为普通节点。
     */
    fun linkNodeToPage(blockId: String, pageId: String?) {
        if (pageId != null && library.docs.none { it.id == pageId }) return
        updateOpenPage(immediate = true) { page ->
            page.copy(
                root = page.root.updateBlock(blockId) { block ->
                    if (block.noteId == pageId) block else block.copy(noteId = pageId)
                },
            )
        }
    }

    /**
     * 为节点新建一篇笔记并立即关联，返回新页面 id。
     * 对应 PC 的「新建笔记」分支：新页面标题取节点标题，节点写入 `noteId`。
     */
    fun createNoteForNode(blockId: String): String? {
        val page = openPage ?: return null
        val block = page.root.findBlock(blockId) ?: return null
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val title = uniqueTitle(block.text.trim().ifEmpty { "未命名笔记" })
        val note = Page(
            id = id,
            title = title,
            view = PageView.Document,
            root = Block(id = "$id-root", text = title, body = ""),
            folderId = page.folderId,
            lastOpenedAt = now,
            updatedAt = now,
        )
        recordUndo(page.id)
        library = library.copy(
            docs = library.docs.map { item ->
                if (item.id == page.id) {
                    item.copy(
                        root = item.root.updateBlock(blockId) { it.copy(noteId = id) },
                        updatedAt = now,
                    )
                } else {
                    item
                }
            },
            updatedAt = now,
        )
        updateTabs(tabs + id)
        saveNow()
        return id
    }

    // ---------- 文档块插入 ----------

    /**
     * 在指定块之后插入一个块（`afterBlockId = null` 表示追加到根块末尾）。
     * 与 PC 的 `/` 菜单插入一致：块正文写成 Markdown 源码，导图节点标题取首行。
     */
    fun insertBlock(type: BlockType, afterBlockId: String? = null, input: String = "") {
        if (openPage == null) return
        val markdown = type.buildMarkdown(input)
        val title = markdown.lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.trimStart('#')
            ?.trim()
            .orEmpty()
            .ifEmpty { type.label }
        val block = Block(
            id = UUID.randomUUID().toString(),
            text = title.take(MAX_BLOCK_TEXT_LENGTH),
            body = markdown,
        )
        updateOpenPage(immediate = true) { current ->
            current.copy(root = current.root.insertAfter(afterBlockId, block))
        }
    }

    /** 切换待办块的完成状态：`- [ ]` ↔ `- [x]`。 */
    fun toggleTodo(blockId: String) {        updateOpenPage(immediate = true) { page ->
            page.copy(
                root = page.root.updateBlock(blockId) { block ->
                    val body = block.body ?: return@updateBlock block
                    val next = when {
                        body.contains("- [ ]") -> body.replaceFirst("- [ ]", "- [x]")
                        body.contains("- [x]") -> body.replaceFirst("- [x]", "- [ ]")
                        else -> return@updateBlock block
                    }
                    block.copy(body = next)
                },
            )
        }
    }

    /**
     * 阅读态点击任务列表项：参数是原始行内容（如 `- [ ] 待办`）。
     * 在根正文或某个块的正文里定位该行并取反 `[ ]` / `[x]`。
     */
    fun toggleTodoLine(rawLine: String) {
        val page = openPage ?: return
        val rootBody = page.root.body.orEmpty()
        if (rootBody.contains(rawLine)) {
            updateOpenPage(key = "body") { current ->
                current.copy(root = current.root.copy(body = toggleTodoIn(rootBody, rawLine)))
            }
            return
        }
        updateOpenPage(immediate = true) { current ->
            current.copy(root = current.root.updateBlockBodyContaining(rawLine))
        }
    }

    /** 把正文里的 `- [ ]` / `- [x]` 取反；找不到就原样返回。 */
    private fun toggleTodoIn(body: String, rawLine: String): String {
        val next = when {
            rawLine.contains("- [ ]") -> rawLine.replaceFirst("- [ ]", "- [x]")
            rawLine.contains("- [x]") -> rawLine.replaceFirst("- [x]", "- [ ]")
            else -> return body
        }
        return body.replaceFirst(rawLine, next)
    }

    /** 在块树里找到正文包含 [rawLine] 的块并切换待办状态。 */
    private fun Block.updateBlockBodyContaining(rawLine: String): Block {
        val body = this.body
        if (body != null && body.contains(rawLine)) {
            return copy(body = toggleTodoIn(body, rawLine))
        }
        val updated = children.map { it.updateBlockBodyContaining(rawLine) }
        return if (updated == children) this else copy(children = updated)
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
        updateOpenPage(immediate = true, record = false) { page ->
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

    // ---------- Ray 问答 ----------

    fun updateModelSettings(next: ModelSettings) {
        modelSettings = next
        modelStore.save(next)
    }

    /** 切换服务商：地址与模型取预设草稿，key 回填该服务商已保存的值。 */
    fun selectModelProvider(provider: ModelProvider) {
        updateModelSettings(modelStore.draftFor(provider, modelSettings))
    }

    fun clearRayNotice() {
        rayNotice = null
    }

    fun dismissRayError() {
        rayError = null
    }

    // ---------- Ray 会话与检索范围 ----------

    /** 启动时恢复会话列表；旧的单会话 `thread.json` 迁移成第一个会话。 */
    private fun initRaySessions() {
        val loaded = raySessionStore.load()
        val legacy = rayMessages
        raySessions = when {
            loaded.isNotEmpty() -> loaded
            legacy.isNotEmpty() -> listOf(
                RaySession(
                    id = RaySessionStore.LEGACY_SESSION_ID,
                    title = raySessionStore.titleOf(legacy.firstOrNull { it.isUser }?.content.orEmpty()),
                    createdAt = legacy.first().createdAt,
                    updatedAt = legacy.last().createdAt,
                    messages = legacy,
                ),
            )
            else -> emptyList()
        }
        if (raySessions.isNotEmpty()) raySessionStore.save(raySessions)
        val stored = raySessionStore.currentId()
        val current = raySessions.firstOrNull { it.id == stored } ?: raySessions.firstOrNull()
        if (current != null) {
            rayCurrentId = current.id
            rayMessages = current.messages
            raySessionStore.saveCurrentId(current.id)
        } else {
            newRaySession()
        }
    }

    /** 新建会话：先把当前会话落盘，再开一个空会话。 */
    fun newRaySession() {
        if (rayMessages.isNotEmpty()) persistRay()
        val now = System.currentTimeMillis()
        val session = RaySession(
            id = "ray-${UUID.randomUUID()}",
            title = RaySessionStore.NEW_SESSION_TITLE,
            createdAt = now,
            updatedAt = now,
            messages = emptyList(),
        )
        raySessions = listOf(session) + raySessions
        rayCurrentId = session.id
        rayMessages = emptyList()
        rayError = null
        rayNotice = null
        raySessionStore.save(raySessions)
        raySessionStore.saveCurrentId(session.id)
    }

    /** 切换会话；切换前先把当前会话的消息写回列表。 */
    fun switchRaySession(id: String) {
        if (id == rayCurrentId) return
        val target = raySessions.firstOrNull { it.id == id } ?: return
        if (rayMessages.isNotEmpty()) persistRay()
        rayCurrentId = id
        rayMessages = target.messages
        rayError = null
        rayNotice = null
        raySessionStore.saveCurrentId(id)
    }

    /** 删除会话；删的是当前会话时切到相邻会话。 */
    fun deleteRaySession(id: String) {
        val remaining = raySessions.filterNot { it.id == id }
        raySessions = remaining
        raySessionStore.save(remaining)
        if (id != rayCurrentId) return
        if (remaining.isEmpty()) {
            rayCurrentId = ""
            rayMessages = emptyList()
            newRaySession()
        } else {
            switchRaySession(remaining.first().id)
        }
    }

    /** 检索范围：切换是否包含笔记（导图 / 文档）。 */
    fun toggleRayScopeNotes() {
        rayScopeNotes = !rayScopeNotes
    }

    /** 检索范围：切换某个知识库。 */
    fun toggleRayScopeKb(kbId: String) {
        rayScopeKbIds = if (kbId in rayScopeKbIds) rayScopeKbIds - kbId else rayScopeKbIds + kbId
    }

    /** 检索范围：全选 / 全不选知识库。 */
    fun setRayScopeAllKbs(selected: Boolean) {
        rayScopeKbIds = if (selected) kbList.map { it.id }.toSet() else emptySet()
    }

    /**
     * 提问：先用 [NoteSearch] 取最多 6 条笔记命中拼上下文，再流式请求模型。
     * 失败 / 停止 / 未配置都会落到明确的界面状态，不静默丢弃。
     */
    fun askRay(question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty() || rayStreaming) return
        val settings = modelSettings
        if (!settings.isConfigured()) {
            rayError = "还没有配置模型。请在「设置 → 模型」里选择服务商、填写模型名与 API Key。"
            return
        }
        rayError = null
        rayNotice = null

        val history = rayMessages
        val now = System.currentTimeMillis()
        val userMessage = RayMessage(
            id = "ray-${UUID.randomUUID()}-u",
            role = "user",
            content = trimmed,
            createdAt = now,
        )
        val assistantId = "ray-${UUID.randomUUID()}-a"
        val placeholder = RayMessage(
            id = assistantId,
            role = "assistant",
            content = "",
            createdAt = now,
            question = trimmed,
        )
        rayMessages = history + userMessage + placeholder
        rayStreaming = true

        val hits = collectRayHits(trimmed)
        val citations = RayPrompt.citations(hits)
        val requestMessages = RayPrompt.messages(trimmed, hits, history)

        rayJob = viewModelScope.launch {
            val handle = StreamHandle()
            rayHandle = handle
            try {
                val answer = ModelClient.streamChat(settings, requestMessages, handle) { full ->
                    updateRayMessage(assistantId) { it.copy(content = full) }
                }
                val used = RayPrompt.citedNumbers(answer)
                val finalMessage = placeholder.copy(
                    content = answer,
                    citations = citations.filter { it.n in used },
                )
                updateRayMessage(assistantId) { finalMessage }
                persistRay()
            } catch (cancelled: CancellationException) {
                finishStopped(assistantId)
                throw cancelled
            } catch (error: ModelError) {
                if (error.kind == ModelErrorKind.Abort) {
                    finishStopped(assistantId)
                } else {
                    val message = error.message ?: "调用模型失败"
                    updateRayMessage(assistantId) { it.copy(content = message, failed = true) }
                    rayError = message
                    persistRay()
                }
            } catch (error: Exception) {
                val message = "调用模型失败：${error.message ?: error::class.simpleName ?: "未知错误"}"
                updateRayMessage(assistantId) { it.copy(content = message, failed = true) }
                rayError = message
                persistRay()
            } finally {
                rayHandle = null
                rayJob = null
                rayStreaming = false
            }
        }
    }

    /** 停止生成：先断开连接再取消协程，保证阻塞读取立刻结束。 */
    fun stopRay() {
        rayHandle?.abort()
        rayJob?.cancel()
    }

    /** 重试：删掉失败的那条回答，用原问题重新提问（与 PC「重新生成」一致）。 */
    fun retryRay(messageId: String) {
        if (rayStreaming) return
        val message = rayMessages.firstOrNull { it.id == messageId } ?: return
        val question = message.question?.takeIf { it.isNotBlank() } ?: return
        rayMessages = rayMessages.filterNot { it.id == messageId }
        rayError = null
        askRay(question)
    }

    /**
     * 点击引用：把引用还原成一条检索命中，复用 [openSearchHit] 的
     * 「切视图 / 展开祖先 / 居中 / 高亮」逻辑，不另写一套跳转。
     */
    fun openRayCitation(citation: RayCitation, question: String) {
        if (citation.docId.isBlank()) {
            rayNotice = "这条引用没有可跳转的页面"
            return
        }
        openSearchHit(
            hit = SearchHit(
                docId = citation.docId,
                docTitle = citation.title,
                nodeId = citation.nodeId,
                nodeLabel = null,
                text = citation.snippet,
                snippet = citation.snippet,
                score = 0.0,
            ),
            query = question,
        )
    }

    private fun finishStopped(assistantId: String) {
        val partial = rayMessages.firstOrNull { it.id == assistantId }?.content.orEmpty()
        if (partial.isBlank()) {
            rayMessages = rayMessages.filterNot { it.id == assistantId }
        } else {
            updateRayMessage(assistantId) {
                it.copy(content = partial, citations = emptyList(), failed = false)
            }
        }
        rayNotice = "已停止生成"
        persistRay()
    }

    private fun updateRayMessage(id: String, transform: (RayMessage) -> RayMessage) {
        rayMessages = rayMessages.map { if (it.id == id) transform(it) else it }
    }

    private fun persistRay() {
        val now = System.currentTimeMillis()
        val existing = raySessions.firstOrNull { it.id == rayCurrentId }
        val firstUser = rayMessages.firstOrNull { it.isUser }?.content.orEmpty()
        val updated = if (existing == null) {
            RaySession(
                id = rayCurrentId.ifBlank { "ray-${UUID.randomUUID()}" },
                title = raySessionStore.titleOf(firstUser),
                createdAt = now,
                updatedAt = now,
                messages = rayMessages,
            )
        } else {
            existing.copy(
                title = if (existing.messages.none { it.isUser }) {
                    raySessionStore.titleOf(firstUser)
                } else {
                    existing.title
                },
                messages = rayMessages,
                updatedAt = now,
            )
        }
        rayCurrentId = updated.id
        raySessions = (listOf(updated) + raySessions.filterNot { it.id == updated.id })
            .sortedByDescending { it.updatedAt }
        raySessionStore.save(raySessions)
    }

    /**
     * 按当前检索范围收集上下文命中：笔记走 [NoteSearch]，知识库走 [KbSearch]。
     * 知识库命中没有可跳转的页面 id，`docId` 留空，点击引用时给出提示。
     */
    private fun collectRayHits(question: String): List<SearchHit> {
        val result = ArrayList<SearchHit>()
        if (rayScopeNotes) {
            result += NoteSearch.search(pages, question, RayPrompt.MAX_HITS)
        }
        if (rayScopeKbIds.isNotEmpty()) {
            rayScopeKbIds.forEach { kbId ->
                val sources = kbStore.sources(kbId)
                if (sources.isEmpty()) return@forEach
                val chunks = sources.flatMap { kbStore.chunks(it.id) }
                val kbName = kbList.firstOrNull { it.id == kbId }?.name ?: "知识库"
                KbSearch.search(sources, chunks, question, RayPrompt.MAX_HITS).forEach { hit ->
                    result += SearchHit(
                        docId = "",
                        docTitle = "$kbName · ${hit.source.title}",
                        nodeId = null,
                        nodeLabel = null,
                        text = hit.chunk.text,
                        snippet = hit.snippet,
                        score = hit.score,
                    )
                }
            }
        }
        return result.sortedByDescending { it.score }.take(RayPrompt.MAX_HITS)
    }

    /** Activity onStop / onCleared 时兜底，避免防抖窗口内的最后一笔输入丢失。 */
    fun flush() {
        saveJob?.cancel()
        saveJob = null
        autoSyncJob?.cancel()
        autoSyncJob = null
        store.save(library)
        tabsStore.save(tabs)
        persistRay()
        raySessionStore.flush()
    }

    override fun onCleared() {
        flush()
        super.onCleared()
    }

    // ---------- 服务器同步 ----------

    fun updateSyncSettings(next: SyncSettings) {
        syncSettings = syncStore.save(next)
    }

    fun setAutoSync(enabled: Boolean) {
        updateSyncSettings(syncSettings.copy(auto = enabled))
        if (enabled) {
            scheduleAutoSync(200)
        } else {
            autoSyncJob?.cancel()
            autoSyncJob = null
        }
    }

    /**
     * 登录成功后：默认打开「自动同步」并很快补一次同步。
     *
     * 之前登录只写会话、不动同步开关（默认 false），用户还得自己进设置拨开关、
     * 再点「立即同步」——这就是「同步好像没落地」的体感来源之一。登录即自动同步
     * 不改变任何数据语义：仍然走同一个 performSync（三方合并 + 对齐远端仓库）。
     */
    fun enableAutoSyncAfterLogin() {
        if (!syncSettings.auto) updateSyncSettings(syncSettings.copy(auto = true))
        scheduleAutoSync(200)
    }

    /** 回到前台时补一次自动同步（对齐 PC 的 `visibilitychange → schedule(800)`）。 */
    fun syncOnForeground() {
        scheduleAutoSync(800)
    }

    /**
     * 前台定时拉取：每 [AUTO_SYNC_POLL_MS] 毫秒检查一次。
     *
     * 之前的自动同步只在「编辑 / 启动 / 回前台」时触发 —— 手机一直开着不动，
     * 桌面端新写的页面就永远拉不过来（用户反馈：「桌面有 ZYNQ，Android 没有」）。
     * 这里补一个轻量轮询：只在 auto 打开、已配置、且没有同步在跑时做一次
     * performSync —— 内容没变时签名相同，只更新水位（一次 GET，不推送）。
     */
    private fun startAutoSyncPoll() {
        autoSyncPollJob?.cancel()
        autoSyncPollJob = viewModelScope.launch {
            while (isActive) {
                delay(AUTO_SYNC_POLL_MS)
                if (syncSettings.auto && syncConfigured && !syncRunning) {
                    performSync()
                }
            }
        }
    }

    fun clearSyncMessage() {
        syncMessage = null
    }

    fun clearKbMessage() {
        kbMessage = null
    }

    /** 试连同步服务器（只读 /meta），返回「是否成功 + 提示文案」。 */
    suspend fun testSyncConnection(): Pair<Boolean, String> {
        val session = authStore.load()
        return SyncClient.testConnection(syncServer, session?.token.orEmpty()).fold(
            onSuccess = { it.ok to it.message },
            onFailure = { false to (it.message ?: "测试连接失败") },
        )
    }

    /** 立即同步；返回界面提示文案。 */
    suspend fun runSyncNow(): String {
        val message = performSync()
        syncMessage = message
        return message
    }

    /**
     * 双向同步主流程：取本地库 + 知识库 → 三方合并 → 把合并结果落回本地。
     * 与 PC `src/lib/sync.ts` 的 `doSync` 同语义，差异只在存储层。
     */
    private suspend fun performSync(): String {
        if (syncRunning) return "正在同步…"
        val settings = syncSettings
        val server = syncServer
        if (server.isEmpty()) return "请先填写同步服务器地址"

        syncRunning = true
        syncStatus = syncStatus.copy(running = true, lastError = null, lastMessage = "正在同步…")
        return try {
            val session = authStore.load()
            val run = syncEngine.sync(
                // 引擎内部会再次归一化 baseUrl；这里传入实际生效的地址，
                // 否则相对路径（默认 /sync-api）在 Android 上无法发起请求。
                settings = settings.copy(baseUrl = server),
                localLibrary = library,
                localKb = kbStore.exportAll(),
                base = syncStore.loadBase(server),
                sessionToken = session?.token,
            )
            val error = run.error
            if (error != null) {
                syncStatus = syncStatus.copy(
                    running = false,
                    lastError = error,
                    lastMessage = null,
                )
                error
            } else {
                // 仓库 id 不一定叫 "default"：远端是 PC 仓库（随机 id）时，引擎会把
                // 本地单库对齐过去，并把实际对齐的 id 放在 run.vaultId 里。
                run.merged?.let { merged -> applyMergedPayload(merged, run.vaultId) }
                run.newBase?.let { syncStore.saveBase(run.baseServer, it) }
                val at = System.currentTimeMillis()
                syncSettings = syncStore.save(
                    syncSettings.copy(
                        lastSyncAt = at,
                        lastRevision = run.revision,
                        // 记住这次对齐到的仓库 id：PC 端是随机 id 时，后续同步直接按它读写，
                        // 也避免每次都把旧基线重算一遍。
                        vaultId = run.vaultId,
                    ),
                )
                val sources = kbStore.sources(kbCurrentId).size
                val message = if (run.pulled) {
                    "已合并服务器更新 · ${library.docs.size} 页 · $sources 条资料"
                } else {
                    "已同步 · ${library.docs.size} 页 · $sources 条资料"
                }
                syncStatus = syncStatus.copy(
                    running = false,
                    lastSyncAt = at,
                    lastRevision = run.revision,
                    lastMessage = message,
                    lastError = null,
                )
                message
            }
        } catch (error: Exception) {
            val message = error.message ?: "同步失败"
            syncStatus = syncStatus.copy(running = false, lastError = message, lastMessage = null)
            message
        } finally {
            syncRunning = false
        }
    }

    /** 把合并后的仓库与知识库落回本地；当前页与标签只保留仍然存在的。 */
    private fun applyMergedPayload(merged: SyncPayload, vaultId: String = VAULT_ID) {
        merged.vaults[vaultId]?.let { vault ->
            val next = VaultCodec.parse(vault)
            if (next.docs != library.docs || next.folders != library.folders) {
                val current = library.currentDocId.takeIf { id -> next.docs.any { it.id == id } }
                    ?: next.currentDocId
                library = next.copy(currentDocId = current)
                tabs = tabs.filter { id -> library.docs.any { it.id == id } }
                tabsStore.save(tabs)
                searchJump = null
                store.save(library)
            }
        }
        kbStore.replaceAll(merged.kb)
        refreshKb()
    }

    /** 编辑停止后节流同步一次；与 PC 的 6 秒防抖一致。 */
    private fun scheduleAutoSync(delayMs: Long = AUTO_SYNC_DEBOUNCE_MS) {
        if (!syncSettings.auto || !syncConfigured) return
        autoSyncJob?.cancel()
        autoSyncJob = viewModelScope.launch {
            delay(delayMs)
            performSync()
        }
    }

    // ---------- 资料库 ----------

    fun refreshKb() {
        kbList = kbStore.metas()
        if (kbList.none { it.id == kbCurrentId }) {
            kbCurrentId = kbList.firstOrNull()?.id ?: KbStore.DEFAULT_KB_ID
        }
        kbMeta = kbList.firstOrNull { it.id == kbCurrentId } ?: kbStore.defaultKb()
        kbSources = kbStore.sources(kbCurrentId)
    }

    /** 切换当前知识库；与 PC 的 `activeKbId` 同义。 */
    fun selectKb(kbId: String) {
        if (kbList.none { it.id == kbId }) return
        kbCurrentId = kbId
        kbMeta = kbList.first { it.id == kbId }
        kbSources = kbStore.sources(kbId)
        kbMessage = null
    }

    /** 新建知识库，返回新 id；名称为空返回 null。 */
    fun createKb(name: String): String? {
        val id = kbStore.createMeta(name.trim()) ?: return null
        refreshKb()
        selectKb(id)
        kbMessage = "已创建知识库「${name.trim()}」"
        scheduleAutoSync(1500)
        return id
    }

    /** 重命名知识库。 */
    fun renameKb(kbId: String, name: String) {
        val value = name.trim()
        if (value.isEmpty()) return
        val meta = kbList.firstOrNull { it.id == kbId } ?: return
        kbStore.updateMeta(kbId, value, meta.description)
        refreshKb()
        kbMessage = "已重命名为「$value」"
        scheduleAutoSync(1500)
    }

    /** 删除知识库（连带资料 / 片段 / 消息）；返回提示文案。 */
    fun deleteKb(kbId: String): String? {
        val meta = kbList.firstOrNull { it.id == kbId } ?: return null
        if (!kbStore.deleteKb(kbId)) return "删除失败"
        refreshKb()
        kbMessage = "已删除知识库「${meta.name}」"
        scheduleAutoSync(1500)
        return kbMessage
    }

    /** 某条资料切出的片段数，列表上展示。 */
    fun chunksOf(sourceId: String): Int = kbStore.chunks(sourceId).size

    /** 导入「粘贴文本」资料；与 PC 的文本导入同一套切分规则。 */
    fun importKbText(title: String, text: String) {
        viewModelScope.launch {
            kbBusy = true
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    val clean = KbIngest.cleanText(text)
                    if (clean.isBlank()) return@runCatching "没有可导入的文字"
                    val now = System.currentTimeMillis()
                    val source = KbSource(
                        id = UUID.randomUUID().toString(),
                        kbId = kbCurrentId,
                        title = title.trim().ifBlank { "粘贴文本" },
                        kind = KbSourceKind.TEXT,
                        source = "粘贴文本",
                        tags = emptyList(),
                        createdAt = now,
                        updatedAt = now,
                        status = KbSourceStatus.DONE,
                        text = clean,
                        parsedAt = now,
                    )
                    kbStore.addSource(source)
                    kbStore.replaceChunks(source.id, KbIngest.chunk(source))
                    "已导入「${source.title}」"
                }.getOrElse { "导入失败：${it.message ?: "未知错误"}" }
            }
            refreshKb()
            kbBusy = false
            kbMessage = message
            scheduleAutoSync(1500)
        }
    }

    /** 导入本地文件（PDF / Word / Markdown / 文本 / 图片）。 */
    fun importKbFile(uri: Uri) {
        viewModelScope.launch {
            kbBusy = true
            val message = withContext(Dispatchers.IO) { importFileBlocking(uri) }
            refreshKb()
            kbBusy = false
            kbMessage = message
            scheduleAutoSync(1500)
        }
    }

    /** 导入网页链接：抓取正文；跨域 / 失败时保留标题与链接并给出提示。 */
    fun importKbUrl(url: String) {
        val normalized = KbIngest.normalizeUrl(url)
        if (normalized.isBlank()) {
            kbMessage = "请填写有效的网页链接"
            return
        }
        viewModelScope.launch {
            kbBusy = true
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    val title = KbIngest.titleFromUrl(normalized)
                    val extracted = KbIngest.extract(
                        context = getApplication(),
                        kind = KbSourceKind.URL,
                        name = title,
                        bytes = null,
                        url = normalized,
                    )
                    if (extracted.error != null) return@runCatching "抓取失败：${extracted.error}"
                    val now = System.currentTimeMillis()
                    val source = KbSource(
                        id = UUID.randomUUID().toString(),
                        kbId = kbCurrentId,
                        title = title,
                        kind = KbSourceKind.URL,
                        source = normalized,
                        tags = emptyList(),
                        createdAt = now,
                        updatedAt = now,
                        status = KbSourceStatus.DONE,
                        text = extracted.text,
                        url = normalized,
                        warning = extracted.warning,
                        parsedAt = now,
                    )
                    kbStore.addSource(source)
                    kbStore.replaceChunks(source.id, KbIngest.chunk(source))
                    "已导入「${source.title}」"
                }.getOrElse { "导入失败：${it.message ?: "未知错误"}" }
            }
            refreshKb()
            kbBusy = false
            kbMessage = message
            scheduleAutoSync(1500)
        }
    }

    private suspend fun importFileBlocking(uri: Uri): String {
        val context = getApplication<Application>()
        val resolver = context.contentResolver
        val name = displayNameOf(uri) ?: "未命名资料"
        val mime = resolver.getType(uri)
        val bytes = runCatching {
            resolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return "无法读取所选文件"
        if (bytes.size > MAX_IMPORT_BYTES) return "文件超过 50MB 上限"

        val kind = kindFor(name, mime)
        val now = System.currentTimeMillis()

        // 原文件先传文件服务（未登录则只留在本机解析），失败不阻断导入
        var fileKey: String? = null
        var uploadWarning: String? = null
        val session = authStore.load()
        if (session != null && kind in UPLOAD_KINDS) {
            KbUpload.upload(
                serverBase = authStore.serverBase(),
                token = session.token,
                fileName = name,
                mime = mime ?: "application/octet-stream",
                bytes = bytes,
            ).onSuccess { fileKey = it.key }
                .onFailure { uploadWarning = "原文件上传失败：${it.message}" }
        }

        val extracted = KbIngest.extract(context, kind, name, bytes, null)
        val base = KbSource(
            id = UUID.randomUUID().toString(),
            kbId = kbCurrentId,
            title = name.substringBeforeLast('.').ifBlank { name },
            kind = kind,
            source = name,
            tags = emptyList(),
            createdAt = now,
            updatedAt = now,
            status = if (extracted.error != null) KbSourceStatus.FAILED else KbSourceStatus.DONE,
            text = extracted.text,
            fileKey = fileKey,
            size = bytes.size.toLong(),
            warning = extracted.warning ?: uploadWarning,
            error = extracted.error,
            parsedAt = now,
        )
        kbStore.addSource(base)
        if (extracted.error == null) {
            kbStore.replaceChunks(base.id, KbIngest.chunk(base))
            return "已导入「${base.title}」"
        }
        return "「${base.title}」解析失败：${extracted.error}"
    }

    fun deleteKbSource(sourceId: String): String {
        val source = kbStore.sources(kbCurrentId).firstOrNull { it.id == sourceId }
            ?: return "资料不存在"
        kbStore.deleteSource(sourceId)
        refreshKb()
        scheduleAutoSync(1500)
        return "已删除「${source.title}」"
    }

    /** 资料库 BM25 检索（与 PC `kb-search.ts` 同参数）。 */
    fun searchKb(query: String, limit: Int = 20): List<KbSearch.KbHit> {
        if (query.isBlank()) return emptyList()
        val sources = kbSources
        val chunks = sources.flatMap { kbStore.chunks(it.id) }
        return KbSearch.search(sources, chunks, query, limit)
    }

    private fun displayNameOf(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                } else {
                    null
                }
            }
    }.getOrNull()

    /**
     * 笔记媒体（图片 / 附件）上传：读 Uri 字节 → [KbUpload.upload] → 返回可直接
     * 写进 Markdown 的 URL（`/file-api/files/users/<userId>/<key>`）。
     *
     * 供浮动格式工具条的「图片 / 附件」使用（差距分析 P0-2）：UI 层只负责
     * 选文件与把 markdown 插回光标处，读盘 / 上传全在本函数里，字节读取走
     * [Dispatchers.IO]，绝不在主线程读盘（对应 A-02）。
     *
     * 失败时返回中文文案的 [Result.failure]，调用方直接 Toast 给用户，
     * 不静默失败（与 PC `kb-files.ts` 的错误分类一致）。
     */
    suspend fun uploadNoteMedia(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val session = authStore.load()
        if (session == null) {
            return@withContext Result.failure(IOException("未登录，无法上传文件"))
        }
        val name = displayNameOf(uri) ?: "未命名资料"
        val mime = getApplication<Application>().contentResolver.getType(uri)
        val bytes = runCatching {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null) {
            return@withContext Result.failure(IOException("无法读取所选文件"))
        }
        KbUpload.upload(
            serverBase = syncServer,
            token = session.token,
            fileName = name,
            mime = mime ?: "application/octet-stream",
            bytes = bytes,
        ).map { it.url }
    }

    private fun kindFor(name: String, mime: String?): String {
        val extension = name.substringAfterLast('.', "").lowercase()
        return when {
            extension == "pdf" || mime == "application/pdf" -> KbSourceKind.PDF
            extension == "docx" ||
                mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ->
                KbSourceKind.DOCX
            extension == "md" || extension == "markdown" -> KbSourceKind.MD
            extension == "txt" || mime?.startsWith("text/") == true -> KbSourceKind.TXT
            mime?.startsWith("image/") == true || extension in IMAGE_EXTENSIONS -> KbSourceKind.IMAGE
            else -> KbSourceKind.TEXT
        }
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
        key: String? = null,
        record: Boolean = true,
        transform: (Page) -> Page,
    ) {
        val id = library.currentDocId
        if (id.isEmpty()) return
        val target = library.docs.firstOrNull { it.id == id } ?: return
        val updated = transform(target).copy(updatedAt = System.currentTimeMillis())
        if (updated == target) return
        if (record) recordUndo(id, key)
        library = library.copy(
            docs = library.docs.map { if (it.id == id) updated else it },
            updatedAt = System.currentTimeMillis(),
        )
        if (immediate) saveNow() else scheduleSave()
    }

    /** 记录一次撤销点；[key] 非空时 700ms 内的连续输入会合并成一步。 */
    private fun recordUndo(pageId: String, key: String? = null) {
        undoStack.record(library, pageId, key)
        syncUndoFlags()
    }

    private fun syncUndoFlags() {
        canUndo = undoStack.canUndo
        canRedo = undoStack.canRedo
    }

    /**
     * 撤销。与 PC 一致：优先撤当前页面，没有则撤库级操作
     * （新建 / 删除页面、文件夹、导入）。
     */
    fun undo() {
        val ids = listOf(library.currentDocId, UndoStack.LIBRARY_SCOPE)
            .filter { it.isNotEmpty() }
            .distinct()
        for (id in ids) {
            val previous = undoStack.undo(library, id) ?: continue
            library = previous.copy(updatedAt = System.currentTimeMillis())
            searchJump = null
            syncUndoFlags()
            saveNow()
            return
        }
    }

    /** 重做。 */
    fun redo() {
        val ids = listOf(library.currentDocId, UndoStack.LIBRARY_SCOPE)
            .filter { it.isNotEmpty() }
            .distinct()
        for (id in ids) {
            val next = undoStack.redo(library, id) ?: continue
            library = next.copy(updatedAt = System.currentTimeMillis())
            searchJump = null
            syncUndoFlags()
            saveNow()
            return
        }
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
            scheduleAutoSync()
        }
    }

    private fun saveNow() {
        saveJob?.cancel()
        saveJob = null
        store.save(library)
        scheduleAutoSync()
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

    /**
     * 在 [afterId] 指向的块之后插入 [block]；[afterId] 为 null 时追加到当前块末尾。
     * 找不到 [afterId] 时原样返回，避免把内容插到错误的位置。
     */
    private fun Block.insertAfter(afterId: String?, block: Block): Block {
        if (afterId == null) return copy(children = children + block)
        if (id == afterId) return copy(children = children + block, collapsed = false)
        val index = children.indexOfFirst { it.id == afterId }
        if (index >= 0) {
            val next = children.toMutableList()
            next.add(index + 1, block)
            return copy(children = next)
        }
        val updated = children.map { it.insertAfter(afterId, block) }
        return if (updated == children) this else copy(children = updated)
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
        const val AUTO_SYNC_DEBOUNCE_MS = 6000L
        /** 前台定时拉取间隔：桌面端改完后，手机最多 30 秒内看到。 */
        const val AUTO_SYNC_POLL_MS = 30_000L
        const val MAX_IMPORT_BYTES = 50 * 1024 * 1024
        val UPLOAD_KINDS = setOf(KbSourceKind.PDF, KbSourceKind.DOCX, KbSourceKind.IMAGE)
        val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic")
        const val MAX_TITLE_LENGTH = 200
        const val MAX_BLOCK_TEXT_LENGTH = 500
        const val MAX_FOLDER_NAME_LENGTH = 80
    }
}
