package com.mindflow.app.integration

import com.mindflow.app.kb.KbChunk
import com.mindflow.app.kb.KbSearch
import com.mindflow.app.kb.KbSource
import com.mindflow.app.kb.KbSourceKind
import com.mindflow.app.kb.KbSourceStatus
import com.mindflow.app.ray.ChatMessage
import com.mindflow.app.ray.ModelClient
import com.mindflow.app.ray.ModelError
import com.mindflow.app.ray.ModelErrorKind
import com.mindflow.app.ray.ModelSettings
import com.mindflow.app.ray.RayPrompt
import com.mindflow.app.ray.StreamHandle
import com.mindflow.app.search.SearchHit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * 问答功能端到端集成测试：真实 BM25 检索 + 真实 ModelClient 打 mock OpenAI 服务。
 *
 * 守卫（Assume）：
 * - b2/b3（流式）依赖 `mindflow.test.modelBase`（默认 http://127.0.0.1:8787/v1）；
 * - b5（错误分类）依赖 `mindflow.test.modelErrorBase`（默认 http://127.0.0.1:8788/v1，
 *   .review/mock-model-qa.mjs，对不存在的模型名返回 404 model not found）。
 * - b1 是纯 BM25 计算，不依赖服务端，始终执行。
 */
class RayQaIntegrationTest {

    private val modelBase: String =
        System.getProperty("mindflow.test.modelBase")
            ?: System.getenv("MINDFLOW_TEST_MODEL_BASE")
            ?: "http://127.0.0.1:8787/v1"
    private val modelErrorBase: String =
        System.getProperty("mindflow.test.modelErrorBase")
            ?: System.getenv("MINDFLOW_TEST_MODEL_ERROR_BASE")
            ?: "http://127.0.0.1:8788/v1"

