package com.mindflow.app.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页面级导航历史单测。语义基准：浏览器前进 / 后退
 * （对应差距分析文档 P0-3 的 NavHistory）。
 */
class NavHistoryTest {

    @Test
    fun `empty history current is null and cannot go back or forward`() {
        val history = NavHistory()

        assertNull(history.current())
        assertFalse(history.canBack)
        assertFalse(history.canForward)
        assertEquals(0, history.size)
    }

    @Test
    fun `visiting several pages records current and can go back`() {
        val history = NavHistory()

        history.visit("page-a")
        history.visit("page-b")
        history.visit("page-c")

        assertEquals("page-c", history.current())
        assertTrue(history.canBack)
        assertFalse(history.canForward)
        assertEquals(3, history.size)
    }

    @Test
    fun `back at the head returns null and keeps state unchanged`() {
        val history = NavHistory()
        history.visit("page-a")
        history.visit("page-b")

        // back() 把 index 前移一位并返回新的 current：b → a
        assertEquals("page-a", history.back())
        assertEquals("page-a", history.current())
        // 到头返回 null 且 index 不动：current 仍是 page-a
        assertNull(history.back())
        assertEquals("page-a", history.current())
        assertFalse(history.canBack)
    }

    @Test
    fun `visiting after back truncates the forward history`() {
        val history = NavHistory()
        history.visit("page-a")
        history.visit("page-b")
        history.visit("page-c")
        assertEquals("page-b", history.back())

        // 后退后再打开新页面：page-c 这一支被截断
        history.visit("page-d")

        assertEquals("page-d", history.current())
        assertEquals(3, history.size)
        assertEquals("page-b", history.back())
        assertEquals("page-a", history.back())
        assertNull(history.back())
        // 截断后 page-c 不可达，但 b / d 仍在前进方向上
        assertEquals("page-b", history.forward())
        assertEquals("page-d", history.forward())
        assertNull(history.forward())
    }

    @Test
    fun `forward at the tail returns null`() {
        val history = NavHistory()
        history.visit("page-a")
        history.visit("page-b")

        assertEquals("page-a", history.back())
        assertEquals("page-b", history.forward())
        assertEquals("page-b", history.current())
        assertNull(history.forward())
        assertTrue(history.canBack)
        assertFalse(history.canForward)
    }

    @Test
    fun `revisiting the same id does not duplicate the entry`() {
        val history = NavHistory()
        history.visit("page-a")
        history.visit("page-b")
        // 连续打开同一页：只把 index 移到它上面，不重复入栈
        history.visit("page-b")
        history.visit("page-b")

        assertEquals("page-b", history.current())
        assertEquals(2, history.size)
        assertEquals("page-a", history.back())
        assertEquals("page-a", history.current())
    }

    @Test
    fun `oldest entry is dropped beyond the limit`() {
        val history = NavHistory(limit = 3)

        history.visit("page-a")
        history.visit("page-b")
        history.visit("page-c")
        history.visit("page-d")

        // 超上限丢最旧：只剩 b / c / d，index 跟着前移
        assertEquals("page-d", history.current())
        assertEquals(3, history.size)
        assertEquals("page-c", history.back())
        assertEquals("page-b", history.back())
        assertNull(history.back())
    }

    @Test
    fun `snapshot and restore round-trip the whole history`() {
        val history = NavHistory()
        history.visit("page-a")
        history.visit("page-b")
        history.visit("page-c")
        assertEquals("page-b", history.back())

        val restored = NavHistory()
        restored.restore(history.snapshot())

        assertEquals("page-b", restored.current())
        assertEquals("page-c", restored.forward())
        assertEquals("page-b", restored.back())
        assertEquals("page-a", restored.back())
        assertNull(restored.back())
    }
}
