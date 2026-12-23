package com.mindflow.app.sync

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SyncClient 的纯函数部分：地址归一化（与 PC normalizeSyncBase 一致）。
 * 网络请求由 SyncEngineFlowTest 的假传输层覆盖。
 */
class SyncClientTest {

    @Test
    fun `normalizeBase handles http urls`() {
        assertEquals("", SyncClient.normalizeBase(""))
        assertEquals("", SyncClient.normalizeBase("   "))
        assertEquals("http://a.example.com/sync-api", SyncClient.normalizeBase("http://a.example.com"))
        assertEquals("http://a.example.com/sync-api", SyncClient.normalizeBase("http://a.example.com/"))
        assertEquals("http://a.example.com/sync-api", SyncClient.normalizeBase("http://a.example.com/sync-api/"))
        assertEquals("http://a.example.com/x/y", SyncClient.normalizeBase("http://a.example.com/x/y"))
        assertEquals("https://a.example.com/sync-api", SyncClient.normalizeBase("HTTPS://A.example.com"))
    }

    @Test
    fun `normalizeBase handles relative paths`() {
        assertEquals("/sync-api", SyncClient.normalizeBase("/sync-api"))
        assertEquals("/sync-api", SyncClient.normalizeBase("sync-api"))
        assertEquals("/sync-api", SyncClient.normalizeBase("sync-api/"))
        assertEquals("/sync-api", SyncClient.normalizeBase("/sync-api///"))
        assertEquals("/custom", SyncClient.normalizeBase("/custom/"))
        assertEquals("/custom", SyncClient.normalizeBase("custom"))
    }

    @Test
    fun `normalizeBase trims surrounding whitespace`() {
        assertEquals("http://a.example.com/sync-api", SyncClient.normalizeBase("  http://a.example.com/sync-api  "))
    }
}
