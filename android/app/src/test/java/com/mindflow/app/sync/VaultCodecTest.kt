package com.mindflow.app.sync

import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.Library
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * VaultCodec 往返与边界用例：导图 / 文档、嵌套块、折叠、块正文、noteId 关联、
 * 中文标题、重名文件、空文件夹、safeName 截断与注释转义。
 */
class VaultCodecTest {

    private fun page(
        id: String,
        title: String,
        view: PageView = PageView.Map,
        root: Block,
        folderId: String? = null,
        updatedAt: Long = 1_766_300_000_000L,
    ) = Page(id = id, title = title, view = view, root = root, folderId = folderId, updatedAt = updatedAt)

    private fun block(
        id: String,
        text: String,
        children: List<Block> = emptyList(),
        body: String? = null,
        collapsed: Boolean = false,
        noteId: String? = null,
    ) = Block(id = id, text = text, collapsed = collapsed, children = children, body = body, noteId = noteId)

    @Test
    fun `map page round trips nested blocks collapse and bodies`() {
        val library = Library(
            docs = listOf(
                page(
                    "p-map",
                    "产品灵感地图",
                    root = block(
                        "p-map",
                        "产品灵感地图",
                        listOf(
                            block("b1", "捕捉想法", listOf(
                                block("b1a", "双击节点即可重命名", body = "块正文第一行\n块正文第二行"),
                                block("b1b", "Tab 快速添加子节点"),
                            ), collapsed = true),
                            block("b2", "整理内容", listOf(
                                block("b2a", "多行\n标题用 <br> 保存"),
                            )),
                        ),
                        body = "根节点正文\n第二行",
                    ),
                ),
            ),
            folders = emptyList(),
            currentDocId = "p-map",
        )

        val vault = VaultCodec.serialize(library)
        assertEquals(listOf("产品灵感地图.md"), vault.files.keys.toList())
        val markdown = vault.files.getValue("产品灵感地图.md")
        assertEquals(
            """
            ---
            id: p-map
            view: map
            updated: 1766300000000
            collapsed: b1
            ---
            
            # 产品灵感地图
            
            <!--body
            根节点正文
            第二行
            -->
            
            - 捕捉想法 <!--b:b1 c-->
              - 双击节点即可重命名 <!--b:b1a-->
                <!--note
                块正文第一行
                块正文第二行
                -->
              - Tab 快速添加子节点 <!--b:b1b-->
            - 整理内容 <!--b:b2-->
              - 多行<br>标题用 <br> 保存 <!--b:b2a-->
            """.trimIndent(),
        // serializePage 结尾统一补一个换行（trimIndent 会去掉，断言前补回）
            markdown.trimEnd(),
        )

        val parsed = VaultCodec.parse(vault)
        assertEquals("p-map", parsed.currentDocId)
        assertEquals(1, parsed.docs.size)
        val doc = parsed.docs.single()
        assertEquals("产品灵感地图", doc.title)
        assertEquals(PageView.Map, doc.view)
        assertEquals("产品灵感地图.md", pathOf(vault, "p-map"))
        val b1 = doc.root.children.single { it.id == "b1" }
        assertTrue(b1.collapsed)
        val b1a = b1.children.single { it.id == "b1a" }
        assertEquals("块正文第一行\n块正文第二行", b1a.body)
        assertEquals("多行\n标题用 \n 保存", doc.root.children.single { it.id == "b2" }.children.single().text)
    }

    @Test
    fun `document page round trips body and outline`() {
        val library = Library(
            docs = listOf(
                page(
                    "p-doc",
                    "会议纪要",
                    view = PageView.Document,
                    root = block(
                        "p-doc",
                        "会议纪要",
                        listOf(
                            block("d1", "议程", listOf(block("d1a", "上周进展"))),
                            block("d2", "结论"),
                        ),
                        body = "# 会议纪要\n\n- 第一条\n- 第二条\n\n> 引用一句\n",
                    ),
                ),
            ),
            folders = emptyList(),
            currentDocId = "p-doc",
        )

        val vault = VaultCodec.serialize(library)
        val markdown = vault.files.getValue("会议纪要.md")
        assertEquals(
            """
            ---
            id: p-doc
            view: document
            updated: 1766300000000
            ---
            
            # 会议纪要
            
            # 会议纪要
            
            - 第一条
            - 第二条
            
            > 引用一句
            
            <!--outline
            - 议程 <!--b:d1-->
              - 上周进展 <!--b:d1a-->
            - 结论 <!--b:d2-->
            -->
            """.trimIndent(),
            markdown.trimEnd(),
        )

        val parsed = VaultCodec.parse(vault)
        val doc = parsed.docs.single()
        assertEquals("# 会议纪要\n\n- 第一条\n- 第二条\n\n> 引用一句", doc.root.body)
        assertEquals(listOf("d1", "d2"), doc.root.children.map { it.id })
    }

