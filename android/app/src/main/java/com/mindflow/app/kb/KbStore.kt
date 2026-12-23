package com.mindflow.app.kb

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.Executors

/**
 * 知识库本地存储。
 *
 * 与 PC（localStorage 元数据 + IndexedDB 正文）对应的 Android 实现：
 * - 四份 JSON 文件落在 `filesDir/kb/`：`metas.json` / `sources.json` /
 *   `chunks.json` / `messages.json`；
 * - 每次写入都先落 `.part` 再 rename，中断时旧文件仍然完整；
 * - 单线程串行写入，避免连续导入时多份文件交错；
 * - [exportAll] / [replaceAll] 与 PC 的整库导出导入对应，接 `/sync-api` 时
 *   直接复用同一份 JSON 契约。
 *
 * 注意：变更方法会同步落盘（阻塞调用线程），调用方应放在后台线程；
 * 读取方法只读文件，可直接在任意线程调用。
 *
 * 单测通过 `KbStore(dir)` 直接注入临时目录，绕开 [Context]。
 */
class KbStore internal constructor(private val kbDir: File) {

    constructor(context: Context) : this(File(context.filesDir, "kb"))

    private val metasFile = File(kbDir, "metas.json")
    private val sourcesFile = File(kbDir, "sources.json")
    private val chunksFile = File(kbDir, "chunks.json")
    private val messagesFile = File(kbDir, "messages.json")

    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "mindflow-kb-writer").apply { isDaemon = true }
    }

    // ---------------------------------------------------------------- 读取

    /** 全部知识库元信息，按 `createdAt` 升序（同一时间按文件顺序，排序稳定）。 */
    fun metas(): List<KbMeta> = readList(metasFile) { decodeMetas(it) }.sortedBy { it.createdAt }

    /** 某知识库下的全部资料。 */
    fun sources(kbId: String): List<KbSource> =
        readList(sourcesFile) { decodeSources(it) }.filter { it.kbId == kbId }

    /** 某条资料的检索片段。 */
    fun chunks(sourceId: String): List<KbChunk> =
        readList(chunksFile) { decodeChunks(it) }.filter { it.sourceId == sourceId }

    /** 某知识库的问答会话。 */
    fun messages(kbId: String): List<KbMessage> =
        readList(messagesFile) { decodeMessages(it) }.filter { it.kbId == kbId }

    /** 默认知识库：`kbId="default"`，名称「我的知识库」，不存在则创建。 */
    fun defaultKb(): KbMeta {
        metas().firstOrNull { it.id == DEFAULT_KB_ID }?.let { return it }
        val meta = KbMeta(
            id = DEFAULT_KB_ID,
            name = DEFAULT_KB_NAME,
            description = "",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            sourceCount = 0,
        )
        run {
            writeList(metasFile, encodeMetas(metas() + meta))
        }
        return meta
    }

    // ---------------------------------------------------------------- 多库

    /**
     * 新建知识库，返回新 id；名称为空（或只有空白）返回 null。
     *
     * 名称会去掉首尾空白，并与现有库重名时自动加序号（`名称 2`），
     * 与 PC `createKbMeta` / `uniqueKbName` 的行为一致。
     */
    fun createMeta(name: String, description: String = ""): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val now = System.currentTimeMillis()
        var created: String? = null
        run {
            val metas = metas()
            val meta = KbMeta(
                id = newKbId(metas, now),
                name = uniqueName(trimmed, null, metas),
                description = description,
                cover = null,
                createdAt = now,
                updatedAt = now,
                sourceCount = 0,
            )
            created = meta.id
            writeList(metasFile, encodeMetas(metas + meta))
        }
        return created
    }

    /**
     * 重命名 / 改描述；名称为空时保留原名，`updatedAt` 刷新为当前时间。
     *
     * 知识库不存在时什么也不做（不抛异常）。
     */
    fun updateMeta(id: String, name: String, description: String) {
        run {
            val metas = metas()
            val index = metas.indexOfFirst { it.id == id }
            if (index < 0) return@run
            val current = metas[index]
            val trimmed = name.trim()
            val updated = current.copy(
                name = if (trimmed.isEmpty()) current.name else uniqueName(trimmed, id, metas),
                description = description,
                updatedAt = System.currentTimeMillis(),
            )
            writeList(
                metasFile,
                encodeMetas(metas.mapIndexed { i, meta -> if (i == index) updated else meta }),
            )
        }
    }

    /**
     * 删除知识库：连带删除该库的资料、片段、消息；返回是否成功。
     *
     * 库里没有这个 id 时返回 false，不做任何写入。
     * 默认库（[DEFAULT_KB_ID]）同样可以删，删完再调 [defaultKb] 会重新建一个。
     */
    fun deleteKb(id: String): Boolean {
        var deleted = false
        run {
            val metas = metas()
            if (metas.none { it.id == id }) return@run
            deleted = true

            val sources = readList(sourcesFile) { decodeSources(it) }
            val sourceIds = sources.filter { it.kbId == id }.map { it.id }.toHashSet()
            writeList(metasFile, encodeMetas(metas.filterNot { it.id == id }))
            writeList(sourcesFile, encodeSources(sources.filterNot { it.kbId == id }))
            // 片段既按 kbId 过滤，也按被删资料的 sourceId 兜底（防历史孤儿数据）
            writeList(
                chunksFile,
                encodeChunks(
                    readList(chunksFile) { decodeChunks(it) }
                        .filterNot { it.kbId == id || it.sourceId in sourceIds },
                ),
            )
            writeList(
                messagesFile,
                encodeMessages(
                    readList(messagesFile) { decodeMessages(it) }.filterNot { it.kbId == id },
                ),
            )
        }
        return deleted
    }

    /** 某个知识库的资料数（直接数 sources，不依赖元信息里的 sourceCount）。 */
    fun sourceCount(kbId: String): Int =
        readList(sourcesFile) { decodeSources(it) }.count { it.kbId == kbId }

    // ---------------------------------------------------------------- 资料

    /** 新增 / 覆盖一条资料，并同步该知识库的 sourceCount。 */
    fun addSource(source: KbSource) {
        run {
            val sources = readList(sourcesFile) { decodeSources(it) }
            val exists = sources.any { it.id == source.id }
            val next = if (exists) {
                sources.map { if (it.id == source.id) source else it }
            } else {
                sources + source
            }
            writeList(sourcesFile, encodeSources(next))
            if (!exists) bumpMeta(source.kbId) { it + 1 }
        }
    }

    /** 更新一条资料（status / text / warning 等），updatedAt 刷新为当前时间。 */
    fun updateSource(source: KbSource) {
        run {
            val sources = readList(sourcesFile) { decodeSources(it) }
            val next = sources.map {
                if (it.id == source.id) source.copy(updatedAt = System.currentTimeMillis()) else it
            }
            writeList(sourcesFile, encodeSources(next))
            bumpMeta(source.kbId) { current -> current }
        }
    }

    /**
     * 删除一条资料，连带删除其片段。
     *
     * 返回被删除的资料（可能为 null）：调用方据此拿到 [KbSource.fileKey]，
     * 再去文件服务删除原文件，失败不影响本地删除。
     */
    fun deleteSource(sourceId: String): KbSource? {
        var deleted: KbSource? = null
        run {
            val sources = readList(sourcesFile) { decodeSources(it) }
            deleted = sources.firstOrNull { it.id == sourceId } ?: return@run
            writeList(
                sourcesFile,
                encodeSources(sources.filterNot { it.id == sourceId }),
            )
            writeList(
                chunksFile,
                encodeChunks(
                    readList(chunksFile) { decodeChunks(it) }.filterNot {
                        it.sourceId == sourceId
                    },
                ),
            )
            bumpMeta(deleted!!.kbId) { current -> (current - 1).coerceAtLeast(0) }
        }
        return deleted
    }

    /** 用一批片段整体替换某条资料的片段（导入 / 重新解析）。 */
    fun replaceChunks(sourceId: String, chunks: List<KbChunk>) {
        run {
            val all = readList(chunksFile) { decodeChunks(it) }.filterNot { it.sourceId == sourceId }
            writeList(chunksFile, encodeChunks(all + chunks))
        }
    }

    // ---------------------------------------------------------------- 会话

    /** 追加一条会话消息（同 id 覆盖）。 */
    fun addMessage(message: KbMessage) {
        run {
            val messages = readList(messagesFile) { decodeMessages(it) }
            val next = if (messages.any { it.id == message.id }) {
                messages.map { if (it.id == message.id) message else it }
            } else {
                messages + message
            }
            writeList(messagesFile, encodeMessages(next))
        }
    }

    /** 整体替换某知识库的会话（重新生成时按批落盘）。 */
    fun replaceMessages(kbId: String, list: List<KbMessage>) {
        run {
            val messages = readList(messagesFile) { decodeMessages(it) }
            val next = messages.filterNot { it.kbId == kbId } + list
            writeList(messagesFile, encodeMessages(next))
        }
    }

    // ---------------------------------------------------------------- 整库

    /** 导出整库（metas / sources / chunks / messages），与 PC 导出格式同构。 */
    fun exportAll(): JSONObject = JSONObject().apply {
        put("metas", JSONArray().also { array -> metas().forEach { array.put(it.toJson()) } })
        put(
            "sources",
            JSONArray().also { array ->
                readList(sourcesFile) { decodeSources(it) }.forEach { array.put(it.toJson()) }
            },
        )
        put(
            "chunks",
            JSONArray().also { array ->
                readList(chunksFile) { decodeChunks(it) }.forEach { array.put(it.toJson()) }
            },
        )
        put(
            "messages",
            JSONArray().also { array ->
                readList(messagesFile) { decodeMessages(it) }.forEach {
                    array.put(it.toJson())
                }
            },
        )
    }

    /** 用一份整库 JSON 替换本地全部数据（导入 / 同步恢复用）。 */
    fun replaceAll(json: JSONObject) {
        run {
            writeList(metasFile, json.optJSONArray("metas")?.let { encodeMetasRaw(it) } ?: JSONArray())
            writeList(
                sourcesFile,
                json.optJSONArray("sources")?.let { encodeSourcesRaw(it) } ?: JSONArray(),
            )
            writeList(
                chunksFile,
                json.optJSONArray("chunks")?.let { encodeChunksRaw(it) } ?: JSONArray(),
            )
            writeList(
                messagesFile,
                json.optJSONArray("messages")?.let { encodeMessagesRaw(it) } ?: JSONArray(),
            )
        }
    }

    // ---------------------------------------------------------------- 内部

    /** 生成不与现有 id 冲突的知识库 id（PC 是 `kb` + base36 时间 + 随机串）。 */
    private fun newKbId(metas: List<KbMeta>, now: Long): String {
        var candidate: String
        do {
            candidate = "kb${now.toString(36)}" +
                UUID.randomUUID().toString().replace("-", "").take(6)
        } while (metas.any { it.id == candidate })
        return candidate
    }

    /** 名称去重：与现有库重名时加序号，`exceptId` 用于改名时排除自己。 */
    private fun uniqueName(base: String, exceptId: String?, metas: List<KbMeta>): String {
        val used = metas.filter { it.id != exceptId }.map { it.name }.toHashSet()
        if (base !in used) return base
        var index = 2
        while ("$base $index" in used) index += 1
        return "$base $index"
    }

    /** 单线程串行执行并等待完成（写入全部走这一条通道）。 */
    private fun run(block: () -> Unit) {
        val future = writer.submit(block)
        try {
            future.get()
        } catch (error: Exception) {
            throw IOException("知识库写入失败：${error.message}", error.cause)
        }
    }

    /** 更新某知识库的 sourceCount 与 updatedAt；元信息不存在时跳过。 */
    private fun bumpMeta(kbId: String, transform: (Int) -> Int) {
        val metas = readList(metasFile) { decodeMetas(it) }
        val index = metas.indexOfFirst { it.id == kbId }
        if (index < 0) return
        val current = metas[index]
        val updated = current.copy(
            sourceCount = transform(current.sourceCount),
            updatedAt = System.currentTimeMillis(),
        )
        writeList(metasFile, encodeMetas(metas.mapIndexed { i, meta -> if (i == index) updated else meta }))
    }

    private inline fun <reified T> readList(
        file: File,
        decode: (JSONArray) -> List<T>,
    ): List<T> {
        if (!file.exists()) return emptyList()
        return runCatching {
            decode(JSONArray(file.readText(Charsets.UTF_8)))
        }.getOrDefault(emptyList())
    }

    /** 原子写入：先写 `.part` 再 rename，中断时旧文件仍然完整。 */
    private fun writeList(file: File, array: JSONArray) {
        kbDir.mkdirs()
        val part = File(kbDir, file.name + ".part")
        part.writeText(array.toString(), Charsets.UTF_8)
        Files.move(
            part.toPath(),
            file.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
        )
    }

    companion object {
        const val DEFAULT_KB_ID = "default"
        const val DEFAULT_KB_NAME = "我的知识库"

        /** 纯函数编解码（单测直接验证往返，不依赖文件系统）。 */
        fun encodeMetas(metas: List<KbMeta>): JSONArray =
            JSONArray().also { array -> metas.forEach { array.put(it.toJson()) } }

        fun decodeMetas(array: JSONArray): List<KbMeta> =
            (0 until array.length()).map { KbMeta.fromJson(array.getJSONObject(it)) }

        fun encodeSources(sources: List<KbSource>): JSONArray =
            JSONArray().also { array -> sources.forEach { array.put(it.toJson()) } }

        fun decodeSources(array: JSONArray): List<KbSource> =
            (0 until array.length()).map { KbSource.fromJson(array.getJSONObject(it)) }

        fun encodeChunks(chunks: List<KbChunk>): JSONArray =
            JSONArray().also { array -> chunks.forEach { array.put(it.toJson()) } }

        fun decodeChunks(array: JSONArray): List<KbChunk> =
            (0 until array.length()).map { KbChunk.fromJson(array.getJSONObject(it)) }

        fun encodeMessages(messages: List<KbMessage>): JSONArray =
            JSONArray().also { array -> messages.forEach { array.put(it.toJson()) } }

        fun decodeMessages(array: JSONArray): List<KbMessage> =
            (0 until array.length()).map { KbMessage.fromJson(array.getJSONObject(it)) }

        /** [replaceAll] 直接写回导入 JSON 数组（保留原键名，不重编码）。 */
        private fun encodeMetasRaw(array: JSONArray): JSONArray = array
        private fun encodeSourcesRaw(array: JSONArray): JSONArray = array
        private fun encodeChunksRaw(array: JSONArray): JSONArray = array
        private fun encodeMessagesRaw(array: JSONArray): JSONArray = array
    }
}
