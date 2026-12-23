package com.mindflow.app.sync

import com.mindflow.core.model.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 三方合并同步引擎，与 PC 端 `src/lib/sync.ts` 逐条对齐：
 * - 服务器只保存一份最新快照，带单调递增的 revision
 * - 客户端用「上次同步基线」做三方合并：本地改、远端改、双方都改分别处理
 * - `GET /meta → GET /data → 合并 → 签名相同只更新基线 → 否则 POST /data`，409 重试一次
 *
 * Android 单库映射到 id 为 [VAULT_ID] 的主仓库（与 PC 的 DEFAULT_VAULT_ID 一致，
 * 否则两端永远合不到一起）。
 */
const val VAULT_ID: String = "default"

/** 引擎依赖的传输层；默认实现是 [SyncClient]，单测可注入假实现。 */
interface SyncTransport {
    suspend fun meta(baseUrl: String, token: String?): Result<SyncClient.SyncMeta>
    suspend fun data(baseUrl: String, token: String?): Result<SyncClient.RemoteSnapshot>
    suspend fun postData(
        baseUrl: String,
        token: String?,
        baseRevision: Int,
        payload: SyncPayload,
    ): Result<SyncClient.PostResult>
}

class SyncEngine(private val client: SyncTransport = SyncClient) {

    /**
     * 立即执行一次双向同步，返回本次结果。
     * [sessionToken] 为账户会话 token（调用方传入）；优先于 [SyncSettings.token]。
     * [base] 为属于当前服务器的上次同步基线；换服务器后传 null（按首次同步合并）。
     */
    suspend fun sync(
        settings: SyncSettings,
        localLibrary: Library,
        localKb: JSONObject,
        base: BaseManifest? = null,
        sessionToken: String? = null,
    ): SyncRun = withContext(Dispatchers.IO) {
        val server = SyncClient.normalizeBase(settings.baseUrl)
        if (server.isEmpty()) {
            return@withContext SyncRun(error = "请先填写同步服务器地址")
        }
        val token = sessionToken?.takeIf { it.isNotBlank() } ?: settings.token.trim()

        // 有资料正在解析时不同步，等解析完成再自动同步（PC 同规则）
        if (hasPendingSources(localKb)) {
            return@withContext SyncRun(error = "有资料正在解析，完成后会自动同步")
        }

        // 上次已对齐到哪个远端仓库（首次为 default）。
        val localVaultId = settings.vaultId.ifBlank { VAULT_ID }
        val local = SyncPayload.fromLibrary(
            localLibrary,
            settings.deviceId,
            localKb,
            vaultId = localVaultId,
        )
        var currentLocal = local
        var revision = 0
        var pushed = false
        var pulled = false

        for (attempt in 0 until MAX_ATTEMPTS) {
            val meta = client.meta(server, token).getOrElse { error ->
                return@withContext SyncRun(error = error.message ?: "同步失败")
            }
            var remote: SyncPayload? = null
            revision = 0
            if (meta.exists) {
                val snapshot = client.data(server, token).getOrElse { error ->
                    return@withContext SyncRun(error = error.message ?: "同步失败")
                }
                remote = snapshot.payload
                revision = snapshot.revision
            }

            // Android 单库固定写成 vault id "default"，而 PC 端每个仓库有自己的随机 id
            // （例如 dmxwop5eju7tk）。先按远端现状决定这次要对齐哪个仓库，再把本地库
            // 改挂到那个 id 上合并 —— 否则两端各写各的 vault，服务器上永远是两个互不
            // 相干的仓库，Android 永远拉不到 PC 的页面（「同步没落地」的真实原因）。
            val targetVault = alignedVaultId(remote)
            // 「换挂」= 上一次用的仓库 id（default）和这次要对齐的不是同一个。
            // 这时旧基线是按 default 记的、从没和远端仓库对齐过，不可信 ——
            // 必须按首次同步合并，否则会把 PC 的页面当成「本地已删除」删掉。
            val moved = targetVault != localVaultId
            currentLocal = alignLocalVault(currentLocal, targetVault)

            val rawMerged = mergePayload(
                currentLocal,
                remote ?: SyncPayload.empty(settings.deviceId),
                // 服务器还没有数据（首次使用 / 被清空）时按首次同步合并，不能拿旧基线判定删除
                if (remote != null && !moved) base else null,
            )
            // 对齐到远端仓库后，远端可能还留着上一版推送的空 "default" 仓库（注册表里也有）。
            // 空壳没有内容，顺手清掉，避免 PC 端多出一个名为「我的笔记」的空仓库。
            val merged = if (targetVault != VAULT_ID) pruneEmptyVault(rawMerged, VAULT_ID) else rawMerged
            if (remote != null && appliedLocally(merged, currentLocal)) pulled = true

            if (remote != null && signatureOf(remote) == signatureOf(merged)) {
                // 内容一致：只更新基线，不推送
                return@withContext SyncRun(
                    merged = merged,
                    revision = revision,
                    pushed = pushed,
                    pulled = pulled,
                    newBase = baseManifestOf(merged),
                    baseServer = server,
                    vaultId = targetVault,
                )
            }

            val posted = client.postData(server, token, revision, merged).getOrElse { error ->
                return@withContext SyncRun(error = error.message ?: "同步失败")
            }
            when (posted) {
                is SyncClient.PostResult.Saved -> {
                    pushed = true
                    return@withContext SyncRun(
                        merged = merged,
                        revision = posted.revision,
                        pushed = pushed,
                        pulled = pulled,
                        newBase = baseManifestOf(merged),
                        baseServer = server,
                        vaultId = targetVault,
                    )
                }
                SyncClient.PostResult.Conflict -> {
                    // 其他设备刚好写入：带着合并结果重新拉取一次，再尝试推送
                    currentLocal = merged
                }
            }
        }

        SyncRun(error = "服务器数据持续变化，请稍后重试")
    }

