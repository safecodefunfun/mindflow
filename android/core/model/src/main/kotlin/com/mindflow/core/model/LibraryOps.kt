package com.mindflow.core.model

/**
 * 页面 / 文件夹的整理操作：删除、移动与列表排序。
 *
 * 语义对齐 PC 端 `src/lib/library.ts` 的 `deleteFolder` / `moveDocToFolder` /
 * `moveFolder` 与 `src/App.tsx` 的 `deleteDocument`：
 * - 删除页面时清理标签与 `currentDocId`，并解除其它页面对它的节点引用；
 * - 删除文件夹时子文件夹与页面**上移到父级**，不级联删除内容；
 * - 移动只改 `folderId` / `parentId`，页面与文件夹 id 保持不变；
 * - 文件夹不能移动到自身或自己的后代，重名时在同一父级下追加序号。
 *
 * 这里全部是纯函数，不依赖 Android，便于用 JVM 单元测试覆盖。
 */
enum class LibrarySort {
    /** 按标题排序，与 PC `DocSidebar` 的 `localeCompare('zh')` 一致。 */
    Name,

    /** 按最近打开排序；这是 Android 的查看选项，PC 没有手动 / 最近排序字段。 */
    Recent,
}

/** 删除页面后需要同步写回的标签会话。 */
data class PageDeleteResult(
    val library: Library,
    val tabs: List<String>,
)

/** 移动对话框中的文件夹层级选项。 */
data class FolderOption(
    val folder: Folder,
    val depth: Int,
)

/** 删除文件夹时受影响的子树规模（不含文件夹自身）。 */
data class FolderImpact(
    val pages: Int,
    val folders: Int,
) {
    val isEmpty: Boolean get() = pages == 0 && folders == 0
}

object LibraryOps {

    const val ROOT_LABEL: String = "根目录"
    const val UNTITLED_PAGE: String = "未命名页面"
    const val UNTITLED_FOLDER: String = "未命名文件夹"

    fun findPage(library: Library, pageId: String): Page? =
        library.docs.firstOrNull { it.id == pageId }

    fun findFolder(folders: List<Folder>, folderId: String?): Folder? =
        folderId?.let { id -> folders.firstOrNull { it.id == id } }

    /** 文件夹自身及全部后代 id，用于阻止移动到自己的子树里。 */
    fun descendantFolderIds(folders: List<Folder>, folderId: String): Set<String> {
        val result = linkedSetOf(folderId)
        var changed = true
        while (changed) {
            changed = false
            folders.forEach { folder ->
                val parentId = folder.parentId
                if (parentId != null && parentId in result && folder.id !in result) {
                    result += folder.id
                    changed = true
                }
            }
        }
        return result
    }

    /** 上级路径，用于提示「已移动到 …」；根目录返回 [ROOT_LABEL]。 */
    fun folderPath(folders: List<Folder>, folderId: String?): String {
        if (folderId == null) return ROOT_LABEL
        val parts = ArrayDeque<String>()
        val seen = HashSet<String>()
        var current = findFolder(folders, folderId)
        while (current != null && seen.add(current.id)) {
            parts.addFirst(current.name)
            current = findFolder(folders, current.parentId)
        }
        return if (parts.isEmpty()) ROOT_LABEL else parts.joinToString(" / ")
    }

    /**
     * 目标父级是否允许：[parentId] 为空表示根目录；
     * 自身或后代一律拒绝。无效父级按 PC 语义回退到根目录，因此视为可移动。
     */
    fun canMoveFolder(
        folders: List<Folder>,
        folderId: String,
        parentId: String?,
    ): Boolean {
        if (findFolder(folders, folderId) == null) return false
        if (parentId == null) return true
        val target = findFolder(folders, parentId) ?: return true
        return target.id !in descendantFolderIds(folders, folderId)
    }

    /** 同一父级下去重命名，与 PC 的 `uniqueFolderName` 一致。 */
    fun uniqueFolderName(
        folders: List<Folder>,
        base: String,
        parentId: String?,
        exceptId: String? = null,
    ): String {
        val used = folders
            .filter { it.parentId == parentId && it.id != exceptId }
            .map { it.name }
            .toSet()
        if (base !in used) return base
        var index = 2
        while ("$base $index" in used) index += 1
        return "$base $index"
    }

    /** 删除文件夹：子文件夹与页面上移到父级，不删除内容。 */
    fun deleteFolder(library: Library, folderId: String, now: Long): Library? {
        val target = findFolder(library.folders, folderId) ?: return null
        return library.copy(
            folders = library.folders
                .filterNot { it.id == folderId }
                .map { folder ->
                    if (folder.parentId == folderId) {
                        folder.copy(parentId = target.parentId)
                    } else {
                        folder
                    }
                },
            docs = library.docs.map { page ->
                if (page.folderId == folderId) {
                    page.copy(folderId = target.parentId)
                } else {
                    page
                }
            },
            updatedAt = now,
        )
    }

    /** 删除文件夹的影响范围：整棵子树内的页面数与子文件夹数（不含自身）。 */
    fun folderImpact(folders: List<Folder>, docs: List<Page>, folderId: String): FolderImpact {
        val ids = descendantFolderIds(folders, folderId)
        val pages = docs.count { page -> page.folderId != null && page.folderId in ids }
        return FolderImpact(pages = pages, folders = ids.size - 1)
    }

