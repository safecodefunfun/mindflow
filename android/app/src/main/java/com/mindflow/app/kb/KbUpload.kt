package com.mindflow.app.kb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 文件服务客户端，与 PC `src/lib/kb-files.ts` + `server/file-service.ts` 对齐：
 *
 * - 上传：POST `{root}/file-api/files`，头 `X-File-Name`（URLEncoder 编码的文件名）、
 *   `Content-Type`（文件 mime）、`Authorization: Bearer <会话令牌>`，body 为原始字节；
 *   返回 `{key,name,type,size,createdAt,url}`；
 * - 预览：GET `{root}{url}?token=<令牌>`（img 标签带不了 Authorization 头，令牌走 query）。
 *
 * 错误文案与 [com.mindflow.app.auth.AuthClient] 风格一致：服务端文案透传，
 * 网络与超时归为统一中文提示。
 */
object KbUpload {

    /** 上传成功后的远端文件（url 形如 /file-api/files/users/<userId>/<key>）。 */
    data class UploadedFile(
        val key: String,
        val url: String,
        val name: String,
        val size: Long,
    )

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 30_000

    /** 上传文件；失败返回中文错误文案的 Result.failure。 */
    suspend fun upload(
        serverBase: String,
        token: String,
        fileName: String,
        mime: String,
        bytes: ByteArray,
    ): Result<UploadedFile> = withContext(Dispatchers.IO) {
        val base = serverBase.trim().trimEnd('/')
        if (base.isEmpty()) {
            return@withContext Result.failure(IOException("请先填写服务器地址"))
        }
        val root = if (base.endsWith("/file-api")) base else "$base/file-api"
        val url = "$root/files"
        try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", mime.ifBlank { "application/octet-stream" })
                // A-06：URLEncoder 会把空格编码成 `+`，而服务端 file-service.ts 用
                // decodeURIComponent 解码（不会把 `+` 还原成空格），PC 端 kb-files.ts
                // 用 encodeURIComponent（产出 %20）。这里对齐 PC，把 `+` 换成 `%20`。
                setRequestProperty(
                    "X-File-Name",
                    URLEncoder.encode(fileName, "UTF-8").replace("+", "%20"),
                )
                setRequestProperty("Authorization", "Bearer $token")
            }
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            // 非 2xx 时 inputStream 会抛 IOException，错误 JSON 在 errorStream 里；
            // 读错流会让「文件过大 / 未登录」这类服务端提示丢失，只剩 HTTP 状态码。
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = runCatching {
                stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.getOrElse { "" }
            connection.disconnect()
            if (status !in 200..299) {
                val detail = runCatching { JSONObject(raw) }.getOrNull()?.optString("error").orEmpty()
                return@withContext Result.failure(
                    IOException(
                        "文件上传失败（HTTP $status）" +
                            if (detail.isNotEmpty()) "：${detail.take(120)}" else "",
                    ),
                )
            }
            val payload = runCatching { JSONObject(raw) }.getOrNull()
            val uploaded = payload?.let {
                runCatching {
                    UploadedFile(
                        key = it.getString("key"),
                        url = it.getString("url"),
                        name = it.optString("name", fileName),
                        size = it.optLong("size", bytes.size.toLong()),
                    )
                }.getOrElse { null }
            }
            if (uploaded != null) {
                Result.success(uploaded)
            } else {
                Result.failure(IOException("文件服务响应格式不正确"))
            }
        } catch (error: IOException) {
            Result.failure(
                if (error.message?.contains("timeout", ignoreCase = true) == true) {
                    IOException("连接文件服务超时")
                } else {
                    IOException("无法连接文件服务，请检查服务器地址与网络")
                },
            )
        }
    }

    /** 预览链接：GET `{serverBase}/file-api/files/<key>?token=<令牌>`（令牌走 query）。 */
    fun previewUrl(serverBase: String, key: String, token: String): String {
        val base = serverBase.trim().trimEnd('/')
        val root = if (base.endsWith("/file-api")) base else "$base/file-api"
        return "$root/files/${URLEncoder.encode(key, "UTF-8")}?token=${URLEncoder.encode(token, "UTF-8")}"
    }
}
