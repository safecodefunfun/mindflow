package com.mindflow.app.sync

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 三方合并单元测试：与 PC src/lib/sync.ts 的 merge* 逐条对齐——
 * 增删改、双方冲突、删除尊重、frontmatter updated 判新旧、
 * FNV-1a hash、签名比较、基线 manifest。
 */
class SyncEngineMergeTest {

    private val engine = SyncEngine()

    /* ---------------------------------------------------------------- hash */

    @Test
    fun `hashOf matches PC FNV-1a base36 vectors`() {
        assertEquals("m3bicr", engine.hashOf("hello"))
        assertEquals("ztntfp", engine.hashOf(""))
        assertEquals("81kwt0", engine.hashOf("你好世界"))
        assertEquals("bjwh6e", engine.hashOf("多行<br>标题"))
        assertEquals("ik3mnb", engine.hashOf("a\tb"))
    }

    @Test
    fun `hashOf is case sensitive and stable`() {
        assertEquals(engine.hashOf("Abc"), engine.hashOf("Abc"))
        assertFalse(engine.hashOf("Abc") == engine.hashOf("abc"))
    }

    @Test
    fun `updatedOf reads frontmatter updated`() {
        assertEquals(100L, engine.updatedOf("---\nid: p\nupdated: 100\n---\n# t"))
        assertEquals(0L, engine.updatedOf("# no frontmatter\n"))
        assertEquals(0L, engine.updatedOf("---\nid: p\nupdated: not-a-number\n---\n# t"))
        assertEquals(200L, engine.updatedOf("---\nupdated_at: 100\nupdated: 200\n---\n# t"))
    }

    /* ---------------------------------------------------------------- folders */

    @Test
    fun `mergeFolders adds from either side and respects deletion`() {
        val local = listOf("产品", "笔记")
        val remote = listOf("产品", "归档")
        val base = listOf("产品", "笔记")

        // 「归档」是远端新增（不在 base）→ 保留；「笔记」本地保留、远端删除 → 尊重删除
        assertEquals(listOf("产品", "归档"), engine.mergeFolders(local, remote, base))
        // 「归档」本地保留、远端未动 → 保留；「笔记」两侧修改 → 保留
        assertEquals(listOf("产品", "归档"), engine.mergeFolders(remote, local, base))
        // 双方都新增（无 base）→ 都保留
        assertEquals(listOf("a", "b"), engine.mergeFolders(listOf("a"), listOf("b"), emptyList()))
        // 都没有 → 空
        assertEquals(emptyList<String>(), engine.mergeFolders(emptyList(), emptyList(), listOf("x")))
    }

    /* ---------------------------------------------------------------- vault */

    @Test
    fun `mergeVault takes local edit when only local changed`() {
        val local = VaultData(files = mapOf("a.md" to "local"), folders = listOf("d"))
        val remote = VaultData(files = mapOf("a.md" to "base"), folders = listOf("d"))
        val base = VaultBase(files = mapOf("a.md" to engine.hashOf("base")), folders = listOf("d"))

        val merged = engine.mergeVault(local, remote, base)
        assertEquals("local", merged.files["a.md"])
        assertEquals(listOf("d"), merged.folders)
    }

    @Test
    fun `mergeVault takes remote edit when only remote changed`() {
        val local = VaultData(files = mapOf("a.md" to "base"))
        val remote = VaultData(files = mapOf("a.md" to "remote"))
        val base = VaultBase(files = mapOf("a.md" to engine.hashOf("base")))

        assertEquals("remote", engine.mergeVault(local, remote, base).files["a.md"])
    }

    @Test
    fun `mergeVault conflict resolves by frontmatter updated`() {
        val older = """
            ---
            id: p
            view: map
            updated: 100
            ---
            # 旧
        """.trimIndent()
        val newer = """
            ---
            id: p
            view: map
            updated: 200
            ---
            # 新
        """.trimIndent()

        val base = VaultBase(files = mapOf("a.md" to engine.hashOf(older)))
        val merged = engine.mergeVault(
            local = VaultData(files = mapOf("a.md" to older)),
            remote = VaultData(files = mapOf("a.md" to newer)),
            base = base,
        )
        assertEquals("更新时间更晚的一侧胜出", newer, merged.files["a.md"])

        val mergedReversed = engine.mergeVault(
            local = VaultData(files = mapOf("a.md" to newer)),
            remote = VaultData(files = mapOf("a.md" to older)),
            base = base,
        )
        assertEquals(newer, mergedReversed.files["a.md"])
    }

