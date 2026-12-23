package com.mindflow.app.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `BlockType` / `NoteMode` 的纯逻辑测试。
 *
 * 对应 PC `src/lib/note-blocks.ts` 的 `SLASH_ITEMS` / `filterSlashItems` 与
 * `src/lib/note-mode.ts` 的 `NOTE_MODE_LABELS`，逐项校验映射没有漂移。
 */
class NoteBlocksTest {

    @Test
    fun `slash catalog has 21 items matching PC`() {
        assertEquals(21, BlockType.all.size)
        assertEquals(15, BlockType.all.count { it.group == BlockGroup.Basic })
        assertEquals(6, BlockType.all.count { it.group == BlockGroup.Media })
    }

    @Test
    fun `ids match PC slash item ids`() {
        val expected = listOf(
            "text", "h1", "h2", "h3", "h4", "ul", "ol", "todo", "toggle", "page",
            "callout", "quote", "table", "divider", "link-page",
            "image", "video", "audio", "code", "file", "bookmark",
        )
        assertEquals(expected, BlockType.all.map { it.id })
    }

    @Test
    fun `filter matches PC behaviour`() {
        // 空查询返回全部
        assertEquals(BlockType.all, BlockType.filter(""))
        assertEquals(BlockType.all, BlockType.filter("   "))

        // 名称子串
        assertEquals(listOf(BlockType.H1), BlockType.filter("标题 1"))
        // 关键字子串（拼音）
        assertEquals(listOf(BlockType.Todo), BlockType.filter("daiban"))
        // 英文关键字
        assertTrue(BlockType.filter("table").contains(BlockType.Table))
        // 无命中
        assertTrue(BlockType.filter("不存在的块").isEmpty())
    }

    @Test
    fun `needsInput marks blocks that require a link or name`() {
        val expected = setOf("page", "link-page", "video", "audio", "file", "bookmark")
        assertEquals(expected, BlockType.all.filter { it.needsInput }.map { it.id }.toSet())
    }

    @Test
    fun `buildMarkdown wraps sample text with prefix and suffix`() {
        assertEquals("# 标题", BlockType.H1.buildMarkdown())
        assertEquals("## 标题", BlockType.H2.buildMarkdown())
        assertEquals("- 要点", BlockType.BulletList.buildMarkdown())
        assertEquals("1. 步骤", BlockType.OrderedList.buildMarkdown())
        assertEquals("- [ ] 待办", BlockType.Todo.buildMarkdown())
        assertEquals("> 引用内容", BlockType.Quote.buildMarkdown())
        assertEquals("---", BlockType.Divider.buildMarkdown())
        assertEquals("```\n// code\n```", BlockType.Code.buildMarkdown())
        // 自定义输入覆盖示例文字
        assertEquals("# 我的标题", BlockType.H1.buildMarkdown("我的标题"))
        // 无标记的块原样返回
        assertEquals("自由文本", BlockType.Text.buildMarkdown("自由文本"))
    }

    @Test
    fun `note mode keys match PC note-mode ts`() {
        assertEquals("creation", NoteMode.Creation.key)
        assertEquals("flow", NoteMode.Flow.key)
        assertEquals("free", NoteMode.Free.key)
        assertEquals("创造", NoteMode.Creation.label)
        assertEquals("流动", NoteMode.Flow.label)
        assertEquals("自由", NoteMode.Free.label)
        // 默认「流动」，与 PC loadNoteMode() 一致
        assertEquals(NoteMode.Flow, NoteMode.default)
        assertEquals(NoteMode.Flow, NoteMode.fromKey(null))
        assertEquals(NoteMode.Flow, NoteMode.fromKey("unknown"))
        assertEquals(NoteMode.Free, NoteMode.fromKey("free"))
    }
}
