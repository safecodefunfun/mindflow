package com.mindflow.app.sync

import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.Library
import com.mindflow.core.model.LIBRARY_FORMAT
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import java.net.URLDecoder
import java.util.UUID

/**
 * Markdown 库编解码：把「页面 / 文件夹」统一成文件系统语义。
 *
 * 与 PC 端 `src/lib/vault.ts` 逐行对齐（serializeLibrary / parseLibrary），
 * 保证 Android 与 PC 同步出的 Markdown 逐字符一致：
 * - 导图页：结构是标准嵌套列表；根正文与块正文用注释块保存
 * - 文档页：正文是普通 Markdown；页面结构用 `<!--outline-->` 注释块保存
 * - frontmatter 保存页面 id、默认视图、折叠状态等运行时信息
 * - 文件夹 id 由 UUID 生成（PC 用时间戳 id；id 不参与同步比对，
 *   parseLibrary 总能还原页面 id 与文件夹路径）
 */
object VaultCodec {

    const val VAULT_VERSION: Int = 1

    private const val SAFE_FALLBACK = "未命名页面"

    /** 与 PC `uid()` 对应；文件夹 id 与缺 id 的块用随机 UUID 补齐。 */
    fun uid(): String = UUID.randomUUID().toString()

    /* ---------------------------------------------------------------- 序列化 */

    /**
     * Library v4 → VaultData。文件名规则与 PC 完全一致：
     * `safeName` 替换特殊字符并截断到 80 字，同目录重名追加序号。
     */
    fun serialize(library: Library): VaultData {
        val folderPaths = HashMap<String, String>()
        for (folder in library.folders) folderPaths[folder.id] = folderPathOf(folder.id, library.folders)

        val files = LinkedHashMap<String, String>()
        val docPaths = HashMap<String, String>()
        val used = HashSet<String>()
        for (doc in library.docs) {
            val dir = doc.folderId?.let { folderPaths[it] }.orEmpty()
            val base = safeName(
                if (doc.title.isNotEmpty()) doc.title else doc.root.text.ifEmpty { SAFE_FALLBACK },
            )
            var name = base
            var suffix = 2
            while (used.contains("$dir/$name.md")) {
                name = "$base ${suffix}"
                suffix++
            }
            used.add("$dir/$name.md")
            val path = if (dir.isNotEmpty()) "$dir/$name.md" else "$name.md"
            docPaths[doc.id] = path
            files[path] = ""
        }
        for (doc in library.docs) {
            val path = docPaths[doc.id] ?: continue
            files[path] = serializePage(doc, docPaths)
        }

        val folders = LinkedHashSet<String>()
        for (path in files.keys) {
            var acc = ""
            for (part in path.split("/").dropLast(1)) {
                acc = if (acc.isEmpty()) part else "$acc/$part"
                folders.add(acc)
            }
        }
        for (path in folderPaths.values) if (path.isNotEmpty()) folders.add(path)

        return VaultData(
            version = VAULT_VERSION,
            files = files,
            folders = folders.toList(),
            currentPath = docPaths[library.currentDocId] ?: files.keys.firstOrNull() ?: "",
            updatedAt = System.currentTimeMillis(),
        )
    }

    /* ---------------------------------------------------------------- 解析 */

    /**
     * VaultData → Library v4。文件夹 id 为随机 UUID（不与 PC 一致，
     * 但页面 id / 标题 / 视图 / 正文块 / 折叠状态 / 文件夹路径全部还原），
     * 节点关联笔记先按文件路径匹配，失败再按标题兜底。
     */
    fun parse(vault: VaultData): Library {
        val now = System.currentTimeMillis()
        val entries = vault.files.map { (path, content) -> path to parsePage(content, path, now) }

        val pathToId = LinkedHashMap<String, String>()
        val titleToId = LinkedHashMap<String, String>()
        for ((path, page) in entries) {
            pathToId[path] = page.id
            if (!titleToId.containsKey(page.title)) titleToId[page.title] = page.id
        }

        // 文件夹：文件所在目录 + 显式的空目录
        val dirs = LinkedHashSet<String>(vault.folders)
        for (path in vault.files.keys) {
            var acc = ""
            for (part in path.split("/").dropLast(1)) {
                acc = if (acc.isEmpty()) part else "$acc/$part"
                dirs.add(acc)
            }
        }
        val folderIdByPath = HashMap<String, String>()
        val folders = ArrayList<Folder>()
        // 按路径深度排序，保证父目录先于子目录拿到 id（与 PC 一致）
        for (dir in dirs.sortedBy { it.split("/").size }) {
            val parts = dir.split("/")
            val id = uid()
            folderIdByPath[dir] = id
            val parentPath = parts.dropLast(1).joinToString("/")
            folders.add(
                Folder(
                    id = id,
                    name = parts.last(),
                    parentId = if (parentPath.isNotEmpty()) folderIdByPath[parentPath] else null,
                    createdAt = now,
                ),
            )
        }

        val docs = entries.map { (path, page) ->
            val dir = path.split("/").dropLast(1).joinToString("/")
            val root = Block(
                id = page.id,
                text = page.title,
                collapsed = false,
                children = page.blocks.map { block -> withCollapsed(block, page.collapsed) },
                body = page.body?.takeIf { it.isNotEmpty() },
            )
            Page(
                id = page.id,
                title = page.title,
                view = page.view,
                root = root,
                folderId = dir.takeIf { it.isNotEmpty() }?.let { folderIdByPath[it] },
                lastOpenedAt = page.lastOpenedAt,
                updatedAt = page.updatedAt ?: now,
            )
        }

        // 解析节点与笔记的关联：先按文件路径匹配，失败再按标题兜底
        val resolvedDocs = docs.map { doc -> doc.copy(root = resolveNoteLinks(doc.root, pathToId, titleToId)) }

        return Library(
            format = LIBRARY_FORMAT,
            version = 4,
            docs = resolvedDocs,
            folders = folders,
            currentDocId = pathToId[vault.currentPath] ?: docs.firstOrNull()?.id ?: "",
            updatedAt = vault.updatedAt,
        )
    }

