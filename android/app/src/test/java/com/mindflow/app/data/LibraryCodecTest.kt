package com.mindflow.app.data

import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.Library
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryCodecTest {

    @Test
    fun `v4 round trip keeps pages folders and current doc`() {
        val library = Library(
            docs = listOf(
                Page(
                    id = "doc-1",
                    title = "产品计划",
                    view = PageView.Document,
                    root = Block(
                        id = "root-1",
                        text = "产品计划",
                        body = "第一段\n\n第二段",
                        children = listOf(
                            Block(
                                id = "block-1",
                                text = "目标",
                                body = "把最小闭环跑通",
                            ),
                        ),
                    ),
                    folderId = "folder-1",
                    lastOpenedAt = 100L,
                    updatedAt = 200L,
                ),
            ),
            folders = listOf(
                Folder(id = "folder-1", name = "工作", parentId = null, createdAt = 50L),
            ),
            currentDocId = "doc-1",
            updatedAt = 300L,
        )

        val decoded = LibraryCodec.decode(LibraryCodec.encode(library))

        assertNotNull(decoded)
        assertEquals(library, decoded)
    }

    @Test
    fun `v3 is normalized to v4`() {
        val json = """
            {
              "version": 3,
              "docs": [{
                "id": "doc-3",
                "title": "旧文档",
                "kind": "markdown",
                "body": "页面级正文",
                "root": {
                  "id": "root-3",
                  "text": "旧文档",
                  "note": "根块笔记"
                }
              }],
              "currentDocId": "doc-3"
            }
        """.trimIndent()

        val decoded = LibraryCodec.decode(json)

        assertNotNull(decoded)
        assertEquals(PageView.Document, decoded!!.docs.single().view)
        assertEquals("页面级正文", decoded.docs.single().root.body)
    }

    @Test
    fun `v2 docs become map pages`() {
        val json = """
            {
              "version": 2,
              "docs": [{
                "id": "doc-2",
                "root": { "id": "root-2", "text": "旧导图", "children": [] }
              }],
              "currentDocId": "doc-2"
            }
        """.trimIndent()

        val decoded = LibraryCodec.decode(json)

        assertNotNull(decoded)
        assertEquals("旧导图", decoded!!.docs.single().title)
        assertEquals(PageView.Map, decoded.docs.single().view)
    }

    @Test
    fun `v1 single root becomes one page`() {
        val json = """
            {
              "version": 1,
              "root": { "id": "root-1", "text": "更早的导图" },
              "updatedAt": 42
            }
        """.trimIndent()

        val decoded = LibraryCodec.decode(json)

        assertNotNull(decoded)
        assertEquals(1, decoded!!.docs.size)
        assertEquals("更早的导图", decoded.docs.single().title)
        assertEquals(decoded.docs.single().id, decoded.currentDocId)
    }

    @Test
    fun `pc export envelope is accepted`() {
        val json = """
            {
              "app": "MindFlow",
              "format": "mindflow-library",
              "version": 4,
              "library": {
                "version": 4,
                "docs": [{
                  "id": "doc-4",
                  "title": "导出页面",
                  "view": "map",
                  "root": { "id": "root-4", "text": "导出页面", "children": [] },
                  "updatedAt": 10
                }],
                "folders": [],
                "currentDocId": "doc-4",
                "updatedAt": 10
              }
            }
        """.trimIndent()

        val decoded = LibraryCodec.decode(json)

        assertNotNull(decoded)
        assertEquals("导出页面", decoded!!.docs.single().title)
    }

    @Test
    fun `invalid json is rejected`() {
        assertNull(LibraryCodec.decode("{not-json"))
    }
}
