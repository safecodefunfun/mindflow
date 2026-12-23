package com.mindflow.app.data

import com.mindflow.app.sync.VaultCodec
import com.mindflow.app.sync.VaultData
import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.LIBRARY_FORMAT
import com.mindflow.core.model.LIBRARY_VERSION
import com.mindflow.core.model.Library
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 库文件导入导出。
 *
 * 格式与 PC 端逐条对齐：
 * - `.mindflow.json`：PC `src/lib/library.ts` 的 `makeLibraryFile` / `parseLibraryFile`；
 *   导出为**无信封**的 v4 库 JSON（`format / version / docs / folders / currentDocId / updatedAt`），
 *   导入同时兼容 PC 的带信封导出 `{ app, format, version, exportedAt, library: {...} }`
 *   以及 v3 / v2 / v1 旧结构（迁移逻辑复用 [LibraryCodec]）。
 * - Markdown 库 zip：PC `src/lib/vault-zip.ts` 的 `makeVaultZip` / `parseVaultZip`；
 *   每页一个 `.md`，目录即文件夹，`mindflow.json` 只记录当前页面与空文件夹。
 * - 合并 / 覆盖导入：PC `mergeLibraries()` 与 `App.tsx` 的 `importLibraryFile()`。
 *
 * 纯 Kotlin + `org.json` + `java.util.zip`，不依赖 Android Context。
 */
object LibraryTransfer {

    /** zip 内的元信息文件名（与 PC `vault-zip.ts` 一致）。 */
    const val VAULT_META_NAME: String = "mindflow.json"

    private const val VAULT_APP: String = "MindFlow"
    private const val VAULT_FORMAT: String = "mindflow-markdown-vault"
    private const val VAULT_VERSION: Int = 1

    private const val FALLBACK_MAP_TITLE: String = "未命名思维导图"
    private const val FALLBACK_DOC_TITLE: String = "未命名文档"

    private val isoFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    /* ---------------------------------------------------------------- JSON 库文件 */

    /**
     * 导出 `.mindflow.json`：无信封的 v4 库 JSON（与 PC 导出一致）。
     *
     * PC 的 `makeLibraryFile()` 会额外包一层 `{ app, format, version, exportedAt, library }`
     * 信封；Android 端按任务约定导出裸库 JSON，导入时两种都能读（见 [parseJson]）。
     */
    fun exportJson(library: Library): String = LibraryCodec.encode(library)

    /**
     * 解析导入的 JSON。兼容：
     * - 无信封 v4 库（`{format,version,docs,folders,...}`）
     * - PC 的带信封导出（`{format,version,library:{...}}`）
     * - v3 / v2 / v1 旧结构（复用 [LibraryCodec] 的迁移）
     *
     * 失败（非 JSON、结构不合法、空内容）返回 null。
     */
    fun parseJson(text: String): Library? = LibraryCodec.decode(text)

    /* ---------------------------------------------------------------- Markdown 库 zip */

