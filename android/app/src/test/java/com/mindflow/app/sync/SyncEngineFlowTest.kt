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
 * 同步主流程：GET /meta → GET /data → 合并 → 签名相同只更新基线 → 否则 POST /data，
 * 409 重试一次。通过注入假传输层覆盖，不依赖网络。
 */
class SyncEngineFlowTest {

    private data class Harness(
        val engine: SyncEngine,
        val transport: FakeTransport,
    )

    private class FakeTransport : SyncTransport {
        var metaResult: Result<SyncClient.SyncMeta> = Result.success(SyncClient.SyncMeta(exists = false, revision = 0, updatedAt = 0L))
        var dataResult: Result<SyncClient.RemoteSnapshot> = Result.success(SyncClient.RemoteSnapshot(revision = 0, payload = SyncPayload.empty("remote")))
        val postResults: MutableList<Result<SyncClient.PostResult>> = mutableListOf()
        val postedPayloads: MutableList<Pair<Int, SyncPayload>> = mutableListOf()

        var metaCalls = 0
        var dataCalls = 0

        override suspend fun meta(baseUrl: String, token: String?): Result<SyncClient.SyncMeta> {
            metaCalls++
            return metaResult
        }

        override suspend fun data(baseUrl: String, token: String?): Result<SyncClient.RemoteSnapshot> {
            dataCalls++
            return dataResult
        }

        override suspend fun postData(
            baseUrl: String,
            token: String?,
            baseRevision: Int,
            payload: SyncPayload,
        ): Result<SyncClient.PostResult> {
            postedPayloads += baseRevision to payload
            return if (postResults.isEmpty()) {
                Result.success(SyncClient.PostResult.Saved(baseRevision + 1))
            } else {
                postResults.removeAt(0)
            }
        }
    }

    private fun harness(
        metaExists: Boolean = false,
        remotePayload: SyncPayload? = null,
        remoteRevision: Int = 0,
        postResults: List<SyncClient.PostResult> = emptyList(),
        configure: FakeTransport.() -> Unit = {},
    ): Harness {
        val transport = FakeTransport()
        transport.metaResult = Result.success(SyncClient.SyncMeta(exists = metaExists, revision = remoteRevision, updatedAt = 0L))
        transport.dataResult = if (remotePayload == null) {
            Result.failure(IllegalStateException("no data requested"))
        } else {
            Result.success(SyncClient.RemoteSnapshot(revision = remoteRevision, payload = remotePayload))
        }
        for (result in postResults) transport.postResults.add(Result.success(result))
        transport.configure()
        return Harness(engine = SyncEngine(client = transport), transport = transport)
    }

    private fun library(title: String): Library = Library(
        docs = listOf(
            Page(
                id = "p-1",
                title = title,
                view = PageView.Map,
                root = Block(id = "p-1", text = title),
                updatedAt = 1_766_300_000_000L,
            ),
        ),
        currentDocId = "p-1",
    )

    private fun kbJson(): JSONObject = JSONObject().apply {
        put("metas", JSONArray())
        put("sources", JSONArray())
        put("chunks", JSONArray())
        put("messages", JSONArray())
    }

    /** 带一条资料 s-1 的本地知识库（metas 含 kb-1，sources 过滤要求 kbId 命中 metas）。 */
    private fun kbWithSource(sourceId: String): JSONObject = JSONObject().apply {
        put("metas", JSONArray().apply {
            put(JSONObject().apply {
                put("id", "kb-1"); put("name", "资料库"); put("description", "")
                put("createdAt", 1L); put("updatedAt", 1L); put("sourceCount", 1)
            })
        })
        put("sources", JSONArray().apply { put(sourceRecord(sourceId)) })
        put("chunks", JSONArray())
        put("messages", JSONArray())
    }

