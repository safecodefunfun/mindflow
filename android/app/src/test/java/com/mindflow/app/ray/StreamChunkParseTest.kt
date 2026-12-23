package com.mindflow.app.ray

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SSE 分片解析的纯逻辑测试（不依赖网络）。
 *
 * 背景：用户截图里 Ray 报「模型返回了空内容」，根因是旧代码用
 * `optString("finish_reason", "")` 读分片，而 **Android 平台自带的 org.json**
 * 在值为 JSON `null` 时不会返回 fallback，而是返回字符串 `"null"`；
 * 于是第一个分片（`"finish_reason": null`）就被判成「已结束」，正文还没到就 break。
 *
 * 注意：JVM 单测的 classpath 上是 `org.json:json:20240303`，它**会**正确处理 null，
 * 所以这些用例在旧代码下也能通过 —— 它们的作用是把契约钉死（无论底层实现如何，
 * `parseStreamChunk` 都必须把 JSON null 归一成空串），真机行为由
 * `androidTest` 的 `PlatformJsonNullHandlingTest` 与 `.review/mock-model-teleai.mjs`
 * 端到端覆盖。
 */
class StreamChunkParseTest {

    private fun chunk(json: String): ModelClient.StreamChunk =
        ModelClient.parseStreamChunk(JSONObject(json))

    @Test
    fun `finish_reason null is normalised to empty`() {
        // TeleAI / DeepSeek / OpenAI 的普遍写法：每个分片都带 "finish_reason": null
        val parsed = chunk("""{"choices":[{"index":0,"delta":{"content":"你好"},"finish_reason":null}]}""")
        assertEquals("JSON null 不能被读成字符串 \"null\"", "", parsed.finishReason)
        assertEquals("正文要照常取出", "你好", parsed.content)
    }

    @Test
    fun `first chunk with empty content and null finish_reason does not end the stream`() {
        // 这正是 TeleAI 的首块：role + 空 content + finish_reason null
        val parsed = chunk(
            """{"choices":[{"index":0,"delta":{"role":"assistant","content":"","reasoning_content":""},"finish_reason":null}]}""",
        )
        assertEquals("", parsed.content)
        assertEquals("", parsed.finishReason)
        assertNull(parsed.error)
    }

    @Test
    fun `reasoning_content is not treated as answer content`() {
        // 推理模型先推 reasoning_content；它不是正文，不能进回答，也不能提前结束
        val parsed = chunk(
            """{"choices":[{"index":0,"delta":{"reasoning_content":"先想一想","content":""},"finish_reason":null}]}""",
        )
        assertEquals("reasoning_content 不应被当成正文", "", parsed.content)
        assertEquals("", parsed.finishReason)
    }

    @Test
    fun `final chunk reports stop`() {
        val parsed = chunk("""{"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}""")
        assertEquals("stop", parsed.finishReason)
        assertEquals("", parsed.content)
    }

    @Test
    fun `length finish reason is reported so the UI can explain truncation`() {
        val parsed = chunk("""{"choices":[{"index":0,"delta":{},"finish_reason":"length"}]}""")
        assertEquals("length", parsed.finishReason)
    }

    @Test
    fun `content object with null text falls back to nested content`() {
        // 多段 content 形态：{"content":[{"type":"text","text":null,"content":"实际正文"}]}
        val parsed = chunk(
            """{"choices":[{"index":0,"delta":{"content":[{"type":"text","text":null,"content":"实际正文"}]},"finish_reason":null}]}""",
        )
        assertEquals("text 为 null 时应回退到 content，而不是字符串 \"null\"", "实际正文", parsed.content)
    }

    @Test
    fun `error object with null message falls back to code`() {
        val parsed = chunk("""{"error":{"message":null,"code":"invalid_api_key"}}""")
        assertEquals("message 为 null 时应继续看 code", "invalid_api_key", parsed.error)
    }

    @Test
    fun `string error is surfaced`() {
        val parsed = chunk("""{"error":"rate limited"}""")
        assertEquals("rate limited", parsed.error)
    }

    @Test
    fun `non stream style message payload is still readable`() {
        // 非流式（或服务商把整段答案放在 message 里）也要能读出来
        val parsed = chunk(
            """{"choices":[{"index":0,"message":{"role":"assistant","content":"整段回答"},"finish_reason":"stop"}]}""",
        )
        assertEquals("整段回答", parsed.content)
        assertEquals("stop", parsed.finishReason)
    }

    @Test
    fun `usage only chunk yields nothing`() {
        val parsed = chunk("""{"choices":[],"usage":{"total_tokens":12}}""")
        assertEquals("", parsed.content)
        assertEquals("", parsed.finishReason)
        assertNull(parsed.error)
        assertTrue(parsed.content.isEmpty() && parsed.finishReason.isEmpty())
    }
}