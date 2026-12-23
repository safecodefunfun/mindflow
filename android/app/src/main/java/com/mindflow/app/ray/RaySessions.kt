package com.mindflow.app.ray

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executors

/**
 * 一个 Ray 会话。
 *
 * 与 PC `src/lib/ray-sessions.ts` 的 `RaySession` 对齐，并多带一份 [messages]：
 * PC 把消息放在 IndexedDB（`kbId = "ray"`），Android 没有 IndexedDB，
 * 会话与消息一起落在这一个 JSON 里，切换会话即整份读写。
 *
 * [title] 由首问生成（见 [RaySessionStore.titleOf]），最多 24 字 + 省略号。
 */
data class RaySession(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<RayMessage>,
)

/**
 * Ray 多会话存储：`filesDir/ray/sessions.json` + `filesDir/ray/current.json`。
 *
 * 与 PC 的对应关系：
 * - `sessions.json` ↔ localStorage `mindflow.ray.sessions.v1`（会话列表）；
 * - `current.json` ↔ localStorage `mindflow.ray.current.v1`（当前会话 id）；
 * - 首次加载时把旧版单会话 `filesDir/ray/thread.json`（[RayStore] 写的）
 *   迁移成一个 id 为 [LEGACY_SESSION_ID] 的会话，标题取首条用户消息。
 *
 * 写入约定（与 [RayStore] / `KbStore` 一致）：
 * - 单线程串行写入，连续保存不会交错；
 * - 原子写入：先写 `.part` 再 rename，中断时旧文件仍然完整
 *   （不用 `android.util.AtomicFile`，因为它属于 Android 框架类，
 *   JVM 单元测试里不可用；`.part` + rename 是同一套语义）；
 * - [save] / [saveCurrentId] 是异步的，调用线程不阻塞；
 *   需要确认已落盘时调用 [flush]（测试与 `onCleared` 兜底）。
 *
 * 单测通过 `RaySessionStore(dir)` 直接注入临时目录，绕开 [Context]。
 */
class RaySessionStore internal constructor(private val rayDir: File) {

    /** 用 [Context] 构造：数据落在 `filesDir/ray/`。 */
    constructor(context: Context) : this(File(context.filesDir, DIR_NAME))

