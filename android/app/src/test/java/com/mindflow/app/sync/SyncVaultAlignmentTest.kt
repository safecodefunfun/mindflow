package com.mindflow.app.sync

import com.mindflow.core.model.Block
import com.mindflow.core.model.Library
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Android 单库 ↔ PC 多仓库 的 vault id 对齐。
 *
 * 背景（真实的「同步没落地」）：PC 端每个仓库有自己的随机 id（例如
 * `dmxwop5eju7tk`，Computer_Science），而 Android 端只有一个库、id 固定写成
 * `"default"`。两端各写各的 vault → 服务器上出现两个互不相干的仓库，
 * Android 永远拉不到 PC 的 6 个页面，PC 也看不到 Android 的页面。
 *
 * 这里锁住三件事：
 * 1. `alignedVaultId`：远端只有有内容的随机 id 仓库时，跟随过去；
 * 2. `alignLocalVault`：把本地单库与 registry 一起改挂到目标 id；
 * 3. 整条 sync 流程：首次对齐后把默认空壳清掉，第二次同步幂等不再推送。
 */
class SyncVaultAlignmentTest {

    private val engine = SyncEngine()

    /* ------------------------------------------------------------ 载荷工具 */

    private fun kbJson(): JSONObject = JSONObject().apply {
        put("metas", JSONArray())
        put("sources", JSONArray())
        put("chunks", JSONArray())
        put("messages", JSONArray())
    }

    private fun settings() = SyncSettings(
        baseUrl = "http://sync.example.com/sync-api",
        token = "",
        auto = true,
        deviceId = "dev-android-test",
    )

    private fun meta(id: String, name: String = id, createdAt: Long = 1L) =
        VaultMetaPayload(id = id, name = name, createdAt = createdAt)

    private fun payload(
        vaults: Map<String, VaultData>,
        registryVaults: List<VaultMetaPayload>,
        currentId: String,
        deviceId: String = "dev-pc",
    ): SyncPayload = SyncPayload(
        version = 1,
        exportedAt = 1L,
        deviceId = deviceId,
        registry = Registry(version = 1, currentId = currentId, vaults = registryVaults),
        vaults = vaults,
        kb = kbJson(),
    )

    private fun vault(vararg titles: String): VaultData = VaultData(
        files = titles.associateWith { title ->
            "---\nid: p-$title\nview: document\nupdated: 100\n---\n\n# $title\n\n正文"
        },
    )

    private fun library(vararg titles: String): Library = Library(
        docs = titles.map { title ->
            Page(
                id = "p-$title",
                title = title,
                view = PageView.Document,
                root = Block(id = "p-$title", text = title, body = "正文"),
                updatedAt = 100L,
            )
        },
        currentDocId = titles.firstOrNull()?.let { "p-$it" } ?: "",
    )

    /* ------------------------------------------------- alignedVaultId 规则 */

    @Test
    fun `no remote data falls back to default vault`() {
        assertEquals(VAULT_ID, engine.alignedVaultId(null))
        assertEquals(VAULT_ID, engine.alignedVaultId(payload(emptyMap(), emptyList(), "")))
    }

    @Test
    fun `remote default vault with content stays default`() {
        val remote = payload(
            vaults = mapOf(VAULT_ID to vault("首页")),
            registryVaults = listOf(meta(VAULT_ID)),
            currentId = VAULT_ID,
        )
        assertEquals("default", engine.alignedVaultId(remote))
    }

    @Test
    fun `follows the pc vault when remote default is only an empty shell`() {
        // 真实故障现场：上一版 Android 推过一个空的 default 仓库，
        // PC 的 6 个页面在随机 id 仓库里（registry.currentId 还是 default）。
        val remote = payload(
            vaults = mapOf(
                VAULT_ID to VaultData.empty(),
                "dmxwop5eju7tk" to vault("开始记录", "Java", "词法分析"),
            ),
            registryVaults = listOf(meta(VAULT_ID, "我的笔记"), meta("dmxwop5eju7tk", "Computer_Science")),
            currentId = VAULT_ID,
        )
        assertEquals("dmxwop5eju7tk", engine.alignedVaultId(remote))
    }

    @Test
    fun `prefers registry currentId when it points at a vault with content`() {
        val remote = payload(
            vaults = mapOf(
                "a-vault" to vault("甲"),
                "b-vault" to vault("乙", "丙"),
            ),
            registryVaults = listOf(meta("a-vault"), meta("b-vault")),
            currentId = "a-vault",
        )
        assertEquals("a-vault", engine.alignedVaultId(remote))
    }

    @Test
    fun `picks the vault with most files when currentId has no content`() {
        val remote = payload(
            vaults = mapOf(
                "a-vault" to vault("甲"),
                "b-vault" to vault("乙", "丙"),
                VAULT_ID to VaultData.empty(),
            ),
            registryVaults = listOf(meta(VAULT_ID), meta("a-vault"), meta("b-vault")),
            currentId = VAULT_ID,
        )
        assertEquals("b-vault", engine.alignedVaultId(remote))
    }

