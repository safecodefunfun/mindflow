package com.mindflow.app.sync

import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.Library
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 与 PC 端真实输出逐字符一致的 golden 用例（fixtures 由 scripts/gen-sync-fixtures.mjs
 * 用 src/lib/vault.ts 真实跑出后生成）：
 * - serialize(library) 的 files / folders / currentPath 必须与 fixture.vault 逐字符一致
 * - parse(vault) 的 docs（id/title/view/path/root/folderPath）必须与 fixture.parsed 一致；
 *   文件夹 id 是随机 UUID，不比对
 */
class VaultCodecGoldenTest {

    private data class Fixture(
        val name: String,
        val library: Library,
        val vault: VaultData,
        val parsed: ParsedGolden,
    )

    private data class ParsedGolden(
        val docs: List<GoldenDoc>,
        val folders: List<String>,
        val currentPath: String,
    )

    private data class GoldenDoc(
        val id: String,
        val title: String,
        val view: PageView,
        val path: String,
        val folderPath: String?,
        val root: Block,
    )

    @Test
    fun `golden fixtures match PC output exactly`() {
        val fixtures = listOf("map-basic", "document-basic", "folders", "note-links", "edge-cases").map(::loadFixture)
        assertTrue("fixtures 至少应有一个", fixtures.isNotEmpty())

        for (fixture in fixtures) {
            val serialized = VaultCodec.serialize(fixture.library)

            // 1) serialize 与 PC 真实输出逐字符一致
            assertEquals("${fixture.name}: version", 1, serialized.version)
            assertEquals("${fixture.name}: files", fixture.vault.files, serialized.files)
            assertEquals("${fixture.name}: folders", fixture.vault.folders.toSet(), serialized.folders.toSet())
            assertEquals("${fixture.name}: folders 顺序", fixture.vault.folders, serialized.folders.sorted())
            assertEquals("${fixture.name}: currentPath", fixture.vault.currentPath, serialized.currentPath)

            // 2) parse 与 fixture.parsed 一致（文件夹 id 是随机的，不比对）
            val parsed = VaultCodec.parse(fixture.vault)
            val currentExpected = fixture.parsed.docs.first { it.path == fixture.parsed.currentPath }
            assertEquals("${fixture.name}: currentDocId", currentExpected.id, parsed.currentDocId)
            assertEquals(
                "${fixture.name}: folders 路径集合",
                fixture.parsed.folders.toSet(),
                parsed.folders.map { folderPathOf(parsed.folders, it.id) }.toSet(),
            )
            assertEquals(
                "${fixture.name}: folders 路径顺序",
                fixture.parsed.folders,
                parsed.folders.map { folderPathOf(parsed.folders, it.id) }.mapNotNull { it }.sorted(),
            )

            val parsedById = parsed.docs.associateBy { it.id }
            assertEquals(
                "${fixture.name}: docs 数量",
                fixture.parsed.docs.map { it.id }.toSet(),
                parsedById.keys.toSet(),
            )
            for (expected in fixture.parsed.docs) {
                val actual = parsedById.getValue(expected.id)
                assertEquals("${fixture.name}: ${expected.id} title", expected.title, actual.title)
                assertEquals("${fixture.name}: ${expected.id} view", expected.view, actual.view)
                // 期望路径必须对应 vault 里 frontmatter id 相同的文件（golden 自洽）
                val fileForExpected = fixture.vault.files.entries.first { entry ->
                    Regex("^id: ${regexEscape(expected.id)}$", RegexOption.MULTILINE).containsMatchIn(entry.value)
                }
                assertEquals("${fixture.name}: ${expected.id} path", expected.path, fileForExpected.key)
                assertEquals("${fixture.name}: ${expected.id} root", expected.root, actual.root)
                assertEquals(
                    "${fixture.name}: ${expected.id} folderPath",
                    expected.folderPath,
                    folderPathOf(parsed.folders, actual.folderId),
                )
            }
        }
    }

    /* ---------------------------------------------------------------- 加载 */