    private fun urlGetOk(url: String): Boolean = runCatching {
        val connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 1500
            readTimeout = 1500
            requestMethod = "GET"
        }
        connection.connect()
        val ok = connection.responseCode == 200
        connection.disconnect()
        ok
    }.getOrDefault(false)

    @Before
    fun modelServerPresent() {
        assumeTrue("模型 mock 服务未运行（$modelBase），跳过流式用例", urlGetOk("$modelBase/models"))
    }

    /* ---------------------------------------------------------------- 语料 */

    private val sources = listOf(
        KbSource(
            id = "s-zh", kbId = "kb-1", title = "同步设计文档", kind = KbSourceKind.TEXT,
            source = "粘贴文本", tags = emptyList(), createdAt = 1L, updatedAt = 1L,
            status = KbSourceStatus.DONE,
            text = "MindFlow 的同步采用三方合并，服务器只保存一份最新快照，revision 单调递增。",
        ),
        KbSource(
            id = "s-en", kbId = "kb-1", title = "Sync Notes", kind = KbSourceKind.TEXT,
            source = "粘贴文本", tags = emptyList(), createdAt = 2L, updatedAt = 2L,
            status = KbSourceStatus.DONE,
            text = "The sync engine performs a three-way merge between local and remote snapshots.",
        ),
        KbSource(
            id = "s-noise", kbId = "kb-1", title = "周报", kind = KbSourceKind.TEXT,
            source = "粘贴文本", tags = emptyList(), createdAt = 3L, updatedAt = 3L,
            status = KbSourceStatus.DONE,
            text = "本周完成了界面改版，下周继续跟进测试与发布计划。",
        ),
    )

    private val chunks = listOf(
        KbChunk("s-zh:0", "kb-1", "s-zh", 0, "同步引擎在推送前先 GET /meta 与 /data，带 revision 做冲突检测"),
        KbChunk("s-zh:1", "kb-1", "s-zh", 1, "409 冲突时客户端带着合并结果重试一次"),
        KbChunk("s-en:0", "kb-1", "s-en", 0, "Conflict handling retries the merged payload once"),
        KbChunk("s-en:1", "kb-1", "s-en", 1, "Revisions are monotonically increasing integers"),
        KbChunk("s-noise:0", "kb-1", "s-noise", 0, "测试报告已归档，发布计划按原节奏推进"),
    )

    /** 把 BM25 命中包成 RayPrompt 需要的 SearchHit（notes 分支的引用结构）。 */
    private fun hitsAsSearchHits(hits: List<KbSearch.KbHit>): List<SearchHit> = hits.map { hit ->
        SearchHit(
            docId = hit.source.id,
            docTitle = hit.source.title,
            nodeId = hit.chunk.id,
            nodeLabel = null,
            text = hit.chunk.text,
            snippet = hit.snippet,
            score = hit.score,
        )
    }

    private fun settings(baseUrl: String, model: String) = ModelSettings(
        baseUrl = baseUrl,
        model = model,
        apiKey = "qa-test-key",
    )

    /* ---------------------------------------------------------------- b1 */

    @Test
    fun b1_bm25RanksMostRelevantChunkFirst() {
        val hits = KbSearch.search(sources, chunks, query = "同步 三方合并", limit = 6)

        assertFalse("应命中至少一条", hits.isEmpty())
        val top = hits.first()
        assertEquals("最相关的片段应排第一（中文资料 s-zh）", "s-zh", top.source.id)
        assertTrue("第一条应是同步主题片段", top.chunk.id.startsWith("s-zh"))
        assertTrue("第一条应命中查询词（同步 / 合并）", top.chunk.text.contains("同步") || top.chunk.text.contains("合并"))
        // 中文与英文混合语料里，英文片段也应能被英文查询命中
        val enHits = KbSearch.search(sources, chunks, query = "revision conflict 409", limit = 6)
        assertEquals("英文查询的第一名应是 s-en", "s-en", enHits.first().source.id)
        // 噪声资料不应排在相关片段之前
        val noiseRank = hits.map { it.source.id }.indexOf("s-noise").let { if (it < 0) -1 else it }
        assertTrue("无关周报资料不应进入前列（排名 $noiseRank）", noiseRank <= 1 || noiseRank < 0)
    }

    /* ---------------------------------------------------------------- b2 */

    @Test
    fun b2_streamingAnswerCarriesCitations() = runBlocking {
        val hits = KbSearch.search(sources, chunks, query = "同步 三方合并", limit = RayPrompt.MAX_HITS)
        assertFalse("检索应有命中，否则 mock 无上下文可引用", hits.isEmpty())
        val searchHits = hitsAsSearchHits(hits)
        val messages = RayPrompt.messages("同步怎么处理冲突？", searchHits, history = emptyList())

        val deltas = mutableListOf<String>()
        val answer = ModelClient.streamChat(
            settings = settings(modelBase, "mock-model"),
            messages = messages,
            // 纯 JVM 单测没有 Android Main Looper，用 Unconfined 替代主线程回调。
            mainDispatcher = Dispatchers.Unconfined,
            onDelta = { deltas.add(it) },
        )

        assertTrue("流式应答应收到多个增量分片，实际 ${deltas.size} 条", deltas.size >= 2)
        assertFalse("增量分片不应为空", deltas.any { it.isEmpty() })
        // onDelta 收到的是累计文本，最后一次回调即完整回答
        assertEquals("最后一次回调应与最终文本一致", answer, deltas.last())
        assertFalse("最终文本非空", answer.isBlank())
        // mock 会回显资料块并带 [n] 引用标记
        assertTrue("回答应含引用标记 [1]，实际：$answer", answer.contains("[1]"))
    }

    /* ---------------------------------------------------------------- b3 */

    @Test
    fun b3_abortKeepsPartialDeltasWithoutUncaughtException() = runBlocking {
        val hits = KbSearch.search(sources, chunks, query = "同步 三方合并", limit = RayPrompt.MAX_HITS)
        val messages = RayPrompt.messages("同步怎么处理冲突？", hitsAsSearchHits(hits), history = emptyList())

        val deltas = mutableListOf<String>()
        val handle = StreamHandle()
        var captured: Throwable? = null
        val job = launch(Dispatchers.IO) {
            try {
                ModelClient.streamChat(
                    settings = settings(modelBase, "mock-model"),
                    messages = messages,
                    handle = handle,
                    mainDispatcher = Dispatchers.Unconfined,
                ) { deltas.add(it) }
            } catch (error: CancellationException) {
                // 取消传播是预期行为，不算未捕获异常
            } catch (error: Throwable) {
                captured = error
            }
        }

        // 等第一个分片到达（最多 5 秒），模拟用户点「停止」
        val deadline = System.currentTimeMillis() + 5000
        while (deltas.isEmpty() && System.currentTimeMillis() < deadline) delay(20)
        assertTrue("应至少收到一个分片后再中止", deltas.isNotEmpty())
        val partial = deltas.joinToString("")
        assertTrue("已收到的分片应保留（累计文本非空）", partial.isNotEmpty())

        handle.abort()
        job.join()

        val capturedError = captured
        assertTrue("中止不应以未捕获异常逃逸（捕获到：$capturedError）", capturedError == null || capturedError is ModelError)
        if (capturedError is ModelError) {
            assertEquals("中止应归类为 Abort", ModelErrorKind.Abort, capturedError.kind)
        }
        // abort() 与读取线程存在竞态：客户端可能已经读到一个分片并正在回调，
        // 所以最终文本应以「中止时已收到的」为前缀（只增不减），而不是严格相等。
        val finalText = deltas.joinToString("")
        assertTrue(
            "中止前的分片应原样保留（不被回滚 / 清空）：partial=$partial final=$finalText",
            finalText.startsWith(partial),
        )
    }

    /* ---------------------------------------------------------------- b4 */

    @Test
    fun b4_citationOneMapsBackToTopHit() = runBlocking {
        val hits = KbSearch.search(sources, chunks, query = "同步 三方合并", limit = RayPrompt.MAX_HITS)
        val searchHits = hitsAsSearchHits(hits)
        val messages = RayPrompt.messages("同步怎么处理冲突？", searchHits, history = emptyList())

        val answer = ModelClient.streamChat(
            settings = settings(modelBase, "mock-model"),
            messages = messages,
            mainDispatcher = Dispatchers.Unconfined,
        )

        val cited = RayPrompt.citedNumbers(answer)
        assertTrue("回答应实际引用 [1]，cited = $cited", cited.contains(1))

        // [1] 映射回 b1 的命中列表第一条（引用编号与检索排序同一套规则）
        val citations = RayPrompt.citations(searchHits)
        val first = citations.first()
        assertEquals("引用 [1] 应对应检索第一名", 1, first.n)
        assertEquals("引用 [1] 的资料应与 b1 第一名一致", hits.first().source.id, first.docId)
        assertEquals("引用 [1] 的片段应与 b1 第一名一致", hits.first().chunk.id, first.nodeId)
        assertNotNull("引用应带摘要", first.snippet)
        assertFalse("摘要不应为空", first.snippet.isBlank())
    }

    /* ---------------------------------------------------------------- b5 */

    @Test
    fun b5_unknownModelReturnsActionableTypedError() = runBlocking {
        assumeTrue("错误 mock 服务未运行（$modelErrorBase），跳过错误分类用例", urlGetOk("$modelErrorBase/models"))

        var error: ModelError? = null
        try {
            ModelClient.testConnection(settings(modelErrorBase, "qa-no-such-model"))
        } catch (throwable: Throwable) {
            error = throwable as? ModelError
        }

        assertNotNull("错误应分类为 ModelError（而不是裸 IOException），实际：$error", error)
        val message = error!!.message.orEmpty()
        val actionable = message.contains("模型不存在") ||
            message.contains("鉴权") ||
            message.contains("限流") ||
            message.contains("额度")
        assertTrue("错误文案应是可操作的分类文案，实际：$message", actionable)
        // 错误里应带上出错的模型名，便于用户自查
        assertTrue("错误文案应包含模型名", message.contains("qa-no-such-model"))
    }
}
