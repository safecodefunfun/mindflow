package com.mindflow.app.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 同步服务器客户端，与 PC 端 `src/lib/sync.ts` 的 `request / errorOf` 对齐：
 * - GET /sync-api/meta、GET /sync-api/data、POST /sync-api/data {baseRevision, payload}
 * - 鉴权 `Authorization: Bearer <token>`：优先账户会话 token（由调用方传入），
 *   否则用设置里的同步令牌
 * - 风格对齐 auth/AuthClient.kt：HttpURLConnection + org.json + Result + 中文错误文案
 */
object SyncClient : SyncTransport {

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 45_000

    /** 服务器 /meta 的返回：是否已有数据、当前 revision 与更新时间。 */
    data class SyncMeta(
        val exists: Boolean,
        val revision: Int,
        val updatedAt: Long,
    )

    /** 服务器 /data 的返回：revision + 完整 payload。 */
    data class RemoteSnapshot(val revision: Int, val payload: SyncPayload)

    /** POST /data 的结果：保存成功带新 revision；409 表示别的设备刚写入，需要重试。 */
    sealed class PostResult {
        data class Saved(val revision: Int) : PostResult()
        object Conflict : PostResult()
    }

    /** 连接测试结果（PC `testSyncConnection`）：只请求只读的 /meta。 */
    data class TestConnection(val ok: Boolean, val message: String)

    /* ---------------------------------------------------------------- 地址归一化 */