    @Test
    fun `mergeVault keeps deletion when one side deletes and other edits`() {
        // 双方都改过：删除一方、修改另一方时保留修改（PC 同规则：value = 修改方内容）
        val base = VaultBase(files = mapOf("a.md" to engine.hashOf("base")))
        val localDeleted = engine.mergeVault(
            local = VaultData(files = mapOf("b.md" to "local only")),
            remote = VaultData(files = mapOf("a.md" to "remote edit")),
            base = base,
        )
        assertEquals("remote edit", localDeleted.files["a.md"])
        assertEquals("local only", localDeleted.files["b.md"])

        val remoteDeleted = engine.mergeVault(
            local = VaultData(files = mapOf("a.md" to "local edit")),
            remote = VaultData(files = mapOf("b.md" to "remote only")),
            base = base,
        )
        assertEquals("local edit", remoteDeleted.files["a.md"])
        assertEquals("remote only", remoteDeleted.files["b.md"])
    }

    @Test
    fun `mergeVault keeps identical concurrent edits`() {
        val base = VaultBase(files = mapOf("a.md" to engine.hashOf("base")))
        val merged = engine.mergeVault(
            local = VaultData(files = mapOf("a.md" to "same")),
            remote = VaultData(files = mapOf("a.md" to "same")),
            base = base,
        )
        assertEquals("same", merged.files["a.md"])
    }

    @Test
    fun `mergeVault currentPath prefers local then remote then first file`() {
        // PC：left.currentPath 文件还在就用它；否则 right.currentPath 文件还在就用它；最后取第一个文件
        val local = VaultData(files = mapOf("a.md" to "x"), currentPath = "gone.md")
        val remote = VaultData(files = mapOf("b.md" to "y"), currentPath = "b.md")
        val base = VaultBase()
        val merged = engine.mergeVault(local, remote, base)
        assertEquals("b.md", merged.currentPath)

        val remoteOnly = engine.mergeVault(
            local = VaultData(files = mapOf("a.md" to "x"), currentPath = "gone.md"),
            remote = VaultData(files = mapOf(), currentPath = "gone.md"),
            base = base,
        )
        assertEquals("a.md", remoteOnly.currentPath)

        val empty = engine.mergeVault(VaultData(), VaultData(), base)
        assertEquals("", empty.currentPath)
    }

    /* ---------------------------------------------------------------- KB */

    @Test
    fun `mergeByUpdatedAt takes newer and respects local deletion`() {
        val local = sourceArray(listOf(source("s1", updatedAt = 100)))
        val remote = sourceArray(listOf(source("s1", updatedAt = 200)))
        val base = JSONObject().put("s1", 100L)

        val merged = engine.mergeByUpdatedAt(local, remote, base)
        assertEquals(200L, merged.getJSONObject(0).getLong("updatedAt"))

        // 本地删除、远端没改过（仍为基线值）→ 尊重删除
        val localEmpty = sourceArray(emptyList())
        val respected = engine.mergeByUpdatedAt(localEmpty, sourceArray(listOf(source("s1", updatedAt = 100))), base)
        assertEquals(0, respected.length())

        // 本地删除但远端改过 → 接受远端
        val remoteChanged = sourceArray(listOf(source("s1", updatedAt = 300)))
        val restored = engine.mergeByUpdatedAt(localEmpty, remoteChanged, base)
        assertEquals(300L, restored.getJSONObject(0).getLong("updatedAt"))

        // 远端新增 → 接受
        val added = engine.mergeByUpdatedAt(local, sourceArray(listOf(source("s1", updatedAt = 100), source("s2", updatedAt = 50))), base)
        assertEquals(2, added.length())
    }

