package com.mindflow.app.sync

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import java.io.File

/**
 * 同步设置的本地存储 + 同步基线 manifest。
 *
 * - 设置存 SharedPreferences（键 `mindflow.android.sync.v1`），与 PC 的
 *   localStorage 键 `mindflow.sync.v1` 对应；
 * - 基线 manifest 存 `filesDir/sync/base.json`，文件里带 `server` 字段：
 *   换服务器后旧基线不能拿来做三方合并（PC 用 IndexedDB 存同样的语义）；
 * - 设置里的 `lastSyncAt / lastRevision` 是同步水位，换服务器后旧水位作废。
 */
class SyncStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val baseFile: File =
        File(context.filesDir, SYNC_DIR).apply { mkdirs() }.resolve(BASE_FILE_NAME)

    /** 读取设置；从未保存过则返回默认值（deviceId 随机生成一次后持久化）。 */
    fun load(): SyncSettings = SettingsJson.fromJson(prefs.getString(KEY_SETTINGS, null))

    /**
     * 保存设置，返回归一化后的结果。
     * 与 PC `saveSyncSettings` 一致：地址归一化、令牌去空格，
     * 换服务器后丢弃旧的时间 / 版本号水位。
     */
    fun save(settings: SyncSettings): SyncSettings {
        val next = SettingsJson.save(load(), settings)
        prefs.edit().putString(KEY_SETTINGS, SettingsJson.toJson(next)).apply()
        return next
    }

    /** 读取属于 [server] 的基线；文件缺失、损坏或归属别的服务器都返回 null。 */
    fun loadBase(server: String): BaseManifest? = runCatching {
        if (!baseFile.exists()) null else ManifestJson.forServer(server, baseFile.readText(Charsets.UTF_8))
    }.getOrNull()

    /** 写入基线 manifest（带服务器归属字段）。写失败不抛，下次合并更保守即可。 */
    fun saveBase(server: String, manifest: BaseManifest) {
        runCatching {
            baseFile.parentFile?.mkdirs()
            baseFile.writeText(ManifestJson.toJson(server, manifest), Charsets.UTF_8)
        }
    }

    /* ---------------------------------------------------------------- JSON 纯函数（internal 便于单测） */

    internal object SettingsJson {
        fun fromJson(raw: String?): SyncSettings {
            val fallback = SyncSettings(
                baseUrl = DEFAULT_BASE_URL,
                token = "",
                auto = false,
                deviceId = randomDeviceId(),
            )
            if (raw.isNullOrEmpty()) return fallback
            return try {
                val parsed = JSONObject(raw)
                SyncSettings(
                    baseUrl = parsed.baseUrlValue() ?: fallback.baseUrl,
                    token = parsed.optString("token"),
                    auto = parsed.optBoolean("auto", false),
                    deviceId = parsed.optString("deviceId").ifEmpty { fallback.deviceId },
                    lastSyncAt = parsed.optLongOrNull("lastSyncAt"),
                    lastRevision = parsed.optIntOrNull("lastRevision"),
                    vaultId = parsed.optString("vaultId").trim(),
                )
            } catch (error: Exception) {
                fallback
            }
        }

        fun toJson(settings: SyncSettings): String = JSONObject().apply {
            put("baseUrl", settings.baseUrl)
            put("token", settings.token)
            put("auto", settings.auto)
            put("deviceId", settings.deviceId)
            if (settings.vaultId.isNotBlank()) put("vaultId", settings.vaultId)
            settings.lastSyncAt?.let { put("lastSyncAt", it) }
            settings.lastRevision?.let { put("lastRevision", it) }
        }.toString()

        /** 与 PC `saveSyncSettings` 相同的归一化与水位保留规则。 */
        fun save(previous: SyncSettings, settings: SyncSettings): SyncSettings {
            val changedServer = SyncClient.normalizeBase(previous.baseUrl) !=
                SyncClient.normalizeBase(settings.baseUrl)
            return SyncSettings(
                baseUrl = SyncClient.normalizeBase(settings.baseUrl),
                token = settings.token.trim(),
                auto = settings.auto,
                deviceId = settings.deviceId.ifEmpty { previous.deviceId.ifEmpty { randomDeviceId() } },
                lastSyncAt = if (!changedServer) settings.lastSyncAt ?: previous.lastSyncAt else null,
                lastRevision = if (!changedServer) settings.lastRevision ?: previous.lastRevision else null,
                // 换服务器后旧的对齐仓库 id 作废（新服务器上可能根本没有这个仓库）。
                vaultId = if (changedServer) "" else settings.vaultId,
            )
        }

        fun randomDeviceId(): String {
            val now = System.currentTimeMillis().toString(36)
            val random = (0 until 6).map { BASE36_CHARS.random() }.joinToString("")
            return "dev-$now-$random"
        }
    }

    internal object ManifestJson {
        fun toJson(server: String, manifest: BaseManifest): String = JSONObject().apply {
            put("server", server)
            put("manifest", manifest.toJson())
        }.toString()

        /** 归属服务器匹配才返回 manifest；旧格式（无 server 字段）按无基线处理。 */
        fun forServer(server: String, raw: String?): BaseManifest? {
            if (raw.isNullOrEmpty()) return null
            return try {
                val obj = JSONObject(raw)
                val storedServer = obj.optString("server")
                if (storedServer.isEmpty() || storedServer != server) return null
                obj.optJSONObject("manifest")?.let { BaseManifest.fromJson(it) }
            } catch (error: Exception) {
                null
            }
        }
    }

    private companion object {
        const val PREFS_NAME = "mindflow.android.sync.v1"
        const val KEY_SETTINGS = "settings"
        const val SYNC_DIR = "sync"
        const val BASE_FILE_NAME = "base.json"
        const val DEFAULT_BASE_URL = "/sync-api"
        const val BASE36_CHARS = "0123456789abcdefghijklmnopqrstuvwxyz"
    }
}

/** 字符串字段读取：缺失 / null / 非字符串返回 null（与 PC 的 typeof 判断一致）。 */
private fun JSONObject.baseUrlValue(): String? {
    if (!has("baseUrl") || isNull("baseUrl")) return null
    return get("baseUrl") as? String
}

/** SharedPreferences 里可选的数字读取（缺失 / 类型不对返回 null）。 */
private fun JSONObject.optLongOrNull(key: String): Long? {    if (!has(key) || isNull(key)) return null
    return try {
        getLong(key)
    } catch (error: Exception) {
        null
    }
}

private fun JSONObject.optIntOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return try {
        getInt(key)
    } catch (error: Exception) {
        null
    }
}