    /* ---------------------------------------------------------------- 名称与转义 */

    /** 文件名不能带路径分隔符等特殊字符（与 PC `safeName` 一致）。 */
    private fun safeName(value: String): String {
        val replaced = value
            .replace(Regex("[\\\\/:*?\"<>|]"), "／")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(80)
        return replaced.ifEmpty { SAFE_FALLBACK }
    }

    /** HTML 注释里不能出现 `-->`，转义后再写。 */
    private fun escapeComment(text: String): String = text.replace("-->", "--\\>")

    private fun unescapeComment(text: String): String = text.replace("--\\>", "-->")

    /** 块标题里的换行在列表行里用 `<br>` 表示。 */
    private fun inlineText(text: String): String = text.replace("\n", "<br>")

    /** 读回时把 `<br>` 还原成换行（PC 的真实行为，包括 `<br/>` 与大小写）。 */
    private fun blockText(text: String): String =
        Regex("<br\\s*/?>", RegexOption.IGNORE_CASE).replace(text, "\n")

    private fun folderPathOf(folderId: String, folders: List<Folder>): String {
        val parts = ArrayList<String>()
        val seen = HashSet<String>()
        var current = folders.firstOrNull { it.id == folderId }
        while (current != null && seen.add(current.id)) {
            parts.add(0, safeName(current.name))
            current = current.parentId?.let { parentId -> folders.firstOrNull { it.id == parentId } }
        }
        return parts.joinToString("/")
    }

    /* ---------------------------------------------------------------- 序列化细节 */

    private fun serializeBlock(
        node: Block,
        depth: Int,
        lines: ArrayList<String>,
        notePathById: Map<String, String>,
    ) {
        val pad = "  ".repeat(depth)
        val meta = ArrayList<String>()
        meta.add("b:${node.id}")
        if (node.collapsed && node.children.isNotEmpty()) meta.add("c")
        val label = inlineText(node.text.trim())
        val notePath = node.noteId?.let { notePathById[it] }
        // 关联笔记的节点写成 Markdown 链接，读回时据此恢复关联
        val content = if (notePath != null) "[$label]($notePath)" else label
        lines.add("$pad- $content <!--${meta.joinToString(" ")}-->")

        val body = node.body?.trimEnd()
        if (!body.isNullOrEmpty()) {
            lines.add("$pad  <!--note")
            for (line in body.split("\n")) lines.add("$pad  ${escapeComment(line)}")
            lines.add("$pad  -->")
        }
        for (child in node.children) serializeBlock(child, depth + 1, lines, notePathById)
    }