    /* ---------------------------------------------------------------- 指纹 */

    /** FNV-1a 32bit（与 PC `hashOf` 一致），输出 36 进制。 */
    internal fun hashOf(text: String): String {
        var hash = 2166136261L
        for (codeUnit in text) {
            hash = (hash xor codeUnit.code.toLong()) and 0xFFFFFFFFL
            hash = (hash * 16777619L) and 0xFFFFFFFFL
        }
        return hash.toString(36)
    }

    /** 从页面 frontmatter 里取 updated，用于双方同时修改时判断新旧。 */
    internal fun updatedOf(markdown: String): Long {
        val match = Regex("^updated:\\s*(\\d+)\\s*$", RegexOption.MULTILINE).find(markdown)
        return match?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    }

    /** 基线 manifest：本地与服务器都认可的内容指纹。 */
    internal fun baseManifestOf(payload: SyncPayload): BaseManifest {
        val vaults = LinkedHashMap<String, VaultBase>()
        for ((id, vault) in payload.vaults) {
            val files = LinkedHashMap<String, String>()
            for ((path, content) in vault.files) files[path] = hashOf(content)
            vaults[id] = VaultBase(files = files, folders = vault.folders.toList())
        }
        val kb = JSONObject()
        for (meta in payload.kb.optJSONArray("metas")?.recordsOrEmpty() ?: emptyList()) kb.put(meta.optString("id"), meta.optLong("updatedAt", 0L))
        for (source in payload.kb.optJSONArray("sources")?.recordsOrEmpty() ?: emptyList()) kb.put(source.optString("id"), source.optLong("updatedAt", 0L))
        for (chunk in payload.kb.optJSONArray("chunks")?.recordsOrEmpty() ?: emptyList()) kb.put(chunk.optString("id"), chunk.optString("sourceId"))
        for (message in payload.kb.optJSONArray("messages")?.recordsOrEmpty() ?: emptyList()) kb.put(message.optString("id"), message.optLong("createdAt", 0L))
        return BaseManifest(vaults = vaults, kb = kb)
    }

    /** 判断两份快照内容是否一致；页码 / 仓库当前项这类本地状态不参与比较。 */
    internal fun kbSignatureOf(kb: JSONObject): String = hashOf(
        JSONObject().apply {
            put("metas", recordsSorted(kb, "metas"))
            put("sources", recordsSorted(kb, "sources"))
            put("chunks", recordsSorted(kb, "chunks"))
            put("messages", recordsSorted(kb, "messages"))
        }.toString(),
    )

