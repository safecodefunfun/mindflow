package com.mindflow.app.ray

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Ray 多会话存储：往返、旧版 `thread.json` 迁移、标题截断与会话上限。
 *
 * 直接注入临时目录（`RaySessionStore(dir)`），不依赖 [android.content.Context]；
 * 写入是异步的，断言前统一 [RaySessionStore.flush]。
 */
class RaySessionsTest {

    private lateinit var dir: File
    private lateinit var store: RaySessionStore

    @Before
    fun setUp() {
        dir = File(System.getProperty("java.io.tmpdir"), "ray-sessions-test-${System.nanoTime()}")
        dir.mkdirs()
        store = RaySessionStore(dir)
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun roundTripPreservesSessionsAndMessages() {
        val first = RaySession(
            id = "s1",
            title = "第一个问题",
            createdAt = 1_000L,
            updatedAt = 2_000L,
            messages = listOf(
                RayMessage("m1", "user", "第一个问题", 1_000L),
                RayMessage(
                    id = "m2",
                    role = "assistant",
                    content = "回答正文",
                    createdAt = 1_100L,
                    citations = listOf(RayCitation(1, "doc1", null, "页面标题", "片段正文")),
                    question = "第一个问题",
                ),
            ),
        )
        val second = RaySession(
            id = "s2",
            title = "第二个问题",
            createdAt = 3_000L,
            updatedAt = 4_000L,
            messages = listOf(
                RayMessage("m3", "assistant", "失败的回答", 4_000L, failed = true),
            ),
        )

        store.save(listOf(first, second))
        store.flush()

        val reloaded = RaySessionStore(dir)
        val sessions = reloaded.load()
        // 按 updatedAt 倒序：最近使用的在最前
        assertEquals(listOf("s2", "s1"), sessions.map { it.id })
        assertEquals(first, sessions.single { it.id == "s1" })
        assertEquals(second, sessions.single { it.id == "s2" })

        // 中文与引用字段逐项落盘
        val restored = sessions.single { it.id == "s1" }.messages[1]
        assertEquals("回答正文", restored.content)
        assertEquals("第一个问题", restored.question)
        assertEquals(1, restored.citations.size)
        assertEquals("doc1", restored.citations.single().docId)
        assertNull(restored.citations.single().nodeId)
        assertEquals("片段正文", restored.citations.single().snippet)
        assertTrue(sessions.single { it.id == "s2" }.messages.single().failed)
    }

    @Test
    fun saveNormalizesBlankTitlesAndDuplicateIds() {
        val blank = RaySession("s1", "   ", 1L, 1L, emptyList())
        val duplicate = RaySession("s1", "重复", 2L, 2L, emptyList())
        val other = RaySession("s2", "正常标题", 3L, 3L, emptyList())

        store.save(listOf(blank, duplicate, other))
        store.flush()

        val sessions = RaySessionStore(dir).load()
        assertEquals(listOf("s2", "s1"), sessions.map { it.id })
        assertEquals(RaySessionStore.NEW_SESSION_TITLE, sessions.single { it.id == "s1" }.title)
        assertEquals(1L, sessions.single { it.id == "s1" }.createdAt)
    }

    @Test
    fun migratesLegacyThreadJsonIntoSingleSession() {
        val thread = JSONObject()
            .put("version", 1)
            .put(
                "messages",
                JSONArray().apply {
                    put(
                        JSONObject()
                            .put("id", "m1")
                            .put("role", "user")
                            .put("content", "  旧版   的问题内容  ")
                            .put("createdAt", 10L),
                    )
                    put(
                        JSONObject()
                            .put("id", "m2")
                            .put("role", "assistant")
                            .put("content", "旧回答")
                            .put("createdAt", 20L),
                    )
                },
            )
        File(dir, "thread.json").writeText(thread.toString(), Charsets.UTF_8)

        val sessions = RaySessionStore(dir).load()
        assertEquals(1, sessions.size)
        val session = sessions.single()
        assertEquals(RaySessionStore.LEGACY_SESSION_ID, session.id)
        // 标题取首条用户消息，空白折叠后截断
        assertEquals("旧版 的问题内容", session.title)
        assertEquals(10L, session.createdAt)
        assertEquals(20L, session.updatedAt)
        assertEquals(listOf("m1", "m2"), session.messages.map { it.id })
        assertEquals("旧回答", session.messages[1].content)

        // 迁移结果已经落盘，并设为当前会话
        assertTrue(File(dir, "sessions.json").exists())
        val reloaded = RaySessionStore(dir)
        assertEquals(session, reloaded.load().single())
        assertEquals(RaySessionStore.LEGACY_SESSION_ID, reloaded.currentId())
    }

    @Test
    fun emptyLegacyThreadDoesNotCreateSession() {
        File(dir, "thread.json")
            .writeText(JSONObject().put("version", 1).put("messages", JSONArray()).toString())

        assertTrue(RaySessionStore(dir).load().isEmpty())
        assertTrue(!File(dir, "sessions.json").exists())
    }

    @Test
    fun titleTruncatesAt24Chars() {
        assertEquals("一".repeat(24) + "…", store.titleOf("一".repeat(30)))
        assertEquals("一".repeat(24), store.titleOf("一".repeat(24)))
        assertEquals("新会话", store.titleOf(""))
        assertEquals("新会话", store.titleOf("   \n  "))
        // 连续空白折叠成一个空格，再去首尾
        assertEquals("Hello world", store.titleOf("  Hello \n\t world  "))
        // 中英混排按字符数截断
        assertEquals("abcd".repeat(6) + "…", store.titleOf("abcd".repeat(8)))
    }

    @Test
    fun keepsOnlyNewestSessions() {
        val sessions = (1..60).map { index ->
            RaySession(
                id = "s$index",
                title = "会话 $index",
                createdAt = index.toLong(),
                updatedAt = index.toLong() * 10L,
                messages = emptyList(),
            )
        }

        store.save(sessions)
        store.flush()

        val loaded = RaySessionStore(dir).load()
        assertEquals(RaySessionStore.MAX_SESSIONS, loaded.size)
        assertEquals("s60", loaded.first().id)
        assertEquals("s11", loaded.last().id)
        assertTrue(loaded.none { it.id == "s10" })
    }

    @Test
    fun currentIdRoundTrips() {
        assertEquals("", store.currentId())

        store.saveCurrentId("s1")
        store.flush()
        assertEquals("s1", RaySessionStore(dir).currentId())

        // 切回另一个会话
        store.saveCurrentId("s2")
        store.flush()
        assertEquals("s2", RaySessionStore(dir).currentId())

        // 清空后回到空串
        store.saveCurrentId("")
        store.flush()
        assertEquals("", RaySessionStore(dir).currentId())
    }
}
