package com.mindflow.app.sync

import org.json.JSONArray
import org.json.JSONObject

/**
 * Markdown 库（vault）快照：路径 → Markdown 内容。
 *
 * 与 PC 端 `src/lib/vault.ts` 的 `VaultData` 一一对应，是 `/sync-api`
 * 在 PC 与 Android 之间传输的页面数据形态：
 * - 一个页面 = 一个 .md 文件，所在目录 = 侧栏文件夹
 * - `files` 的键形如「产品/灵感.md」；带 .md 的才是页面
 * - `folders` 记录空文件夹路径，有文件的目录可从文件路径推导
 */
data class VaultData(
    val version: Int = 1,
    val files: Map<String, String> = emptyMap(),
    val folders: List<String> = emptyList(),
    val currentPath: String = "",
    val updatedAt: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("version", version)
        put(
            "files",
            JSONObject().apply { files.forEach { (path, content) -> put(path, content) } },
        )
        put("folders", JSONArray().apply { folders.forEach { this.put(it) } })
        put("currentPath", currentPath)
        put("updatedAt", updatedAt)
    }

    companion object {
        /** 与 PC `emptyVault()` 对应：全新设备的空库。 */
        fun empty(): VaultData = VaultData()

        /**
         * 读取远端 / 本地持久化的 VaultData，坏字段按 PC `readVaultData` 的
         * 容错规则归一（files 不是对象就当空，folders 只保留字符串）。
         */
        fun fromJson(obj: JSONObject): VaultData {
            val files = LinkedHashMap<String, String>()
            obj.optJSONObject("files")?.let { source ->
                val keys = source.keys()
                while (keys.hasNext()) {
                    val path = keys.next()
                    if (source.opt(path) is String) files[path] = source.getString(path)
                }
            }
            val folders = obj.optJSONArray("folders")?.let { array ->
                (0 until array.length())
                    .mapNotNull { index -> val item = array.get(index); if (item is String) item else null }
            } ?: emptyList()
            return VaultData(
                version = 1,
                files = files,
                folders = folders,
                currentPath = obj.optString("currentPath"),
                updatedAt = obj.optLong("updatedAt", 0L),
            )
        }
    }
}