    internal fun signatureOf(payload: SyncPayload): String {
        val vaults = JSONArray()
        for (id in payload.vaults.keys.sorted()) {
            val vault = payload.vaults.getValue(id)
            val fileEntries = vault.files.entries.sortedBy { it.key }
            val folderList = vault.folders.sorted()
            vaults.put(
                JSONArray().apply {
                    put(id)
                    put(JSONArray().apply {
                        fileEntries.forEach { (path, content) ->
                            put(JSONArray().apply { put(path); put(content) })
                        }
                    })
                    put(JSONArray().apply { folderList.forEach { this.put(it) } })
                },
            )
        }
        return hashOf(
            JSONObject().apply {
                put("registry", JSONArray().apply {
                    payload.registry.vaults.sortedBy { it.id }.forEach {
                        put(JSONArray().apply { put(it.id); put(it.name) })
                    }
                })
                put("vaults", vaults)
                put("kb", kbSignatureOf(payload.kb))
            }.toString(),
        )
    }

    internal fun vaultSignature(vault: VaultData): String = hashOf(
        JSONArray().apply {
            put(JSONArray().apply {
                vault.files.entries.sortedBy { it.key }.forEach { (path, content) ->
                    put(JSONArray().apply { put(path); put(content) })
                }
            })
            put(JSONArray().apply { vault.folders.sorted().forEach { this.put(it) } })
        }.toString(),
    )

    /* ---------------------------------------------------------------- 合并 */

    /** 文件夹三方合并：双方都保留；只有一侧新增时保留；删除过的尊重删除。 */
    internal fun mergeFolders(local: List<String>, remote: List<String>, base: List<String>): List<String> {
        val localSet = local.toSet()
        val remoteSet = remote.toSet()
        val baseSet = base.toSet()
        val result = LinkedHashSet<String>()
        val all = LinkedHashSet<String>()
        all.addAll(localSet); all.addAll(remoteSet); all.addAll(baseSet)
        for (folder in all) {
            val inLocal = folder in localSet
            val inRemote = folder in remoteSet
            val inBase = folder in baseSet
            when {
                inLocal && inRemote -> result.add(folder)
                // 只有一侧存在：不是删除（base 里没有）就是新增，另一方删除过的尊重删除
                inLocal && !inBase -> result.add(folder)
                inRemote && !inBase -> result.add(folder)
            }
        }
        return result.sorted()
    }

    /** 单个仓库的三方合并：文件按内容 hash 判断新旧，双方都改时按 frontmatter updated 判新旧。 */
    internal fun mergeVault(
        local: VaultData?,
        remote: VaultData?,
        base: VaultBase?,
    ): VaultData {
        val left = local ?: VaultData.empty()
        val right = remote ?: VaultData.empty()
        val baseFiles = base?.files ?: emptyMap()
        val files = LinkedHashMap<String, String>()
        val paths = LinkedHashSet<String>()
        paths.addAll(left.files.keys); paths.addAll(right.files.keys); paths.addAll(baseFiles.keys)

        for (path in paths) {
            val localText = left.files[path]
            val remoteText = right.files[path]
            val baseHash = baseFiles[path]
            val localChanged = (localText?.let { hashOf(it) } ?: null) != baseHash
            val remoteChanged = (remoteText?.let { hashOf(it) } ?: null) != baseHash

            val value = when {
                localChanged && remoteChanged -> when {
                    localText == null -> remoteText
                    remoteText == null -> localText
                    localText == remoteText -> localText
                    else -> if (updatedOf(remoteText) > updatedOf(localText)) remoteText else localText
                }
                localChanged -> localText
                remoteChanged -> remoteText
                else -> localText ?: remoteText
            }
            if (value != null) files[path] = value
        }

        val currentPath = files[left.currentPath]?.let { left.currentPath }
            ?: files[right.currentPath]?.let { right.currentPath }
            ?: files.keys.firstOrNull()
            ?: ""

        return VaultData(
            version = 1,
            files = files,
            folders = mergeFolders(left.folders, right.folders, base?.folders ?: emptyList()),
            currentPath = currentPath,
            updatedAt = maxOf(left.updatedAt, right.updatedAt),
        )
    }

