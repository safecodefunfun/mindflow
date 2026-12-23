package com.mindflow.app.kb

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.json.JSONObject
import java.io.File

/**
 * KbStore 往返：临时目录直接注入（`KbStore(dir)`），覆盖原子写入、
 * 默认知识库、资料 / 片段 / 会话 CRUD 与 exportAll / replaceAll。
 */
class KbStoreTest {

    private lateinit var dir: File
    private lateinit var store: KbStore

    @Before
    fun setUp() {
        dir = File(System.getProperty("java.io.tmpdir"), "kb-store-test-${System.nanoTime()}")
        dir.mkdirs()
        store = KbStore(dir)
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun defaultKbIsCreatedOnce() {
        val first = store.defaultKb()
        assertEquals(KbStore.DEFAULT_KB_ID, first.id)
        assertEquals("我的知识库", first.name)
        assertEquals(0, first.sourceCount)
        assertTrue(File(dir, "metas.json").exists())

        val second = store.defaultKb()
        assertEquals(first.id, second.id)
        assertEquals(1, store.metas().size)
    }

    @Test
    fun addSourceTracksCount() {
        store.defaultKb()
        val source = source("src1", "default")
        store.addSource(source)
        assertEquals(1, store.sources("default").size)
        assertEquals(1, store.metas().single().sourceCount)

        // 同 id 覆盖而不是追加
        store.addSource(source.copy(status = KbSourceStatus.DONE, text = "正文"))
        assertEquals(1, store.sources("default").size)
        assertEquals(KbSourceStatus.DONE, store.sources("default").single().status)
        assertEquals("正文", store.sources("default").single().text)
    }

    @Test
    fun updateSourceRefreshesUpdatedAt() {
        store.defaultKb()
        val source = source("src1", "default")
        store.addSource(source)
        val before = store.sources("default").single().updatedAt
        Thread.sleep(5)
        store.updateSource(source.copy(status = KbSourceStatus.PARSING))
        val updated = store.sources("default").single()
        assertEquals(KbSourceStatus.PARSING, updated.status)
        assertTrue(updated.updatedAt > before)
    }

    @Test
    fun deleteSourceReturnsItAndDropsChunks() {
        store.defaultKb()
        val source = source("src1", "default", fileKey = "abc12345")
        store.addSource(source)
        store.replaceAll(
            JSONObject().apply {
                put("metas", KbStore.encodeMetas(store.metas()))
                put("sources", KbStore.encodeSources(store.sources("default")))
                put("chunks", KbStore.encodeChunks(listOf(KbChunk("src1:0", "default", "src1", 0, "片段"))))
                put("messages", KbStore.encodeMessages(emptyList()))
            },
        )
        assertEquals(1, store.chunks("src1").size)

        val deleted = store.deleteSource("src1")
        assertNotNull(deleted)
        assertEquals("abc12345", deleted!!.fileKey)
        assertTrue(store.sources("default").isEmpty())
        assertTrue(store.chunks("src1").isEmpty())
        assertEquals(0, store.metas().single().sourceCount)
        assertNull(store.deleteSource("src1"))
    }

    @Test
    fun replaceAllRoundTripsChunksAndMessages() {
        val meta = KbMeta("default", "我的知识库", "", null, 1L, 1L, 1)
        val source = source("src1", "default")
        val chunk = KbChunk("src1:0", "default", "src1", 0, "片段正文")
        val message = KbMessage(
            id = "m1",
            kbId = "default",
            role = KbRole.ASSISTANT,
            content = "回答",
            createdAt = 2L,
            citations = listOf(
                KbCitation(1, "default", "我的知识库", "src1", "标题", "src1:0", "片段正文"),
            ),
            scope = listOf("default"),
            question = "问题",
            failed = false,
        )
        store.replaceAll(
            JSONObject().apply {
                put("metas", KbStore.encodeMetas(listOf(meta)))
                put("sources", KbStore.encodeSources(listOf(source)))
                put("chunks", KbStore.encodeChunks(listOf(chunk)))
                put("messages", KbStore.encodeMessages(listOf(message)))
            },
        )

        val reloaded = KbStore(dir)
        assertEquals(listOf("default"), reloaded.metas().map { it.id })
        assertEquals(listOf("src1"), reloaded.sources("default").map { it.id })
        assertEquals(listOf("片段正文"), reloaded.chunks("src1").map { it.text })
        val messages = reloaded.messages("default")
        assertEquals(1, messages.size)
        val restored = messages.single()
        assertEquals("回答", restored.content)
        assertEquals("问题", restored.question)
        assertEquals(listOf("default"), restored.scope)
        assertEquals(1, restored.citations!!.size)
        assertEquals("片段正文", restored.citations!!.single().snippet)
        assertEquals("标题", restored.citations!!.single().sourceTitle)
    }

    @Test
    fun exportAllThenReplaceAllIntoFreshStore() {
        store.defaultKb()
        store.addSource(source("src1", "default"))
        store.addSource(source("src2", "default"))
        store.addMessage(KbMessage("m1", "default", KbRole.USER, "问题", 1L))
        store.replaceMessages(
            "default",
            listOf(KbMessage("m2", "default", KbRole.ASSISTANT, "回答", 2L)),
        )

        val exported = store.exportAll()
        val fresh = KbStore(File(dir, "fresh").also { it.mkdirs() })
        fresh.replaceAll(exported)

        assertEquals(store.metas(), fresh.metas())
        assertEquals(store.sources("default"), fresh.sources("default"))
        assertEquals(store.messages("default"), fresh.messages("default"))
        assertTrue(fresh.chunks("src1").isEmpty())
    }

    @Test
    fun replaceAllRestoresChunksForSearch() {
        val meta = KbMeta("default", "我的知识库", "", null, 1L, 1L, 1)
        val source = source("src1", "default")
        val chunk = KbChunk("src1:0", "default", "src1", 0, "片段正文 Android")
        store.replaceAll(
            JSONObject().apply {
                put("metas", KbStore.encodeMetas(listOf(meta)))
                put("sources", KbStore.encodeSources(listOf(source)))
                put("chunks", KbStore.encodeChunks(listOf(chunk)))
                put("messages", KbStore.encodeMessages(emptyList()))
            },
        )
        val reloaded = KbStore(dir)
        assertEquals(listOf("片段正文 Android"), reloaded.chunks("src1").map { it.text })
        val hits = KbSearch.search(reloaded.sources("default"), reloaded.chunks("src1"), "Android", 10)
        assertEquals(1, hits.size)
        assertEquals("src1:0", hits.single().chunk.id)
    }

    @Test
    fun replaceChunksReplacesOldOnesForSameSource() {
        store.defaultKb()
        store.addSource(source("src1", "default"))
        store.replaceChunks(
            "src1",
            listOf(KbChunk("src1:0", "default", "src1", 0, "旧片段")),
        )
        store.replaceChunks(
            "src1",
            listOf(
                KbChunk("src1:0", "default", "src1", 0, "新片段一"),
                KbChunk("src1:1", "default", "src1", 1, "新片段二"),
            ),
        )
        val chunks = store.chunks("src1")
        assertEquals(listOf("新片段一", "新片段二"), chunks.map { it.text })
        assertEquals(listOf("src1:0", "src1:1"), chunks.map { it.id })
        // 别的资料的片段不受影响
        store.addSource(source("src2", "default"))
        store.replaceChunks("src2", listOf(KbChunk("src2:0", "default", "src2", 0, "片段二")))
        assertEquals(listOf("新片段一", "新片段二"), store.chunks("src1").map { it.text })
        assertEquals(listOf("片段二"), store.chunks("src2").map { it.text })
    }

    @Test
    fun messagesAppendAndReplace() {
        store.addMessage(KbMessage("m1", "default", KbRole.USER, "问题一", 1L))
        store.addMessage(KbMessage("m2", "default", KbRole.USER, "问题二", 2L))
        assertEquals(2, store.messages("default").size)
        // 别的知识库不受影响
        store.addMessage(KbMessage("m3", "other", KbRole.USER, "问题三", 3L))
        assertEquals(2, store.messages("default").size)
        assertEquals(1, store.messages("other").size)

        store.replaceMessages("default", listOf(KbMessage("m9", "default", KbRole.ASSISTANT, "新回答", 9L)))
        val replaced = store.messages("default")
        assertEquals(1, replaced.size)
        assertEquals("m9", replaced.single().id)
        assertEquals(1, store.messages("other").size)
    }

    @Test
    fun atomicWritesLeaveNoPartFiles() {
        store.defaultKb()
        store.addSource(source("src1", "default"))
        store.addMessage(KbMessage("m1", "default", KbRole.USER, "问题", 1L))
        val leftovers = dir.listFiles { file -> file.name.endsWith(".part") }?.size ?: 0
        assertEquals(0, leftovers)
        listOf("metas.json", "sources.json", "messages.json").forEach { name ->
            assertTrue(File(dir, name).exists())
        }
    }

    @Test
    fun codecsRoundTripEveryField() {
        val meta = KbMeta("k1", "名称", "说明", "cover.png", 10L, 20L, 3)
        assertEquals(listOf(meta), KbStore.decodeMetas(KbStore.encodeMetas(listOf(meta))))

        val source = KbSource(
            id = "src1",
            kbId = "k1",
            title = "标题",
            kind = KbSourceKind.PDF,
            source = "本地文件 · a.pdf",
            tags = listOf("t1", "t2"),
            createdAt = 30L,
            updatedAt = 40L,
            status = KbSourceStatus.DONE,
            error = "失败原因",
            warning = "警告",
            text = "正文",
            fileKey = "key12345",
            imageDataUrl = "data:image/png;base64,AAA",
            url = "https://example.com/a",
            size = 1234L,
            parsedAt = 50L,
        )
        assertEquals(listOf(source), KbStore.decodeSources(KbStore.encodeSources(listOf(source))))

        val chunk = KbChunk("src1:2", "k1", "src1", 2, "片段")
        assertEquals(listOf(chunk), KbStore.decodeChunks(KbStore.encodeChunks(listOf(chunk))))

        val citation = KbCitation(2, "k1", "名称", "src1", "标题", "src1:2", "片段")
        val message = KbMessage(
            id = "m1",
            kbId = "k1",
            role = KbRole.ASSISTANT,
            content = "内容",
            createdAt = 60L,
            citations = listOf(citation),
            scope = listOf("k1"),
            question = "问题",
            failed = true,
        )
        assertEquals(listOf(message), KbStore.decodeMessages(KbStore.encodeMessages(listOf(message))))
    }

    @Test
    fun jsonKeysMatchPcContract() {
        // 必填字段全部落键
        val source = source("src1", "default")
        val json = source.toJson()
        assertTrue(json.has("id"))
        assertTrue(json.has("kbId"))
        assertTrue(json.has("title"))
        assertTrue(json.has("kind"))
        assertTrue(json.has("source"))
        assertTrue(json.has("tags"))
        assertTrue(json.has("createdAt"))
        assertTrue(json.has("updatedAt"))
        assertTrue(json.has("status"))
        // 可选字段为 null 时不落键（与 PC JSON.stringify 省略 undefined 一致）
        assertTrue(!json.has("error"))
        assertTrue(!json.has("warning"))
        assertTrue(!json.has("text"))
        assertTrue(!json.has("fileKey"))
        assertTrue(!json.has("imageDataUrl"))
        assertTrue(!json.has("url"))
        assertTrue(!json.has("size"))
        assertTrue(!json.has("parsedAt"))
        assertTrue(KbSource.fromJson(json) == source)

        // 字段名与 PC kb-types.ts 逐字段一致：可选字段有值时全部落键
        val full = source.copy(
            error = "失败",
            warning = "警告",
            text = "正文",
            fileKey = "key12345",
            imageDataUrl = "data:image/png;base64,AAA",
            url = "https://example.com/a",
            size = 1234L,
            parsedAt = 50L,
        )
        val fullJson = full.toJson()
        listOf("id", "kbId", "title", "kind", "source", "tags", "createdAt", "updatedAt", "status", "error", "warning", "text", "fileKey", "imageDataUrl", "url", "size", "parsedAt").forEach { key ->
            assertTrue("missing key $key", fullJson.has(key))
        }
        assertEquals(full, KbSource.fromJson(fullJson))
    }

    private fun source(id: String, kbId: String, fileKey: String? = null) = KbSource(
        id = id,
        kbId = kbId,
        title = "标题 $id",
        kind = KbSourceKind.TXT,
        source = "本地文件 · $id.txt",
        tags = emptyList(),
        createdAt = 1L,
        updatedAt = 1L,
        status = KbSourceStatus.QUEUED,
        fileKey = fileKey,
    )
}
