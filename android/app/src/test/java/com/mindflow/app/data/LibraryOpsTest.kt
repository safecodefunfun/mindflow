package com.mindflow.app.data

import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.Library
import com.mindflow.core.model.LibraryOps
import com.mindflow.core.model.LibrarySort
import com.mindflow.core.model.Page
import java.text.Collator
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 整理能力的行为基准：与 PC `src/lib/library.ts` 的 deleteFolder / moveDocToFolder /
 * moveFolder 以及 `src/App.tsx` 的 deleteDocument 对齐。
 */
class LibraryOpsTest {

    private val collator: Comparator<String> = Collator.getInstance(Locale.CHINA)
        .let { raw -> Comparator { a, b -> raw.compare(a, b) } }

    // ---------- 移动 ----------

    @Test
    fun `move page changes folder only and keeps id and title`() {
        val library = library(
            docs = listOf(page("p1", "产品计划"), page("p2", "研发记录")),
            folders = listOf(folder("f1", "工作")),
            currentDocId = "p1",
        )

        val next = LibraryOps.movePage(library, "p1", "f1", now = 10L)

        assertNotNull(next)
        assertEquals("f1", next!!.docs.first { it.id == "p1" }.folderId)
        assertEquals("产品计划", next.docs.first { it.id == "p1" }.title)
        assertEquals("p1", next.currentDocId)
        assertEquals("p2", next.docs.first { it.id == "p2" }.id)
    }

    @Test
    fun `move page to unknown folder falls back to root`() {
        val library = library(
            docs = listOf(page("p1", folderId = "f1")),
            folders = listOf(folder("f1", "工作")),
        )

        val next = LibraryOps.movePage(library, "p1", "missing", now = 10L)

        assertNotNull(next)
        assertNull(next!!.docs.single().folderId)
    }

    @Test
    fun `move page without change is a no-op`() {
        val library = library(docs = listOf(page("p1")))

        assertNull(LibraryOps.movePage(library, "p1", null, now = 10L))
    }

    @Test
    fun `can move folder rejects itself and descendants`() {
        val folders = listOf(
            folder("a", "工作"),
            folder("b", "子项目", parentId = "a"),
            folder("c", "更深一层", parentId = "b"),
            folder("d", "资料"),
        )

        assertFalse(LibraryOps.canMoveFolder(folders, "a", "a"))
        assertFalse(LibraryOps.canMoveFolder(folders, "a", "b"))
        assertFalse(LibraryOps.canMoveFolder(folders, "a", "c"))
        assertTrue(LibraryOps.canMoveFolder(folders, "a", "d"))
        assertTrue(LibraryOps.canMoveFolder(folders, "a", null))
    }

    @Test
    fun `move folder into own subtree is rejected without writing`() {
        val library = library(
            docs = listOf(page("p1", folderId = "b")),
            folders = listOf(
                folder("a", "工作"),
                folder("b", "子项目", parentId = "a"),
            ),
        )

        assertNull(LibraryOps.moveFolder(library, "a", "b", now = 10L))
    }

    @Test
    fun `move folder to root keeps folder and page ids`() {
        val library = library(
            docs = listOf(page("p1", folderId = "b")),
            folders = listOf(
                folder("a", "工作"),
                folder("b", "子项目", parentId = "a"),
            ),
            currentDocId = "p1",
        )

        val next = LibraryOps.moveFolder(library, "b", null, now = 10L)

        assertNotNull(next)
        assertNull(next!!.folders.first { it.id == "b" }.parentId)
        assertEquals("b", next.docs.single().folderId)
        assertEquals("p1", next.currentDocId)
    }

    @Test
    fun `move folder disambiguates duplicate name in target parent`() {
        val library = library(
            docs = emptyList(),
            folders = listOf(
                folder("a", "归档"),
                folder("b", "归档", parentId = "a"),
                folder("c", "归档", parentId = "b"),
            ),
        )

        val next = LibraryOps.moveFolder(library, "c", "a", now = 10L)

        assertNotNull(next)
        val moved = next!!.folders.first { it.id == "c" }
        assertEquals("a", moved.parentId)
        assertEquals("归档 2", moved.name)
    }

    // ---------- 删除 ----------

    @Test
    fun `delete folder moves children and pages to parent`() {
        val library = library(
            docs = listOf(
                page("p1", folderId = "a"),
                page("p2", folderId = "b"),
                page("p3", folderId = "c"),
            ),
            folders = listOf(
                folder("a", "工作"),
                folder("b", "子项目", parentId = "a"),
                folder("c", "更深一层", parentId = "b"),
            ),
        )

        val next = LibraryOps.deleteFolder(library, "b", now = 10L)

        assertNotNull(next)
        assertTrue(next!!.folders.none { it.id == "b" })
        // 子文件夹上移到被删文件夹的父级，文档内容不受影响
        assertEquals("a", next.folders.first { it.id == "c" }.parentId)
        assertEquals("a", next.docs.first { it.id == "p2" }.folderId)
        assertEquals(3, next.docs.size)
    }

    @Test
    fun `delete folder impact counts the whole subtree`() {
        val library = library(
            docs = listOf(
                page("p1", folderId = "a"),
                page("p2", folderId = "b"),
                page("p3"),
            ),
            folders = listOf(
                folder("a", "工作"),
                folder("b", "子项目", parentId = "a"),
                folder("c", "更深一层", parentId = "b"),
            ),
        )

        val impact = LibraryOps.folderImpact(library.folders, library.docs, "a")

        assertEquals(2, impact.pages)
        assertEquals(2, impact.folders)
    }

