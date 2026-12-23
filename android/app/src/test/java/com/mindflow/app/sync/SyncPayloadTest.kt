package com.mindflow.app.sync

import com.mindflow.core.model.Block
import com.mindflow.core.model.Library
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SyncPayload 的构造 / 归一规则：KB 字段名与 PC 完全一致；
 * 远端 payload 按 sanitizeRemote 容错（坏记录丢弃，缺 vaults/kb 判格式不正确）。
 */
class SyncPayloadTest {

    @Test
    fun `fromLibrary maps single library to default vault and drops payload sources`() {
        val library = Library(
            docs = listOf(
                Page(
                    id = "p-1",
                    title = "首页",
                    view = PageView.Map,
                    root = Block(id = "p-1", text = "首页"),
                    updatedAt = 123L,
                ),
            ),
            currentDocId = "p-1",
            updatedAt = 456L,
        )
        val kb = JSONObject().apply {
            put("metas", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "kb-1"); put("name", "资料库"); put("description", "")
                    put("createdAt", 1L); put("updatedAt", 2L); put("sourceCount", 1)
                })
            })
            put("sources", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "s-1"); put("kbId", "kb-1"); put("title", "a")
                    put("kind", "text"); put("source", "a"); put("tags", JSONArray())
                    put("createdAt", 1L); put("updatedAt", 1L); put("status", "done")
                    put("text", "正文"); put("payload", JSONObject().put("blob", "local"))
                })
                put(JSONObject().apply {
                    put("id", "s-2"); put("kbId", "kb-missing"); put("title", "b")
                    put("kind", "text"); put("source", "b"); put("tags", JSONArray())
                    put("createdAt", 1L); put("updatedAt", 1L); put("status", "done")
                    put("text", "正文")
                })
            })
            put("chunks", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "c-1"); put("kbId", "kb-1"); put("sourceId", "s-1")
                    put("index", 0); put("text", "片段")
                })
                put(JSONObject().apply {
                    put("id", "c-2"); put("kbId", "kb-missing"); put("sourceId", "s-2")
                    put("index", 0); put("text", "片段")
                })
            })
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "m-1"); put("kbId", "kb-1"); put("role", "user")
                    put("content", "你好"); put("createdAt", 1L)
                })
                put(JSONObject().apply {
                    put("id", "m-2"); put("kbId", "kb-missing"); put("role", "user")
                    put("content", "你好"); put("createdAt", 1L)
                })
            })
        }

        val payload = SyncPayload.fromLibrary(library, "dev-1", kb)

        assertEquals(setOf(VAULT_ID), payload.vaults.keys)
        assertEquals("default", payload.registry.currentId)
        assertEquals(setOf("kb-1"), payload.kb.optJSONArray("metas")!!.recordsOrEmpty().map { it.optString("id") }.toSet())
        assertEquals(1, payload.kb.optJSONArray("sources")!!.length()) // s-2 的 kb 不存在 → 丢弃
        assertFalse(payload.kb.optJSONArray("sources")!!.getJSONObject(0).has("payload"))
        assertEquals(1, payload.kb.optJSONArray("chunks")!!.length())
        assertEquals(1, payload.kb.optJSONArray("messages")!!.length())
        assertEquals("首页.md", payload.vaults.getValue(VAULT_ID).files.keys.single())
    }

    @Test
    fun `fromLibrary empty kb yields empty payload`() {
        val payload = SyncPayload.fromLibrary(Library(), "dev-1", JSONObject())

        assertEquals(setOf(VAULT_ID), payload.vaults.keys)
        assertTrue(payload.vaults.getValue(VAULT_ID).files.isEmpty())
        assertEquals(0, payload.kb.optJSONArray("metas")!!.length())
        assertEquals(0, payload.kb.optJSONArray("sources")!!.length())
        assertEquals(0, payload.kb.optJSONArray("chunks")!!.length())
        assertEquals(0, payload.kb.optJSONArray("messages")!!.length())
    }

    @Test
    fun `fromJson sanitizes remote payload and rejects broken shapes`() {
        val remote = JSONObject().apply {
            put("version", 1)
            put("deviceId", "dev-2")
            put("registry", JSONObject().apply {
                put("version", 1)
                put("currentId", VAULT_ID)
                put("vaults", JSONArray().apply {
                    put(JSONObject().apply { put("id", VAULT_ID); put("name", "我的笔记"); put("createdAt", 1L) })
                    put(JSONObject().apply { put("id", "other"); put("name", "远端") })
                    put(JSONObject().apply { put("id", "bad") }) // 缺 name → 丢弃
                })
            })
            put("vaults", JSONObject().apply {
                put(VAULT_ID, JSONObject().apply {
                    put("version", 1)
                    put("files", JSONObject().apply {
                        put("a.md", "---\nid: p\n---\n# t")
                        put("bad", JSONObject()) // 不是字符串 → 丢弃
                    })
                    put("folders", JSONArray().apply { put("d"); put(JSONObject()) })
                    put("currentPath", "a.md")
                    put("updatedAt", 99L)
                })
                put("broken", "not-object") // 非对象 → 整条丢弃
            })
            put("kb", JSONObject().apply {
                put("metas", JSONArray().apply {
                    put(JSONObject().apply { put("id", "kb-1"); put("name", "x") })
                    put("bad") // 非对象 → 丢弃
                })
                put("sources", JSONArray().apply {
                    put(JSONObject().apply { put("id", "s-1"); put("kbId", "kb-1") })
                })
                put("chunks", JSONArray().apply {
                    put(JSONObject().apply { put("id", "c-1"); put("sourceId", "s-1") })
                })
                put("messages", JSONArray().apply {
                    put(JSONObject().apply { put("id", "m-1"); put("createdAt", 1L) })
                })
            })
        }

        val payload = SyncPayload.fromJson(remote)!!

        assertEquals("dev-2", payload.deviceId)
        assertEquals(VAULT_ID, payload.registry.currentId)
        // PC sanitizeRemote 不过滤 registry 与 payload.vaults 的对应关系，合法条目全保留
        assertEquals(setOf(VAULT_ID, "other"), payload.registry.vaults.map { it.id }.toSet())
        assertEquals(setOf("a.md"), payload.vaults.getValue(VAULT_ID).files.keys)
        assertEquals(listOf("d"), payload.vaults.getValue(VAULT_ID).folders)
        assertEquals(99L, payload.vaults.getValue(VAULT_ID).updatedAt)
        assertEquals(1, payload.kb.optJSONArray("metas")!!.length())
        assertEquals(1, payload.kb.optJSONArray("sources")!!.length())
        assertEquals(1, payload.kb.optJSONArray("chunks")!!.length())
        assertEquals(1, payload.kb.optJSONArray("messages")!!.length())
    }

    @Test
    fun `fromJson rejects payloads without vaults or kb`() {
        // 缺字段 → null；空对象也是合法 payload（PC typeof === 'object'，不要求非空）
        assertNull(SyncPayload.fromJson(JSONObject()))
        assertNull(SyncPayload.fromJson(JSONObject().put("kb", JSONObject())))
        assertNotNull(SyncPayload.fromJson(JSONObject().put("vaults", JSONObject()).put("kb", JSONObject())))
    }

    @Test
    fun `toJson and empty round trip`() {
        val payload = SyncPayload.empty("dev-1")
        val restored = SyncPayload.fromJson(payload.toJson())!!

        assertEquals("dev-1", restored.deviceId)
        assertEquals("", restored.registry.currentId)
        assertTrue(restored.vaults.isEmpty())
        assertEquals(0, restored.kb.optJSONArray("metas")!!.length())
    }
}
