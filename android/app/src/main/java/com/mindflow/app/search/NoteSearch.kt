package com.mindflow.app.search

import com.mindflow.core.model.Block
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import java.util.Locale
import kotlin.math.ln

/**
 * 笔记检索。逐行对齐 PC `src/lib/note-search.ts` 与 `src/lib/kb-search.ts`：
 *
 * - 中文二元分词、英文 / 数字按词，沿用同一组停用词；
 * - 文档按空行分段，超过 600 字按 500 字步长切块；
 * - 导图每个节点（标题 + 正文）独立成块；
 * - BM25 参数 k1 = 2.2、b = 0.75，标题 / 节点名包含查询时分别加 1.6 / 1.1；
 * - 结果按分数倒序，默认取前 6 条，摘要窗口 90。
 *
 * 这些常数不是重新调的，而是从 PC 实现直接抄下来的，测试里用同一批样例
 * 与 PC 的 `searchNotes` 输出逐项比对。
 */
object NoteSearch {
    private val STOPWORDS = setOf(
        "the", "and", "for", "with", "that", "this", "from", "are", "was", "have", "has",
        "的", "了", "是", "在", "和", "与", "及", "或", "也", "就", "都", "而", "吗",
        "呢", "啊", "我", "你", "他", "她", "它", "这", "那", "有", "不", "很", "会",
    )

    private val LATIN = Regex("[a-z0-9_]+")
    private val CJK = Regex("[\\u4e00-\\u9fff]+")
    private val PARAGRAPH_GAP = Regex("\\n{2,}")
    private val WHITESPACE = Regex("\\s+")

    fun tokenize(text: String): List<String> {
        val lower = text.lowercase(Locale.ROOT)
        val result = ArrayList<String>()
        LATIN.findAll(lower).forEach { match ->
            val word = match.value
            if (word.length >= 2 && word !in STOPWORDS) {
                result += word
            }
        }
        CJK.findAll(lower).forEach { match ->
            val run = match.value
            if (run.length == 1) {
                result += run
            } else {
                for (index in 0 until run.length - 1) {
                    val bigram = run.substring(index, index + 2)
                    if (bigram !in STOPWORDS) {
                        result += bigram
                    }
                }
            }
        }
        return result
    }

    fun search(docs: List<Page>, query: String, limit: Int = 6): List<SearchHit> {
        val terms = tokenize(query).distinct()
        if (terms.isEmpty()) return emptyList()

        val chunks = ArrayList<Chunk>()
        docs.forEach { doc ->
            when (doc.view) {
                PageView.Document -> chunks += markdownChunks(doc)
                PageView.Map -> chunks += mindmapChunks(doc)
            }
        }
        if (chunks.isEmpty()) return emptyList()

        data class Counts(val tf: Map<String, Int>, val length: Int)

        val counts = chunks.map { chunk ->
            val tokens = tokenize(
                "${chunk.docTitle}\n${chunk.nodeLabel.orEmpty()}\n${chunk.text}",
            )
            val tf = HashMap<String, Int>()
            tokens.forEach { token -> tf[token] = (tf[token] ?: 0) + 1 }
            Counts(tf = tf, length = tokens.size)
        }

        val df = HashMap<String, Int>()
        counts.forEach { item ->
            item.tf.keys.forEach { token -> df[token] = (df[token] ?: 0) + 1 }
        }
        val total = chunks.size
        val averageLength = counts.sumOf { it.length }.toDouble() / total.coerceAtLeast(1)
        val lowerQuery = query.trim().lowercase(Locale.ROOT)

        val hits = ArrayList<SearchHit>()
        chunks.forEachIndexed { index, chunk ->
            val (tf, length) = counts[index]
            var score = 0.0
            terms.forEach { term ->
                val count = tf[term] ?: 0
                if (count == 0) return@forEach
                val frequency = (df[term] ?: 0).toDouble()
                val idf = ln(1.0 + (total - frequency + 0.5) / (frequency + 0.5))
                val norm = 1.2 + (length / (if (averageLength == 0.0) 1.0 else averageLength)) * 0.75
                score += idf * ((count * 2.2) / (count + norm))
            }
            if (score == 0.0) return@forEachIndexed
            if (lowerQuery.isNotEmpty() && chunk.docTitle.lowercase(Locale.ROOT).contains(lowerQuery)) {
                score += 1.6
            }
            if (lowerQuery.isNotEmpty() &&
                chunk.nodeLabel?.lowercase(Locale.ROOT)?.contains(lowerQuery) == true
            ) {
                score += 1.1
            }
            hits += SearchHit(
                docId = chunk.docId,
                docTitle = chunk.docTitle,
                nodeId = chunk.nodeId,
                nodeLabel = chunk.nodeLabel,
                text = chunk.text,
                snippet = snippet(chunk.text, query, 90),
                score = score,
            )
        }
        return hits.sortedByDescending { it.score }.take(limit)
    }