    @Test
    fun `duplicate titles get suffix and special characters are replaced`() {
        val library = Library(
            docs = listOf(
                page("p-d1", "重名页面", root = block("p-d1", "重名页面")),
                page("p-d2", "重名页面", root = block("p-d2", "重名页面")),
                page("p-d3", "a/b:c*d?e", root = block("p-d3", "a/b:c*d?e")),
            ),
            folders = emptyList(),
            currentDocId = "p-d3",
        )

        val vault = VaultCodec.serialize(library)
        assertEquals(setOf("重名页面.md", "重名页面 2.md", "a／b／c／d／e.md"), vault.files.keys.toSet())

        val parsed = VaultCodec.parse(vault)
        val byId = parsed.docs.associateBy { it.id }
        assertEquals("重名页面.md", pathOf(vault, "p-d1"))
        assertEquals("重名页面 2.md", pathOf(vault, "p-d2"))
        assertEquals("a／b／c／d／e.md", pathOf(vault, "p-d3"))
        assertEquals("a/b:c*d?e", byId.getValue("p-d3").title)
    }

    @Test
    fun `empty folder is preserved and folder paths are derived from files`() {
        val library = Library(
            docs = listOf(
                page("p-a", "页面甲", root = block("p-a", "页面甲", listOf(block("a1", "子节点"))), folderId = "f-1"),
                page("p-b", "页面乙", view = PageView.Document, root = block("p-b", "页面乙", body = "正文"), folderId = "f-2"),
            ),
            folders = listOf(
                Folder("f-1", "产品", parentId = null),
                Folder("f-2", "笔记", parentId = "f-1"),
                Folder("f-3", "空文件夹", parentId = null),
            ),
            currentDocId = "p-b",
        )

        val vault = VaultCodec.serialize(library)
        assertEquals(setOf("产品/页面甲.md", "产品/笔记/页面乙.md"), vault.files.keys.toSet())
        assertEquals(setOf("产品", "产品/笔记", "空文件夹"), vault.folders.toSet())
        assertEquals("产品/笔记/页面乙.md", vault.currentPath)

        val parsed = VaultCodec.parse(vault)
        // 文件夹名是叶子名（笔记），完整路径由 folderPathOf 还原
        assertEquals(setOf("产品", "笔记", "空文件夹"), parsed.folders.map { it.name }.toSet())
        val byId = parsed.docs.associateBy { it.id }
        assertEquals("产品", folderPathOf(parsed, byId.getValue("p-a").folderId))
        assertEquals("产品/笔记", folderPathOf(parsed, byId.getValue("p-b").folderId))
        assertEquals("p-b", parsed.currentDocId)
    }

    @Test
    fun `note links are serialized as markdown links and restored by path or title`() {
        val library = Library(
            docs = listOf(
                page("p-1", "总览", root = block("p-1", "总览", listOf(
                    block("n1", "关联到笔记一", noteId = "p-2"),
                    block("n2", "关联到笔记二", noteId = "p-3"),
                ))),
                page("p-2", "笔记一", root = block("p-2", "笔记一"), folderId = "f-1"),
                page("p-3", "笔记二", view = PageView.Document, root = block("p-3", "笔记二", body = "正文"), folderId = "f-1"),
            ),
            folders = listOf(Folder("f-1", "笔记库")),
            currentDocId = "p-1",
        )

        val vault = VaultCodec.serialize(library)
        val overview = vault.files.getValue("总览.md")
        assertTrue(overview.contains("- [关联到笔记一](笔记库/笔记一.md) <!--b:n1-->"))
        assertTrue(overview.contains("- [关联到笔记二](笔记库/笔记二.md) <!--b:n2-->"))

        val parsed = VaultCodec.parse(vault)
        val n1 = parsed.docs.single { it.id == "p-1" }.root.children.single { it.id == "n1" }
        assertEquals("p-2", n1.noteId)
        assertEquals("关联到笔记一", n1.text)
    }

