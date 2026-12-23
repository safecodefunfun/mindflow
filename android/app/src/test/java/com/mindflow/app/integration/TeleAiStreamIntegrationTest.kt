package com.mindflow.app.integration

import com.mindflow.app.ray.ChatMessage
import com.mindflow.app.ray.ModelClient
import com.mindflow.app.ray.ModelSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * TeleAI 形状的流式端到端测试：真实 `ModelClient` 打 `.review/mock-model-teleai.mjs`。
 *
 * 复现用户截图（Ray 报「模型返回了空内容」）的真实场景：
 * - 每个分片都带 `"finish_reason": null`；
 * - 推理模型先发 `delta.reasoning_content`，再发 `delta.content`；
 * - 只有最后一个分片是 `"finish_reason": "stop"`。
 *
 * 旧代码在第一个分片就 break，正文还没到 → 空内容。修复后应完整拿到正文。
 * 端口：系统属性 `mindflow.test.teleaiBase`，默认 http://127.0.0.1:8789/v1。
 */
class TeleAiStreamIntegrationTest {

    private val base: String =
        System.getProperty("mindflow.test.teleaiBase")
            ?: System.getenv("MINDFLOW_TEST_TELEAI_BASE")
            ?: "http://127.0.0.1:8789/v1"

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
    fun mockPresent() {
        assumeTrue("TeleAI 形状 mock 未运行（$base），跳过", urlGetOk("$base/models"))
    }

    private fun settings() = ModelSettings(
        baseUrl = base,
        model = "Xing4.1-Preview",
        apiKey = "qa-teleai-key",
    )

    @Test
    fun c1_teleaiShapedStreamReturnsFullAnswer() = runBlocking {
        val deltas = mutableListOf<String>()
        val answer = ModelClient.streamChat(
            settings = settings(),
            messages = listOf(ChatMessage("user", "同步冲突怎么处理？")),
            // 纯 JVM 单测没有 Android Main Looper
            mainDispatcher = Dispatchers.Unconfined,
            onDelta = { deltas.add(it) },
        )

        assertTrue("应收到多个增量分片，实际 ${deltas.size} 条", deltas.size >= 2)
        assertFalse("回答不应为空", answer.isBlank())
        assertTrue(
            "应拿到完整正文（旧代码只会在第一个分片 break，这里会退化成空内容或截断）：$answer",
            answer.contains("三方合并") && answer.contains("409"),
        )
        assertTrue("mock 的正文带引用标记 [1]", answer.contains("[1]"))
        assertFalse(
            "推理过程的 reasoning_content 不应混进正文：$answer",
            answer.contains("先想一想"),
        )
        assertEquals("最后一次回调应与最终文本一致", answer, deltas.last())
    }

    @Test
    fun c2_teleaiShapedNonStreamConnectionTestSucceeds() = runBlocking {
        val message = ModelClient.testConnection(settings())
        assertTrue("连通性测试应成功，实际：$message", message.contains("连接成功"))
    }
}