    @Test
    fun `all-empty remote vaults fall back to default`() {
        val remote = payload(
            vaults = mapOf("a-vault" to VaultData.empty()),
            registryVaults = listOf(meta("a-vault")),
            currentId = "a-vault",
        )
        assertEquals(VAULT_ID, engine.alignedVaultId(remote))
    }

    /* ------------------------------------------------- alignLocalVault */

    @Test
    fun `alignLocalVault renames the local vault and registry`() {
        val local = payload(
            vaults = mapOf(VAULT_ID to vault("我的页面")),
            registryVaults = listOf(meta(VAULT_ID, "我的笔记", 9L)),
            currentId = VAULT_ID,
            deviceId = "dev-android-test",
        )
        val aligned = engine.alignLocalVault(local, "dmxwop5eju7tk")

        assertFalse("不应再保留 default 仓库", aligned.vaults.containsKey(VAULT_ID))
        assertTrue("应改挂到目标仓库", aligned.vaults.containsKey("dmxwop5eju7tk"))
        assertEquals(
            local.vaults.getValue(VAULT_ID).files,
            aligned.vaults.getValue("dmxwop5eju7tk").files,
        )
        assertEquals("dmxwop5eju7tk", aligned.registry.currentId)
        assertEquals(listOf("dmxwop5eju7tk"), aligned.registry.vaults.map { it.id })
        assertEquals("我的笔记", aligned.registry.vaults.first().name)
    }

    @Test
    fun `alignLocalVault is a no-op when the target already exists or target is default`() {
        val local = payload(
            vaults = mapOf(VAULT_ID to vault("我的页面")),
            registryVaults = listOf(meta(VAULT_ID)),
            currentId = VAULT_ID,
        )
        assertEquals(local, engine.alignLocalVault(local, VAULT_ID))

        val both = payload(
            vaults = mapOf(VAULT_ID to vault("A"), "other" to vault("B")),
            registryVaults = listOf(meta(VAULT_ID), meta("other")),
            currentId = VAULT_ID,
        )
        // 目标仓库已存在（例如 409 重试时 currentLocal 已是合并结果）→ 原样返回，不能覆盖它
        assertEquals(both, engine.alignLocalVault(both, "other"))
    }

    /* ------------------------------------------------- pruneEmptyVault */

    @Test
    fun `pruneEmptyVault removes empty default shell and its registry entry`() {
        val merged = payload(
            vaults = mapOf(
                VAULT_ID to VaultData.empty(),
                "dmxwop5eju7tk" to vault("开始记录"),
            ),
            registryVaults = listOf(meta(VAULT_ID, "我的笔记"), meta("dmxwop5eju7tk", "Computer_Science")),
            currentId = "dmxwop5eju7tk",
        )
        val pruned = engine.pruneEmptyVault(merged, VAULT_ID)

        assertFalse(pruned.vaults.containsKey(VAULT_ID))
        assertTrue(pruned.vaults.containsKey("dmxwop5eju7tk"))
        assertEquals(listOf("dmxwop5eju7tk"), pruned.registry.vaults.map { it.id })
        assertEquals("dmxwop5eju7tk", pruned.registry.currentId)
    }

    @Test
    fun `pruneEmptyVault keeps a vault that still has content`() {
        val merged = payload(
            vaults = mapOf(VAULT_ID to vault("有内容")),
            registryVaults = listOf(meta(VAULT_ID)),
            currentId = VAULT_ID,
        )
        assertEquals(merged, engine.pruneEmptyVault(merged, VAULT_ID))
    }

    /* ------------------------------------------------- 整条 sync 流程 */

    private class StatefulTransport(
        var remote: SyncPayload?,
        var revision: Int,
    ) : SyncTransport {
        val posted: MutableList<SyncPayload> = mutableListOf()

        override suspend fun meta(baseUrl: String, token: String?): Result<SyncClient.SyncMeta> =
            Result.success(SyncClient.SyncMeta(exists = remote != null, revision = revision, updatedAt = 0L))

        override suspend fun data(baseUrl: String, token: String?): Result<SyncClient.RemoteSnapshot> =
            Result.success(SyncClient.RemoteSnapshot(revision = revision, payload = remote!!))

        override suspend fun postData(
            baseUrl: String,
            token: String?,
            baseRevision: Int,
            payload: SyncPayload,
        ): Result<SyncClient.PostResult> {
            posted += payload
            remote = payload
            revision += 1
            return Result.success(SyncClient.PostResult.Saved(revision))
        }
    }

