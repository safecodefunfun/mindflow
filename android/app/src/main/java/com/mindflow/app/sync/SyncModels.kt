package com.mindflow.app.sync

import com.mindflow.core.model.Library
import org.json.JSONArray
import org.json.JSONObject

/**
 * 同步数据模型。字段名与 PC 端 `src/lib/sync.ts` 完全一致，
 * KB 一律按 org.json 的 [JSONObject] 处理，不引入 Android 专属字段。
 */

/**
 * 同步设置：与 PC `SyncSettings` 对应；`lastSyncAt / lastRevision` 是可选的同步水位。
 *
 * [vaultId] 只属于 Android：单库对齐到的远端仓库 id。空串 = 还没对齐（按
 * [VAULT_ID] "default"）。PC 端是随机仓库 id 时，第一次同步会把它记下来，
 * 之后直接从该仓库读写，不再每次重新判断（也避免把旧基线误当成本地删除）。
 */
data class SyncSettings(
    val baseUrl: String,
    val token: String,
    val auto: Boolean,
    val deviceId: String,
    val lastSyncAt: Long? = null,
    val lastRevision: Int? = null,
    val vaultId: String = "",
)

/** 仓库元信息（payload.registry.vaults 的元素）：只同步身份信息，不含设备私有状态。 */
data class VaultMetaPayload(
    val id: String,
    val name: String,
    val createdAt: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("createdAt", createdAt)
    }
}

/** 仓库索引：Android 单库映射到 [VAULT_ID]。 */
data class Registry(
    val version: Int = 1,
    val currentId: String,
    val vaults: List<VaultMetaPayload>,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("version", version)
        put("currentId", currentId)
        put("vaults", JSONArray().apply { vaults.forEach { put(it.toJson()) } })
    }
}

/** 一次同步的完整载荷：页面（多仓库 Markdown 库）+ 知识库（元信息 / 资料 / 片段 / 会话）。 */
data class SyncPayload(
    val version: Int = 1,
    val exportedAt: Long,
    val deviceId: String,
    val registry: Registry,
    val vaults: Map<String, VaultData>,
    val kb: JSONObject,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("version", version)
        put("exportedAt", exportedAt)
        put("deviceId", deviceId)
        put("registry", registry.toJson())
        put("vaults", JSONObject().apply { vaults.forEach { (id, vault) -> put(id, vault.toJson()) } })
        put("kb", kb)
    }

    companion object {
        /** 与 PC `emptyPayload` 对应：服务器还没有数据时的空载荷。 */
        fun empty(deviceId: String): SyncPayload = SyncPayload(
            version = 1,
            exportedAt = System.currentTimeMillis(),
            deviceId = deviceId,
            registry = Registry(version = 1, currentId = "", vaults = emptyList()),
            vaults = emptyMap(),
            kb = JSONObject().apply {
                put("metas", JSONArray())
                put("sources", JSONArray())
                put("chunks", JSONArray())
                put("messages", JSONArray())
            },
        )

        /**
         * Android 单库：[library] 映射到 id 为 [VAULT_ID] 的主仓库；
         * [kb] 为本地知识库 JSON。过滤规则与 PC `buildSyncPayload` 一致：
         * 只同步知识库中存在的资料 / 片段 / 会话，资料条目剔除待解析的 payload。
         */
        fun fromLibrary(
            library: Library,
            deviceId: String,
            kb: JSONObject,
            vaultName: String = "我的笔记",
            createdAt: Long = library.updatedAt,
            vaultId: String = VAULT_ID,
        ): SyncPayload {
            val metas = kb.optJSONArray("metas") ?: JSONArray()
            val kbIds = LinkedHashSet<String>()
            for (index in 0 until metas.length()) {
                metas.optJSONObject(index)?.optString("id")?.takeIf { it.isNotEmpty() }?.let { kbIds += it }
            }
            val sources = (kb.optJSONArray("sources") ?: JSONArray())
                .records()
                .filter { it.optString("kbId") in kbIds }
                .map { source -> source.remove("payload") to source }
                .map { it.second }
            val chunks = (kb.optJSONArray("chunks") ?: JSONArray())
                .records()
                .filter { it.optString("kbId") in kbIds }
            val messages = (kb.optJSONArray("messages") ?: JSONArray())
                .records()
                .filter { it.optString("kbId") in kbIds }

            return SyncPayload(
                version = 1,
                exportedAt = System.currentTimeMillis(),
                deviceId = deviceId,
                registry = Registry(
                    version = 1,
                    currentId = vaultId,
                    vaults = listOf(VaultMetaPayload(vaultId, vaultName, createdAt)),
                ),
                vaults = mapOf(vaultId to VaultCodec.serialize(library)),
                kb = JSONObject().apply {
                    put("metas", metas)
                    put("sources", JSONArray().apply { sources.forEach { put(it) } })
                    put("chunks", JSONArray().apply { chunks.forEach { put(it) } })
                    put("messages", JSONArray().apply { messages.forEach { put(it) } })
                },
            )
        }

        /**
         * 读取服务器返回的 payload，按 PC `sanitizeRemote` 的容错规则归一：
         * 缺 vaults / kb 视为格式不正确返回 null；坏记录（缺字符串 id）丢弃。
         */
        fun fromJson(obj: JSONObject): SyncPayload? {
            // vaults / kb 必须是对象，否则按格式不正确处理（PC sanitizeRemote 同规则）
            if (!obj.has("vaults") || obj.isNull("vaults") || obj.get("vaults") !is JSONObject) return null
            if (!obj.has("kb") || obj.isNull("kb") || obj.get("kb") !is JSONObject) return null
            val vaults = LinkedHashMap<String, VaultData>()
            obj.optJSONObject("vaults")?.let { source ->
                val keys = source.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    source.optJSONObject(id)?.let { vaults[id] = VaultData.fromJson(it) }
                }
            }
            val registryVaults = obj.optJSONObject("registry")?.optJSONArray("vaults")
                ?.let { array ->
                    (0 until array.length())
                        .mapNotNull { index ->
                            val meta = array.optJSONObject(index) ?: return@mapNotNull null
                            val id = meta.optString("id")
                            val name = meta.optString("name")
                            if (id.isEmpty() || name.isEmpty()) null else VaultMetaPayload(id, name, meta.optLong("createdAt", 0L))
                        }
                } ?: emptyList()
            val kbSource = obj.optJSONObject("kb") ?: return null
            // 与 PC sanitizeRemote 一致：只保留带字符串 id 的对象记录
            val kb = JSONObject().apply {
                for (name in KB_ARRAYS) {
                    val target = JSONArray()
                    val source = kbSource.optJSONArray(name) ?: continue
                    for (index in 0 until source.length()) {
                        val item = source.optJSONObject(index) ?: continue
                        if (item.optString("id").isEmpty()) continue
                        target.put(item)
                    }
                    put(name, target)
                }
            }
            return SyncPayload(
                version = 1,
                exportedAt = if (obj.has("exportedAt") && !obj.isNull("exportedAt")) obj.optLong("exportedAt") else System.currentTimeMillis(),
                deviceId = obj.optString("deviceId").ifEmpty { "remote" },
                registry = Registry(
                    version = 1,
                    currentId = obj.optJSONObject("registry")?.optString("currentId").orEmpty(),
                    vaults = registryVaults,
                ),
                vaults = vaults,
                kb = kb,
            )
        }

        private val KB_ARRAYS = listOf("metas", "sources", "chunks", "messages")
    }
}

