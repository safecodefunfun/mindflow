package com.mindflow.app.kb

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * KbStore 多知识库 API：新建 / 改名 / 删除连带清理、`metas()` 排序，
 * 以及旧版只含 `default` 库的 `metas.json` 兼容性。
 *
 * 与 `KbStoreTest` 一样直接注入临时目录（`KbStore(dir)`），不依赖 [android.content.Context]。
 */
class KbStoreMultiTest {

    private lateinit var dir: File
    private lateinit var store: KbStore

    @Before
    fun setUp() {
        dir = File(System.getProperty("java.io.tmpdir"), "kb-multi-test-${System.nanoTime()}")
        dir.mkdirs()
        store = KbStore(dir)
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun createMetaAddsKbAndRejectsBlankName() {
        assertNull(store.createMeta(""))
        assertNull(store.createMeta("   "))
        assertTrue(store.metas().isEmpty())

        val id = store.createMeta("工作")
        assertNotNull(id)
        val kbId = id!!
        val meta = store.metas().single()
        assertEquals(kbId, meta.id)
        assertEquals("工作", meta.name)
        assertEquals("", meta.description)
        assertEquals(0, meta.sourceCount)
        assertEquals(0, store.sourceCount(kbId))
        assertTrue(File(dir, "metas.json").exists())
    }

    @Test
    fun createMetaKeepsDescriptionAndDedupesNames() {
        val first = store.createMeta("资料", "说明一")!!
        val second = store.createMeta("资料")!!
        val third = store.createMeta("资料 2")!!

        val metas = store.metas()
        assertEquals(listOf(first, second, third), metas.map { it.id })
        assertEquals(listOf("资料", "资料 2", "资料 2 2"), metas.map { it.name })
        assertEquals("说明一", metas.first().description)
    }

    @Test
    fun metasSortedByCreatedAt() {
        val first = store.createMeta("先建")!!
        Thread.sleep(5)
        val second = store.createMeta("后建")!!

        // metas() 保证按 createdAt 升序，与写入顺序一致
        assertEquals(listOf(first, second), store.metas().map { it.id })
        assertTrue(store.metas()[0].createdAt <= store.metas()[1].createdAt)
    }

    @Test
    fun updateMetaRenamesAndDescribes() {
        val id = store.createMeta("旧名", "旧说明")!!
        val createdAt = store.metas().single().createdAt
        Thread.sleep(5)

        store.updateMeta(id, "新名", "新说明")
        val updated = store.metas().single()
        assertEquals("新名", updated.name)
        assertEquals("新说明", updated.description)
        assertEquals(createdAt, updated.createdAt)
        assertTrue(updated.updatedAt > createdAt)

        // 名称为空时保留原名，只改描述
        store.updateMeta(id, "   ", "说明二")
        assertEquals("新名", store.metas().single().name)
        assertEquals("说明二", store.metas().single().description)

        // 不存在的 id 不抛异常、不影响其它库
        store.updateMeta("missing", "随便", "随便")
        assertEquals(1, store.metas().size)
    }

    @Test
    fun updateMetaDedupesNameAgainstOtherKbs() {
        val first = store.createMeta("甲")!!
        val second = store.createMeta("乙")!!

        store.updateMeta(second, "甲", "")
        assertEquals(listOf("甲", "甲 2"), store.metas().map { it.name })

        // 改成自己的名字不算重名
        store.updateMeta(first, "甲", "")
        assertEquals("甲", store.metas().first { it.id == first }.name)
    }

    @Test
    fun deleteKbCascadesSourcesChunksAndMessages() {
        val keep = store.defaultKb()
        val id = store.createMeta("临时")!!
        store.addSource(source("s1", id))
        store.replaceChunks("s1", listOf(KbChunk("s1:0", id, "s1", 0, "片段")))
        store.addMessage(KbMessage("m1", id, KbRole.USER, "问题", 1L))
        // 另一个库的数据必须留着
        store.addSource(source("s2", keep.id))
        store.replaceChunks("s2", listOf(KbChunk("s2:0", keep.id, "s2", 0, "保留片段")))
        store.addMessage(KbMessage("m2", keep.id, KbRole.USER, "保留问题", 2L))

        assertTrue(store.deleteKb(id))

        assertEquals(listOf(keep.id), store.metas().map { it.id })
        assertTrue(store.sources(id).isEmpty())
        assertTrue(store.chunks("s1").isEmpty())
        assertTrue(store.messages(id).isEmpty())
        assertEquals(0, store.sourceCount(id))

        // 其它库不受影响
        assertEquals(1, store.sources(keep.id).size)
        assertEquals(1, store.chunks("s2").size)
        assertEquals(1, store.messages(keep.id).size)

        // 重复删除返回 false
        assertFalse(store.deleteKb(id))
        assertFalse(store.deleteKb("never-existed"))
    }

    @Test
    fun deleteKbLeavesNoPartFiles() {
        val id = store.createMeta("临时")!!
        store.addSource(source("s1", id))
        store.deleteKb(id)
        val leftovers = dir.listFiles { file -> file.name.endsWith(".part") }?.size ?: 0
        assertEquals(0, leftovers)
    }

    @Test
    fun sourceCountTracksPerKb() {
        val other = store.createMeta("另一个")!!
        store.addSource(source("a1", other))
        store.addSource(source("a2", other))
        store.addSource(source("b1", KbStore.DEFAULT_KB_ID))

        assertEquals(2, store.sourceCount(other))
        assertEquals(1, store.sourceCount(KbStore.DEFAULT_KB_ID))
        assertEquals(0, store.sourceCount("missing"))

        store.deleteSource("a1")
        assertEquals(1, store.sourceCount(other))
    }

    @Test
    fun legacyMetasFileWithDefaultKbStillLoads() {
        // 旧版只写 metas.json（只有 default 库），新代码必须原样读出来
        val legacy = KbMeta(
            id = KbStore.DEFAULT_KB_ID,
            name = KbStore.DEFAULT_KB_NAME,
            description = "",
            cover = null,
            createdAt = 1L,
            updatedAt = 1L,
            sourceCount = 3,
        )
        File(dir, "metas.json").writeText(KbStore.encodeMetas(listOf(legacy)).toString())

        val reloaded = KbStore(dir)
        val meta = reloaded.defaultKb()
        assertEquals(KbStore.DEFAULT_KB_ID, meta.id)
        assertEquals(KbStore.DEFAULT_KB_NAME, meta.name)
        assertEquals(3, meta.sourceCount)
        assertEquals(1, reloaded.metas().size)

        // 不会重复创建默认库
        reloaded.defaultKb()
        assertEquals(1, reloaded.metas().size)
    }

    @Test
    fun deleteDefaultKbThenRecreate() {
        store.defaultKb()
        store.addSource(source("s1", KbStore.DEFAULT_KB_ID))

        assertTrue(store.deleteKb(KbStore.DEFAULT_KB_ID))
        assertTrue(store.metas().isEmpty())
        assertTrue(store.sources(KbStore.DEFAULT_KB_ID).isEmpty())

        val recreated = store.defaultKb()
        assertEquals(KbStore.DEFAULT_KB_ID, recreated.id)
        assertEquals(0, recreated.sourceCount)
        assertEquals(1, store.metas().size)
    }

    private fun source(id: String, kbId: String) = KbSource(
        id = id,
        kbId = kbId,
        title = "标题 $id",
        kind = KbSourceKind.TXT,
        source = "本地文件 · $id.txt",
        tags = emptyList(),
        createdAt = 1L,
        updatedAt = 1L,
        status = KbSourceStatus.QUEUED,
    )
}
