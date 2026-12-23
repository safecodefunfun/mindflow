package com.mindflow.app.data

import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.Library
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 库文件导入导出单测。格式基准是 PC `src/lib/library.ts` 与 `src/lib/vault-zip.ts`。
 */
class LibraryTransferTest {

    private fun mapPage(
        id: String,
        title: String,
        folderId: String? = null,
        children: List<Block> = emptyList(),
    ): Page = Page(
        id = id,
        title = title,
        view = PageView.Map,
        root = Block(id = "$id-root", text = title, children = children),
        folderId = folderId,
        // LibraryCodec 在 lastOpenedAt 缺省时用 updatedAt 补齐，这里显式给值保证 round-trip 相等
        lastOpenedAt = 50L,
        updatedAt = 100L,
    )

    private fun sampleLibrary(): Library = Library(
        docs = listOf(
            mapPage("doc-1", "产品计划", folderId = "folder-1", children = listOf(Block(id = "b-1", text = "目标"))),
            Page(
                id = "doc-2",
                title = "会议纪要",
                view = PageView.Document,
                root = Block(id = "doc-2-root", text = "会议纪要", body = "第一行\n\n第二行"),
                lastOpenedAt = 150L,
                updatedAt = 200L,
            ),
        ),
        folders = listOf(Folder(id = "folder-1", name = "工作", createdAt = 50L)),
        currentDocId = "doc-1",
        updatedAt = 300L,
    )

    /* ---------------------------------------------------------------- JSON */

    @Test
    fun `json round trip keeps pages folders and current doc`() {
        val library = sampleLibrary()

        val decoded = LibraryTransfer.parseJson(LibraryTransfer.exportJson(library))

        assertEquals(library, decoded)
    }

    @Test
    fun `exported json has no envelope and declares v4`() {
        val json = LibraryTransfer.exportJson(sampleLibrary())

        assertTrue(json.contains("\"format\": \"mindflow-library\""))
        assertTrue(json.contains("\"version\": 4"))
        assertFalse(json.contains("\"library\":"))
        assertFalse(json.contains("\"exportedAt\""))
    }

    @Test
    fun `pc envelope export is parsed`() {
        val library = sampleLibrary()
        val envelope = """
            {
              "app": "MindFlow",
              "format": "mindflow-library",
              "version": 4,
              "exportedAt": "2026-12-22T10:00:00.000Z",
              "library": ${LibraryTransfer.exportJson(library)}
            }
        """.trimIndent()

        assertEquals(library, LibraryTransfer.parseJson(envelope))
    }

    @Test
    fun `broken json returns null`() {
        assertNull(LibraryTransfer.parseJson("不是 JSON"))
        assertNull(LibraryTransfer.parseJson(""))
        assertNull(LibraryTransfer.parseJson("""{"hello":"world"}"""))
    }

    /* ---------------------------------------------------------------- merge */

    @Test
    fun `merge reassigns page block and folder ids`() {
        val base = Library(
            docs = listOf(mapPage("doc-1", "计划")),
            folders = listOf(Folder(id = "folder-1", name = "工作")),
            currentDocId = "doc-1",
        )
        val incoming = Library(
            docs = listOf(
                mapPage(
                    "doc-1",
                    "计划",
                    folderId = "folder-1",
                    children = listOf(Block(id = "b-1", text = "链接", noteId = "doc-1")),
                ),
            ),
            folders = listOf(Folder(id = "folder-1", name = "工作")),
            currentDocId = "doc-1",
        )

        val merged = LibraryTransfer.merge(base, incoming)

        assertEquals(2, merged.docs.size)
        assertEquals(2, merged.folders.size)

        val kept = merged.docs[0]
        val cloned = merged.docs[1]
        assertEquals("doc-1", kept.id)
        assertNotEquals("doc-1", cloned.id)
        assertNotEquals(kept.id, cloned.id)

        // 块 id 与笔记关联都换成了新页面 id
        val clonedBlock = cloned.root.children.single()
        assertNotEquals("b-1", clonedBlock.id)
        assertEquals(cloned.id, clonedBlock.noteId)
        assertNotEquals("b-1", cloned.root.id)

        // 文件夹 id 重新分配，页面的 folderId 指向新文件夹
        val keptFolder = merged.folders[0]
        val clonedFolder = merged.folders[1]
        assertEquals("folder-1", keptFolder.id)
        assertNotEquals("folder-1", clonedFolder.id)
        assertEquals(clonedFolder.id, cloned.folderId)
        assertNull(clonedFolder.parentId)

        // 当前页仍然指向 base 的当前页
        assertEquals("doc-1", merged.currentDocId)
    }