    private fun serializePage(page: Page, notePathById: Map<String, String>): String {
        val collapsed = ArrayList<String>()
        fun walk(node: Block) {
            if (node.collapsed && node.children.isNotEmpty()) collapsed.add(node.id)
            node.children.forEach { walk(it) }
        }
        walk(page.root)

        val lines = ArrayList<String>()
        lines.add("---")
        lines.add("id: ${page.id}")
        lines.add("view: ${if (page.view == PageView.Document) "document" else "map"}")
        if (page.updatedAt != 0L) lines.add("updated: ${page.updatedAt}")
        if (page.lastOpenedAt != null && page.lastOpenedAt != 0L) {
            lines.add("opened: ${page.lastOpenedAt}")
        }
        if (collapsed.isNotEmpty()) lines.add("collapsed: ${collapsed.joinToString(" ")}")
        lines.add("---")
        lines.add("")
        val headingSource = page.root.text.trim().ifEmpty { page.title.ifEmpty { SAFE_FALLBACK } }
        lines.add("# ${inlineText(headingSource.replace("\n", " "))}")
        lines.add("")

        val body = page.root.body?.trimEnd()
        val outline = ArrayList<String>()
        for (child in page.root.children) serializeBlock(child, 0, outline, notePathById)

        return if (page.view == PageView.Document) {
            // 文档页：正文就是标准 Markdown，结构放进注释块
            if (!body.isNullOrEmpty()) {
                lines.add(body!!)
                lines.add("")
            }
            if (outline.isNotEmpty()) {
                lines.add("<!--outline")
                outline.forEach { lines.add(it) }
                lines.add("-->")
                lines.add("")
            }
            lines.joinToString("\n").trimEnd() + "\n"
        } else {
            // 导图页：结构就是标准嵌套列表，根正文放进注释块
            if (!body.isNullOrEmpty()) {
                lines.add("<!--body")
                for (line in body!!.split("\n")) lines.add(escapeComment(line))
                lines.add("-->")
                lines.add("")
            }
            lines.addAll(outline)
            lines.joinToString("\n").trimEnd() + "\n"
        }
    }

    /* ---------------------------------------------------------------- 解析细节 */

    private class ParsedNode(
        var id: String,
        var text: String,
        var collapsed: Boolean,
        val children: ArrayList<ParsedNode> = ArrayList(),
        var body: String? = null,
        var noteId: String? = null,
    )

    private data class ParsedPage(
        val id: String,
        val title: String,
        val view: PageView,
        val updatedAt: Long?,
        val lastOpenedAt: Long?,
        val body: String,
        val blocks: List<Block>,
        val collapsed: Set<String>,
    )

    private val metaComment = Regex("<!--([^>]*?)-->\\s*$")
    private val blockIdMarker = Regex("(^|\\s)b:")
    private val noteLink = Regex("^\\[([^\\]]*)\\]\\(([^)]+\\.md)\\)$")
    private val wikiRef = Regex("^\\[\\[([^\\]]+?)(?:#([^\\]\\s]+))?\\]\\]$")
    private val listItem = Regex("^(\\s*)[-*+] (.*)$")
    private val whitespace = Regex("\\s+")

    private fun parseItem(raw: String): ParsedNode {
        var content = raw
        var id: String? = null
        var collapsed = false
        val meta = metaComment.find(raw)
        if (meta != null && blockIdMarker.containsMatchIn(meta.groupValues[1])) {
            content = raw.substring(0, meta.range.first).trimEnd()
            for (token in meta.groupValues[1].trim().split(whitespace)) {
                if (token.startsWith("b:")) id = token.substring(2)
                else if (token == "c") collapsed = true
            }
        }

        val node = ParsedNode(id = id ?: uid(), text = "", collapsed = collapsed)
        // 关联笔记写成 [标题](页面.md)，读回时恢复为 noteId
        val noteLinkMatch = noteLink.find(content)
        if (noteLinkMatch != null) {
            node.text = blockText(noteLinkMatch.groupValues[1].trim())
            node.noteId = "@${noteLinkMatch.groupValues[2]}"
            return node
        }
        // 旧版 [[页面]] / [[页面#块]] 引用降级为普通文字
        val ref = wikiRef.find(content)
        if (ref != null) {
            node.text = blockText(ref.groupValues[1].trim())
            return node
        }
        node.text = blockText(content.trim())
        return node
    }

