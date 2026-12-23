package com.mindflow.app.kb

import org.json.JSONArray
import org.json.JSONObject

/**
 * 知识库（资料库）数据模型。
 *
 * 字段与 PC 端 `src/lib/kb-types.ts` 逐字段对齐，JSON 键名保持一致，
 * 便于后续 `/sync-api` 直接复用同一份契约：
 * - [KbMeta]：元数据（体量小，随库一起持久化）；
 * - [KbSource]：一条资料（文件正文 / 图片 / 网页链接都归一到 [KbSource.text]）；
 * - [KbChunk]：检索片段；
 * - [KbMessage]：问答会话消息；[KbCitation]：回答中的引用。
 *
 * 与 PC 的差异：PC 的 `payload`（待解析的原始 Blob）与 `origin`（画布节点来源）
 * 是运行时字段，Android 端不持久化（文件字节交给文件服务，正文解析后只留 text）。
 */

/** 资料类型：text / md / txt / pdf / docx / image / url */
object KbSourceKind {
    const val TEXT = "text"
    const val MD = "md"
    const val TXT = "txt"
    const val PDF = "pdf"
    const val DOCX = "docx"
    const val IMAGE = "image"
    const val URL = "url"

    val ALL = listOf(TEXT, MD, TXT, PDF, DOCX, IMAGE, URL)

    fun isKnown(value: String?): Boolean = value in ALL
}

/** 解析状态：queued / parsing / done / failed */
object KbSourceStatus {
    const val QUEUED = "queued"
    const val PARSING = "parsing"
    const val DONE = "done"
    const val FAILED = "failed"

    val ALL = listOf(QUEUED, PARSING, DONE, FAILED)

    fun isKnown(value: String?): Boolean = value in ALL
}

/** 消息角色：user / assistant */
object KbRole {
    const val USER = "user"
    const val ASSISTANT = "assistant"
}

/** 知识库元信息 */
data class KbMeta(
    val id: String,
    val name: String,
    val description: String,
    val cover: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val sourceCount: Int,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("description", description)
        cover?.let { put("cover", it) }
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("sourceCount", sourceCount)
    }

    companion object {
        fun fromJson(json: JSONObject): KbMeta = KbMeta(
            id = json.getString("id"),
            name = json.getString("name"),
            description = json.optString("description", ""),
            cover = json.optString("cover", "").ifEmpty { null },
            createdAt = json.optLong("createdAt", 0L),
            updatedAt = json.optLong("updatedAt", 0L),
            sourceCount = json.optInt("sourceCount", 0),
        )
    }
}

/**
 * 一条资料。
 *
 * [text] 是解析后的正文（网页 / PDF / docx 都归一到这里）；
 * [fileKey] 是原文件在文件服务中的 key，预览按 URL 读取；
 * [imageDataUrl] 是图片资料的原图（data URL）；
 * [url] 是网页链接；[size] 是原始文件大小；[parsedAt] 是解析完成时间。
 */
data class KbSource(
    val id: String,
    val kbId: String,
    val title: String,
    val kind: String,
    val source: String,
    val tags: List<String>,
    val createdAt: Long,
    val updatedAt: Long,
    val status: String,
    val error: String? = null,
    val warning: String? = null,
    val text: String? = null,
    val fileKey: String? = null,
    val imageDataUrl: String? = null,
    val url: String? = null,
    val size: Long? = null,
    val parsedAt: Long? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kbId", kbId)
        put("title", title)
        put("kind", kind)
        put("source", source)
        put("tags", JSONArray(tags))
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("status", status)
        error?.let { put("error", it) }
        warning?.let { put("warning", it) }
        text?.let { put("text", it) }
        fileKey?.let { put("fileKey", it) }
        imageDataUrl?.let { put("imageDataUrl", it) }
        url?.let { put("url", it) }
        size?.let { put("size", it) }
        parsedAt?.let { put("parsedAt", it) }
    }

    companion object {
        fun fromJson(json: JSONObject): KbSource = KbSource(
            id = json.getString("id"),
            kbId = json.getString("kbId"),
            title = json.getString("title"),
            kind = json.getString("kind"),
            source = json.getString("source"),
            tags = json.optJSONArray("tags")?.let { array ->
                (0 until array.length()).map { array.getString(it) }
            } ?: emptyList(),
            createdAt = json.optLong("createdAt", 0L),
            updatedAt = json.optLong("updatedAt", 0L),
            status = json.getString("status"),
            error = json.optString("error", "").ifEmpty { null },
            warning = json.optString("warning", "").ifEmpty { null },
            text = json.optString("text", "").ifEmpty { null },
            fileKey = json.optString("fileKey", "").ifEmpty { null },
            imageDataUrl = json.optString("imageDataUrl", "").ifEmpty { null },
            url = json.optString("url", "").ifEmpty { null },
            size = json.optLong("size", -1L).takeIf { it >= 0 },
            parsedAt = json.optLong("parsedAt", -1L).takeIf { it >= 0 },
        )
    }
}

/** 检索片段 */
data class KbChunk(
    val id: String,
    val kbId: String,
    val sourceId: String,
    val index: Int,
    val text: String,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kbId", kbId)
        put("sourceId", sourceId)
        put("index", index)
        put("text", text)
    }

    companion object {
        fun fromJson(json: JSONObject): KbChunk = KbChunk(
            id = json.getString("id"),
            kbId = json.getString("kbId"),
            sourceId = json.getString("sourceId"),
            index = json.getInt("index"),
            text = json.getString("text"),
        )
    }
}

/** 回答中的引用 */
data class KbCitation(
    val n: Int,
    val kbId: String,
    val kbName: String,
    val sourceId: String,
    val sourceTitle: String,
    val chunkId: String,
    val snippet: String,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("n", n)
        put("kbId", kbId)
        put("kbName", kbName)
        put("sourceId", sourceId)
        put("sourceTitle", sourceTitle)
        put("chunkId", chunkId)
        put("snippet", snippet)
    }

    companion object {
        fun fromJson(json: JSONObject): KbCitation = KbCitation(
            n = json.getInt("n"),
            kbId = json.getString("kbId"),
            kbName = json.getString("kbName"),
            sourceId = json.getString("sourceId"),
            sourceTitle = json.getString("sourceTitle"),
            chunkId = json.getString("chunkId"),
            snippet = json.getString("snippet"),
        )
    }
}

/** 问答会话消息 */
data class KbMessage(
    val id: String,
    val kbId: String,
    val role: String,
    val content: String,
    val createdAt: Long,
    val citations: List<KbCitation>? = null,
    val scope: List<String>? = null,
    val question: String? = null,
    val failed: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kbId", kbId)
        put("role", role)
        put("content", content)
        put("createdAt", createdAt)
        citations?.let {
            put("citations", JSONArray(it.map { citation -> citation.toJson() }))
        }
        scope?.let { put("scope", JSONArray(it)) }
        question?.let { put("question", it) }
        put("failed", failed)
    }

    companion object {
        fun fromJson(json: JSONObject): KbMessage = KbMessage(
            id = json.getString("id"),
            kbId = json.getString("kbId"),
            role = json.getString("role"),
            content = json.getString("content"),
            createdAt = json.optLong("createdAt", 0L),
            citations = json.optJSONArray("citations")?.let { array ->
                (0 until array.length()).map {
                    KbCitation.fromJson(array.getJSONObject(it))
                }
            },
            scope = json.optJSONArray("scope")?.let { array ->
                (0 until array.length()).map { array.getString(it) }
            },
            question = json.optString("question", "").ifEmpty { null },
            failed = json.optBoolean("failed", false),
        )
    }
}
