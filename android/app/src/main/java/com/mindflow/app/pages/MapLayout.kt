package com.mindflow.app.pages

import com.mindflow.core.model.Block

internal data class MapNodeLayout(
    val block: Block,
    val depth: Int,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val parentId: String?,
    val hasChildren: Boolean,
    val hiddenCount: Int,
)

internal data class MapLayout(
    val nodes: List<MapNodeLayout>,
    val byId: Map<String, MapNodeLayout>,
    val edges: List<Pair<MapNodeLayout, MapNodeLayout>>,
    val width: Float,
    val height: Float,
)

/**
 * 固定层级布局，对齐 PC `src/lib/layout.ts` 的定位规则：
 * - 根节点在左，子节点向右展开；
 * - 父节点在自己的子树块内垂直居中；
 * - 兄弟间距随层级收紧；
 * - 折叠节点不参与布局，也不产生连线。
 *
 * Android 卡片使用固定宽高（不再依赖 Canvas 测量文本），
 * 所以拖拽 / 缩放过程中布局不会随输入抖动；标题超出两行会省略。
 */
internal fun computeMapLayout(root: Block): MapLayout {
    val nodes = ArrayList<MapNodeLayout>()
    val byId = LinkedHashMap<String, MapNodeLayout>()
    val heights = HashMap<String, Float>()

    fun widthFor(depth: Int): Float = if (depth == 0) 190f else 160f
    fun heightFor(depth: Int): Float = if (depth == 0) 60f else 52f
    fun gapAfter(depth: Int): Float = if (depth == 0) 58f else if (depth == 1) 44f else 34f
    fun siblingGap(parentDepth: Int): Float =
        if (parentDepth == 0) 18f else if (parentDepth == 1) 12f else 8f

    fun blockHeight(node: Block, depth: Int): Float {
        heights[node.id]?.let { return it }
        val own = heightFor(depth)
        val total = if (node.collapsed || node.children.isEmpty()) {
            own
        } else {
            node.children.foldIndexed(0f) { index, sum, child ->
                sum + blockHeight(child, depth + 1) + if (index > 0) siblingGap(depth) else 0f
            }.coerceAtLeast(own)
        }
        heights[node.id] = total
        return total
    }

    fun childrenHeight(node: Block, depth: Int): Float =
        node.children.foldIndexed(0f) { index, sum, child ->
            sum + blockHeight(child, depth + 1) + if (index > 0) siblingGap(depth) else 0f
        }

    fun place(
        node: Block,
        depth: Int,
        left: Float,
        top: Float,
        parentId: String?,
    ) {
        val width = widthFor(depth)
        val height = heightFor(depth)
        val block = blockHeight(node, depth)
        val y = top + block / 2f - height / 2f
        val layoutNode = MapNodeLayout(
            block = node,
            depth = depth,
            x = left,
            y = y,
            width = width,
            height = height,
            parentId = parentId,
            hasChildren = node.children.isNotEmpty(),
            hiddenCount = if (node.collapsed) node.children.size else 0,
        )
        nodes += layoutNode
        byId[node.id] = layoutNode

        if (node.collapsed || node.children.isEmpty()) return
        val childLeft = left + width + gapAfter(depth)
        var cursor = top + (block - childrenHeight(node, depth)) / 2f
        node.children.forEachIndexed { index, child ->
            place(child, depth + 1, childLeft, cursor, node.id)
            cursor += blockHeight(child, depth + 1) + siblingGap(depth)
        }
    }

    place(root, 0, 0f, 0f, null)

    val edges = nodes.mapNotNull { node ->
        val parent = node.parentId?.let(byId::get) ?: return@mapNotNull null
        parent to node
    }

    var maxX = 0f
    var maxY = 0f
    nodes.forEach { node ->
        maxX = maxOf(maxX, node.x + node.width)
        maxY = maxOf(maxY, node.y + node.height)
    }
    return MapLayout(
        nodes = nodes,
        byId = byId,
        edges = edges,
        width = maxX,
        height = maxY,
    )
}