    /** 元信息 / 资料的三方合并：本地删除尊重删除（远端没改过时），双方都改按 updatedAt 取新。 */
    internal fun mergeByUpdatedAt(local: JSONArray, remote: JSONArray, base: JSONObject): JSONArray {
        val localMap = recordsById(local)
        val remoteMap = recordsById(remote)
        val ids = LinkedHashSet<String>()
        ids.addAll(localMap.keys); ids.addAll(remoteMap.keys)
        val baseKeys = base.keys()
        while (baseKeys.hasNext()) ids.add(baseKeys.next())
        val result = ArrayList<JSONObject>()
        for (id in ids) {
            val localItem = localMap[id]
            val remoteItem = remoteMap[id]
            val baseUpdated = base.longOrNull(id)
            if (localItem == null && remoteItem == null) continue
            if (localItem == null) {
                // 本地删除：远端没改过就尊重删除，改过则接受远端
                if (remoteItem != null && (baseUpdated == null || remoteItem.optLong("updatedAt", 0L) != baseUpdated)) {
                    result.add(remoteItem)
                }
                continue
            }
            if (remoteItem == null) {
                if (baseUpdated == null || localItem.optLong("updatedAt", 0L) != baseUpdated) result.add(localItem)
                continue
            }
            result.add(if (localItem.optLong("updatedAt", 0L) >= remoteItem.optLong("updatedAt", 0L)) localItem else remoteItem)
        }
        return JSONArray().apply { result.forEach { this.put(it) } }
    }

    /** 会话三方合并：基线里有、远端没有的条目视为本地新增；按 createdAt 取新。 */
    internal fun mergeMessages(local: JSONArray, remote: JSONArray, base: JSONObject): JSONArray {
        val localMap = recordsById(local)
        val remoteMap = recordsById(remote)
        val ids = LinkedHashSet<String>()
        ids.addAll(localMap.keys); ids.addAll(remoteMap.keys)
        val baseKeys = base.keys()
        while (baseKeys.hasNext()) ids.add(baseKeys.next())
        val result = ArrayList<JSONObject>()
        for (id in ids) {
            val localItem = localMap[id]
            val remoteItem = remoteMap[id]
            when {
                localItem != null && remoteItem != null -> {
                    result.add(if (localItem.optLong("createdAt", 0L) >= remoteItem.optLong("createdAt", 0L)) localItem else remoteItem)
                }
                localItem != null -> {
                    // 基线里有、远端没有：远端清空了会话
                    if (base.longOrNull(id) == null) result.add(localItem)
                }
                remoteItem != null -> {
                    if (base.longOrNull(id) == null) result.add(remoteItem)
                }
            }
        }
        result.sortBy { it.optLong("createdAt", 0L) }
        return JSONArray().apply { result.forEach { this.put(it) } }
    }

    /**
     * 片段三方合并：按资料归属分组，本地 / 远端哪份资料更新就用哪份的片段，
     * 缺一侧时用另一侧兜底；按 (sourceId, index) 排序。
     */
    internal fun mergeChunks(
        local: List<JSONObject>,
        remote: List<JSONObject>,
        localSources: List<JSONObject>,
        remoteSources: List<JSONObject>,
        mergedSources: List<JSONObject>,
    ): JSONArray {
        fun group(chunks: List<JSONObject>): Map<String, List<JSONObject>> {
            val map = HashMap<String, ArrayList<JSONObject>>()
            for (chunk in chunks) {
                map.getOrPut(chunk.optString("sourceId")) { ArrayList() }.add(chunk)
            }
            return map
        }
        val localChunks = group(local)
        val remoteChunks = group(remote)
        val localSourceMap = recordsByIdList(localSources)
        val remoteSourceMap = recordsByIdList(remoteSources)

        val result = ArrayList<JSONObject>()
        for (source in mergedSources) {
            val sourceId = source.optString("id")
            val localSource = localSourceMap[sourceId]
            val remoteSource = remoteSourceMap[sourceId]
            val preferLocal = if (localSource != null) {
                remoteSource == null || localSource.optLong("updatedAt", 0L) >= remoteSource.optLong("updatedAt", 0L)
            } else {
                false
            }
            val primary = if (preferLocal) localChunks[sourceId] else remoteChunks[sourceId]
            val fallback = if (preferLocal) remoteChunks[sourceId] else localChunks[sourceId]
            val pieces = primary?.takeIf { it.isNotEmpty() } ?: fallback
            if (!pieces.isNullOrEmpty()) result.addAll(pieces)
        }
        result.sortWith(compareBy<JSONObject> { it.optString("sourceId") }.thenBy { it.optInt("index", 0) })
        return JSONArray().apply { result.forEach { put(it) } }
    }

