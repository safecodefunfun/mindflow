package com.mindflow.app.search

import com.mindflow.core.model.Block
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 与 PC `searchNotes(docs, query, 10)` 使用同一批样例。
 *
 * 期望分数由 PC 端 `src/lib/note-search.ts` 实际运行得到：
 * - 查询「检索」→ 2.412354650487444 / 2.241595703511223 / 2.208959900958843 / 2.1373424757026767
 * - 查询「Android」→ 3.1456957109264914
 * - 查询「BM25 检索」→ 2.0274129721411587 / 1.7296020473186497 / 0.6415957035112226 / 0.6089599009588432
 * - 查询「高亮」→ 1.446786303469866
 *
 * 样例同时覆盖中文二元分词、英文词、停用词、文档分段、导图节点、标题 / 节点名加权。
 */
class NoteSearchTest {
    private fun block(
        id: String,
        text: String,
        body: String? = null,
        children: List<Block> = emptyList(),
    ) = Block(id = id, text = text, body = body, children = children)

    private val docs = listOf(
        Page(
            id = "d1",
            title = "产品路线图",
            view = PageView.Map,
            updatedAt = 1,
            root = block(
                id = "r1",
                text = "产品路线图",
                children = listOf(
                    block("a", "用户研究", "访谈 12 位用户，整理需求与痛点"),
                    block("b", "检索体验", "优化 BM25 检索与引用定位"),
                    block(
                        "c",
                        "发布计划",
                        children = listOf(
                            block("c1", "Android 客户端", "支持导图缩放与搜索"),
                            block("c2", "桌面端", "Electron 自动更新"),
                        ),
                    ),
                ),
            ),
        ),
        Page(
            id = "d2",
            title = "检索设计",
            view = PageView.Document,
            updatedAt = 2,
            root = block(
                id = "r2",
                text = "检索设计",
                body = "MindFlow 是一个知识工作台。\n\n" +
                    "BM25 检索支持中文二元分词，结果可以跳转到命中页面。\n\n" +
                    "搜索体验需要高亮命中片段。",
            ),
        ),
    )

    private data class Expect(
        val docId: String,
        val nodeId: String?,
        val score: Double,
    )

    @Test
    fun tokenizerMatchesPc() {
        assertEquals(
            listOf("bm25", "检索", "索支", "支持", "持中", "中文", "文二", "二元", "元分", "分词", "的"),
            NoteSearch.tokenize("BM25 检索支持中文二元分词，the and 的"),
        )
    }

    @Test
    fun scoresAndOrderMatchPcSamples() {
        assertMatches(
            query = "检索",
            expected = listOf(
                Expect("d2", null, 2.412354650487444),
                Expect("d2", null, 2.241595703511223),
                Expect("d2", null, 2.208959900958843),
                Expect("d1", "b", 2.1373424757026767),
            ),
        )
        assertMatches(
            query = "Android",
            expected = listOf(Expect("d1", "c1", 3.1456957109264914)),
        )
        assertMatches(
            query = "BM25 检索",
            expected = listOf(
                Expect("d1", "b", 2.0274129721411587),
                Expect("d2", null, 1.7296020473186497),
                Expect("d2", null, 0.6415957035112226),
                Expect("d2", null, 0.6089599009588432),
            ),
        )
        assertMatches(
            query = "高亮",
            expected = listOf(Expect("d2", null, 1.446786303469866)),
        )
        assertTrue(NoteSearch.search(docs, "不存在", 10).isEmpty())
    }

    @Test
    fun snippetsMatchPcWindow() {
        val hit = NoteSearch.search(docs, "Android", 10).single()
        assertEquals("Android 客户端 支持导图缩放与搜索", hit.snippet)
        assertEquals("Android 客户端", hit.nodeLabel)
        assertEquals("支持导图缩放与搜索", hit.text.substringAfter('\n'))
    }

    private fun assertMatches(query: String, expected: List<Expect>) {
        val hits = NoteSearch.search(docs, query, 10)
        assertEquals("query=$query size", expected.size, hits.size)
        expected.forEachIndexed { index, item ->
            val hit = hits[index]
            assertEquals("query=$query[$index] docId", item.docId, hit.docId)
            assertEquals("query=$query[$index] nodeId", item.nodeId, hit.nodeId)
            assertEquals("query=$query[$index] score", item.score, hit.score, 1e-9)
        }
    }
}
