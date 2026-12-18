package com.mindflow.app.ray

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * Ray 会话消息。对应 PC `KbMessage` 的字段子集：
 * `role / content / createdAt / citations / question / failed`。
 *
 * 与 PC 一致，失败的回答也保留在会话里并带 `failed`，用于「重试」；
 * 被停止的回答保留已生成的部分内容，但不挂引用。
 */
data class RayMessage(
    val id: String,
    val role: String,
    val content: String,
    val createdAt: Long,
    val citations: List<RayCitation> = emptyList(),
    val question: String? = null,
    val failed: Boolean = false,
) {
    val isUser: Boolean get() = role == "user"
}

/**
 * Ray 会话存储：`filesDir/ray/thread.json`。
 *
 * PC 把会话放在 IndexedDB 的 `messages` 里（`kbId = "ray"`）；Android 没有 IndexedDB，
 * 用与本地库相同的思路存一份 JSON：`AtomicFile` 原子写入、最多保留 200 条，
 * 会话不进库文件，也不进同步载荷。
 */
class RayStore(context: Context) {

    private val dir = File(context.filesDir, "ray")
    private val file = File(dir, "thread.json")
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "mindflow-ray-writer").apply { isDaemon = true }
    }

    fun load(): List<RayMessage> {
        if (!file.exists()) return emptyList()
        return runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
    }

    fun save(messages: List<RayMessage>) {
        val snapshot = messages.takeLast(MAX_MESSAGES)
        writer.execute { runCatching { write(snapshot) } }
    }

    private fun write(messages: List<RayMessage>) {
        dir.mkdirs()
        val atomicFile = AtomicFile(file)
        val output = atomicFile.startWrite()
        try {
            output.write(encode(messages).toByteArray(Charsets.UTF_8))
            output.flush()
            atomicFile.finishWrite(output)
        } catch (error: Throwable) {
            atomicFile.failWrite(output)
            throw error
        }
    }

    private fun encode(messages: List<RayMessage>): String {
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
        return JSONObject().put("version", 1).put("messages", array).toString()
    }

    private fun decode(raw: String): List<RayMessage> {
        val root = JSONObject(raw)
        val array = root.optJSONArray("messages") ?: return emptyList()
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

    private companion object {
        const val MAX_MESSAGES = 200
    }
}
