package com.mindflow.app.data

import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.LIBRARY_FORMAT
import com.mindflow.core.model.LIBRARY_VERSION
import com.mindflow.core.model.Library
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import org.json.JSONArray
import org.json.JSONObject

/**
 * Library JSON 编解码。
 *
 * 字段与 PC 端 `src/types.ts` / `.mindflow.json` 导出格式保持一致：
 * `format / version / docs / folders / currentDocId / updatedAt`。
 * 读取时兼容：
 * - v4：当前结构；
 * - v3：`kind` + 页面级 `body` + 块上的 `note`，读取时归一为 v4；
 * - v2：只有 docs 的库，全部按导图页面读取；
 * - v1：单文档（只有 root），包装成一个页面。
 *
 * 写入始终使用 v4，不修改 `core:model`，也不引入 Android 专属字段。
 */
object LibraryCodec {

    fun encode(library: Library): String = library.toJson().toString(2)

    fun decode(raw: String): Library? = runCatching {
        val parsed = JSONObject(raw)
        // 兼容 PC 的导出信封：{ app, format, version, library: {...} }
        val payload = parsed.optJSONObject("library") ?: parsed
        val version = if (payload.has("version")) {
            payload.optInt("version", 0)
        } else {
            parsed.optInt("version", 0)
        }
        when {
            version == 3 || version == 4 -> parseLibrary(payload)
            version == 2 -> parseV2(payload)
            version == 1 -> parseV1(payload)
            payload.has("docs") -> parseLibrary(payload)
            else -> null
        }?.normalized()
    }.getOrNull()

    private fun parseLibrary(obj: JSONObject): Library = Library(
        docs = obj.optJSONArray("docs").mapObjects(::parsePage),
        folders = obj.optJSONArray("folders").mapObjects(::parseFolder),
        currentDocId = obj.optNullableString("currentDocId").orEmpty(),
        updatedAt = obj.optLong("updatedAt", 0L),
    )

    private fun parseV2(obj: JSONObject): Library = Library(
        docs = obj.optJSONArray("docs").mapObjects { parsePage(it, defaultView = PageView.Map) },
        folders = emptyList(),
        currentDocId = obj.optNullableString("currentDocId").orEmpty(),
        updatedAt = obj.optLong("updatedAt", 0L),
    )

    private fun parseV1(obj: JSONObject): Library {
        val root = obj.optJSONObject("root") ?: return Library()
        val updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
        val title = root.optNullableString("text")?.trim().orEmpty().ifBlank { "未命名思维导图" }
        val id = "legacy-$updatedAt"
        val block = parseBlock(root) ?: Block(id = "$id-root", text = title)
        val page = Page(
            id = id,
            title = title,
            view = PageView.Map,
            root = block.copy(text = title),
            lastOpenedAt = updatedAt,
            updatedAt = updatedAt,
        )
        return Library(
            docs = listOf(page),
            currentDocId = id,
            updatedAt = updatedAt,
        )
    }

    private fun parsePage(obj: JSONObject, defaultView: PageView? = null): Page? {
        val id = obj.optNullableString("id")?.takeIf { it.isNotBlank() } ?: return null
        val rawView = obj.optNullableString("view")
        val kind = obj.optNullableString("kind")
        val view = when {
            rawView == "document" || kind == "markdown" -> PageView.Document
            rawView == "map" || kind == "mindmap" -> PageView.Map
            defaultView != null -> defaultView
            else -> PageView.Map
        }
        val fallbackTitle = if (view == PageView.Document) "未命名文档" else "未命名思维导图"
        var title = obj.optNullableString("title")?.trim().orEmpty().ifBlank { fallbackTitle }
        var root = obj.optJSONObject("root")?.let(::parseBlock)
            ?: Block(id = "$id-root", text = title)

        if (view == PageView.Document) {
            // v3 的正文在页面级 body；v4 在根块 body。v3 优先。
            val body = obj.optNullableString("body") ?: root.body.orEmpty()
            root = root.copy(text = title, body = body)
        } else {
            val rootText = root.text.trim()
            if (rootText.isNotEmpty()) {
                title = rootText
            } else {
                root = root.copy(text = title)
            }
        }

        val updatedAt = obj.optLong("updatedAt", 0L)
        val lastOpenedAt = if (obj.has("lastOpenedAt") && !obj.isNull("lastOpenedAt")) {
            obj.optLong("lastOpenedAt", updatedAt)
        } else {
            updatedAt
        }
        return Page(
            id = id,
            title = title,
            view = view,
            root = root,
            folderId = obj.optNullableString("folderId")?.takeIf { it.isNotBlank() },
            lastOpenedAt = lastOpenedAt,
            updatedAt = updatedAt,
        )
    }

