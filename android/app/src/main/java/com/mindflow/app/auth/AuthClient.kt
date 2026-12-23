package com.mindflow.app.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 认证客户端，对齐 PC 端 `src/lib/auth.ts`：
 * - register / login / verify / logout / changePassword
 * - 错误直接返回服务端文案；网络与超时归为统一提示
 */
object AuthClient {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 10_000

    suspend fun register(serverBase: String, username: String, password: String): Result<Unit> {
        validate(username, password)?.let { return Result.failure(IllegalArgumentException(it)) }
        return call(
            serverBase,
            "register",
            body = JSONObject().put("username", username).put("password", password),
            fallback = "注册失败",
        ).map { }
    }

    suspend fun login(serverBase: String, username: String, password: String): Result<AuthSession> {
        validate(username, password)?.let { return Result.failure(IllegalArgumentException(it)) }
        return call(
            serverBase,
            "login",
            body = JSONObject().put("username", username).put("password", password),
            fallback = "用户名或密码不正确",
        )
            .mapCatching { payload ->
                val token = payload.optString("token")
                val userId = payload.optString("userId")
                if (token.isEmpty() || userId.isEmpty()) {
                    throw IOException("登录响应缺少令牌")
                }
                AuthSession(token, AuthUser(userId, payload.optString("username")))
            }
    }

    suspend fun verify(serverBase: String, token: String): Result<Unit> =
        call(serverBase, "verify", token = token, fallback = "认证令牌无效或已过期")
            .map { }

    suspend fun logout(serverBase: String, token: String) {
        call(serverBase, "logout", token = token, fallback = "退出登录失败")
    }

    suspend fun changePassword(
        serverBase: String,
        token: String,
        oldPassword: String,
        newPassword: String,
    ): Result<Unit> = call(
        serverBase,
        "password",
        token = token,
        body = JSONObject().put("oldPassword", oldPassword).put("newPassword", newPassword),
        fallback = "修改密码失败",
    ).map { }

    /** 与 PC 端同一套校验规则，返回错误文案；null 表示通过 */
    private fun validate(username: String, password: String): String? {
        if (username.length < 2) return "用户名至少 2 个字符"
        if (username.length > 32) return "用户名最多 32 个字符"
        if (!Regex("^[a-zA-Z0-9_\\u4e00-\\u9fa5]+$").matches(username)) {
            return "用户名只能包含字母、数字、下划线和中文"
        }
        if (password.length < 6) return "密码至少 6 个字符"
        if (password.length > 128) return "密码最多 128 个字符"
        return null
    }

    /** POST /auth-api/<action>；失败时返回服务端 error 文案 */
    private suspend fun call(
        serverBase: String,
        action: String,
        token: String? = null,
        body: org.json.JSONObject? = null,
        fallback: String,
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val base = serverBase.trim().trimEnd('/')
        if (base.isEmpty()) {
            return@withContext Result.failure(IOException("请先填写服务器地址"))
        }
        // 服务器地址可填根地址或含 /auth-api 的完整前缀，统一补全
        val root = if (base.endsWith("/auth-api")) base else "$base/auth-api"
        val url = "$root/$action"
        try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                token?.let { setRequestProperty("Authorization", "Bearer $it") }
            }
            connection.outputStream.use {
                if (body != null) {
                    it.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }
            val status = connection.responseCode
            // 非 2xx 时 HttpURLConnection 的 inputStream 会直接抛 IOException，
            // 服务端的 {"error": "..."} 在 errorStream 里。之前只读 inputStream，
            // 导致 409「用户名已存在」被 runCatching 吞成空串，界面只剩
            // 「服务器返回 HTTP 409（url）」这句没有信息量的兜底文案。
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = runCatching {
                stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.getOrElse { "" }
            connection.disconnect()
            if (status in 200..299) {
                val payload = runCatching { JSONObject(raw) }.getOrNull()
                if (payload == null) {
                    if (raw.isBlank()) Result.success(JSONObject())
                    else Result.failure(IOException("服务器响应格式不正确"))
                } else {
                    Result.success(payload)
                }
            } else {
                val payload = runCatching { JSONObject(raw) }.getOrNull()
                val serverMessage = payload?.optString("error").orEmpty().trim()
                // 与 PC `extractError` 对齐：服务端文案优先；没有正文时按状态码兜底，
                // 至少给出人能看懂的 409 / 401 语义。
                val message = serverMessage.ifEmpty {
                    when (status) {
                        409 -> "用户名已存在"
                        401 -> fallback
                        else -> "服务器返回 HTTP $status（$url）"
                    }
                }
                Result.failure(IOException(message))
            }
        } catch (error: IOException) {
            Result.failure(
                if (error.message?.contains("timeout", ignoreCase = true) == true) {
                    IOException("连接认证服务超时")
                } else {
                    IOException("无法连接认证服务，请检查服务器地址与网络")
                },
            )
        }
    }
}