    @Test
    fun `frontmatter updated opened and collapsed are restored`() {
        val vault = VaultData(
            files = mapOf(
                "页面.md" to """
                ---
                id: p-1
                view: document
                updated: 100
                opened: 200
                collapsed: b1 b2
                ---
                
                # 页面
                
                正文
                
                <!--outline
                - 议程 <!--b:b1 c-->
                - 结论 <!--b:b2-->
                -->
                """.trimIndent(),
            ),
            folders = emptyList(),
            currentPath = "页面.md",
        )

        val parsed = VaultCodec.parse(vault)
        val doc = parsed.docs.single()
        assertEquals("p-1", doc.id)
        assertEquals(100L, doc.updatedAt)
        assertEquals(200L, doc.lastOpenedAt)
        assertEquals("议程", doc.root.children.first().text)
        assertTrue(doc.root.children.first().collapsed)
    }

    @Test
    fun `comment end markers inside block bodies are escaped`() {
        val vault = VaultData(
            files = mapOf(
                "页面.md" to """
                ---
                id: p-1
                view: map
                ---
                
                # 页面
                
                - 节点 <!--b:b1-->
                  <!--note
                  内容 --> 含注释结束符
                  -->
                """.trimIndent(),
            ),
            folders = emptyList(),
            currentPath = "页面.md",
        )

        val parsed = VaultCodec.parse(vault)
        val body = parsed.docs.single().root.children.single().body
        assertEquals("内容 --> 含注释结束符", body)
    }

    @Test
    fun `safeName truncates long titles and falls back for blank names`() {
        val longTitle = "超".repeat(100)
        val library = Library(
            docs = listOf(
                page("p-1", longTitle, root = block("p-1", longTitle)),
                page("p-2", "   ", root = block("p-2", "   ")),
                page("p-3", "", root = block("p-3", "")),
            ),
            folders = emptyList(),
            currentDocId = "p-1",
        )

        val vault = VaultCodec.serialize(library)
        assertTrue(vault.files.containsKey("${longTitle.take(80)}.md"))
        assertEquals(setOf("未命名页面.md", "未命名页面 2.md"), vault.files.keys.toSet() - ("${longTitle.take(80)}.md"))
    }

    @Test
    fun `currentPath falls back to first file when current doc is gone`() {
        val library = Library(
            docs = listOf(page("p-1", "页面甲", root = block("p-1", "页面甲"))),
            folders = emptyList(),
            currentDocId = "missing",
        )
        val vault = VaultCodec.serialize(library)
        assertEquals("页面甲.md", vault.currentPath)
    }

    @Test
    fun `parse of empty vault yields empty library`() {
        val parsed = VaultCodec.parse(VaultData.empty())
        assertEquals(4, parsed.version)
        assertTrue(parsed.docs.isEmpty())
        assertTrue(parsed.folders.isEmpty())
        assertEquals("", parsed.currentDocId)
    }

    /** 按 frontmatter id 在 vault 文件里反查路径（页面没有 path 字段，路径由文件夹 + 标题推导）。 */
    private fun pathOf(vault: VaultData, docId: String): String =
        vault.files.entries.first { entry ->
            Regex("^id: ${regexEscape(docId)}$", RegexOption.MULTILINE).containsMatchIn(entry.value)
        }.key

    private fun regexEscape(value: String): String =
        value.replace("\\", "\\\\").replace(".", "\\.")

    private fun folderPathOf(parsed: Library, id: String?): String? {
        if (id == null) return null
        val parts = ArrayList<String>()
        val seen = HashSet<String>()
        var current = parsed.folders.firstOrNull { it.id == id }
        while (current != null && seen.add(current.id)) {
            parts.add(0, current.name)
            current = current.parentId?.let { pid -> parsed.folders.firstOrNull { it.id == pid } }
        }
        return parts.joinToString("/").ifEmpty { null }
    }
}