    private fun loadFixture(name: String): Fixture {
        val raw = javaClass.getResource("/vault/$name.json")?.readText()
            ?: error("缺少 golden fixture: /vault/$name.json")
        val obj = JSONObject(raw)
        return Fixture(
            name = obj.getString("name"),
            library = parseGoldenLibrary(obj.getJSONObject("library")),
            vault = VaultData.fromJson(obj.getJSONObject("vault")),
            parsed = parseGoldenParsed(obj.getJSONObject("parsed")),
        )
    }

    private fun parseGoldenLibrary(obj: JSONObject): Library = Library(
        format = "mindflow-library",
        version = obj.getInt("version"),
        docs = obj.optJSONArray("docs").mapGoldenPages(),
        folders = obj.optJSONArray("folders").mapGoldenFolders(),
        currentDocId = obj.getString("currentDocId"),
        updatedAt = obj.getLong("updatedAt"),
    )

    private fun parseGoldenParsed(obj: JSONObject): ParsedGolden = ParsedGolden(
        docs = obj.optJSONArray("docs").mapGoldenDocs(),
        folders = obj.optJSONArray("folders").let { array ->
            (0 until array.length()).map { array.getString(it) }
        },
        currentPath = obj.getString("currentPath"),
    )

    private fun JSONArray.mapGoldenPages(): List<Page> = (0 until length()).map { index ->
        val page = getJSONObject(index)
        Page(
            id = page.getString("id"),
            title = page.getString("title"),
            view = if (page.getString("view") == "document") PageView.Document else PageView.Map,
            root = page.getJSONObject("root").toBlock(),
            folderId = page.optString("folderId").takeIf { it.isNotEmpty() },
            lastOpenedAt = page.optLong("lastOpenedAt", 0L).takeIf { it != 0L },
            updatedAt = page.optLong("updatedAt", 0L),
        )
    }

    private fun JSONArray.mapGoldenDocs(): List<GoldenDoc> = (0 until length()).map { index ->
        val doc = getJSONObject(index)
        GoldenDoc(
            id = doc.getString("id"),
            title = doc.getString("title"),
            view = if (doc.getString("view") == "document") PageView.Document else PageView.Map,
            path = doc.getString("path"),
            folderPath = doc.optString("folderPath").takeIf { it.isNotEmpty() },
            root = doc.getJSONObject("root").toBlock(),
        )
    }

    private fun JSONArray.mapGoldenFolders(): List<Folder> = (0 until length()).map { index ->
        val folder = getJSONObject(index)
        Folder(
            id = folder.getString("id"),
            name = folder.getString("name"),
            parentId = folder.optString("parentId").takeIf { it.isNotEmpty() },
            createdAt = folder.optLong("createdAt", 0L),
        )
    }

    private fun JSONObject.toBlock(): Block = Block(
        id = getString("id"),
        text = getString("text"),
        collapsed = optBoolean("collapsed", false),
        children = (optJSONArray("children") ?: JSONArray()).mapGoldenBlocks(),
        body = optString("body").takeIf { it.isNotEmpty() },
        noteId = optString("noteId").takeIf { it.isNotEmpty() },
    )

    private fun JSONArray.mapGoldenBlocks(): List<Block> = (0 until length()).map { getJSONObject(it).toBlock() }

    /** 正则元字符转义（fixture id 不含特殊字符，这里保持与 PC 正则一致的安全写法）。 */
    private fun regexEscape(value: String): String =
        value.replace("\\", "\\\\").replace(".", "\\.")

    /** 与 VaultCodec.folderPathOf 相同的路径推导（测试内独立实现，避免依赖实现细节）。 */
    private fun folderPathOf(folders: List<Folder>, id: String?): String? {
        if (id == null) return null
        val parts = ArrayList<String>()
        val seen = HashSet<String>()
        var current = folders.firstOrNull { it.id == id }
        while (current != null && seen.add(current.id)) {
            parts.add(0, current.name)
            current = current.parentId?.let { parentId -> folders.firstOrNull { it.id == parentId } }
        }
        return parts.joinToString("/").ifEmpty { null }
    }
}
