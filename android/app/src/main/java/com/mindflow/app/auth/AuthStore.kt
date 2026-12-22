package com.mindflow.app.auth

import android.content.Context

/**
 * 账户会话存储。与 PC 端 `src/lib/auth.ts` 的 localStorage 键对应：
 * token 与用户信息只存本机 SharedPreferences，不写日志、不进库文件。
 */
data class AuthUser(val userId: String, val username: String)

data class AuthSession(val token: String, val user: AuthUser)

class AuthStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AuthSession? {
        val token = prefs.getString(KEY_TOKEN, null) ?: return null
        val userId = prefs.getString(KEY_USER_ID, null) ?: return null
        if (token.isEmpty() || userId.isEmpty()) return null
        return AuthSession(token, AuthUser(userId, prefs.getString(KEY_USERNAME, "") ?: ""))
    }

    fun save(session: AuthSession) {
        prefs.edit()
            .putString(KEY_TOKEN, session.token)
            .putString(KEY_USER_ID, session.user.userId)
            .putString(KEY_USERNAME, session.user.username)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    /** 退出登录：只清会话，保留用户配置的服务器地址 */
    fun clearSession() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USERNAME)
            .apply()
    }

    /** 认证服务地址（含 /auth-api），默认指向部署的同步服务器 */
    fun serverBase(): String =
        prefs.getString(KEY_SERVER, DEFAULT_SERVER) ?: DEFAULT_SERVER

    fun saveServerBase(base: String) {
        prefs.edit().putString(KEY_SERVER, base.trim()).apply()
    }

    private companion object {
        const val PREFS_NAME = "mindflow.android.auth.v1"
        const val KEY_TOKEN = "token"
        const val KEY_USER_ID = "userId"
        const val KEY_USERNAME = "username"
        const val KEY_SERVER = "serverBase"
        const val DEFAULT_SERVER = "http://111.229.195.154"
    }
}