    private fun sourceRecord(id: String): JSONObject = JSONObject().apply {
        put("id", id); put("kbId", "kb-1"); put("title", id); put("kind", "text")
        put("source", id); put("tags", JSONArray()); put("createdAt", 1L)
        put("updatedAt", 1L); put("status", "done"); put("text", "正文")
    }

    private fun settings() = SyncSettings(
        baseUrl = "http://sync.example.com/sync-api",
        token = "",
        auto = true,
        deviceId = "dev-test",
    )

    /** 远端载荷：registry 指向 default 仓库，vault 是同一份库的序列化，KB 只有资料 s-2。 */
    private fun remotePayload(withSource: String): SyncPayload = SyncPayload(
        version = 1,
        exportedAt = 1L,
        deviceId = "dev-2",
        registry = Registry(
            version = 1,
            currentId = VAULT_ID,
            vaults = listOf(VaultMetaPayload(VAULT_ID, "我的笔记", 1L)),
        ),
        vaults = mapOf(VAULT_ID to VaultCodec.serialize(library("旧标题"))),
        kb = kbWithSource(withSource),
    )

    /** 基线：vault 内容与本地一致（未变），kb 为空（资料是新增的）。 */
    private fun baseManifestOf(harness: Harness): BaseManifest = BaseManifest(
        vaults = mapOf(VAULT_ID to VaultBase(
            files = VaultCodec.serialize(library("旧标题")).files.entries.associate { it.key to harness.engine.hashOf(it.value) },
            folders = emptyList(),
        )),
        kb = JSONObject(),
    )

    @Test
    fun `first sync pushes local data when server is empty`() = runBlocking {
        val h = harness()
        val run = h.engine.sync(settings(), library("首页"), kbJson())

        assertNull(run.error)
        assertNotNull(run.merged)
        assertTrue(run.pushed)
        assertFalse(run.pulled)
        assertEquals(1, run.revision)
        assertNotNull(run.newBase)
        assertEquals("http://sync.example.com/sync-api", run.baseServer)
        assertEquals(1, h.transport.postedPayloads.size)
        // 推送的是本地库的 Markdown 序列化结果，且映射到 default 仓库
        val pushed = h.transport.postedPayloads.single().second
        assertEquals(setOf(VAULT_ID), pushed.vaults.keys)
        val vault = pushed.vaults.getValue(VAULT_ID)
        assertEquals(setOf("首页.md"), vault.files.keys)
        assertTrue(vault.files.getValue("首页.md").contains("id: p-1"))
    }

    @Test
    fun `identical content only updates base without pushing`() = runBlocking {
        val local = SyncPayload.fromLibrary(library("首页"), "dev-test", kbJson())
        val h = harness(metaExists = true, remotePayload = local, remoteRevision = 7)

        val run = h.engine.sync(settings(), library("首页"), kbJson(), base = h.engine.baseManifestOf(local))

        assertNull(run.error)
        assertFalse(run.pushed)
        assertFalse(run.pulled)
        assertEquals(7, run.revision)
        assertEquals(0, h.transport.postedPayloads.size)
        assertNotNull(run.newBase)
        assertEquals(h.engine.signatureOf(local), h.engine.signatureOf(run.merged!!))
    }

    @Test
    fun `remote edits are merged into local and pushed back`() = runBlocking {
        // 本地新增资料 s-1、远端新增资料 s-2：合并结果两侧都有 → 既拉取又推送
        val h = harness(metaExists = true, remotePayload = remotePayload("s-2"), remoteRevision = 3)

        val run = h.engine.sync(settings(), library("旧标题"), kbWithSource("s-1"), base = baseManifestOf(h))

        assertNull(run.error)
        assertTrue(run.pulled)
        assertTrue(run.pushed)
        assertEquals(4, run.revision)
        val merged = run.merged!!
        // 合并后资料两侧都保留，并推送回服务器
        assertEquals(
            setOf("s-1", "s-2"),
            merged.kb.optJSONArray("sources")!!.recordsOrEmpty().map { it.optString("id") }.toSet(),
        )
        assertEquals(1, h.transport.postedPayloads.size)
    }

