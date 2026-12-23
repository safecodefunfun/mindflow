package com.mindflow.app.data

import com.mindflow.core.model.Block
import com.mindflow.core.model.Library
import com.mindflow.core.model.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 撤销 / 重做栈单测。语义基准是 PC `src/App.tsx` 的 `commit` / `undo` / `redo`。
 */
class UndoStackTest {

    private fun lib(title: String, id: String = "doc-1"): Library = Library(
        docs = listOf(
            Page(id = id, title = title, root = Block(id = "$id-root", text = title)),
        ),
        currentDocId = id,
        updatedAt = title.hashCode().toLong(),
    )

    @Test
    fun `record then undo returns previous and redo returns current`() {
        val stack = UndoStack()
        val first = lib("第一版")
        val second = lib("第二版")
        val third = lib("第三版")

        stack.record(first, "doc-1", now = 0L)
        stack.record(second, "doc-1", now = 1_000L)

        assertTrue(stack.canUndo)
        assertFalse(stack.canRedo)

        assertEquals(second, stack.undo(third, "doc-1"))
        assertTrue(stack.canRedo)
        assertEquals(third, stack.redo(second, "doc-1"))
        assertFalse(stack.canRedo)
        // 重做会把「重做前」的库压回撤销栈，所以再撤销回到第二版
        assertEquals(second, stack.undo(third, "doc-1"))
        assertEquals(first, stack.undo(second, "doc-1"))
        assertNull(stack.undo(first, "doc-1"))
        assertFalse(stack.canUndo)
    }

    @Test
    fun `undo and redo are isolated per page`() {
        val stack = UndoStack()
        val docA1 = lib("A1", "doc-a")
        val docA2 = lib("A2", "doc-a")
        val docB1 = lib("B1", "doc-b")
        val docB2 = lib("B2", "doc-b")

        stack.record(docA1, "doc-a", now = 0L)
        stack.record(docB1, "doc-b", now = 10L)

        // 栈顶属于 doc-b：doc-a 不能撤销
        assertNull(stack.undo(docA2, "doc-a"))
        assertEquals(docB1, stack.undo(docB2, "doc-b"))
        // 重做栈顶属于 doc-b：doc-a 不能重做
        assertNull(stack.redo(docA2, "doc-a"))
        assertEquals(docB2, stack.redo(docB1, "doc-b"))
        // 再撤销一次，栈顶回到 doc-a：doc-b 不能再撤销
        assertEquals(docB1, stack.undo(docB2, "doc-b"))
        assertNull(stack.undo(docB1, "doc-b"))
        assertEquals(docA1, stack.undo(docA2, "doc-a"))
        assertNull(stack.undo(docA1, "doc-a"))
    }

    @Test
    fun `records with same key inside 700ms merge into one step`() {
        val stack = UndoStack()
        val first = lib("第一版")
        val second = lib("第二版")
        val third = lib("第三版")

        stack.record(first, "doc-1", key = "title", now = 0L)
        stack.record(second, "doc-1", key = "title", now = 300L)
        stack.record(third, "doc-1", key = "title", now = 600L)

        // 连续输入只保留最早那份快照
        assertEquals(first, stack.undo(lib("第四版"), "doc-1"))
        assertNull(stack.undo(second, "doc-1"))
    }

    @Test
    fun `merge window slides with each record`() {
        val stack = UndoStack()
        val first = lib("第一版")

        // 每次间隔都小于 700ms，但总时长超过 700ms：仍然合并为一步
        stack.record(first, "doc-1", key = "body", now = 0L)
        stack.record(lib("第二版"), "doc-1", key = "body", now = 600L)
        stack.record(lib("第三版"), "doc-1", key = "body", now = 1_200L)

        assertEquals(first, stack.undo(lib("第四版"), "doc-1"))
        assertNull(stack.undo(lib("第五版"), "doc-1"))
    }

    @Test
    fun `records after the merge window are kept separately`() {
        val stack = UndoStack()
        val first = lib("第一版")
        val second = lib("第二版")

        stack.record(first, "doc-1", key = "title", now = 0L)
        stack.record(second, "doc-1", key = "title", now = 700L)

        assertEquals(second, stack.undo(lib("第三版"), "doc-1"))
        assertEquals(first, stack.undo(second, "doc-1"))
        assertNull(stack.undo(first, "doc-1"))
    }

    @Test
    fun `different keys or pages never merge`() {
        val stack = UndoStack()
        val first = lib("第一版")
        val second = lib("第二版")

        stack.record(first, "doc-1", key = "title", now = 0L)
        stack.record(second, "doc-1", key = "body", now = 10L)

        assertEquals(second, stack.undo(lib("第三版"), "doc-1"))
        assertEquals(first, stack.undo(second, "doc-1"))
        assertNull(stack.undo(first, "doc-1"))
    }

    @Test
    fun `stack keeps at most 80 entries`() {
        val stack = UndoStack()
        val libs = (0 until 100).map { index -> lib("第 $index 版") }
        libs.forEachIndexed { index, library -> stack.record(library, "doc-1", now = index.toLong()) }

        // 只保留最近 80 份快照：最早可撤销到 libs[20]
        var current = lib("当前")
        var undone = 0
        while (true) {
            val previous = stack.undo(current, "doc-1") ?: break
            current = previous
            undone += 1
        }
        assertEquals(80, undone)
        assertEquals(libs[20], current)
    }

    @Test
    fun `new edit clears the redo stack`() {
        val stack = UndoStack()
        val first = lib("第一版")
        val second = lib("第二版")

        stack.record(first, "doc-1", now = 0L)
        stack.record(second, "doc-1", now = 1_000L)
        assertEquals(second, stack.undo(lib("第三版"), "doc-1"))
        assertTrue(stack.canRedo)

        stack.record(lib("第四版"), "doc-1", now = 2_000L)
        assertFalse(stack.canRedo)
        assertNull(stack.redo(lib("第五版"), "doc-1"))
    }

    @Test
    fun `merged edit also clears the redo stack`() {
        val stack = UndoStack()
        val first = lib("第一版")

        stack.record(first, "doc-1", key = "title", now = 0L)
        assertEquals(first, stack.undo(lib("第二版"), "doc-1"))
        assertTrue(stack.canRedo)

        stack.record(lib("第三版"), "doc-1", key = "title", now = 10L)
        assertFalse(stack.canRedo)
    }

    @Test
    fun `clear empties both stacks`() {
        val stack = UndoStack()
        stack.record(lib("第一版"), "doc-1", now = 0L)
        stack.undo(lib("第二版"), "doc-1")
        assertTrue(stack.canUndo || stack.canRedo)

        stack.clear()

        assertFalse(stack.canUndo)
        assertFalse(stack.canRedo)
        assertNull(stack.undo(lib("第三版"), "doc-1"))
        assertNull(stack.redo(lib("第三版"), "doc-1"))
    }

    @Test
    fun `global scope records can be undone like any other page`() {
        val stack = UndoStack()
        val first = lib("第一版")

        stack.record(first, UndoStack.LIBRARY_SCOPE, now = 0L)

        assertEquals(first, stack.undo(lib("第二版"), UndoStack.LIBRARY_SCOPE))
        assertNull(stack.undo(first, "doc-1"))
    }
}
