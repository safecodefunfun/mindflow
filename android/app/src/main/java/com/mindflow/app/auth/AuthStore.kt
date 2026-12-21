package com.mindflow.app.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * 本地用户认证存储。
 *
 * 与 PC 端的 auth-service.ts 对应：Android 端没有独立后端进程，
 * 所以直接在 SharedPreferences 中存储用户数据（密码用 PBKDF2 哈希）。
 *
 * 用户列表存在 SharedPreferences `mindflow.android.auth.v1`，
 * 当前会话 token 也在同一个文件。
 */
class AuthStore(context: Context) {

    data class User(
        val id: String,
        val username: String,
        val passwordHash: String,
        val salt: String,
        val createdAt: Long,
    )

    data class Session(
        val token: String,
        val userId: String,
        val username: String,
        val createdAt: Long,
    )

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ---------- 用户管理 ----------

    fun getUsers(): List<User> {
        val usersJson = prefs.getString(KEY_USERS, null) ?: return emptyList()
        return try {
            AuthJsonMapper.parseUsers(usersJson)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun findUserByUsername(username: String): User? {
        val target = username.trim().lowercase()
        return getUsers().firstOrNull { it.username.trim().lowercase() == target }
    }

    fun findUserById(userId: String): User? {
        return getUsers().firstOrNull { it.id == userId }
    }

    fun addUser(username: String, password: String): User? {
        val existing = findUserByUsername(username)
        if (existing != null) return null

        val salt = generateSalt()
        val hash = hashPassword(password, salt)
        val user = User(
            id = UUID.randomUUID().toString(),
            username = username.trim(),
            passwordHash = hash,
            salt = salt,
            createdAt = System.currentTimeMillis(),
        )

        val users = getUsers() + user
        saveUsers(users)
        return user
    }

    fun verifyPassword(user: User, password: String): Boolean {
        val hash = hashPassword(password, user.salt)
        return hash == user.passwordHash
    }

    // ---------- 会话管理 ----------

    fun saveSession(session: Session) {
        prefs.edit()
            .putString(KEY_SESSION, AuthJsonMapper.encodeSession(session))
            .apply()
    }

    fun loadSession(): Session? {
        val json = prefs.getString(KEY_SESSION, null) ?: return null
        return try {
            AuthJsonMapper.parseSession(json)
        } catch (_: Exception) {
            null
        }
    }

    fun clearSession() {
        prefs.edit().remove(KEY_SESSION).apply()
    }

    fun logout() {
        clearSession()
    }

    /** 直接写入用户列表（用于修改密码等场景） */
    fun saveUsersDirect(users: List<User>) {
        saveUsers(users)
    }

    // ---------- 密码工具 ----------

    private fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun hashPassword(password: String, salt: String): String {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(
            password.toCharArray(),
            Base64.decode(salt, Base64.NO_WRAP),
            10000,
            256,
        )
        val key = factory.generateSecret(spec)
        return Base64.encodeToString(key.encoded, Base64.NO_WRAP)
    }

    private fun saveUsers(users: List<User>) {
        prefs.edit()
            .putString(KEY_USERS, AuthJsonMapper.encodeUsers(users))
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "mindflow.android.auth.v1"
        private const val KEY_USERS = "users"
        private const val KEY_SESSION = "session"
    }
}