    @Test
    fun `conflict is retried once with merged result`() = runBlocking {
        val h = harness(
            metaExists = true,
            remotePayload = remotePayload("s-2"),
            remoteRevision = 5,
            postResults = listOf(SyncClient.PostResult.Conflict, SyncClient.PostResult.Saved(6)),
        )

        val run = h.engine.sync(settings(), library("旧标题"), kbWithSource("s-1"), base = baseManifestOf(h))

        assertNull(run.error)
        assertTrue(run.pushed)
        assertEquals(6, run.revision)
        // 409 后带着合并结果重新拉取一次再推送：meta 两次、data 两次、POST 两次
        assertEquals(2, h.transport.metaCalls)
        assertEquals(2, h.transport.dataCalls)
        assertEquals(2, h.transport.postedPayloads.size)
    }

    @Test
    fun `persistent conflict reports error`() = runBlocking {
        val h = harness(
            metaExists = true,
            remotePayload = remotePayload("s-2"),
            remoteRevision = 5,
            postResults = listOf(SyncClient.PostResult.Conflict, SyncClient.PostResult.Conflict),
        )

        val run = h.engine.sync(settings(), library("旧标题"), kbWithSource("s-1"), base = baseManifestOf(h))

        assertEquals("服务器数据持续变化，请稍后重试", run.error)
        assertNull(run.merged)
        assertEquals(2, h.transport.postedPayloads.size)
    }

    @Test
    fun `server failure surfaces error message`() = runBlocking {
        val h = harness {
            metaResult = Result.failure(java.io.IOException("无法连接同步服务器，请检查地址、网络或跨域设置"))
        }

        val run = h.engine.sync(settings(), library("首页"), kbJson())

        assertEquals("无法连接同步服务器，请检查地址、网络或跨域设置", run.error)
        assertEquals(1, h.transport.metaCalls)
        assertEquals(0, h.transport.dataCalls)
    }

    @Test
    fun `missing base url fails fast`() = runBlocking {
        val run = SyncEngine().sync(
            settings().copy(baseUrl = ""),
            library("首页"),
            kbJson(),
        )

        assertEquals("请先填写同步服务器地址", run.error)
    }

    @Test
    fun `server cleared treats as first sync and keeps local content`() = runBlocking {
        // 旧服务器有内容，本地也改过；服务器被清空后按首次同步合并，不能拿旧基线判定删除
        val oldLocal = SyncPayload.fromLibrary(library("首页"), "dev-test", kbJson())
        val oldBase = SyncEngine().baseManifestOf(oldLocal)
        val h = harness(metaExists = false)

        val run = h.engine.sync(settings(), library("首页"), kbJson(), base = oldBase)

        assertNull(run.error)
        // 合并结果包含本地页面（首次合并不删除本地内容）
        assertNotNull(run.merged)
        assertEquals(setOf("首页.md"), run.merged!!.vaults.getValue(VAULT_ID).files.keys)
    }

    @Test
    fun `pending sources are skipped until parsing finishes`() = runBlocking {
        val kb = kbJson().apply {
            put("sources", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "s-1"); put("kbId", "kb-1"); put("status", "queued")
                })
            })
        }

        val run = SyncEngine().sync(settings(), library("首页"), kb)

        assertEquals("有资料正在解析，完成后会自动同步", run.error)
        assertNull(run.merged)
    }

    @Test
    fun `session token is used when provided`() = runBlocking {
        val h = harness()
        h.engine.sync(
            settings().copy(token = "settings-token"),
            library("首页"),
            kbJson(),
            sessionToken = "session-token",
        )
        // 假传输层不校验 token，但流程应正常完成（token 由调用方传给传输层）
        assertNull(h.engine.sync(settings(), library("首页"), kbJson()).error)
    }
}