    /** 仓库索引合并：远端独有的仓库追加；当前项优先本地。 */
    internal fun mergeRegistry(local: Registry, remote: Registry): Registry {
        val localIds = local.vaults.map { it.id }.toSet()
        val vaults = ArrayList<VaultMetaPayload>(local.vaults)
        for (meta in remote.vaults) {
            if (meta.id !in localIds) vaults.add(meta)
        }
        val currentId = if (vaults.any { it.id == local.currentId }) local.currentId else vaults.firstOrNull()?.id ?: remote.currentId
        return Registry(version = 1, currentId = currentId, vaults = vaults)
    }

    /** 整份载荷的三方合并：仓库 + 知识库（元信息 / 资料 / 片段 / 会话）。 */
    internal fun mergePayload(local: SyncPayload, remote: SyncPayload, base: BaseManifest?): SyncPayload {
        val registry = mergeRegistry(local.registry, remote.registry)
        val vaultIds = LinkedHashSet<String>()
        vaultIds.addAll(registry.vaults.map { it.id })
        vaultIds.addAll(local.vaults.keys)
        vaultIds.addAll(remote.vaults.keys)
        val vaults = LinkedHashMap<String, VaultData>()
        for (id in vaultIds) {
            vaults[id] = mergeVault(local.vaults[id], remote.vaults[id], base?.vaults[id])
        }

        val metas = mergeByUpdatedAt(local.kb.optJSONArray("metas") ?: JSONArray(), remote.kb.optJSONArray("metas") ?: JSONArray(), base?.kb?.optJSONObject("metas") ?: JSONObject())
        val kbIds = LinkedHashSet<String>()
        for (meta in metas.recordsOrEmpty()) kbIds.add(meta.optString("id"))
        val sources = mergeByUpdatedAt(
            local.kb.optJSONArray("sources") ?: JSONArray(),
            remote.kb.optJSONArray("sources") ?: JSONArray(),
            base?.kb?.optJSONObject("sources") ?: JSONObject(),
        ).recordsOrEmpty().filter { it.optString("kbId") in kbIds }
        val chunks = mergeChunks(
            (local.kb.optJSONArray("chunks") ?: JSONArray()).recordsOrEmpty(),
            (remote.kb.optJSONArray("chunks") ?: JSONArray()).recordsOrEmpty(),
            (local.kb.optJSONArray("sources") ?: JSONArray()).recordsOrEmpty(),
            (remote.kb.optJSONArray("sources") ?: JSONArray()).recordsOrEmpty(),
            sources,
        )
        val messages = mergeMessages(
            local.kb.optJSONArray("messages") ?: JSONArray(),
            remote.kb.optJSONArray("messages") ?: JSONArray(),
            base?.kb?.optJSONObject("messages") ?: JSONObject(),
        ).recordsOrEmpty().filter { it.optString("kbId") in kbIds }

        return SyncPayload(
            version = 1,
            exportedAt = System.currentTimeMillis(),
            deviceId = local.deviceId,
            registry = registry,
            vaults = vaults,
            kb = JSONObject().apply {
                put("metas", metas)
                put("sources", JSONArray().apply { sources.forEach { this.put(it) } })
                put("chunks", chunks)
                put("messages", JSONArray().apply { messages.forEach { this.put(it) } })
            },
        )
    }

    /** 与 PC `applyPayload` 的改动判定一致：仓库内容或知识库内容任一变化即视为已拉取。 */
    private fun appliedLocally(merged: SyncPayload, local: SyncPayload): Boolean {
        val vaultChanged = merged.vaults.any { (id, vault) ->
            vaultSignature(vault) != vaultSignature(local.vaults[id] ?: VaultData.empty())
        }
        return vaultChanged || kbSignatureOf(local.kb) != kbSignatureOf(merged.kb)
    }

    /* ------------------------------------------------- 单库 ↔ 多仓库 对齐 */