    @Test
    fun `mergeMessages takes newer createdAt and respects remote clearing`() {
        val local = messageArray(listOf(message("m1", createdAt = 100)))
        val remote = messageArray(listOf(message("m1", createdAt = 200)))
        val base = JSONObject().put("m1", 100L)

        assertEquals(200L, engine.mergeMessages(local, remote, base).getJSONObject(0).getLong("createdAt"))

        // 基线里有、远端没有（远端清空会话）→ 尊重删除
        val remoteEmpty = messageArray(emptyList())
        val cleared = engine.mergeMessages(remoteEmpty, local, base)
        assertEquals(0, cleared.length())

        // 基线里没有 → 双方各自的新增都保留
        val fresh = engine.mergeMessages(messageArray(listOf(message("m2", createdAt = 5))), remoteEmpty, JSONObject())
        assertEquals(1, fresh.length())
        assertEquals("m2", fresh.getJSONObject(0).getString("id"))
    }

    @Test
    fun `mergeChunks picks chunks from the newer source side`() {
        val localSources = sourceArray(listOf(source("s1", updatedAt = 100)))
        val remoteSources = sourceArray(listOf(source("s1", updatedAt = 200)))
        val localChunks = chunkArray(listOf(chunk("c1", "s1", 0, "local chunk")))
        val remoteChunks = chunkArray(listOf(chunk("c2", "s1", 0, "remote chunk")))
        val mergedSources = sourceArray(listOf(source("s1", updatedAt = 200)))

        val merged = engine.mergeChunks(
            localChunks.recordsOrEmpty(), remoteChunks.recordsOrEmpty(),
            localSources.recordsOrEmpty(), remoteSources.recordsOrEmpty(),
            mergedSources.recordsOrEmpty(),
        )
        assertEquals(1, merged.length())
        assertEquals("remote chunk", merged.getJSONObject(0).getString("text"))

        // 本地更新时用本地片段
        val localWins = engine.mergeChunks(
            localChunks.recordsOrEmpty(), remoteChunks.recordsOrEmpty(),
            sourceArray(listOf(source("s1", updatedAt = 300))).recordsOrEmpty(),
            remoteSources.recordsOrEmpty(),
            sourceArray(listOf(source("s1", updatedAt = 300))).recordsOrEmpty(),
        )
        assertEquals("local chunk", localWins.getJSONObject(0).getString("text"))

        // 资料只有一侧有时用另一侧兜底
        val fallback = engine.mergeChunks(
            localChunks.recordsOrEmpty(), chunkArray(emptyList()).recordsOrEmpty(),
            localSources.recordsOrEmpty(), remoteSources.recordsOrEmpty(),
            sourceArray(listOf(source("s1", updatedAt = 100))).recordsOrEmpty(),
        )
        assertEquals("local chunk", fallback.getJSONObject(0).getString("text"))
    }

    @Test
    fun `mergeRegistry appends remote vaults and keeps local current`() {
        val local = Registry(currentId = "default", vaults = listOf(VaultMetaPayload("default", "我的笔记", 1L)))
        val remote = Registry(
            currentId = "other",
            vaults = listOf(VaultMetaPayload("default", "我的笔记", 1L), VaultMetaPayload("other", "远端仓库", 2L)),
        )
        val merged = engine.mergeRegistry(local, remote)
        assertEquals("default", merged.currentId)
        assertEquals(setOf("default", "other"), merged.vaults.map { it.id }.toSet())
    }

