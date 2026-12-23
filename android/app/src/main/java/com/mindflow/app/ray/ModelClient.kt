package com.mindflow.app.ray

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URL
import kotlin.coroutines.coroutineContext

data class ChatMessage(val role: String, val content: String)

/**
 * 可中途停止的请求句柄。`stopRay()` 先置位再 `disconnect()`，
 * 让阻塞中的读取立刻抛出 IO 异常，从而在一次点击内结束生成。
 */
class StreamHandle {
    @Volatile
    var connection: HttpURLConnection? = null

    @Volatile
    var aborted: Boolean = false
        private set

    fun abort() {
        aborted = true
        runCatching { connection?.disconnect() }
    }
}

/**
 * OpenAI 兼容客户端（Android 版），对齐 PC `src/lib/model-client.ts`：
 *
 * - 只实现流式 `stream: true` 与一次极小的非流式连通性测试；
 * - 错误按鉴权 / 额度 / 限流 / 模型不存在 / 超时 / 网络 / 空内容分类，文案与 PC 一致；
 * - SSE 解析规则同 PC：只认 `data:` 行，忽略注释与心跳，`[DONE]` 结束，
 *   200 的流里出现 `error` 也按错误处理；
 * - 读取超时 90 秒（PC 的空闲计时器语义在 Android 由 socket 读超时承担）。
 *
 * Android 没有浏览器跨域限制，因此不需要 PC 的 CORS 分支；网络不可达统一归到 `network`。
 */
object ModelClient {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 90_000
    private const val TEST_TIMEOUT_MS = 20_000