    private fun parseOutline(lines: List<String>): List<Block> {
        val result = ArrayList<ParsedNode>()
        val stack = ArrayList<Pair<Int, ParsedNode>>()
        var last: ParsedNode? = null
        var index = 0

        while (index < lines.size) {
            val raw = lines[index]
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                index++
                continue
            }
            if (trimmed.startsWith("<!--note")) {
                val indent = raw.length - raw.trimStart().length
                val note = ArrayList<String>()
                index++
                while (index < lines.size && lines[index].trim() != "-->") {
                    note.add(unescapeComment(lines[index].substring(indent)))
                    index++
                }
                index++
                val body = note.joinToString("\n").trimEnd()
                if (body.isNotEmpty() && last != null) last!!.body = body
                continue
            }
            val item = listItem.find(raw)
            if (item == null) {
                index++
                continue
            }
            val indent = item.groupValues[1].length
            val block = parseItem(item.groupValues[2])
            while (stack.isNotEmpty() && stack.last().first >= indent) stack.removeAt(stack.lastIndex)
            val parent = stack.lastOrNull()?.second
            if (parent != null) parent.children.add(block) else result.add(block)
            stack.add(indent to block)
            last = block
            index++
        }
        return result.map(::toBlock)
    }

    private fun toBlock(node: ParsedNode): Block = Block(
        id = node.id,
        text = node.text,
        collapsed = node.collapsed,
        children = node.children.map(::toBlock),
        body = node.body?.takeIf { it.isNotEmpty() },
        noteId = node.noteId,
    )

    private fun parsePage(md: String, path: String, now: Long): ParsedPage {
        val lines = md.replace(Regex("\r\n?"), "\n").split("\n")
        var index = 0
        val front = LinkedHashMap<String, String>()
        if (lines.getOrNull(0)?.trim() == "---") {
            index = 1
            while (index < lines.size && lines[index].trim() != "---") {
                val line = lines[index]
                val at = line.indexOf(':')
                if (at > 0) front[line.substring(0, at).trim()] = line.substring(at + 1).trim()
                index++
            }
            index++
        }

        val fileTitle = path.substringAfterLast('/').removeSuffix(".md").ifEmpty { SAFE_FALLBACK }
        var title = fileTitle
        while (index < lines.size && lines[index].trim().isEmpty()) index++
        if (lines.getOrNull(index)?.startsWith("# ") == true) {
            title = blockText(lines[index].substring(2).trim()).ifEmpty { fileTitle }
            index++
        }

        val view = if (front["view"] == "document") PageView.Document else PageView.Map
        val collapsed = front["collapsed"]?.split(whitespace)?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()
        val rest = lines.drop(index)

        val bodyLines = ArrayList<String>()
        var bodyComment: List<String>? = null
        var outlineLines: List<String>? = null
        var i = 0
        while (i < rest.size) {
            val line = rest[i]
            val trimmed = line.trim()
            if (trimmed == "<!--outline") {
                val collected = ArrayList<String>()
                i++
                // 只认行首的闭合标记：块笔记的 --> 是缩进的，不能提前结束 outline
                while (i < rest.size && rest[i] != "-->") {
                    collected.add(rest[i])
                    i++
                }
                outlineLines = collected
                i++
                continue
            }
            if (trimmed == "<!--body") {
                val collected = ArrayList<String>()
                i++
                while (i < rest.size && rest[i] != "-->") {
                    collected.add(unescapeComment(rest[i]))
                    i++
                }
                bodyComment = collected
                i++
                continue
            }
            bodyLines.add(line)
            i++
        }

        val blocks = outlineLines?.let { parseOutline(it) }
            ?: if (view == PageView.Map) parseOutline(bodyLines) else emptyList()
        val body = (if (view == PageView.Document) bodyLines.joinToString("\n") else bodyComment?.joinToString("\n").orEmpty())
            .trim()

        return ParsedPage(
            id = front["id"]?.takeIf { it.isNotEmpty() } ?: uid(),
            title = title.trim().ifEmpty { SAFE_FALLBACK },
            view = view,
            updatedAt = front["updated"]?.toLongOrNull(),
            lastOpenedAt = front["opened"]?.toLongOrNull(),
            body = body,
            blocks = blocks,
            collapsed = collapsed,
        )
    }

    /** 把折叠集合应用到块树（PC 只对块树应用，根块折叠状态不还原）。 */
    private fun withCollapsed(block: Block, collapsed: Set<String>): Block {
        val children = block.children.map { withCollapsed(it, collapsed) }
        val nextCollapsed = block.id in collapsed
        return if (nextCollapsed == block.collapsed && children == block.children) {
            block
        } else {
            block.copy(collapsed = nextCollapsed, children = children)
        }
    }

    private fun decodeURIComponent(value: String): String = try {
        // decodeURIComponent 不把 '+' 当空格，先把 '+' 编码再交给 URLDecoder
        URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
    } catch (error: Exception) {
        value
    }

    private fun resolveNoteLinks(
        node: Block,
        pathToId: Map<String, String>,
        titleToId: Map<String, String>,
    ): Block {
        val children = node.children.map { resolveNoteLinks(it, pathToId, titleToId) }
        val noteId = node.noteId
        val nextNoteId = when {
            noteId == null -> null
            !noteId.startsWith("@") -> noteId
            else -> {
                val link = noteId.substring(1)
                val title = link.removeSuffix(".md").substringAfterLast('/').ifEmpty { link }
                val target =
                    pathToId[link] ?: pathToId[decodeURIComponent(link)] ?: titleToId[title] ?: titleToId[decodeURIComponent(title)]
                target
            }
        }
        return if (children == node.children && nextNoteId == node.noteId) {
            node
        } else {
            node.copy(children = children, noteId = nextNoteId)
        }
    }
}