    @Test
    fun `mergePayload merges vaults and kb together`() {
        val localVault = VaultData(files = mapOf("a.md" to """
            ---
            id: p
            view: map
            updated: 100
            ---
            # 旧
        """.trimIndent()))
        val remoteVault = VaultData(files = mapOf("a.md" to """
            ---
            id: p
            view: map
            updated: 200
            ---
            # 新
        """.trimIndent()))

        val local = SyncPayload(
            version = 1,
            exportedAt = 1L,
            deviceId = "dev-1",
            registry = Registry(currentId = VAULT_ID, vaults = listOf(VaultMetaPayload(VAULT_ID, "我的笔记", 1L))),
            vaults = mapOf(VAULT_ID to localVault),
            kb = JSONObject().apply {
                put("metas", metaArray(listOf(meta("kb-1", updatedAt = 100))))
                put("sources", sourceArray(listOf(source("s1", kbId = "kb-1", updatedAt = 100))))
                put("chunks", chunkArray(listOf(chunk("c1", "s1", 0, "片段"))))
                put("messages", messageArray(listOf(message("m1", kbId = "kb-1", createdAt = 100))))
            },
        )
        val remote = local.copy(
            deviceId = "dev-2",
            registry = Registry(currentId = VAULT_ID, vaults = listOf(VaultMetaPayload(VAULT_ID, "我的笔记", 1L))),
            vaults = mapOf(VAULT_ID to remoteVault),
            kb = JSONObject().apply {
                put("metas", metaArray(listOf(meta("kb-1", updatedAt = 200))))
                put("sources", sourceArray(listOf(source("s1", kbId = "kb-1", updatedAt = 100))))
                put("chunks", chunkArray(emptyList()))
                put("messages", messageArray(emptyList()))
            },
        )
        val base = BaseManifest(
            vaults = mapOf(VAULT_ID to VaultBase(files = mapOf("a.md" to engine.hashOf(localVault.files["a.md"]!!)), folders = emptyList())),
            kb = JSONObject().apply {
                put("metas", JSONObject().put("kb-1", 100L))
                put("sources", JSONObject().put("s1", 100L))
                put("chunks", JSONObject().put("c1", "s1"))
                put("messages", JSONObject().put("m1", 100L))
            },
        )

        val merged = engine.mergePayload(local, remote, base)
        // 仓库：frontmatter updated 200 胜出
        assertEquals("# 新", merged.vaults.getValue(VAULT_ID).files["a.md"]!!.lines().last())
        // KB：metas 取新；sources 远端未改 → 尊重本地；chunks 远端为空 → 本地兜底；
        // messages 基线里有、远端清空 → 尊重删除（PC mergeMessages 同规则）
        assertEquals(200L, merged.kb.getJSONArray("metas").getJSONObject(0).getLong("updatedAt"))
        assertEquals("片段", merged.kb.getJSONArray("chunks").getJSONObject(0).getString("text"))
        assertEquals(0, merged.kb.getJSONArray("messages").length())
        // deviceId 保持本地
        assertEquals("dev-1", merged.deviceId)
        // 合并结果重新生成的基线：metas 指纹取合并后的 updatedAt
        assertEquals(200L, engine.baseManifestOf(merged).kb.getLong("kb-1"))
    }

    @Test
    fun `signatures detect content changes but ignore local state`() {
        val payload = SyncPayload.empty("dev-1")
        assertEquals(engine.signatureOf(payload), engine.signatureOf(payload.copy()))

        val other = payload.copy(
            vaults = mapOf(VAULT_ID to VaultData(files = mapOf("a.md" to "x"), currentPath = "a.md", updatedAt = 999)),
        )
        assertFalse("updatedAt / currentPath 是本地状态，不参与比较", engine.signatureOf(payload) == engine.signatureOf(other))

        val changed = payload.copy(vaults = mapOf(VAULT_ID to VaultData(files = mapOf("a.md" to "x"))))
        assertFalse(engine.signatureOf(payload) == engine.signatureOf(changed))
    }

    /* ---------------------------------------------------------------- builders */

    private fun meta(id: String, updatedAt: Long, name: String = "知识库") = JSONObject().apply {
        put("id", id); put("name", name); put("description", ""); put("createdAt", updatedAt)
        put("updatedAt", updatedAt); put("sourceCount", 0)
    }

    private fun metaArray(items: List<JSONObject>) = JSONArray().apply { items.forEach { put(it) } }

    private fun source(id: String, kbId: String = "kb-1", updatedAt: Long, title: String = "资料") = JSONObject().apply {
        put("id", id); put("kbId", kbId); put("title", title); put("kind", "text"); put("source", title)
        put("tags", JSONArray()); put("createdAt", updatedAt); put("updatedAt", updatedAt)
        put("status", "done"); put("text", "正文")
    }

    private fun sourceArray(items: List<JSONObject>) = JSONArray().apply { items.forEach { put(it) } }

    private fun chunk(id: String, sourceId: String, index: Int, text: String) = JSONObject().apply {
        put("id", id); put("kbId", "kb-1"); put("sourceId", sourceId); put("index", index); put("text", text)
    }

    private fun chunkArray(items: List<JSONObject>) = JSONArray().apply { items.forEach { put(it) } }

    private fun message(id: String, kbId: String = "kb-1", createdAt: Long) = JSONObject().apply {
        put("id", id); put("kbId", kbId); put("role", "user"); put("content", "你好"); put("createdAt", createdAt)
    }

    private fun messageArray(items: List<JSONObject>) = JSONArray().apply { items.forEach { put(it) } }
}