    /**
     * 导出 Markdown 库 zip：每页一个 `.md`，目录即文件夹，含 `mindflow.json` 元信息。
     *
     * 对应 PC `makeVaultZip()`：页面与目录结构交给 [VaultCodec.serialize] 生成，
     * 这里只负责打包（UTF-8、DEFLATE）并写入元信息。
     */
    fun exportVaultZip(library: Library): ByteArray {
        val vault = VaultCodec.serialize(library)
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for ((path, content) in vault.files) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val meta = JSONObject().apply {
                put("app", VAULT_APP)
                put("format", VAULT_FORMAT)
                put("version", VAULT_VERSION)
                put("currentPath", vault.currentPath)
                put("folders", JSONArray().apply { vault.folders.forEach { put(it) } })
                put("exportedAt", isoFormat.format(Instant.now()))
            }
            zip.putNextEntry(ZipEntry(VAULT_META_NAME))
            zip.write(meta.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return output.toByteArray()
    }

    /**
     * 解析 Markdown 库 zip；失败返回 null。
     *
     * 对应 PC `parseVaultZip()`：收集所有 `.md` 条目（目录条目忽略，去掉开头 `/`），
     * 读 `mindflow.json` 里的 `folders` / `currentPath`，再交给 [VaultCodec.parse]。
     * 压缩包里没有 `.md` 页面时返回 null（PC 在此抛错）。
     */
    fun parseVaultZip(bytes: ByteArray): Library? = runCatching {
        val files = LinkedHashMap<String, String>()
        var meta: JSONObject? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                val content = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
                when {
                    name == VAULT_META_NAME -> meta = runCatching { JSONObject(content) }.getOrNull()
                    name.lowercase().endsWith(".md") -> files[name.trimStart('/')] = content.removePrefix("\uFEFF")
                }
            }
        }
        if (files.isEmpty()) return@runCatching null
        val folders = meta?.optJSONArray("folders")?.let { array ->
            (0 until array.length()).mapNotNull { index -> array.opt(index) as? String }
        } ?: emptyList()
        val currentPath = meta?.optString("currentPath").orEmpty()
        VaultCodec.parse(
            VaultData(
                version = VAULT_VERSION,
                files = files,
                folders = folders,
                currentPath = currentPath,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }.getOrNull()

    /* ---------------------------------------------------------------- 合并 / 覆盖导入 */

    /**
     * 合并导入：保留 [base] 现有内容，把 [incoming] 的页面 / 文件夹追加进来。
     *
     * 逐条对齐 PC `mergeLibraries()`：
     * 1. 导入的页面 id、块 id、文件夹 id **一律重新分配**（PC 无条件换 id，
     *    不是「冲突才换」），避免与当前库撞 id；
     * 2. 块的 `noteId` 按页面 id 映射改写，指向库外页面时丢弃该关联；
     * 3. 页面 / 文件夹的 `folderId` / `parentId` 按映射改写，找不到就置空；
     * 4. 导入页面的 `updatedAt` 刷新为当前时间；
     * 5. 最后跑一遍 [ensureUniqueDocTitles]：标题重名时按 PC 规则追加 ` 2`、` 3`…
     *    （先出现的保持原名，后出现的加序号），并同步根块文本。
     *
     * 返回合并后的新库，不修改入参。
     */
    fun merge(base: Library, incoming: Library): Library {
        val now = System.currentTimeMillis()

        val docIdMap = HashMap<String, String>()
        val nodeIdMaps = HashMap<String, Map<String, String>>()
        for (doc in incoming.docs) {
            docIdMap[doc.id] = VaultCodec.uid()
            val nodeIds = HashMap<String, String>()
            walkNodes(doc.root) { node -> nodeIds[node.id] = VaultCodec.uid() }
            nodeIdMaps[doc.id] = nodeIds
        }

        val folderIdMap = HashMap<String, String>()
        for (folder in incoming.folders) folderIdMap[folder.id] = VaultCodec.uid()

        val folders = incoming.folders.map { folder ->
            folder.copy(
                id = folderIdMap.getValue(folder.id),
                parentId = folder.parentId?.let { folderIdMap[it] },
            )
        }

        val clones = incoming.docs.map { doc ->
            doc.copy(
                id = docIdMap.getValue(doc.id),
                folderId = doc.folderId?.let { folderIdMap[it] },
                root = cloneNode(doc.root, nodeIdMaps.getValue(doc.id), docIdMap),
                updatedAt = now,
            )
        }

        // 与 PC 一致：优先保留当前库当前页，否则回落到第一页
        val currentDocId = if (base.docs.any { it.id == base.currentDocId }) {
            base.currentDocId
        } else {
            base.docs.firstOrNull()?.id.orEmpty()
        }

        return ensureUniqueDocTitles(
            Library(
                format = LIBRARY_FORMAT,
                version = LIBRARY_VERSION,
                docs = base.docs + clones,
                folders = base.folders + folders,
                currentDocId = currentDocId,
                updatedAt = now,
            ),
        )
    }

    /**
     * 覆盖导入：用 [incoming] 替换 [base] 的全部页面与文件夹，
     * 但保留 [base] 的 `currentDocId`（若其页面仍存在）。
     *
     * 对应 PC `App.tsx` 的 `importLibraryFile(mode = 'overwrite')`：
     * 直接采用导入的库，仅当 `currentDocId` 指向的页面不存在时回落到第一页。
     * 覆盖导入不重新分配 id（PC 同样不换），id 冲突由调用方自行保证。
     */
    fun replace(base: Library, incoming: Library): Library {
        val pageIds = incoming.docs.map { it.id }.toSet()
        val currentDocId = when {
            base.currentDocId in pageIds -> base.currentDocId
            incoming.currentDocId in pageIds -> incoming.currentDocId
            else -> incoming.docs.firstOrNull()?.id.orEmpty()
        }
        return incoming.copy(
            format = LIBRARY_FORMAT,
            version = LIBRARY_VERSION,
            currentDocId = currentDocId,
            updatedAt = System.currentTimeMillis(),
        )
    }

    /* ---------------------------------------------------------------- 内部工具 */

    /** 与 PC `walkNodes` 对应：先序遍历块树。 */
    private fun walkNodes(node: Block, visit: (Block) -> Unit) {
        visit(node)
        node.children.forEach { walkNodes(it, visit) }
    }

    /** 与 PC `cloneNode` 对应：换块 id，并按页面 id 映射改写笔记关联。 */
    private fun cloneNode(node: Block, nodeIds: Map<String, String>, docIdMap: Map<String, String>): Block {
        val noteId = node.noteId?.let { docIdMap[it] }
        return Block(
            id = nodeIds[node.id] ?: VaultCodec.uid(),
            text = node.text,
            collapsed = node.collapsed,
            children = node.children.map { cloneNode(it, nodeIds, docIdMap) },
            body = node.body,
            noteId = noteId,
        )
    }

    /** 与 PC `titleOfDoc` 对应。 */
    private fun titleOfDoc(doc: Page): String = doc.title.trim().ifBlank {
        if (doc.view == PageView.Document) FALLBACK_DOC_TITLE else FALLBACK_MAP_TITLE
    }

    /**
     * 与 PC `ensureUniqueDocTitles` 对应：全库标题去重，重名追加 ` 2`、` 3`…，
     * 并同步根块文本（导图页标题始终跟随根节点文本）。
     */
    private fun ensureUniqueDocTitles(library: Library): Library {
        val used = HashSet<String>()
        val docs = library.docs.map { doc ->
            val base = titleOfDoc(doc)
            var title = base
            var index = 2
            while (used.contains(title)) {
                title = "$base $index"
                index += 1
            }
            used.add(title)
            if (doc.title == title && doc.root.text == title) {
                doc
            } else {
                doc.copy(title = title, root = doc.root.copy(text = title))
            }
        }
        return if (docs == library.docs) {
            library
        } else {
            library.copy(docs = docs, updatedAt = System.currentTimeMillis())
        }
    }
}
