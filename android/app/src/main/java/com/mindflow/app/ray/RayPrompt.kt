package com.mindflow.app.ray

import com.mindflow.app.search.SearchHit

/**
 * 一条引用。字段与 PC `KbCitation` 的笔记分支一致：
 * `kbId = "notes"`、`kbName = "笔记"`、`chunkId = nodeId ?? "body"`。
 */
data class RayCitation(
    val n: Int,
    val docId: String,
    val nodeId: String?,
    /** 展示用标题：`docTitle`，导图节点再拼 ` · nodeLabel`。 */
    val title: String,
    val snippet: String,
)

/**
 * Ray 的提示词与引用。逐行对齐 PC `src/components/RayView.tsx` 的笔记分支：
 *
 * - 检索：`searchNotes(docs, question, 6)`，即最多 6 条 BM25 命中；
 * - 上下文：每条 `[n] 来源：笔记 / 页面标题 / 节点名` + 正文前 1200 字，条目之间空行；
 * - 无命中时上下文为「（没有检索到相关资料）」；
 * - 历史只带最近 6 条未失败消息，然后是本次提问；
 * - 回答里的 `[n]` 用同一正则解析，只保留真正被引用的资料。
 */
object RayPrompt {
    /** PC `searchNotes(docs, question, 6)` 的条数。 */
    const val MAX_HITS = 6

    /** PC 对每条资料做的 `slice(0, 1200)` 截断。 */
    const val CONTEXT_CHAR_LIMIT = 1200

    /** PC 请求里 `history.slice(-6)` 的条数。 */
    const val HISTORY_LIMIT = 6

    const val EMPTY_CONTEXT = "（没有检索到相关资料）"

    /** 与 PC `citationNumber` 相同的正则：只认 1–2 位编号，`[100]` 不会被当成引用。 */
    private val CITATION = Regex("\\[(\\d{1,2})]")

    fun citations(hits: List<SearchHit>): List<RayCitation> = hits.mapIndexed { index, hit ->
        RayCitation(
            n = index + 1,
            docId = hit.docId,
            nodeId = hit.nodeId,
            title = if (hit.nodeLabel.isNullOrEmpty()) {
                hit.docTitle
            } else {
                "${hit.docTitle} · ${hit.nodeLabel}"
            },
            snippet = hit.snippet,
        )
    }

    fun context(hits: List<SearchHit>): String {
        if (hits.isEmpty()) return EMPTY_CONTEXT
        return hits.mapIndexed { index, hit ->
            val label = if (hit.nodeLabel.isNullOrEmpty()) "" else " / ${hit.nodeLabel}"
            val body = hit.text.take(CONTEXT_CHAR_LIMIT)
            "[${index + 1}] 来源：笔记 / ${hit.docTitle}$label\n$body"
        }.joinToString("\n\n")
    }

    fun systemPrompt(context: String): String = listOf(
        "你是 Ray，一个知识库与笔记问答助手。只依据下面给出的资料回答，不要编造资料之外的事实。",
        "回答时在相关句子后用 [编号] 标注引用，编号必须来自下面的资料列表。",
        "如果资料不足以回答，请明确说明缺少什么，并建议补充哪些资料。",
        "",
        "资料列表：",
        context,
    ).joinToString("\n")

    /** 完整请求消息：system + 最近 6 条历史 + 本次提问。 */
    fun messages(
        question: String,
        hits: List<SearchHit>,
        history: List<RayMessage>,
    ): List<ChatMessage> {
        val result = ArrayList<ChatMessage>(HISTORY_LIMIT + 2)
        result += ChatMessage("system", systemPrompt(context(hits)))
        history
            .filter { !it.failed && it.content.isNotBlank() }
            .takeLast(HISTORY_LIMIT)
            .forEach { result += ChatMessage(it.role, it.content) }
        result += ChatMessage("user", question.trim())
        return result
    }

    /** 回答中实际出现的引用编号，用于过滤 citation chips。 */
    fun citedNumbers(answer: String): Set<Int> =
        CITATION.findAll(answer).mapNotNull { it.groupValues[1].toIntOrNull() }.toSet()
}
