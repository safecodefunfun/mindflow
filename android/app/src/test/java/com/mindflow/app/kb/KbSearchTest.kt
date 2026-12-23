package com.mindflow.app.kb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 与 PC 端同一批样例。期望分数由 PC `src/lib/kb-search.ts`（分词 / 语料）
 * + `src/lib/note-search.ts`（k1=2.2 打分）实际运行得到（Node 复算）：
 *
 * - 查询「检索」→ s2/s2:0 2.160416869388892 / s2/s2:1 2.099544002541478 / s1/s1:1 0.45699609065308694
 * - 查询「Android」→ s3/s3:0 2.7584950642845874 / s3/s3:1 2.4472065283104807
 * - 查询「BM25 检索」→ s2/s2:1 1.2415800652685887 / s1/s1:1 1.1358303436211061 / s2/s2:0 0.560416869388892
 * - 查询「高亮」→ s2/s2:1 1.1101828053722558
 *
 * 样例覆盖中文二元分词、英文词、停用词、标题加权与摘要窗口 90。
 */
class KbSearchTest {

    private val sources = listOf(
        KbSource("s1", "default", "产品路线图", KbSourceKind.TEXT, "粘贴文本", emptyList(), 1L, 1L, KbSourceStatus.DONE, text = "BM25 检索支持中文二元分词，结果可以跳转到命中页面"),
        KbSource("s2", "default", "检索设计", KbSourceKind.TEXT, "粘贴文本", emptyList(), 2L, 2L, KbSourceStatus.DONE, text = "搜索体验需要高亮命中片段，BM25 打分排序"),
        KbSource("s3", "default", "Android 客户端", KbSourceKind.TEXT, "粘贴文本", emptyList(), 3L, 3L, KbSourceStatus.DONE),
    )

    private val chunks = listOf(
        KbChunk("s1:0", "default", "s1", 0, "用户研究：访谈 12 位用户，整理需求与痛点"),
        KbChunk("s1:1", "default", "s1", 1, "BM25 检索支持中文二元分词，结果可以跳转到命中页面"),
        KbChunk("s2:0", "default", "s2", 0, "MindFlow 是一个知识工作台"),
        KbChunk("s2:1", "default", "s2", 1, "搜索体验需要高亮命中片段，BM25 打分排序"),
        KbChunk("s3:0", "default", "s3", 0, "支持导图缩放与搜索，Android 端资料库"),
        KbChunk("s3:1", "default", "s3", 1, "PDF 解析与 Word 文档导入"),
    )

    private data class Expect(
        val sourceId: String,
        val chunkId: String,
        val score: Double,
        val snippet: String,
    )

    @Test
    fun tokenizeMatchesPc() {
        assertEquals(
            listOf("bm25", "检索", "索支", "支持", "持中", "中文", "文二", "二元", "元分", "分词", "的"),
            KbSearch.tokenize("BM25 检索支持中文二元分词，the and 的"),
        )
    }

    @Test
    fun scoresMatchPcSamples() {
        assertMatches(
            query = "检索",
            expected = listOf(
                Expect("s2", "s2:0", 2.160416869388892, "MindFlow 是一个知识工作台"),
                Expect("s2", "s2:1", 2.099544002541478, "搜索体验需要高亮命中片段，BM25 打分排序"),
                Expect("s1", "s1:1", 0.45699609065308694, "BM25 检索支持中文二元分词，结果可以跳转到命中页面"),
            ),
        )
        assertMatches(
            query = "Android",
            expected = listOf(
                Expect("s3", "s3:0", 2.7584950642845874, "支持导图缩放与搜索，Android 端资料库"),
                Expect("s3", "s3:1", 2.4472065283104807, "PDF 解析与 Word 文档导入"),
            ),
        )
        assertMatches(
            query = "BM25 检索",
            expected = listOf(
                Expect("s2", "s2:1", 1.2415800652685887, "搜索体验需要高亮命中片段，BM25 打分排序"),
                Expect("s1", "s1:1", 1.1358303436211061, "BM25 检索支持中文二元分词，结果可以跳转到命中页面"),
                Expect("s2", "s2:0", 0.560416869388892, "MindFlow 是一个知识工作台"),
            ),
        )
        assertMatches(
            query = "高亮",
            expected = listOf(
                Expect("s2", "s2:1", 1.1101828053722558, "搜索体验需要高亮命中片段，BM25 打分排序"),
            ),
        )
    }

    @Test
    fun emptyOrUnknownQueryReturnsNothing() {
        assertTrue(KbSearch.search(sources, chunks, "", 10).isEmpty())
        assertTrue(KbSearch.search(sources, chunks, "the and", 10).isEmpty())
        assertTrue(KbSearch.search(sources, chunks, "不存在", 10).isEmpty())
    }

    @Test
    fun orphanChunksAreSkipped() {
        val withOrphan = chunks + KbChunk("sX:0", "default", "sX", 0, "游离片段 Android")
        val hits = KbSearch.search(sources, withOrphan, "Android", 10)
        assertEquals(2, hits.size)
        assertTrue(hits.all { it.source.id != "sX" })
    }

    @Test
    fun limitIsApplied() {
        val hits = KbSearch.search(sources, chunks, "检索", 2)
        assertEquals(2, hits.size)
    }

    @Test
    fun snippetPutsHitInMiddleWithPadNinety() {
        val longText = "前奏".repeat(200) + "高亮命中词" + "后奏".repeat(200)
        val snippet = KbSearch.makeSnippet(longText, "高亮命中词")
        assertTrue(snippet.startsWith("…"))
        assertTrue(snippet.endsWith("…"))
        assertTrue(snippet.contains("高亮命中词"))
        // 命中词之前约 90 个字符
        assertTrue(snippet.indexOf("高亮命中词") in 88..92)
    }

    @Test
    fun snippetWithoutHitTakesHead() {
        // PC makeSnippet 无命中时取头部 pad*2 窗口，仅当文本更长才补省略号
        assertEquals("abc", KbSearch.makeSnippet("abc", "xyz"))
        val long = "字".repeat(200)
        assertEquals("字".repeat(180) + "…", KbSearch.makeSnippet(long, "xyz"))
    }

    private fun assertMatches(query: String, expected: List<Expect>) {
        val hits = KbSearch.search(sources, chunks, query, 10)
        assertEquals("query=$query size", expected.size, hits.size)
        expected.forEachIndexed { index, item ->
            val hit = hits[index]
            assertEquals("query=$query[$index] sourceId", item.sourceId, hit.source.id)
            assertEquals("query=$query[$index] chunkId", item.chunkId, hit.chunk.id)
            assertEquals("query=$query[$index] score", item.score, hit.score, 1e-9)
            assertEquals("query=$query[$index] snippet", item.snippet, hit.snippet)
        }
    }
}