    /** 移动页面：只改 `folderId`；不存在的目标按 PC 语义回退到根目录。 */
    fun movePage(library: Library, pageId: String, folderId: String?, now: Long): Library? {
        val page = findPage(library, pageId) ?: return null
        val target = findFolder(library.folders, folderId)?.id
        if (page.folderId == target) return null
        return library.copy(
            docs = library.docs.map { item ->
                if (item.id == pageId) item.copy(folderId = target) else item
            },
            updatedAt = now,
        )
    }

    /** 移动文件夹：禁止自身 / 后代，目标父级下重名时自动追加序号。 */
    fun moveFolder(library: Library, folderId: String, parentId: String?, now: Long): Library? {
        val folder = findFolder(library.folders, folderId) ?: return null
        if (!canMoveFolder(library.folders, folderId, parentId)) return null
        val target = findFolder(library.folders, parentId)?.id
        val nextName = uniqueFolderName(library.folders, folder.name, target, folderId)
        if (folder.parentId == target && folder.name == nextName) return null
        return library.copy(
            folders = library.folders.map { item ->
                if (item.id == folderId) {
                    item.copy(name = nextName, parentId = target)
                } else {
                    item
                }
            },
            updatedAt = now,
        )
    }

    /**
     * 删除页面，返回更新后的库与标签。
     *
     * - 至少保留一个页面，与 PC 的「至少保留一个页面」一致；
     * - 其它页面里 `noteId` 指向被删页面的节点退化为普通节点；
     * - 当前页被删时优先切到剩余标签，没有标签则补上下一个页面，
     *   保证 `currentDocId` 不指向已删除的 id。
     */
    fun deletePage(
        library: Library,
        pageId: String,
        tabs: List<String>,
        now: Long,
    ): PageDeleteResult? {
        if (library.docs.size <= 1) return null
        if (library.docs.none { it.id == pageId }) return null

        val docs = unlinkNoteReferences(library.docs.filterNot { it.id == pageId }, pageId, now)
        val remainingTabs = tabs.filterNot { it == pageId }
        val docTabs = remainingTabs.filter { id -> docs.any { it.id == id } }

        var nextCurrent = library.currentDocId
        if (nextCurrent == pageId || (nextCurrent.isNotEmpty() && nextCurrent !in docTabs)) {
            nextCurrent = docTabs.firstOrNull() ?: docs.first().id
        }
        val nextTabs = if (docTabs.isEmpty() && nextCurrent.isNotEmpty()) {
            remainingTabs + nextCurrent
        } else {
            remainingTabs
        }

        return PageDeleteResult(
            library = library.copy(
                docs = docs,
                currentDocId = nextCurrent,
                updatedAt = now,
            ),
            tabs = nextTabs,
        )
    }

    /** 其它页面上引用被删页面的节点退化为普通节点（清除 `noteId`）。 */
    fun unlinkNoteReferences(docs: List<Page>, noteId: String, now: Long): List<Page> {
        var changed = false
        fun clean(block: Block): Block {
            val children = block.children.map(::clean)
            if (block.noteId != noteId) {
                return if (children == block.children) block else block.copy(children = children)
            }
            changed = true
            return block.copy(children = children, noteId = null)
        }
        val next = docs.map { page ->
            val root = clean(page.root)
            if (root === page.root) page else page.copy(root = root, updatedAt = now)
        }
        return if (changed) next else docs
    }

    /** 按查看模式排序页面；不修改库，只影响列表展示。 */
    fun sortedPages(
        pages: List<Page>,
        sort: LibrarySort,
        collator: Comparator<String>,
    ): List<Page> {
        val byTitle = Comparator<Page> { a, b ->
            collator.compare(a.title.ifBlank { UNTITLED_PAGE }, b.title.ifBlank { UNTITLED_PAGE })
        }
        return when (sort) {
            LibrarySort.Name -> pages.sortedWith(byTitle)
            LibrarySort.Recent -> pages.sortedWith(
                compareByDescending<Page> { it.lastOpenedAt ?: it.updatedAt }.then(byTitle),
            )
        }
    }

    /** 文件夹始终按名称排序；PC 没有最近打开字段，避免引入与 PC 冲突的顺序。 */
    fun sortedFolders(folders: List<Folder>, collator: Comparator<String>): List<Folder> =
        folders.sortedWith { a, b ->
            collator.compare(
                a.name.ifBlank { UNTITLED_FOLDER },
                b.name.ifBlank { UNTITLED_FOLDER },
            )
        }

    /**
     * 移动对话框的文件夹层级列表（根目录单独由界面渲染）。
     * 移动文件夹时排除自身及其整棵子树，避免出现非法的目标。
     */
    fun folderOptions(
        folders: List<Folder>,
        excludeId: String?,
        collator: Comparator<String>,
    ): List<FolderOption> {
        val excluded = excludeId?.let { descendantFolderIds(folders, it) }.orEmpty()
        val visited = HashSet<String>()
        val result = ArrayList<FolderOption>()

        fun walk(parentId: String?, depth: Int) {
            sortedFolders(folders.filter { it.parentId == parentId }, collator).forEach { folder ->
                if (folder.id in excluded || !visited.add(folder.id)) return@forEach
                result += FolderOption(folder = folder, depth = depth)
                walk(folder.id, depth + 1)
            }
        }

        walk(null, 0)
        return result
    }
}