    @Test
    fun `merge appends sequence numbers to duplicated titles`() {
        val base = Library(
            docs = listOf(mapPage("doc-1", "计划"), mapPage("doc-2", "计划 2")),
            currentDocId = "doc-1",
        )
        val incoming = Library(
            docs = listOf(mapPage("doc-9", "计划"), mapPage("doc-10", "计划")),
            currentDocId = "doc-9",
        )

        val merged = LibraryTransfer.merge(base, incoming)

        assertEquals(listOf("计划", "计划 2", "计划 3", "计划 4"), merged.docs.map { it.title })
        // 导图页标题始终跟随根节点文本
        assertEquals(merged.docs.map { it.title }, merged.docs.map { it.root.text })
    }

    @Test
    fun `merge keeps base untouched and falls back to first page`() {
        val base = Library(docs = listOf(mapPage("doc-1", "计划")), currentDocId = "missing")
        val incoming = Library(docs = listOf(mapPage("doc-2", "纪要")), currentDocId = "doc-2")

        val merged = LibraryTransfer.merge(base, incoming)

        assertEquals(1, base.docs.size)
        assertEquals("missing", base.currentDocId)
        // base 的 currentDocId 指向不存在的页面：回落到 base 的第一页
        assertEquals("doc-1", merged.currentDocId)
        assertEquals("doc-1", merged.docs[0].id)
        assertEquals(2, merged.docs.size)
        assertEquals("纪要", merged.docs[1].title)
    }

    /* ---------------------------------------------------------------- replace */

    @Test
    fun `replace keeps base current doc when its page still exists`() {
        val base = Library(
            docs = listOf(mapPage("doc-1", "计划"), mapPage("doc-2", "纪要")),
            folders = listOf(Folder(id = "folder-1", name = "工作")),
            currentDocId = "doc-2",
        )
        val incoming = Library(
            docs = listOf(mapPage("doc-1", "新计划"), mapPage("doc-2", "新纪要"), mapPage("doc-3", "第三部分")),
            folders = listOf(Folder(id = "folder-9", name = "导入")),
            currentDocId = "doc-3",
        )

        val replaced = LibraryTransfer.replace(base, incoming)

        assertEquals(listOf("doc-1", "doc-2", "doc-3"), replaced.docs.map { it.id })
        assertEquals(listOf("folder-9"), replaced.folders.map { it.id })
        // base 的当前页在导入库里仍然存在：保留它，而不是用导入库的 currentDocId
        assertEquals("doc-2", replaced.currentDocId)
        assertEquals("新纪要", replaced.docs[1].title)
    }

    @Test
    fun `replace falls back to incoming current doc when base doc is gone`() {
        val base = Library(docs = listOf(mapPage("doc-1", "计划")), currentDocId = "doc-1")
        val incoming = Library(
            docs = listOf(mapPage("doc-7", "新计划"), mapPage("doc-8", "新纪要")),
            currentDocId = "doc-8",
        )

        val replaced = LibraryTransfer.replace(base, incoming)

        assertEquals(listOf("doc-7", "doc-8"), replaced.docs.map { it.id })
        assertEquals("doc-8", replaced.currentDocId)
    }

    /* ---------------------------------------------------------------- vault zip */

    @Test
    fun `vault zip round trip keeps pages folders and views`() {
        val library = sampleLibrary()

        val restored = LibraryTransfer.parseVaultZip(LibraryTransfer.exportVaultZip(library))

        assertNotNull(restored)
        restored!!
        assertEquals(listOf("产品计划", "会议纪要"), restored.docs.map { it.title })
        assertEquals(listOf(PageView.Map, PageView.Document), restored.docs.map { it.view })
        assertEquals(listOf("工作"), restored.folders.map { it.name })
        assertEquals(listOf("doc-1", "doc-2"), restored.docs.map { it.id })
        assertEquals("doc-1", restored.currentDocId)
        assertEquals("第一行\n\n第二行", restored.docs[1].root.body)
        assertEquals("目标", restored.docs[0].root.children.single().text)
        // 目录即文件夹：导图页回到「工作」文件夹，文档页留在根级
        assertEquals(restored.folders.single().id, restored.docs[0].folderId)
        assertNull(restored.docs[1].folderId)
    }

    @Test
    fun `vault zip without markdown pages returns null`() {
        assertNull(LibraryTransfer.parseVaultZip(ByteArray(0)))
        assertNull(LibraryTransfer.parseVaultZip("not a zip".toByteArray()))
    }
}