    private fun parseBlock(obj: JSONObject): Block? {
        val id = obj.optNullableString("id")?.takeIf { it.isNotBlank() } ?: return null
        val body = obj.optNullableString("body") ?: obj.optNullableString("note")
        return Block(
            id = id,
            text = obj.optNullableString("text").orEmpty(),
            collapsed = obj.optBoolean("collapsed", false),
            children = obj.optJSONArray("children").mapObjects(::parseBlock),
            body = body?.takeIf { it.isNotEmpty() },
            noteId = obj.optNullableString("noteId")?.takeIf { it.isNotBlank() },
        )
    }

    private fun parseFolder(obj: JSONObject): Folder? {
        val id = obj.optNullableString("id")?.takeIf { it.isNotBlank() } ?: return null
        return Folder(
            id = id,
            name = obj.optNullableString("name")?.takeIf { it.isNotBlank() } ?: "未命名文件夹",
            parentId = obj.optNullableString("parentId")?.takeIf { it.isNotBlank() },
            createdAt = obj.optLong("createdAt", 0L),
        )
    }

    /**
     * 与 PC `normalize()` 对齐：去重、补标题、修复文件夹引用与 currentDocId。
     * 空库保持空库，不自动塞入示例页面。
     */
    private fun Library.normalized(): Library {
        val seenPages = mutableSetOf<String>()
        val docs = docs.mapNotNull { page ->
            if (!seenPages.add(page.id)) return@mapNotNull null
            val fallback = if (page.view == PageView.Document) "未命名文档" else "未命名思维导图"
            val title = page.title.trim().ifBlank { fallback }
            val rootText = if (page.view == PageView.Document) {
                title
            } else {
                page.root.text.trim().ifBlank { title }
            }
            page.copy(
                title = rootText,
                root = page.root.copy(text = rootText),
            )
        }

        val seenFolders = mutableSetOf<String>()
        val folders = folders.mapNotNull { folder ->
            if (!seenFolders.add(folder.id)) null else folder
        }
        val folderIds = folders.map { it.id }.toSet()
        val cleanedFolders = folders.map { folder ->
            if (folder.parentId != null && folder.parentId !in folderIds) {
                folder.copy(parentId = null)
            } else {
                folder
            }
        }
        val pageIds = docs.map { it.id }.toSet()
        return Library(
            format = LIBRARY_FORMAT,
            version = LIBRARY_VERSION,
            docs = docs.map { page ->
                if (page.folderId != null && page.folderId !in folderIds) {
                    page.copy(folderId = null)
                } else {
                    page
                }
            },
            folders = cleanedFolders,
            currentDocId = currentDocId.takeIf { it in pageIds }.orEmpty(),
            updatedAt = updatedAt,
        )
    }

    private fun Library.toJson(): JSONObject = JSONObject().apply {
        put("format", LIBRARY_FORMAT)
        put("version", LIBRARY_VERSION)
        put("docs", JSONArray().apply { docs.forEach { put(it.toJson()) } })
        put("folders", JSONArray().apply { folders.forEach { put(it.toJson()) } })
        put("currentDocId", currentDocId)
        put("updatedAt", updatedAt)
    }

    private fun Page.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("view", if (view == PageView.Map) "map" else "document")
        put("root", root.toJson())
        folderId?.let { put("folderId", it) }
        lastOpenedAt?.let { put("lastOpenedAt", it) }
        put("updatedAt", updatedAt)
    }

    private fun Block.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        put("collapsed", collapsed)
        put("children", JSONArray().apply { children.forEach { put(it.toJson()) } })
        body?.let { put("body", it) }
        noteId?.let { put("noteId", it) }
    }

    private fun Folder.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        parentId?.let { put("parentId", it) }
        put("createdAt", createdAt)
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return opt(key) as? String
    }

    private inline fun <T> JSONArray?.mapObjects(transform: (JSONObject) -> T?): List<T> {
        if (this == null) return emptyList()
        val result = ArrayList<T>(length())
        for (index in 0 until length()) {
            val item = optJSONObject(index) ?: continue
            transform(item)?.let(result::add)
        }
        return result
    }
}
