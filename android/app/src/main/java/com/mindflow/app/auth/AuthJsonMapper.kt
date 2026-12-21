package com.mindflow.app.auth

import android.util.Base64
import java.util.UUID

/**
 * 简单的 JSON 编解码器，避免引入 Gson/Moshi 等额外依赖。
 * 用户与会话数据结构简单，手动编解码即可。
 */
internal object AuthJsonMapper {

    fun encodeUsers(users: List<AuthStore.User>): String {
        val sb = StringBuilder("[")
        users.forEachIndexed { index, user ->
            if (index > 0) sb.append(",")
            sb.append("{")
            sb.append("\"id\":\"").append(escape(user.id)).append("\",")
            sb.append("\"username\":\"").append(escape(user.username)).append("\",")
            sb.append("\"passwordHash\":\"").append(escape(user.passwordHash)).append("\",")
            sb.append("\"salt\":\"").append(escape(user.salt)).append("\",")
            sb.append("\"createdAt\":").append(user.createdAt)
            sb.append("}")
        }
        sb.append("]")
        return sb.toString()
    }

    fun parseUsers(json: String): List<AuthStore.User> {
        val users = mutableListOf<AuthStore.User>()
        val trimmed = json.trim()
        if (trimmed.length <= 2) return users

        // 简单解析：[{...},{...}]
        var depth = 0
        var start = -1
        for (i in trimmed.indices) {
            when (trimmed[i]) {
                '[' -> { depth++; if (depth == 1) start = i + 1 }
                ']' -> {
                    depth--
                    if (depth == 0 && start > 0) {
                        val obj = trimmed.substring(start, i).trim()
                        if (obj.isNotEmpty()) users.add(parseUser(obj))
                    }
                }
                '{' -> { depth++; if (depth == 2) start = i + 1 }
                '}' -> {
                    depth--
                    if (depth == 1 && start > 0) {
                        val obj = trimmed.substring(start, i).trim()
                        if (obj.isNotEmpty()) users.add(parseUser(obj))
                        start = -1
                    }
                }
            }
        }
        return users
    }

    fun encodeSession(session: AuthStore.Session): String {
        return "{" +
            "\"token\":\"" + escape(session.token) + "\"," +
            "\"userId\":\"" + escape(session.userId) + "\"," +
            "\"username\":\"" + escape(session.username) + "\"," +
            "\"createdAt\":" + session.createdAt +
            "}"
    }

    fun parseSession(json: String): AuthStore.Session? {
        val token = extractString(json, "token") ?: return null
        val userId = extractString(json, "userId") ?: return null
        val username = extractString(json, "username") ?: return null
        val createdAt = extractLong(json, "createdAt") ?: System.currentTimeMillis()
        return AuthStore.Session(token = token, userId = userId, username = username, createdAt = createdAt)
    }

    private fun parseUser(json: String): AuthStore.User {
        val id = extractString(json, "id") ?: UUID.randomUUID().toString()
        val username = extractString(json, "username") ?: ""
        val passwordHash = extractString(json, "passwordHash") ?: ""
        val salt = extractString(json, "salt") ?: ""
        val createdAt = extractLong(json, "createdAt") ?: System.currentTimeMillis()
        return AuthStore.User(id = id, username = username, passwordHash = passwordHash, salt = salt, createdAt = createdAt)
    }

    private fun extractString(json: String, key: String): String? {
        val pattern = """"$key"\s*:\s*"([^"]*)"""".toRegex()
        return pattern.find(json)?.groupValues?.get(1)
    }

    private fun extractLong(json: String, key: String): Long? {
        val pattern = """"$key"\s*:\s*(\d+)""".toRegex()
        return pattern.find(json)?.groupValues?.get(1)?.toLongOrNull()
    }

    private fun escape(s: String): String {
        return s.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}