    /**
     * 与 PC `normalizeSyncBase` 一致：
     * - 完整 URL：路径为空或 / 时补成 /sync-api，去掉尾部斜杠
     * - 相对地址：补前导 /，去掉尾部斜杠，空地址回退 /sync-api
     */
    fun normalizeBase(value: String): String {
        val raw = value.trim()
        if (raw.isEmpty()) return ""
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            return normalizeHttpUrl(raw)
        }
        val path = if (raw.startsWith("/")) raw else "/$raw"
        return path.trimEnd('/').ifEmpty { "/sync-api" }
    }

    private fun normalizeHttpUrl(raw: String): String {
        // scheme://authority/path
        val match = Regex("^(https?)://([^/]+)(/.*)?$", RegexOption.IGNORE_CASE).find(raw)
        val scheme = match?.groupValues?.get(1)?.lowercase() ?: return raw.trimEnd('/')
        // PC 用 new URL()，host 会归一化成小写；端口是数字不受影响
        val authority = match?.groupValues?.get(2).orEmpty().lowercase()
        if (authority.isEmpty()) return raw.trimEnd('/')
        var path = match?.groupValues?.get(3).orEmpty()
        if (path.isEmpty() || path == "/") path = "/sync-api"
        return "$scheme://$authority$path".trimEnd('/')
    }

    /* ---------------------------------------------------------------- 请求 */

    /**
     * 用草稿参数试连同步服务器，不写入设置。
     * 只在保存前区分「地址错」「令牌错」「端口没放行」。
     */
    suspend fun testConnection(baseUrl: String, token: String): Result<TestConnection> = withContext(Dispatchers.IO) {
        val base = normalizeBase(baseUrl)
        if (base.isEmpty()) {
            return@withContext Result.failure(IOException("请先填写同步服务器地址"))
        }
        try {
            val response = request(base, "/meta", token.trim(), body = null)
                .getOrElse { return@withContext Result.failure(timeoutOrUnreachable(it)) }
            val (status, raw) = response
            if (status == 401 || status == 403) {
                return@withContext Result.success(TestConnection(false, "登录已失效或访问令牌不正确，请重新登录或确认连接码"))
            }
            if (status !in 200..299) {
                return@withContext Result.success(TestConnection(false, "服务器返回 HTTP $status，请确认地址指向 /sync-api"))
            }
            val meta = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
            if (!meta.optBoolean("exists", false)) {
                return@withContext Result.success(TestConnection(true, "连接成功 · 服务器暂无数据，首次同步会自动创建"))
            }
            val revision = meta.optInt("revision", 0)
            val atText = meta.optLong("updatedAt", 0L).takeIf { it != 0L }?.let { java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(it)) }.orEmpty()
            return@withContext Result.success(
                TestConnection(true, "连接成功 · 服务器已有数据 r$revision${if (atText.isNotEmpty()) " · $atText" else ""}"),
            )
        } catch (error: IOException) {
            Result.failure(timeoutOrUnreachable(error))
        }
    }

    /** GET /meta。 */
    override suspend fun meta(baseUrl: String, token: String?): Result<SyncMeta> = withContext(Dispatchers.IO) {
        val base = normalizeBase(baseUrl)
        if (base.isEmpty()) {
            return@withContext Result.failure(IOException("请先填写同步服务器地址"))
        }
        try {
            val response = request(base, "/meta", token.orEmpty(), body = null)
                .getOrElse { return@withContext Result.failure(timeoutOrUnreachable(it)) }
            val (status, raw) = response
            if (status == 401 || status == 403) {
                return@withContext Result.failure(IOException("访问令牌不正确，请检查设置中的同步令牌"))
            }
            if (status !in 200..299) {
                return@withContext Result.failure(IOException(errorOf(status, raw)))
            }
            val payload = JSONObject(raw)
            Result.success(
                SyncMeta(
                    exists = payload.optBoolean("exists", false),
                    revision = payload.optInt("revision", 0),
                    updatedAt = payload.optLong("updatedAt", 0L),
                ),
            )
        } catch (error: IOException) {
            Result.failure(timeoutOrUnreachable(error))
        }
    }

    /** GET /data：带 revision 的完整服务器快照。 */
    override suspend fun data(baseUrl: String, token: String?): Result<RemoteSnapshot> = withContext(Dispatchers.IO) {
        val base = normalizeBase(baseUrl)
        if (base.isEmpty()) {
            return@withContext Result.failure(IOException("请先填写同步服务器地址"))
        }
        try {
            val response = request(base, "/data", token.orEmpty(), body = null)
                .getOrElse { return@withContext Result.failure(timeoutOrUnreachable(it)) }
            val (status, raw) = response
            if (status == 401 || status == 403) {
                return@withContext Result.failure(IOException("访问令牌不正确，请检查设置中的同步令牌"))
            }
            if (status !in 200..299) {
                return@withContext Result.failure(IOException(errorOf(status, raw)))
            }
            val record = JSONObject(raw)
            val payload = SyncPayload.fromJson(record.optJSONObject("payload"))
            if (payload == null) {
                return@withContext Result.failure(IOException("服务器返回的数据格式不正确"))
            }
            Result.success(RemoteSnapshot(revision = record.optInt("revision", 0), payload = payload))
        } catch (error: IOException) {
            Result.failure(timeoutOrUnreachable(error))
        }
    }

    /** POST /data {baseRevision, payload}。409 → Conflict（带合并结果重试）。 */
    override suspend fun postData(
        baseUrl: String,
        token: String?,
        baseRevision: Int,
        payload: SyncPayload,
    ): Result<PostResult> = withContext(Dispatchers.IO) {
        val base = normalizeBase(baseUrl)
        if (base.isEmpty()) {
            return@withContext Result.failure(IOException("请先填写同步服务器地址"))
        }
        val body = JSONObject().apply {
            put("baseRevision", baseRevision)
            put("payload", payload.toJson())
        }
        try {
            val response = request(base, "/data", token.orEmpty(), body = body)
                .getOrElse { return@withContext Result.failure(timeoutOrUnreachable(it)) }
            val (status, raw) = response
            if (status == 409) {
                return@withContext Result.success(PostResult.Conflict)
            }
            if (status !in 200..299) {
                return@withContext Result.failure(IOException(errorOf(status, raw)))
            }
            val saved = runCatching { JSONObject(raw) }.getOrNull()
            val revision = saved?.optInt("revision", 0) ?: baseRevision + 1
            Result.success(PostResult.Saved(revision))
        } catch (error: IOException) {
            Result.failure(timeoutOrUnreachable(error))
        }
    }

    /* ---------------------------------------------------------------- 底层 */

    /** 返回 (HTTP 状态, 响应正文)；网络与超时转成中文文案的 IOException。 */
    private suspend fun request(
        baseUrl: String,
        path: String,
        token: String,
        body: JSONObject?,
    ): Result<Pair<Int, String>> = withContext(Dispatchers.IO) {
        val url = "$baseUrl$path"
        try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                if (token.isNotEmpty()) setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (body != null) {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { reader -> runCatching { reader.readText() }.getOrDefault("") }.orEmpty()
            connection.disconnect()
            Result.success(status to raw)
        } catch (error: IOException) {
            Result.failure(timeoutOrUnreachable(error))
        }
    }

    /** 与 PC `errorOf` 一致：401/403 单独提示；服务端 error 文案优先；其余按状态码。 */
    private fun errorOf(status: Int, raw: String): String {
        if (status == 401 || status == 403) return "访问令牌不正确，请检查设置中的同步令牌"
        return runCatching {
            val data = JSONObject(raw)
            data.optString("error").ifEmpty { null } ?: "同步请求失败（HTTP $status）"
        }.getOrDefault("同步请求失败（HTTP $status）")
    }

    private fun timeoutOrUnreachable(error: Throwable): IOException =
        if (error.message?.contains("timeout", ignoreCase = true) == true) {
            IOException("连接同步服务器超时")
        } else {
            IOException("无法连接同步服务器，请检查地址、网络或跨域设置")
        }
}
