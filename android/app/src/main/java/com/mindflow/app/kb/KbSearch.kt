package com.mindflow.app.kb

import java.util.Locale
import kotlin.math.ln

/**
 * 资料库 BM25 检索，与 PC `src/lib/kb-search.ts`（分词 / 语料构建 / 摘要）与
 * `src/lib/note-search.ts`（打分）逐行对齐：
 *
 * - 中文按二元分词、英文 / 数字按单词，沿用同一组停用词；
 * - 语料文档 = `source.title + "\n" + chunk.text`；
 * - k1 = 2.2、b = 0.75，idf = ln(1 + (N - df + 0.5) / (df + 0.5))，
 *   norm = 1.2 + (length / avgLength) * 0.75（与 note-search 同款参数化）；
 * - 标题包含查询词时额外 +1.6（与 note-search 的标题加权一致）；
 * - 摘要窗口 pad = 90。
 */
object KbSearch {

    private val STOPWORDS = setOf(
        "the", "and", "for", "with", "that", "this", "from", "are", "was", "have", "has",
        "的", "了", "是", "在", "和", "与", "及", "或", "也", "就", "都", "而", "吗",
        "呢", "啊", "我", "你", "他", "她", "它", "这", "那", "有", "不", "很", "会",
    )

    private val LATIN = Regex("[a-z0-9_]+")
    private val CJK = Regex("[\\u4e00-\\u9fff]+")
    private val WHITESPACE = Regex("\\s+")

    /** 与 PC `tokenize` 一致：中文二元组、英文单词，去停用词。 */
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

    /** 检索命中：来源 + 片段 + 分数 + 摘要。 */
    data class KbHit(
        val source: KbSource,
        val chunk: KbChunk,
        val score: Double,
        val snippet: String,
    )

    /**
     * 跨片段检索：返回按分数倒序的前 [limit] 条。
     * 语料只统计 [chunks] 中能匹配到 [sources] 的片段（孤儿片段跳过）。
     */
    fun search(sources: List<KbSource>, chunks: List<KbChunk>, query: String, limit: Int): List<KbHit> {
        val terms = tokenize(query).distinct()
        if (terms.isEmpty()) return emptyList()

        val sourceById = HashMap<String, KbSource>()
        sources.forEach { sourceById[it.id] = it }

        data class Doc(val tf: Map<String, Int>, val length: Int, val source: KbSource, val chunk: KbChunk)

        val docs = ArrayList<Doc>()
        chunks.forEach { chunk ->
            val source = sourceById[chunk.sourceId] ?: return@forEach
            val tokens = tokenize("${source.title}\n${chunk.text}")
            val tf = HashMap<String, Int>()
            tokens.forEach { token -> tf[token] = (tf[token] ?: 0) + 1 }
            docs += Doc(tf = tf, length = tokens.size, source = source, chunk = chunk)
        }
        if (docs.isEmpty()) return emptyList()

        val df = HashMap<String, Int>()
        docs.forEach { doc ->
            doc.tf.keys.forEach { token -> df[token] = (df[token] ?: 0) + 1 }
        }
        val total = docs.size
        val averageLength = docs.sumOf { it.length }.toDouble() / total.coerceAtLeast(1)
        val lowerQuery = query.trim().lowercase(Locale.ROOT)

        val hits = ArrayList<KbHit>()
        docs.forEach { doc ->
            var score = 0.0
            terms.forEach { term ->
                val count = doc.tf[term] ?: 0
                if (count == 0) return@forEach
                val frequency = (df[term] ?: 0).toDouble()
                val idf = ln(1.0 + (total - frequency + 0.5) / (frequency + 0.5))
                val norm = 1.2 + (doc.length / (if (averageLength == 0.0) 1.0 else averageLength)) * 0.75
                score += idf * ((count * 2.2) / (count + norm))
            }
            if (score == 0.0) return@forEach
            // 标题命中额外加权，优先给出「这篇就是答案」的结果
            if (lowerQuery.isNotEmpty() && doc.source.title.lowercase(Locale.ROOT).contains(lowerQuery)) {
                score += 1.6
            }
            hits += KbHit(
                source = doc.source,
                chunk = doc.chunk,
                score = score,
                snippet = makeSnippet(doc.chunk.text, query),
            )
        }
        return hits.sortedByDescending { it.score }.take(limit)
    }

    /** 摘要：命中片段并把最长命中词放到窗口中间，pad 默认 90（与 note-search 一致）。 */
    fun makeSnippet(text: String, query: String, pad: Int = 90): String {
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
}