    /**
     * 选择 Android 单库本次同步要对齐的远端仓库 id。
     *
     * 规则（无状态、每次都按远端现状算，换设备/换仓库都能收敛）：
     * 1. 远端没有数据 / 没有仓库 → [VAULT_ID]（默认 "default"）；
     * 2. 远端已有有内容的 "default" 仓库 → [VAULT_ID]（兼容 Android↔Android，
     *    以及 PC 里 id 恰好是 default 的仓库）；
     * 3. 否则：远端仓库都是 PC 生成的随机 id（如 `dmxwop5eju7tk`）。单库 Android
     *    跟随「有内容的仓库」——优先 `registry.currentId`，否则取文件最多者
     *    （并列取 id 字典序最小，保证确定性）。
     *
     * 没有这一步，Android 的 `default` 与 PC 的随机 id 永远合不到一起：
     * 服务器上会出现两个 vault，Android 拉不到 PC 的页面，PC 也看不到 Android 的。
     */
    internal fun alignedVaultId(remote: SyncPayload?): String {
        if (remote == null) return VAULT_ID
        val vaults = remote.vaults
        if (vaults.isEmpty()) return VAULT_ID
        val default = vaults[VAULT_ID]
        if (default != null && default.files.isNotEmpty()) return VAULT_ID
        val withContent = vaults.filterValues { it.files.isNotEmpty() }
        if (withContent.isEmpty()) return VAULT_ID
        val current = remote.registry.currentId
        if (current != VAULT_ID && withContent.containsKey(current)) return current
        return withContent.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, VaultData>> { it.value.files.size }
                    .thenBy { it.key },
            )
            .first()
            .key
    }

    /**
     * 把本地单库从 [VAULT_ID] 改挂到 [targetId]：vault 数据与 registry 元信息一起改名。
     * 已经是目标 id、或本地没有可改挂的库时原样返回（幂等）。
     */
    internal fun alignLocalVault(payload: SyncPayload, targetId: String): SyncPayload {
        if (targetId == VAULT_ID || payload.vaults.containsKey(targetId)) return payload
        val source = payload.vaults[VAULT_ID] ?: return payload
        val nextVaults = LinkedHashMap<String, VaultData>()
        for ((id, vault) in payload.vaults) {
            if (id == VAULT_ID) nextVaults[targetId] = vault else nextVaults[id] = vault
        }
        val nextMetas = payload.registry.vaults.map { meta ->
            if (meta.id == VAULT_ID) meta.copy(id = targetId) else meta
        }
        return payload.copy(
            registry = payload.registry.copy(currentId = targetId, vaults = nextMetas),
            vaults = nextVaults,
        )
    }

    /**
     * 去掉一个空壳仓库（没有文件也没有文件夹）及其注册表条目。
     * 只用于清理对齐后残留的空 "default"：有内容的仓库一律不动。
     */
    internal fun pruneEmptyVault(payload: SyncPayload, vaultId: String): SyncPayload {
        val vault = payload.vaults[vaultId] ?: return payload
        if (vault.files.isNotEmpty() || vault.folders.isNotEmpty()) return payload
        val nextVaults = LinkedHashMap(payload.vaults)
        nextVaults.remove(vaultId)
        val nextMetas = payload.registry.vaults.filter { it.id != vaultId }
        val currentId = if (payload.registry.currentId == vaultId) {
            nextMetas.firstOrNull()?.id ?: ""
        } else {
            payload.registry.currentId
        }
        return payload.copy(
            registry = payload.registry.copy(currentId = currentId, vaults = nextMetas),
            vaults = nextVaults,
        )
    }

    private fun hasPendingSources(kb: JSONObject): Boolean =
        (kb.optJSONArray("sources")?.recordsOrEmpty() ?: emptyList()).any {
            val status = it.optString("status")
            status == "queued" || status == "parsing"
        }

    private fun recordsById(array: JSONArray): Map<String, JSONObject> = recordsByIdList(array.recordsOrEmpty())

    private fun recordsByIdList(items: List<JSONObject>): Map<String, JSONObject> {
        val map = HashMap<String, JSONObject>()
        for (record in items) {
            val id = record.optString("id")
            if (id.isNotEmpty()) map[id] = record
        }
        return map
    }

    private fun recordsSorted(kb: JSONObject, key: String): JSONArray {
        val records = (kb.optJSONArray(key) ?: JSONArray()).recordsOrEmpty().sortedBy { it.optString("id") }
        return JSONArray().apply { records.forEach { this.put(it) } }
    }

    private fun JSONObject.longOrNull(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return try {
            getLong(key)
        } catch (error: Exception) {
            null
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 2
    }
}

/** JSON 数组里所有对象记录（坏记录返回 null 被过滤掉）。 */
internal fun JSONArray.recordsOrEmpty(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
