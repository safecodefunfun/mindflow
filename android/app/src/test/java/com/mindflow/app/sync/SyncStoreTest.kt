package com.mindflow.app.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * SyncStore 的纯逻辑部分：设置归一化（换服务器清水位）、基线 manifest 的
 * 服务器归属（换服务器即失效）。SharedPreferences / 文件读写由 Android 运行时承载。
 */
class SyncStoreTest {

    private val previous = SyncSettings(
        baseUrl = "http://a.example.com/sync-api",
        token = "old-token",
        auto = true,
        deviceId = "dev-old",
        lastSyncAt = 1000L,
        lastRevision = 7,
    )

    @Test
    fun `save normalizes base url and trims token`() {
        val next = SyncStore.SettingsJson.save(
            previous,
            SyncSettings(
                baseUrl = "  http://b.example.com/  ",
                token = "  new-token  ",
                auto = false,
                deviceId = "dev-new",
            ),
        )

        assertEquals("http://b.example.com/sync-api", next.baseUrl)
        assertEquals("new-token", next.token)
        assertEquals("dev-new", next.deviceId)
    }

    @Test
    fun `changing server clears sync watermarks`() {
        val next = SyncStore.SettingsJson.save(
            previous,
            SyncSettings(
                baseUrl = "http://b.example.com/sync-api",
                token = "t",
                auto = true,
                deviceId = "dev-new",
                lastSyncAt = 2000L,
                lastRevision = 9,
            ),
        )

        assertNull(next.lastSyncAt)
        assertNull(next.lastRevision)
    }

    @Test
    fun `same server keeps watermarks`() {
        val next = SyncStore.SettingsJson.save(
            previous,
            SyncSettings(
                baseUrl = "http://a.example.com/sync-api",
                token = "t",
                auto = true,
                deviceId = "dev-old",
                lastSyncAt = 2000L,
                lastRevision = 9,
            ),
        )

        assertEquals(2000L, next.lastSyncAt)
        assertEquals(9, next.lastRevision)
    }

    @Test
    fun `load falls back to defaults for missing or broken json`() {
        val fallback = SyncStore.SettingsJson.fromJson(null)
        assertEquals("/sync-api", fallback.baseUrl)
        assertEquals("", fallback.token)
        assertEquals(false, fallback.auto)
        assertEquals("/sync-api", SyncStore.SettingsJson.fromJson("{}").baseUrl)
        assertEquals("/sync-api", SyncStore.SettingsJson.fromJson("{broken").baseUrl)
        assertEquals("/sync-api", SyncStore.SettingsJson.fromJson("""{"baseUrl":42}""").baseUrl)
    }

    @Test
    fun `load keeps provided values`() {
        val loaded = SyncStore.SettingsJson.fromJson(
            """{"baseUrl":"http://a/sync-api","token":"tok","auto":true,"deviceId":"dev-x","lastSyncAt":5,"lastRevision":3}""",
        )

        assertEquals("http://a/sync-api", loaded.baseUrl)
        assertEquals("tok", loaded.token)
        assertEquals(true, loaded.auto)
        assertEquals("dev-x", loaded.deviceId)
        assertEquals(5L, loaded.lastSyncAt)
        assertEquals(3, loaded.lastRevision)
    }

    @Test
    fun `device id is generated once and kept`() {
        val first = SyncStore.SettingsJson.fromJson(null)
        val second = SyncStore.SettingsJson.fromJson(
            SyncStore.SettingsJson.toJson(first),
        )

        assertEquals(first.deviceId, second.deviceId)
    }

    @Test
    fun `manifest round trips through json`() {
        val manifest = BaseManifest(
            vaults = mapOf(
                VAULT_ID to VaultBase(
                    files = mapOf("a.md" to SyncEngine().hashOf("content")),
                    folders = listOf("d"),
                ),
            ),
            kb = JSONObject().put("metas", JSONObject().put("kb-1", 100L)),
        )

        val raw = SyncStore.ManifestJson.toJson("http://a/sync-api", manifest)
        val restored = SyncStore.ManifestJson.forServer("http://a/sync-api", raw)!!

        // org.json 的 JSONObject 不实现值相等（引用相等），按 JSON 文本比对
        assertEquals(manifest.toJson().toString(), restored.toJson().toString())
        assertEquals(manifest.vaults["default"]?.files, restored.vaults["default"]?.files)
        assertEquals(manifest.vaults["default"]?.folders, restored.vaults["default"]?.folders)
        assertEquals(manifest.kb.toString(), restored.kb.toString())
    }

    @Test
    fun `manifest from another server is invalid`() {
        val raw = SyncStore.ManifestJson.toJson("http://a/sync-api", BaseManifest(emptyMap(), JSONObject()))
        assertNull(SyncStore.ManifestJson.forServer("http://b/sync-api", raw))
        // 旧格式没有 server 字段：无法判断归属，按无基线处理
        assertNull(SyncStore.ManifestJson.forServer("http://a/sync-api", """{"vaults":{},"kb":{}}"""))
        assertNull(SyncStore.ManifestJson.forServer("http://a/sync-api", null))
        assertNull(SyncStore.ManifestJson.forServer("http://a/sync-api", "{broken"))
    }
}