    @Test
    fun `delete page cleans tab and current doc`() {
        val library = library(
            docs = listOf(page("a", "A"), page("b", "B"), page("c", "C")),
            currentDocId = "b",
        )

        val result = LibraryOps.deletePage(library, "b", tabs = listOf("a", "b", "c"), now = 10L)

        assertNotNull(result)
        assertEquals(listOf("a", "c"), result!!.tabs)
        assertEquals("a", result.library.currentDocId)
        assertTrue(result.library.docs.none { it.id == "b" })
    }

    @Test
    fun `delete non current page keeps current and tabs`() {
        val library = library(
            docs = listOf(page("a", "A"), page("b", "B"), page("c", "C")),
            currentDocId = "b",
        )

        val result = LibraryOps.deletePage(library, "c", tabs = listOf("a", "b"), now = 10L)

        assertNotNull(result)
        assertEquals("b", result!!.library.currentDocId)
        assertEquals(listOf("a", "b"), result.tabs)
    }

    @Test
    fun `delete the only open page appends the next page to tabs`() {
        val library = library(
            docs = listOf(page("a", "A"), page("b", "B")),
            currentDocId = "a",
        )

        val result = LibraryOps.deletePage(library, "a", tabs = listOf("a"), now = 10L)

        assertNotNull(result)
        assertEquals(listOf("b"), result!!.tabs)
        assertEquals("b", result.library.currentDocId)
    }

    @Test
    fun `delete page unlinks note references from other pages`() {
        val library = library(
            docs = listOf(
                page("note", "笔记"),
                page(
                    id = "map",
                    title = "导图",
                    root = Block(
                        id = "map-root",
                        text = "导图",
                        children = listOf(
                            Block(id = "n1", text = "关联", noteId = "note"),
                            Block(
                                id = "n2",
                                text = "嵌套",
                                children = listOf(Block(id = "n3", text = "深层", noteId = "note")),
                            ),
                        ),
                    ),
                ),
            ),
        )

        val result = LibraryOps.deletePage(library, "note", tabs = emptyList(), now = 10L)

        assertNotNull(result)
        val root = result!!.library.docs.single().root
        assertNull(root.children.first().noteId)
        assertNull(root.children[1].children.first().noteId)
        assertEquals(10L, result.library.docs.single().updatedAt)
    }

    @Test
    fun `delete page refuses to empty the library`() {
        val library = library(docs = listOf(page("a")))

        assertNull(LibraryOps.deletePage(library, "a", tabs = listOf("a"), now = 10L))
    }

    @Test
    fun `unlink without references returns the same list`() {
        val docs = listOf(page("a"), page("b"))

        assertSame(docs, LibraryOps.unlinkNoteReferences(docs, "missing", now = 10L))
    }

    // ---------- 排序 ----------

    @Test
    fun `sort by name uses chinese collation`() {
        val pages = listOf(
            page("1", "归档", lastOpenedAt = 50L),
            page("2", "笔记", lastOpenedAt = 300L),
            page("3", "工作", lastOpenedAt = 100L),
        )

        val sorted = LibraryOps.sortedPages(pages, LibrarySort.Name, collator)

        assertEquals(listOf("笔记", "工作", "归档"), sorted.map { it.title })
    }

    @Test
    fun `sort by recent orders by last opened then name`() {
        val pages = listOf(
            page("1", "归档", lastOpenedAt = null, updatedAt = 50L),
            page("2", "笔记", lastOpenedAt = 300L),
            page("3", "工作", lastOpenedAt = 100L),
        )

        val sorted = LibraryOps.sortedPages(pages, LibrarySort.Recent, collator)

        assertEquals(listOf("笔记", "工作", "归档"), sorted.map { it.title })
    }

    @Test
    fun `folder options skip the moved subtree and keep depth`() {
        val folders = listOf(
            folder("a", "工作"),
            folder("b", "子项目", parentId = "a"),
            folder("c", "资料"),
        )

        val all = LibraryOps.folderOptions(folders, excludeId = null, collator = collator)
        assertEquals(listOf("a", "b", "c"), all.map { it.folder.id })
        assertEquals(listOf(0, 1, 0), all.map { it.depth })

        val forA = LibraryOps.folderOptions(folders, excludeId = "a", collator = collator)
        assertEquals(listOf("c"), forA.map { it.folder.id })
    }

    private fun page(
        id: String,
        title: String = id,
        folderId: String? = null,
        lastOpenedAt: Long? = null,
        updatedAt: Long = 0L,
        root: Block = Block(id = "$id-root", text = title),
    ): Page = Page(
        id = id,
        title = title,
        root = root,
        folderId = folderId,
        lastOpenedAt = lastOpenedAt,
        updatedAt = updatedAt,
    )

    private fun folder(
        id: String,
        name: String,
        parentId: String? = null,
    ): Folder = Folder(id = id, name = name, parentId = parentId, createdAt = 0L)

    private fun library(
        docs: List<Page>,
        folders: List<Folder> = emptyList(),
        currentDocId: String = docs.firstOrNull()?.id.orEmpty(),
    ): Library = Library(
        docs = docs,
        folders = folders,
        currentDocId = currentDocId,
        updatedAt = 1L,
    )
}
