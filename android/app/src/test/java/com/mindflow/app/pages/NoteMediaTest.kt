package com.mindflow.app.pages

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mindflow.app.notes.NoteMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `NoteMedia` 的纯逻辑测试：snippet 生成与光标改写。
 *
 * 覆盖差距分析 P0-2 的四类插入（待办 / 标签 / 图片 / 附件）的文本生成，
 * 以及 [NoteMedia.insertAt] / [NoteMedia.insertLinePrefixAt] 的光标语义。
 * 这些函数只依赖 [TextFieldValue]，不需要 Robolectric / 模拟器。
 */
class NoteMediaTest {

    @Test
    fun `todo snippet is the canonical markdown prefix`() {
        assertEquals("- [ ] ", NoteMedia.todoSnippet())
    }

    @Test
    fun `tag snippet handles empty tag and hash prefix`() {
        // 空标签：只插入 `# `，用户接着打字即可
        assertEquals("# ", NoteMedia.tagSnippet(""))
        assertEquals("# ", NoteMedia.tagSnippet("   "))
        // 去掉开头已有的 #，避免敲出 ##标签
        assertEquals("#标签 ", NoteMedia.tagSnippet("#标签"))
        // 普通标签
        assertEquals("#mindflow ", NoteMedia.tagSnippet("mindflow"))
    }

    @Test
    fun `tag snippet replaces inner spaces with dashes`() {
        assertEquals("#my-tag ", NoteMedia.tagSnippet("my tag"))
        assertEquals("#a-b-c ", NoteMedia.tagSnippet("a b c"))
        // 尾随空格被 trim 掉，只留片段自带的一个尾随空格
        assertEquals("#tag ", NoteMedia.tagSnippet("  tag  "))
    }

    @Test
    fun `image markdown uses default alt when blank`() {
        assertEquals("![图片](https://example.com/a.png)", NoteMedia.imageMarkdown("", "https://example.com/a.png"))
        assertEquals("![示意图](https://example.com/a.png)", NoteMedia.imageMarkdown("示意图", "https://example.com/a.png"))
    }

    @Test
    fun `attachment markdown wraps name and url`() {
        assertEquals("[合同.pdf](https://example.com/files/合同.pdf)", NoteMedia.attachmentMarkdown("合同.pdf", "https://example.com/files/合同.pdf"))
        assertEquals("[资料](https://example.com/files/x)", NoteMedia.attachmentMarkdown("资料", "https://example.com/files/x"))
    }

    @Test
    fun `insertAt replaces the selection`() {
        val value = TextFieldValue("hello world", TextRange(0, 5))
        val next = NoteMedia.insertAt(value, "**")
        assertEquals("** world", next.text)
        // 光标落在插入内容之后
        assertEquals(2, next.selection.start)
        assertEquals(2, next.selection.end)
    }

    @Test
    fun `insertAt inserts at caret with no selection`() {
        val value = TextFieldValue("abcdef", TextRange(3))
        val next = NoteMedia.insertAt(value, "X")
        assertEquals("abcXdef", next.text)
        assertEquals(4, next.selection.start)
    }

    @Test
    fun `insertAt works after multibyte characters`() {
        // 中文按 UTF-16 码元计数，TextFieldValue 的下标就是码元下标
        val value = TextFieldValue("你好world", TextRange(2))
        val next = NoteMedia.insertAt(value, "!")
        assertEquals("你好!world", next.text)
        assertEquals(3, next.selection.start)
    }

    @Test
    fun `insertLinePrefixAt adds the todo prefix on a plain line`() {
        val value = TextFieldValue("买牛奶", TextRange(3))
        val next = NoteMedia.insertLinePrefixAt(value, NoteMedia.todoSnippet())
        assertEquals("- [ ] 买牛奶", next.text)
        // 光标随前缀平移，仍在行尾
        assertEquals(9, next.selection.start)
    }

    @Test
    fun `insertLinePrefixAt removes an existing todo prefix`() {
        val value = TextFieldValue("- [ ] 买牛奶", TextRange(9))
        val next = NoteMedia.insertLinePrefixAt(value, NoteMedia.todoSnippet())
        assertEquals("买牛奶", next.text)
        assertEquals(3, next.selection.start)
    }

    @Test
    fun `insertLinePrefixAt removes a completed todo prefix too`() {
        val value = TextFieldValue("- [x] 已完成", TextRange(9))
        val next = NoteMedia.insertLinePrefixAt(value, NoteMedia.todoSnippet())
        assertEquals("已完成", next.text)
        assertEquals(3, next.selection.start)
    }

    @Test
    fun `insertLinePrefixAt only touches the caret line in multiline text`() {
        val text = "第一行\n第二行\n第三行"
        // 光标在第二行中间（UTF-16 下标：第一行 3 字符 + \n = 4，第二行从 4 开始）
        val value = TextFieldValue(text, TextRange(6))
        val next = NoteMedia.insertLinePrefixAt(value, NoteMedia.todoSnippet())
        assertEquals("第一行\n- [ ] 第二行\n第三行", next.text)
        // 光标随前缀平移 6，仍在第二行内（第二行变成「- [ ] 第二行」，光标在「二」之后）
        assertEquals(12, next.selection.start)
        assertTrue(next.selection.start >= 4 && next.selection.start < 4 + "- [ ] 第二行".length)
    }
}