    @Test
    fun `sync adopts the pc vault and pulls its pages`() = runBlocking {
        // 远端仓库必须由 VaultCodec 正常序列化（与 PC/Android 真实载荷一致），
        // 手写 markdown 过不了 parse→serialize 的字节等价，会让「二次同步幂等」假性失败。
        val pcVault = VaultCodec.serialize(library("开始记录", "Java", "词法分析"))
        val transport = StatefulTransport(
            remote = payload(
                vaults = mapOf(
                    VAULT_ID to VaultData.empty(),
                    "dmxwop5eju7tk" to pcVault,
                ),
                registryVaults = listOf(meta(VAULT_ID, "我的笔记"), meta("dmxwop5eju7tk", "Computer_Science")),
                currentId = VAULT_ID,
            ),
            revision = 2,
        )
        val engine = SyncEngine(client = transport)

        // Android 端：全新的空库 + 第一次同步
        val run = engine.sync(settings(), library(), kbJson(), base = null)

        assertNull("不应报错：${run.error}", run.error)
        assertEquals("应对齐到 PC 的仓库 id", "dmxwop5eju7tk", run.vaultId)
        assertNotNull(run.merged)
        val merged = run.merged!!
        assertTrue("应拿到 PC 的 3 个页面", merged.vaults.getValue("dmxwop5eju7tk").files.size == 3)
        assertFalse("空壳 default 应被清掉", merged.vaults.containsKey(VAULT_ID))
        assertTrue("第一次对齐应拉取到内容", run.pulled)
        assertTrue("应对齐后的载荷做一次推送（清理服务器上的空壳）", run.pushed)
        assertEquals(
            "推上去的载荷里不应再有 default 仓库",
            setOf("dmxwop5eju7tk"),
            transport.posted.last().vaults.keys,
        )

        // 模拟 ViewModel：把 merged.vaults[run.vaultId] 解析回本地库
        val pulledLibrary = VaultCodec.parse(merged.vaults.getValue("dmxwop5eju7tk"))
        assertEquals("Android 本地应出现 PC 的 3 页", 3, pulledLibrary.docs.size)
        assertTrue(pulledLibrary.docs.any { it.title == "Java" })

        // 第二次同步：本地已是拉取后的库 + 新基线 + 已记住对齐的仓库 id
        // （真实链路里 ViewModel 会把 run.vaultId 写回 SyncSettings.vaultId）
        val second = engine.sync(
            settings().copy(vaultId = run.vaultId),
            pulledLibrary,
            kbJson(),
            base = run.newBase,
        )
        assertNull("二次同步不应报错：${second.error}", second.error)
        assertEquals("dmxwop5eju7tk", second.vaultId)
        assertFalse("内容一致不应再推送", second.pushed)
        assertFalse("内容一致不应再拉取", second.pulled)
        assertEquals("服务器只应收到第一次的 1 次推送", 1, transport.posted.size)
        assertEquals("服务器上的仓库应稳定为 PC 的 id", setOf("dmxwop5eju7tk"), transport.remote!!.vaults.keys)
    }

    @Test
    fun `stale base from the buggy default mapping must not delete pc pages`() = runBlocking {
        // 上一版把「PC 仓库的指纹」写进了 Android 的基线，但本地库其实是空的（只应用了
        // 空的 default 仓库）。修复后的第一次同步是「换挂」：旧基线不可信，必须按首次
        // 合并（union），不能把 PC 的页面当成「本地已删除」。
        val pcVault = VaultCodec.serialize(library("甲", "乙"))
        val remotePayload = payload(
            vaults = mapOf(VAULT_ID to VaultData.empty(), "pc-vault" to pcVault),
            registryVaults = listOf(meta(VAULT_ID), meta("pc-vault")),
            currentId = VAULT_ID,
        )
        val transport = StatefulTransport(remote = remotePayload, revision = 5)
        val engine = SyncEngine(client = transport)
        // 旧基线：内容指纹就是远端 PC 仓库的指纹（坏状态）
        val staleBase = engine.baseManifestOf(remotePayload)

        val run = engine.sync(settings(), library(), kbJson(), base = staleBase)

        assertNull("不应报错：${run.error}", run.error)
        assertEquals("pc-vault", run.vaultId)
        val files = run.merged!!.vaults.getValue("pc-vault").files
        assertEquals("PC 的两页必须原样保留，不能被当成本地删除", 2, files.size)
        assertTrue("应拉取到 PC 的页面", run.pulled)
    }

    @Test
    fun `sync keeps android local pages when adopting the pc vault`() = runBlocking {
        val transport = StatefulTransport(
            remote = payload(
                vaults = mapOf("dmxwop5eju7tk" to vault("PC 页面")),
                registryVaults = listOf(meta("dmxwop5eju7tk", "Computer_Science")),
                currentId = "dmxwop5eju7tk",
            ),
            revision = 3,
        )
        val engine = SyncEngine(client = transport)

        // Android 本地已有自己的页面
        val local = library("手机页面")
        val run = engine.sync(settings(), local, kbJson(), base = null)

        assertNull("不应报错：${run.error}", run.error)
        assertEquals("dmxwop5eju7tk", run.vaultId)
        val files = run.merged!!.vaults.getValue("dmxwop5eju7tk").files
        assertTrue("PC 的页面要保留", files.keys.any { it.contains("PC 页面") })
        assertTrue("Android 本地的页面也不能丢", files.keys.any { it.contains("手机页面") })
        assertEquals("两页应在同一个仓库里合并", 2, files.size)
        assertTrue("有本地新增内容 → 应推送", run.pushed)
    }
}
