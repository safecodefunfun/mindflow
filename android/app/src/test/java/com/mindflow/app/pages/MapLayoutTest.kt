package com.mindflow.app.pages

import com.mindflow.core.model.Block
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导图布局的可验证部分：折叠后子孙不参与布局、父子连线只连接可见节点、
 * 父节点在自己的子树块内垂直居中。手势与缩放属于运行期行为，需真机验证。
 */
class MapLayoutTest {
    private fun block(
        id: String,
        text: String,
        collapsed: Boolean = false,
        children: List<Block> = emptyList(),
    ) = Block(id = id, text = text, collapsed = collapsed, children = children)

    private val tree = block(
        id = "root",
        text = "产品路线图",
        children = listOf(
            block(
                id = "a",
                text = "用户研究",
                children = listOf(
                    block("a1", "访谈"),
                    block("a2", "问卷"),
                ),
            ),
            block("b", "检索体验"),
        ),
    )

    @Test
    fun expandsWholeTree() {
        val layout = computeMapLayout(tree)
        assertEquals(5, layout.nodes.size)
        assertEquals(4, layout.edges.size)
        assertEquals(0, layout.byId.getValue("root").depth)
        assertEquals(2, layout.byId.getValue("a2").depth)
        assertNull(layout.byId.getValue("root").parentId)
        assertEquals("root", layout.byId.getValue("a").parentId)
    }

    @Test
    fun collapsedNodeHidesDescendants() {
        val collapsedRoot = tree.copy(collapsed = true)
        val layout = computeMapLayout(collapsedRoot)
        assertEquals(1, layout.nodes.size)
        assertTrue(layout.edges.isEmpty())
        assertEquals(2, layout.byId.getValue("root").hiddenCount)
        assertTrue(layout.byId.getValue("root").hasChildren)

        val collapsedChild = tree.copy(
            children = listOf(
                tree.children[0].copy(collapsed = true),
                tree.children[1],
            ),
        )
        val childLayout = computeMapLayout(collapsedChild)
        assertEquals(3, childLayout.nodes.size)
        assertEquals(2, childLayout.byId.getValue("a").hiddenCount)
        assertEquals(2, childLayout.edges.size)
    }

    @Test
    fun parentIsCenteredInsideSubtree() {
        val layout = computeMapLayout(tree)
        val root = layout.byId.getValue("root")
        assertEquals(0f, root.x, 0.001f)

        val a = layout.byId.getValue("a")
        val a1 = layout.byId.getValue("a1")
        val a2 = layout.byId.getValue("a2")
        val middle = (a1.y + a2.y + a2.height) / 2f
        assertEquals(middle, a.y + a.height / 2f, 0.001f)
    }

    @Test
    fun collapsedTreeShrinksWorldBounds() {
        val expanded = computeMapLayout(tree)
        val collapsed = computeMapLayout(tree.copy(collapsed = true))
        assertTrue(collapsed.width < expanded.width)
    }
}
