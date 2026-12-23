package com.mindflow.app.sync

import org.json.JSONObject
import java.util.Base64

/**
 * 连接码解析，与 PC 端 `src/lib/sync.ts` 的 `parseSyncCode` 一致：
 * 部署脚本输出的一行文本，内含服务器地址与令牌。
 *
 * - 前缀 `MFSYNC:` 可带可不带（大小写不敏感）
 * - 兼容 base64 与 base64url 两种写法
 * - 格式不对返回 null
 */
object SyncCode {

    private const val PREFIX = "MFSYNC:"

    /** 解析结果：可直接写入设置的地址与令牌。 */
    data class SyncConnection(val baseUrl: String, val token: String)

    fun parse(input: String): SyncConnection? {
        val raw = input.trim()
        if (raw.isEmpty()) return null
        val body = if (raw.uppercase().startsWith(PREFIX)) raw.substring(PREFIX.length).trim() else raw
        if (body.length < 8) return null
        // base64url → base64，再补齐 padding
        val padded = body.replace("-", "+").replace("_", "/")
        val paddedWithSuffix = buildString {
            append(padded)
            while (length % 4 != 0) append('=')
        }
        val json = try {
            String(Base64.getDecoder().decode(paddedWithSuffix), Charsets.ISO_8859_1)
        } catch (error: IllegalArgumentException) {
            return null
        }
        return try {
            val parsed = JSONObject(json)
            if (!parsed.has("u") || parsed.isNull("u")) return null
            val baseUrl = parsed.get("u") as? String ?: return null
            if (!parsed.has("t") || parsed.isNull("t")) return null
            val token = parsed.get("t") as? String ?: return null
            val normalized = SyncClient.normalizeBase(baseUrl)
            if (normalized.isEmpty()) return null
            SyncConnection(normalized, token.trim())
        } catch (error: Exception) {
            null
        }
    }
}