    suspend fun streamChat(
        settings: ModelSettings,
        messages: List<ChatMessage>,
        handle: StreamHandle = StreamHandle(),
        timeoutMs: Int = READ_TIMEOUT_MS,
        // 增量回调默认切回主线程（UI 更新气泡）；纯 JVM 单测没有 Android
        // Looper，可传 Dispatchers.Unconfined 之类替身，避免依赖 Main。
        mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        onDelta: suspend (String) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        requireConfigured(settings)
        val connection = openConnection(settings, stream = true, timeoutMs = timeoutMs)
        handle.connection = connection
        try {
            writeBody(connection, settings, messages, stream = true)
            val status = connection.responseCode
            if (status !in 200..299) {
                throw classifyHttpError(status, errorDetailOf(readError(connection)), settings)
            }
            val contentType = connection.contentType.orEmpty()
            if (contentType.contains("application/json", ignoreCase = true)) {
                val payload = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                payloadErrorOf(payload)?.let { throw classifyHttpError(status, it, settings) }
                val content = contentOf(payload)
                if (content.isBlank()) {
                    throw ModelError(ModelErrorKind.Empty, describeEmptyFinish(finishReasonOf(payload)))
                }
                withContext(mainDispatcher) { onDelta(content) }
                return@withContext content
            }

            var full = ""
            var finishReason = ""
            var streamError = ""
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    coroutineContext.ensureActive()
                    if (handle.aborted) throw ModelError(ModelErrorKind.Abort, "已停止生成")
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    if (trimmed.isEmpty() || trimmed.startsWith(":")) continue
                    if (!trimmed.startsWith("data:")) continue
                    val payload = trimmed.removePrefix("data:").trim()
                    if (payload.isEmpty()) continue
                    if (payload == "[DONE]") break
                    // 心跳 / 非 JSON 行按 PC 的做法直接忽略
                    val parsed = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                    val chunk = parseStreamChunk(parsed)
                    if (chunk.error != null) {
                        streamError = chunk.error
                        break
                    }
                    if (chunk.finishReason.isNotEmpty()) finishReason = chunk.finishReason
                    if (chunk.content.isNotEmpty()) {
                        full += chunk.content
                        withContext(mainDispatcher) { onDelta(full) }
                    }
                    // 收到结束标记就收尾，避免个别服务端保持连接
                    if (chunk.finishReason.isNotEmpty()) break
                }
            }
            if (full.isBlank()) {
                if (streamError.isNotEmpty()) {
                    throw ModelError(ModelErrorKind.Http, "服务商返回错误：$streamError")
                }
                throw ModelError(ModelErrorKind.Empty, describeEmptyFinish(finishReason))
            }
            full
        } catch (error: ModelError) {
            throw error
        } catch (error: SocketTimeoutException) {
            if (handle.aborted) throw ModelError(ModelErrorKind.Abort, "已停止生成")
            throw ModelError(
                ModelErrorKind.Timeout,
                "请求超时：模型接口在 ${timeoutMs / 1000} 秒内没有响应",
            )
        } catch (error: IOException) {
            if (handle.aborted) throw ModelError(ModelErrorKind.Abort, "已停止生成")
            throw ModelError(
                ModelErrorKind.Network,
                "网络错误：${error.message ?: "无法连接模型接口，请检查网络或地址"}",
            )
        } catch (error: JSONException) {
            throw ModelError(
                ModelErrorKind.Http,
                "模型返回的数据无法解析：${error.message ?: "不是合法的 OpenAI 兼容响应"}",
            )
        } finally {
            handle.connection = null
            runCatching { connection.disconnect() }
        }
    }

    /** 连通性测试：一次极小的非流式请求，文案与 PC `testConnection` 对齐。 */
    suspend fun testConnection(settings: ModelSettings): String = withContext(Dispatchers.IO) {
        if (settings.baseUrl.isBlank() || settings.model.isBlank()) {
            throw ModelError(ModelErrorKind.Config, "请先填写接口地址与模型名")
        }
        if (settings.apiKey.isBlank()) {
            throw ModelError(ModelErrorKind.Config, "请先填写 API Key，未填 key 无法验证鉴权")
        }
        val connection = openConnection(settings, stream = false, timeoutMs = TEST_TIMEOUT_MS)
        try {
            writeBody(
                connection,
                settings,
                listOf(ChatMessage("user", "只回复 ok")),
                stream = false,
            )
            val status = connection.responseCode
            if (status !in 200..299) {
                throw classifyHttpError(status, errorDetailOf(readError(connection)), settings)
            }
            val contentType = connection.contentType.orEmpty()
            if (!contentType.contains("application/json", ignoreCase = true)) {
                return@withContext "接口有响应，但返回的不是 JSON，请确认地址是否指向 OpenAI 兼容接口"
            }
            val payload = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            payloadErrorOf(payload)?.let { throw classifyHttpError(status, it, settings) }
            val content = contentOf(payload)
            if (content.isNotBlank()) {
                return@withContext "${settings.provider.vendor} 连接成功，模型「${settings.model.trim()}」可用"
            }
            "接口有响应，但没有返回文本内容，请确认模型名与接口是否 OpenAI 兼容"
        } catch (error: ModelError) {
            throw error
        } catch (error: SocketTimeoutException) {
            throw ModelError(ModelErrorKind.Timeout, "连接超时（20 秒），请检查地址与网络")
        } catch (error: IOException) {
            throw ModelError(
                ModelErrorKind.Network,
                "网络错误：${error.message ?: "无法连接模型接口，请检查网络或地址"}",
            )
        } catch (error: JSONException) {
            throw ModelError(
                ModelErrorKind.Http,
                "模型返回的数据无法解析：${error.message ?: "不是合法的 OpenAI 兼容响应"}",
            )
        } finally {
            runCatching { connection.disconnect() }
        }
    }

    private fun requireConfigured(settings: ModelSettings) {
        if (settings.baseUrl.isBlank()) {
            throw ModelError(
                ModelErrorKind.Config,
                "还没有配置接口地址：内置服务商请重新选择一次，自定义服务商请填写完整地址",
            )
        }
        if (settings.model.isBlank()) {
            throw ModelError(ModelErrorKind.Config, "还没有选择或填写模型名，请先在设置里配置")
        }
        if (settings.apiKey.isBlank()) {
            throw ModelError(
                ModelErrorKind.Config,
                "还没有填写 API Key：请先在设置里填写，密钥只保存在本机",
            )
        }
    }

    private fun openConnection(
        settings: ModelSettings,
        stream: Boolean,
        timeoutMs: Int,
    ): HttpURLConnection {
        val endpoint = endpointOf(settings.baseUrl)
        val url = try {
            URL(endpoint)
        } catch (_: MalformedURLException) {
            throw ModelError(ModelErrorKind.Config, "接口地址无效：${settings.baseUrl}")
        }
        val connection = try {
            url.openConnection() as HttpURLConnection
        } catch (error: IOException) {
            throw ModelError(
                ModelErrorKind.Network,
                "网络错误：${error.message ?: "无法连接模型接口"}",
            )
        }
        connection.requestMethod = "POST"
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = timeoutMs
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty(
            "Accept",
            if (stream) "text/event-stream" else "application/json",
        )
        if (settings.apiKey.isNotBlank()) {
            connection.setRequestProperty("Authorization", "Bearer ${settings.apiKey.trim()}")
        }
        return connection
    }

    private fun writeBody(
        connection: HttpURLConnection,
        settings: ModelSettings,
        messages: List<ChatMessage>,
        stream: Boolean,
    ) {
        val array = JSONArray()
        messages.forEach { message ->
            array.put(JSONObject().put("role", message.role).put("content", message.content))
        }
        val body = JSONObject()
            .put("model", settings.model.trim())
            .put("messages", array)
            .put("stream", stream)
            .toString()
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
    }

    private fun readError(connection: HttpURLConnection): String =
        connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()

    private fun choiceOf(payload: JSONObject): JSONObject? =
        payload.optJSONArray("choices")?.optJSONObject(0)

    /**
     * 一个 SSE 分片的解析结果。抽出来是为了能**不依赖网络**做单测：
     * 各服务商在分片里塞 `null` 的习惯不一样，这里集中兜住。
     */
    internal data class StreamChunk(
        val content: String,
        val finishReason: String,
        val error: String?,
    )

    internal fun parseStreamChunk(payload: JSONObject): StreamChunk = StreamChunk(
        content = contentOf(payload),
        finishReason = finishReasonOf(payload),
        error = payloadErrorOf(payload),
    )

    /**
     * 读一个字符串字段，把 JSON `null` 归一成空串。
     *
     * `org.json` 的 `optString(name, fallback)` **不会**在值为 `JSONObject.NULL`
     * 时返回 fallback，而是把 `NULL.toString()` 的结果（字符串 `"null"`）返回。
     * 流式响应里 `"finish_reason": null` 是 OpenAI 兼容服务商的普遍写法
     * （TeleAI / DeepSeek / OpenAI 都这样），一旦按 `"null"` 处理，就会在
     * **第一个分片**被当成「已结束」，正文还没到就 break，最终报「模型返回了空内容」。
     * 对应 PC 端 `model-client.ts` 里 `if (reason)` 对 `null` 是 falsy 的行为。
     */
    private fun optStringOrNull(source: JSONObject?, name: String): String {
        val value = source?.opt(name) ?: return ""
        return if (value is String) value else ""
    }

    private fun finishReasonOf(payload: JSONObject): String =
        optStringOrNull(choiceOf(payload), "finish_reason")

    /** 各服务商 content 可能是字符串、数组或多段对象，规则同 PC `contentOf`。 */
    private fun contentOf(payload: JSONObject): String {
        val choice = choiceOf(payload) ?: return ""
        val delta = choice.optJSONObject("delta")
        val message = choice.optJSONObject("message")
        val fromDelta = contentOfValue(delta?.opt("content"))
        if (fromDelta.isNotEmpty()) return fromDelta
        val fromMessage = contentOfValue(message?.opt("content"))
        if (fromMessage.isNotEmpty()) return fromMessage
        return contentOfValue(choice.opt("text"))
    }

    private fun contentOfValue(value: Any?): String = when (value) {
        null -> ""
        is String -> value
        is JSONArray -> (0 until value.length()).joinToString("") { contentOfValue(value.opt(it)) }
        // 同上：`text` 为 JSON null 时不能退回字符串 "null"，要落到 content。
        is JSONObject -> optStringOrNull(value, "text")
            .ifEmpty { contentOfValue(value.opt("content")) }
        else -> ""
    }

    /** 有的服务商在 200 的流里返回 error 对象。 */
    private fun payloadErrorOf(payload: JSONObject): String? {
        if (!payload.has("error")) return null
        val text = when (val error = payload.opt("error")) {
            is String -> error
            // 同上：message 为 null 时应继续看 code，而不是把 "null" 当错误文案。
            is JSONObject -> optStringOrNull(error, "message")
                .ifEmpty { optStringOrNull(error, "code") }
            else -> ""
        }
        return text.takeIf { it.isNotBlank() }
    }
}
