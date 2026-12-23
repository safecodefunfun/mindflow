package com.mindflow.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

/**
 * 连接码解析（MFSYNC:<base64> {u,t}）：兼容带不带前缀、base64 与 base64url。
 */
class SyncCodeTest {

    private fun encode(payload: String): String =
        Base64.getEncoder().encodeToString(payload.toByteArray(Charsets.ISO_8859_1))

    private fun encodeUrlSafe(payload: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray(Charsets.ISO_8859_1))

    @Test
    fun `parses prefixed base64 code`() {
        val code = "MFSYNC:" + encode("""{"u":"http://111.229.195.154/sync-api","t":"tok123456"}""")
        val connection = SyncCode.parse(code)

        assertEquals("http://111.229.195.154/sync-api", connection?.baseUrl)
        assertEquals("tok123456", connection?.token)
    }

    @Test
    fun `parses code without prefix and normalizes base url`() {
        val code = encode("""{"u":"https://sync.example.com/","t":"tok-abc"}""")
        val connection = SyncCode.parse(code)

        assertEquals("https://sync.example.com/sync-api", connection?.baseUrl)
        assertEquals("tok-abc", connection?.token)
    }

    @Test
    fun `accepts base64url without padding`() {
        val code = "MFSYNC:" + encodeUrlSafe("""{"u":"http://111.229.195.154","t":"tok123456"}""")
        val connection = SyncCode.parse(code)

        assertEquals("http://111.229.195.154/sync-api", connection?.baseUrl)
        assertEquals("tok123456", connection?.token)
    }

    @Test
    fun `lowercase prefix is accepted`() {
        // 前缀大小写不敏感（MFSYNC 的正确小写形式是 mfsinyc... 即 mfsync，这里用 MfSync 表示混合大小写）
        val code = "MfSync:" + encode("""{"u":"http://111.229.195.154/sync-api","t":"tok123456"}""")
        val connection = SyncCode.parse(code)

        assertEquals("http://111.229.195.154/sync-api", connection?.baseUrl)
    }

    @Test
    fun `returns null for invalid codes`() {
        assertNull(SyncCode.parse(""))
        assertNull(SyncCode.parse("   "))
        assertNull(SyncCode.parse("MFSYNC:"))
        assertNull(SyncCode.parse("MFSYNC:short"))
        assertNull(SyncCode.parse("MFSYNC:not-base64!!"))
        assertNull(SyncCode.parse("MFSYNC:" + encode("""{"nope":1}""")))
        assertNull(SyncCode.parse("MFSYNC:" + encode("""{"u":"","t":"tok123456"}""")))
        assertNull(SyncCode.parse("MFSYNC:" + encode("""{"u":"http://x/sync-api"}""")))
        assertNull(SyncCode.parse("MFSYNC:" + encode("""{"u":123,"t":"tok123456"}""")))
    }
}
