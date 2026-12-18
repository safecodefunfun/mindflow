package com.mindflow.app.ray

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * 模型配置存储。
 *
 * | 内容 | 位置 | 说明 |
 * | --- | --- | --- |
 * | 服务商 / 接口地址 / 模型名 | SharedPreferences `mindflow.android.model.v1` | 与 PC 的 `mindflow.model.v1` 字段语义一致（provider / models / customBaseUrl 收敛成单条记录） |
 * | API Key | `noBackupFilesDir/model-keys.json` | 只存本机应用私有目录，不参与系统备份，不写日志、不进库文件与同步载荷 |
 *
 * PC 把 key 放在 `localStorage['mindflow.model.keys.v1']`，并按服务商分开保存；
 * Android 同样按服务商 id 存成一张表，切换服务商时会回填各自的 key。
 */
class ModelSettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val keyFile = File(context.noBackupFilesDir, KEY_FILE)

    fun load(): ModelSettings {
        val providerId = prefs.getString(KEY_PROVIDER, null)
            ?.takeIf { id -> ModelProviders.all.any { it.id == id } }
            ?: ModelProviders.default.id
        val provider = ModelProviders.byId(providerId)
        val baseUrl = prefs.getString(KEY_BASE_URL, null)?.takeIf { it.isNotBlank() }
            ?: provider.baseUrl
        val model = prefs.getString(KEY_MODEL, null)?.takeIf { it.isNotBlank() }
            ?: provider.defaultModel
        return ModelSettings(
            providerId = provider.id,
            baseUrl = baseUrl,
            model = model,
            apiKey = loadKey(provider.id),
        )
    }

    fun save(settings: ModelSettings) {
        prefs.edit()
            .putString(KEY_PROVIDER, settings.providerId)
            .putString(KEY_BASE_URL, settings.baseUrl.trim())
            .putString(KEY_MODEL, settings.model.trim())
            .apply()
        saveKey(settings.providerId, settings.apiKey)
    }

    /** 切换服务商时的草稿：地址与模型取该服务商预设，key 回填已保存的值。 */
    fun draftFor(provider: ModelProvider, current: ModelSettings): ModelSettings = ModelSettings(
        providerId = provider.id,
        baseUrl = provider.baseUrl,
        model = if (current.providerId == provider.id && current.model.isNotBlank()) {
            current.model
        } else {
            provider.defaultModel
        },
        apiKey = loadKey(provider.id),
    )

    private fun loadKeys(): Map<String, String> {
        if (!keyFile.exists()) return emptyMap()
        return runCatching {
            val json = JSONObject(keyFile.readText(Charsets.UTF_8))
            val result = LinkedHashMap<String, String>()
            json.keys().forEach { id ->
                val value = json.optString(id, "")
                if (value.isNotBlank()) result[id] = value
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun loadKey(providerId: String): String = loadKeys()[providerId].orEmpty()

    private fun saveKey(providerId: String, apiKey: String) {
        val keys = loadKeys().toMutableMap()
        val trimmed = apiKey.trim()
        if (trimmed.isBlank()) keys.remove(providerId) else keys[providerId] = trimmed
        runCatching {
            keyFile.parentFile?.mkdirs()
            val json = JSONObject()
            keys.forEach { (id, value) -> json.put(id, value) }
            keyFile.writeText(json.toString(), Charsets.UTF_8)
        }
    }

    private companion object {
        const val PREFS_NAME = "mindflow.android.model.v1"
        const val KEY_PROVIDER = "provider"
        const val KEY_BASE_URL = "baseUrl"
        const val KEY_MODEL = "model"
        const val KEY_FILE = "model-keys.json"
    }
}
