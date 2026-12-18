package com.mindflow.app.ray

import com.mindflow.app.search.SearchHit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 提示词拼装与引用解析，逐项对照 PC `RayView.tsx` 的笔记分支：
 * system 文案、`[n]` 编号、`来源：笔记 / 页面 / 节点`、1200 字截断、最近 6 条历史。
 */
class RayPromptTest {

    private fun hit(
        docId: String,
        docTitle: String,
        nodeId: String?,
        nodeLabel: String?,
        text: String,
    ) = SearchHit(
        docId = docId,
        docTitle = docTitle,
        nodeId = nodeId,
        nodeLabel = nodeLabel,
        text = text,
        snippet = text.take(40),
        score = 1.0,
    )

    private val mapHit = hit(
        docId = "d1",
        docTitle = "产品路线图",
        nodeId = "c1",
        nodeLabel = "Android 客户端",
        text = "Android 客户端\n支持导图缩放与搜索",
    )

    private val docHit = hit(
        docId = "d2",
        docTitle = "检索设计",
        nodeId = null,
        nodeLabel = null,
        text = "BM25 检索支持中文二元分词",
    )

    @Test
    fun citationsUsePcOrderingAndTitles() {
        val citations = RayPrompt.citations(listOf(mapHit, docHit))
        assertEquals(2, citations.size)
        assertEquals(1, citations[0].n)
        assertEquals("d1", citations[0].docId)
        assertEquals("c1", citations[0].nodeId)
        assertEquals("产品路线图 · Android 客户端", citations[0].title)
        assertEquals(2, citations[1].n)
        assertEquals(null, citations[1].nodeId)
        assertEquals("检索设计", citations[1].title)
    }

    @Test
    fun contextMatchesPcFormatAndTruncates() {
        val long = "长".repeat(1500)
        val context = RayPrompt.context(
            listOf(mapHit, hit("d3", "长文", null, null, long)),
        )
        val parts = context.split("\n\n")
        assertEquals(2, parts.size)
        assertTrue(parts[0].startsWith("[1] 来源：笔记 / 产品路线图 / Android 客户端\n"))
        assertTrue(parts[1].startsWith("[2] 来源：笔记 / 长文\n"))
        // 1200 字截断：标题之外只保留 1200 个正文字符
        assertEquals(RayPrompt.CONTEXT_CHAR_LIMIT, parts[1].substringAfter('\n').length)
    }

    @Test
    fun emptyContextMatchesPc() {
        assertEquals("（没有检索到相关资料）", RayPrompt.context(emptyList()))
    }

    @Test
    fun systemPromptMatchesPcVerbatim() {
        val expected = listOf(
            "你是 Ray，一个知识库与笔记问答助手。只依据下面给出的资料回答，不要编造资料之外的事实。",
            "回答时在相关句子后用 [编号] 标注引用，编号必须来自下面的资料列表。",
            "如果资料不足以回答，请明确说明缺少什么，并建议补充哪些资料。",
            "",
            "资料列表：",
            "（没有检索到相关资料）",
        ).joinToString("\n")
        assertEquals(expected, RayPrompt.systemPrompt(RayPrompt.EMPTY_CONTEXT))
    }

    @Test
    fun messagesKeepLastSixUsableHistoryItems() {
        val history = (1..8).map { index ->
            RayMessage(
                id = "m$index",
                role = if (index % 2 == 0) "assistant" else "user",
                content = "历史 $index",
                createdAt = index.toLong(),
            )
        } + listOf(
            RayMessage("f1", "assistant", "失败的回答", 9L, failed = true),
            RayMessage("b1", "assistant", "  ", 10L),
        )

        val messages = RayPrompt.messages("现在的问题", listOf(mapHit), history)
        assertEquals("system", messages.first().role)
        assertEquals("user", messages.last().role)
        assertEquals("现在的问题", messages.last().content)
        // system + 6 条历史 + user
        assertEquals(8, messages.size)
        assertEquals("历史 3", messages[1].content)
        assertEquals("历史 8", messages[6].content)
        assertFalse(messages.any { it.content == "失败的回答" })
        assertFalse(messages.any { it.content.isBlank() })
    }

    @Test
    fun citedNumbersDedupeAndIgnoreOverlongIds() {
        val answer = "答案 A[1]，继续[2]，再次[1]，无效[100]，缺失[9]。"
        assertEquals(setOf(1, 2, 9), RayPrompt.citedNumbers(answer))
        assertTrue(RayPrompt.citedNumbers("没有任何引用").isEmpty())
    }

    @Test
    fun configuredRequiresAddressModelAndKey() {
        assertFalse(ModelSettings().isConfigured())
        assertTrue(
            ModelSettings(
                providerId = "deepseek",
                baseUrl = "https://api.deepseek.com/v1",
                model = "deepseek-chat",
                apiKey = "sk-test",
            ).isConfigured(),
        )
        assertEquals(
            "DeepSeek · deepseek-chat",
            ModelSettings(baseUrl = "https://api.deepseek.com/v1", model = "deepseek-chat").describe(),
        )
        assertEquals(
            "DeepSeek · 未选择模型",
            ModelSettings(model = "").describe(),
        )
    }
}