    private val sessionsFile = File(rayDir, SESSIONS_FILE)
    private val currentFile = File(rayDir, CURRENT_FILE)
    private val legacyFile = File(rayDir, LEGACY_FILE)

    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "mindflow-ray-sessions-writer").apply { isDaemon = true }
    }

    // ---------------------------------------------------------------- 读取

    /**
     * 读取全部会话，按 `updatedAt` 倒序（最近使用的在最前）。
     *
     * `sessions.json` 不存在时走一次旧版 `thread.json` 迁移：
     * 旧文件里有消息才生成会话，否则返回空列表。
     */
    fun load(): List<RaySession> {
        if (!sessionsFile.exists()) return migrateLegacy()
        val decoded = runCatching {
            decodeSessions(sessionsFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
        return normalize(decoded)
    }

    /**
     * 保存全部会话（覆盖写）。
     *
     * 会先 [normalize]：丢弃空 id / 重复 id、补默认标题、按 `updatedAt` 倒序，
     * 并只保留最近 [MAX_SESSIONS] 个会话。
     */
    fun save(sessions: List<RaySession>) {
        val snapshot = normalize(sessions)
        submit { writeSessions(snapshot) }
    }

    /** 当前会话 id；没有记录时返回空串。 */
    fun currentId(): String {
        if (!currentFile.exists()) return ""
        return runCatching {
            JSONObject(currentFile.readText(Charsets.UTF_8)).optString("id", "")
        }.getOrDefault("")
    }

    /** 记录当前会话 id（异步落盘）。 */
    fun saveCurrentId(id: String) {
        val snapshot = id.trim()
        submit { writeCurrentId(snapshot) }
    }

    /** 等待此前所有写入落盘；测试与 `onCleared` 兜底用。 */
    fun flush() {
        try {
            writer.submit(Runnable { }).get()
        } catch (error: Exception) {
            throw IOException("Ray 会话存储写入失败：${error.message}", error)
        }
    }

    /**
     * 会话标题：首问前 [TITLE_LENGTH] 字，与 PC `raySessionTitle` 一致。
     *
     * 先把连续空白折叠成一个空格再去首尾；空串返回 [NEW_SESSION_TITLE]；
     * 超过 24 字时截断并补 `…`。
     */
    fun titleOf(question: String): String {
        val value = question.replace(WHITESPACE, " ").trim()
        if (value.isEmpty()) return NEW_SESSION_TITLE
        return if (value.length > TITLE_LENGTH) value.take(TITLE_LENGTH) + "…" else value
    }

    // ---------------------------------------------------------------- 迁移

    /**
     * 把旧版单会话 `thread.json` 迁移成第一条会话。
     *
     * 迁移结果直接落盘（`load()` 本来就在读线程上），并把当前会话指向它。
     */
    private fun migrateLegacy(): List<RaySession> {
        val messages = runCatching {
            if (legacyFile.exists()) {
                decodeMessages(legacyFile.readText(Charsets.UTF_8))
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())
        if (messages.isEmpty()) return emptyList()

        val now = System.currentTimeMillis()
        val createdAt = messages.first().createdAt
        val updatedAt = messages.maxOf { it.createdAt }.coerceAtLeast(createdAt)
        val session = RaySession(
            id = LEGACY_SESSION_ID,
            title = titleOf(messages.firstOrNull { it.isUser }?.content ?: ""),
            createdAt = if (createdAt > 0) createdAt else now,
            updatedAt = if (updatedAt > 0) updatedAt else now,
            messages = messages,
        )
        val list = listOf(session)
        runCatching {
            writeSessions(list)
            if (currentId().isEmpty()) writeCurrentId(session.id)
        }
        return list
    }

    // ---------------------------------------------------------------- 内部

    /** 单线程串行执行，异常只吞掉（写失败最多影响下次启动）。 */
    private fun submit(block: () -> Unit) {
        writer.execute { runCatching { block() } }
    }

    /** 空 id / 重复 id 丢弃，标题补默认值并限长，按 updatedAt 倒序后截断到上限。 */
    private fun normalize(sessions: List<RaySession>): List<RaySession> {
        val seen = HashSet<String>()
        val result = ArrayList<RaySession>(sessions.size)
        sessions.forEach { session ->
            if (session.id.isBlank() || !seen.add(session.id)) return@forEach
            val title = session.title.trim()
            result += session.copy(
                title = when {
                    title.isEmpty() -> NEW_SESSION_TITLE
                    title.length > TITLE_LIMIT -> title.take(TITLE_LIMIT)
                    else -> title
                },
            )
        }
        return result.sortedByDescending { it.updatedAt }.take(MAX_SESSIONS)
    }

    /** 原子写入：先写 `.part` 再 rename，中断时旧文件仍然完整。 */
    private fun writeSessions(sessions: List<RaySession>) {
        atomicWrite(sessionsFile, encodeSessions(sessions))
    }

    /** 原子写入当前会话 id。 */
    private fun writeCurrentId(id: String) {
        atomicWrite(currentFile, JSONObject().put("id", id).toString())
    }

    private fun atomicWrite(target: File, content: String) {
        rayDir.mkdirs()
        val part = File(rayDir, target.name + ".part")
        part.writeText(content, Charsets.UTF_8)
        Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun encodeSessions(sessions: List<RaySession>): String {
        val array = JSONArray()
        sessions.forEach { session ->
            array.put(
                JSONObject()
                    .put("id", session.id)
                    .put("title", session.title)
                    .put("createdAt", session.createdAt)
                    .put("updatedAt", session.updatedAt)
                    .put("messages", encodeMessages(session.messages)),
            )
        }
        return JSONObject().put("version", 1).put("sessions", array).toString()
    }

    private fun decodeSessions(raw: String): List<RaySession> {
        val root = JSONObject(raw)
        val array = root.optJSONArray("sessions") ?: return emptyList()
        val result = ArrayList<RaySession>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id", "")
            if (id.isBlank()) continue
            result += RaySession(
                id = id,
                title = item.optString("title", ""),
                createdAt = item.optLong("createdAt", 0L),
                updatedAt = item.optLong("updatedAt", 0L),
                messages = item.optJSONArray("messages")?.let { decodeMessagesArray(it) }
                    ?: emptyList(),
            )
        }
        return result
    }

    /** 旧版 `thread.json` 的正文：`{ version, messages: [...] }`。 */
    private fun decodeMessages(raw: String): List<RayMessage> {
        val root = JSONObject(raw)
        val array = root.optJSONArray("messages") ?: return emptyList()
        return decodeMessagesArray(array)
    }

    private fun encodeMessages(messages: List<RayMessage>): JSONArray {
        val array = JSONArray()
        messages.forEach { message ->
            val item = JSONObject()
                .put("id", message.id)
                .put("role", message.role)
                .put("content", message.content)
                .put("createdAt", message.createdAt)
                .put("failed", message.failed)
            message.question?.let { item.put("question", it) }
            if (message.citations.isNotEmpty()) {
                val citations = JSONArray()
                message.citations.forEach { citation ->
                    citations.put(
                        JSONObject()
                            .put("n", citation.n)
                            .put("docId", citation.docId)
                            .put("title", citation.title)
                            .put("snippet", citation.snippet)
                            .apply { citation.nodeId?.let { put("nodeId", it) } },
                    )
                }
                item.put("citations", citations)
            }
            array.put(item)
        }
        return array
    }

    private fun decodeMessagesArray(array: JSONArray): List<RayMessage> {
        val result = ArrayList<RayMessage>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val role = item.optString("role", "")
            if (role.isBlank()) continue
            val citations = ArrayList<RayCitation>()
            val rawCitations = item.optJSONArray("citations")
            if (rawCitations != null) {
                for (citationIndex in 0 until rawCitations.length()) {
                    val citation = rawCitations.optJSONObject(citationIndex) ?: continue
                    citations += RayCitation(
                        n = citation.optInt("n", citations.size + 1),
                        docId = citation.optString("docId", ""),
                        nodeId = citation.optString("nodeId", "").takeIf { it.isNotBlank() },
                        title = citation.optString("title", ""),
                        snippet = citation.optString("snippet", ""),
                    )
                }
            }
            result += RayMessage(
                id = item.optString("id", "ray-$index"),
                role = role,
                content = item.optString("content", ""),
                createdAt = item.optLong("createdAt", 0L),
                citations = citations,
                question = item.optString("question", "").takeIf { it.isNotBlank() },
                failed = item.optBoolean("failed", false),
            )
        }
        return result
    }

    companion object {
        /** 最多保留的会话数，超出时丢弃最旧的（按 `updatedAt`）。 */
        const val MAX_SESSIONS = 50

        /** 旧版单会话迁移出来的会话 id。 */
        const val LEGACY_SESSION_ID = "ray-default"

        /** 新会话 / 空问题的默认标题，与 PC `RAY_NEW_SESSION_TITLE` 一致。 */
        const val NEW_SESSION_TITLE = "新会话"

        /** 标题取首问的前多少字，与 PC `raySessionTitle` 一致。 */
        const val TITLE_LENGTH = 24

        private const val DIR_NAME = "ray"
        private const val SESSIONS_FILE = "sessions.json"
        private const val CURRENT_FILE = "current.json"
        private const val LEGACY_FILE = "thread.json"

        /** 读入时标题的限长（PC `normalize` 用 60）。 */
        private const val TITLE_LIMIT = 60

        private val WHITESPACE = Regex("\\s+")
    }
}