/** 同步结果（PC `SyncResult`）：同步流程对外的统计信息。 */
data class SyncResult(
    val ok: Boolean,
    val pushed: Boolean,
    val pulled: Boolean,
    val skipped: Boolean = false,
    val pages: Int = 0,
    val sources: Int = 0,
    val revision: Int = 0,
    val error: String? = null,
)

/** 同步状态（PC `SyncStatus`）：界面订阅展示用。 */
data class SyncStatus(
    val running: Boolean = false,
    val lastSyncAt: Long? = null,
    val lastRevision: Int? = null,
    val lastMessage: String? = null,
    val lastError: String? = null,
)

/**
 * 一次同步的运行结果（供 ViewModel 接线使用）：
 * - error 非空表示失败；
 * - merged 是合并后的完整载荷（成功时非空），调用方据此回写本地库与知识库；
 * - newBase / baseServer 是本次认可的基线，调用方应存回 SyncStore。
 * - vaultId 是本次对齐的仓库 id：Android 单库通常写 "default"，但当远端是 PC 端
 *   生成的随机仓库 id 时会跟随过去（见 SyncEngine.alignedVaultId），调用方要从
 *   merged.vaults[vaultId] 取回本地库，不能再硬编码 "default"。
 */
data class SyncRun(
    val error: String? = null,
    val merged: SyncPayload? = null,
    val revision: Int = 0,
    val pushed: Boolean = false,
    val pulled: Boolean = false,
    val newBase: BaseManifest? = null,
    val baseServer: String = "",
    val vaultId: String = VAULT_ID,
)

/** 基线（上次同步的内容指纹）中单个仓库的部分。 */
data class VaultBase(
    val files: Map<String, String> = emptyMap(),
    val folders: List<String> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("files", JSONObject().apply { files.forEach { (path, hash) -> put(path, hash) } })
        put("folders", JSONArray().apply { folders.forEach { this.put(it) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): VaultBase = VaultBase(
            files = LinkedHashMap<String, String>().apply {
                obj.optJSONObject("files")?.let { source ->
                    val keys = source.keys()
                    while (keys.hasNext()) {
                        val path = keys.next()
                        if (source.opt(path) is String) this[path] = source.getString(path)
                    }
                }
            },
            folders = obj.optJSONArray("folders")?.let { array ->
                (0 until array.length())
                    .mapNotNull { index -> val item = array.get(index); if (item is String) item else null }
            } ?: emptyList(),
        )
    }
}

/**
 * 基线 manifest：上次同步时本地与服务器都认可的内容指纹。
 * - vaults[id].files = 路径 → 内容 hash；kb = 记录 id → updatedAt / sourceId / createdAt
 * - 归属服务器由 [SyncStore] 在文件里记录，换服务器后旧基线失效
 */
data class BaseManifest(
    val vaults: Map<String, VaultBase>,
    val kb: JSONObject,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("vaults", JSONObject().apply { vaults.forEach { (id, base) -> put(id, base.toJson()) } })
        put("kb", kb)
    }

    companion object {
        fun fromJson(obj: JSONObject): BaseManifest? = BaseManifest(
            vaults = LinkedHashMap<String, VaultBase>().apply {
                obj.optJSONObject("vaults")?.let { source ->
                    val keys = source.keys()
                    while (keys.hasNext()) {
                        val id = keys.next()
                        source.optJSONObject(id)?.let { this[id] = VaultBase.fromJson(it) }
                    }
                }
            },
            kb = obj.optJSONObject("kb") ?: JSONObject(),
        )
    }
}

/** JSON 数组里所有对象记录（坏记录返回 null 被过滤掉）。 */
private fun JSONArray.records(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