    /** 摘要：把查询词 / 分词里最长的命中放在窗口中间，与 PC `makeSnippet` 一致。 */
    fun snippet(text: String, query: String, pad: Int = 70): String {
        val value = text.replace(WHITESPACE, " ").trim()
        val terms = (listOf(query.trim()) + tokenize(query))
            .distinct()
            .filter { it.length > 1 }
            .sortedByDescending { it.length }
        val lower = value.lowercase(Locale.ROOT)
        var index = -1
        terms.forEach { term ->
            val found = lower.indexOf(term.lowercase(Locale.ROOT))
            if (found >= 0 && (index < 0 || found < index)) index = found
        }
        if (index < 0) {
            return value.take(pad * 2) + if (value.length > pad * 2) "…" else ""
        }
        val start = (index - pad).coerceAtLeast(0)
        val end = (index + pad + 40).coerceAtMost(value.length)
        return buildString {
            if (start > 0) append("…")
            append(value.substring(start, end))
            if (end < value.length) append("…")
        }
    }

    /** 搜索结果与导图 / Markdown 共用的高亮词。 */
    fun highlightTerms(query: String): List<String> =
        (listOf(query.trim()) + tokenize(query))
            .distinct()
            .filter { it.length > 1 }
            .sortedByDescending { it.length }

    private fun markdownChunks(doc: Page): List<Chunk> {
        if (doc.view != PageView.Document) return emptyList()
        val chunks = ArrayList<Chunk>()
        (doc.root.body ?: "").split(PARAGRAPH_GAP).forEach { raw ->
            val text = raw.trim()
            if (text.isEmpty()) return@forEach
            if (text.length <= 600) {
                chunks += Chunk(doc.id, doc.title, null, null, text)
            } else {
                var start = 0
                while (start < text.length) {
                    chunks += Chunk(
                        doc.id,
                        doc.title,
                        null,
                        null,
                        text.substring(start, (start + 600).coerceAtMost(text.length)),
                    )
                    start += 500
                }
            }
        }
        return chunks
    }

    private fun mindmapChunks(doc: Page): List<Chunk> {
        if (doc.view != PageView.Map) return emptyList()
        val chunks = ArrayList<Chunk>()
        walkNodes(doc.root) { node ->
            val label = node.text.trim()
            val note = node.body?.trim().orEmpty()
            if (label.isNotEmpty() || note.isNotEmpty()) {
                chunks += Chunk(
                    docId = doc.id,
                    docTitle = doc.title,
                    nodeId = node.id,
                    nodeLabel = label.ifEmpty { "空白节点" },
                    text = listOf(label, note).filter { it.isNotEmpty() }.joinToString("\n"),
                )
            }
        }
        return chunks
    }

    private fun walkNodes(node: Block, visit: (Block) -> Unit) {
        visit(node)
        node.children.forEach { child -> walkNodes(child, visit) }
    }

    private data class Chunk(
        val docId: String,
        val docTitle: String,
        val nodeId: String?,
        val nodeLabel: String?,
        val text: String,
    )
}

data class SearchHit(
    val docId: String,
    val docTitle: String,
    val nodeId: String?,
    val nodeLabel: String?,
    val text: String,
    val snippet: String,
    val score: Double,
)

/** 从检索结果跳到页面后的临时高亮；不进入库，也不持久化。 */
data class SearchJump(
    val query: String,
    val nodeId: String?,
    val snippet: String,
    val nonce: Int,
)
