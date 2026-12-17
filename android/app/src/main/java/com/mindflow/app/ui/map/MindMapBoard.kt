@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.mindflow.app.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.data.Block
import com.mindflow.app.data.Page
import com.mindflow.app.ui.theme.Accent
import com.mindflow.app.ui.theme.AccentDeep
import com.mindflow.app.ui.theme.AccentSoft
import com.mindflow.app.ui.theme.Border
import com.mindflow.app.ui.theme.Divider
import com.mindflow.app.ui.theme.Ink
import com.mindflow.app.ui.theme.Ink2
import com.mindflow.app.ui.theme.Ink3
import com.mindflow.app.ui.theme.MapPurple
import com.mindflow.app.ui.theme.MapPurpleSoft
import com.mindflow.app.ui.theme.Surface

private const val NODE_WIDTH = 188f
private const val NODE_HEIGHT = 54f
private const val LEVEL_GAP = 208f
private const val ROW_GAP = 72f
private const val PAD = 28f

private data class MapNode(
    val block: Block,
    val depth: Int,
    val parentIndex: Int?,
    val childCount: Int,
    val isRoot: Boolean,
)

/** 把页面的块树摊平成导图节点（跳过折叠分支），占位布局：深度定 X、先序定 Y */
private fun buildNodes(page: Page): List<MapNode> {
    val nodes = mutableListOf<MapNode>()
    nodes += MapNode(
        block = Block(id = "root", text = page.title),
        depth = 0,
        parentIndex = null,
        childCount = page.blocks.size,
        isRoot = true,
    )
    fun walk(blocks: List<Block>, depth: Int, parentIndex: Int) {
        blocks.forEach { block ->
            val index = nodes.size
            nodes += MapNode(block, depth, parentIndex, block.children.size, false)
            if (!block.collapsed) walk(block.children, depth + 1, index)
        }
    }
    walk(page.blocks, 1, 0)
    return nodes
}

/**
 * 导图占位画布：
 * - 双指缩放 / 单指平移（真实手势，不是假按钮）
 * - 轻点选中节点，长按唤出块操作菜单
 * - 右下角缩放条与「适应画布」
 */
@Composable
fun MindMapBoard(
    page: Page,
    selectedBlockId: String?,
    onSelectBlock: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val nodes = remember(page.id, page.blocks) { buildNodes(page) }
    var scale by remember(page.id) { mutableFloatStateOf(1f) }
    var offset by remember(page.id) { mutableStateOf(Offset.Zero) }
    var menuBlockId by remember { mutableStateOf<String?>(null) }
    var lastAction by remember { mutableStateOf<String?>(null) }
    val deviceDensity = LocalDensity.current

    val maxDepth = nodes.maxOf { it.depth }
    val canvasWidthDp = (maxDepth * LEVEL_GAP + NODE_WIDTH + PAD * 2)
    val canvasHeightDp = (nodes.size * ROW_GAP + PAD * 2)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("mind-map-canvas")
            .clipToBounds()
            .background(Color(0xFFFCFCFE))
            .pointerInput(page.id) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val next = (scale * zoom).coerceIn(0.3f, 2.2f)
                    val focus = (centroid - offset) / scale
                    offset = centroid - focus * next + pan
                    scale = next
                }
            },
    ) {
        val viewportWidth = constraints.maxWidth.toFloat()
        val viewportHeight = constraints.maxHeight.toFloat()

        // 初始与「适应画布」都按视口缩放：一次看到整棵树，再让用户双指放大
        fun fitToViewport() {
            val contentWidth = canvasWidthDp * deviceDensity.density
            val contentHeight = canvasHeightDp * deviceDensity.density
            val fit = minOf(
                1f,
                (viewportWidth - PAD * deviceDensity.density) / contentWidth,
                (viewportHeight - PAD * deviceDensity.density) / contentHeight,
            )
            scale = fit.coerceIn(0.3f, 1f)
            offset = Offset(
                (viewportWidth - contentWidth * scale) / 2f,
                (viewportHeight - contentHeight * scale) / 2f,
            )
        }

        LaunchedEffect(page.id, viewportWidth, viewportHeight) {
            fitToViewport()
        }
        // 画布局部坐标系：所有节点与连线一起缩放平移
        Box(
            modifier = Modifier
                .width(canvasWidthDp.dp)
                .height(canvasHeightDp.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                },
        ) {
            val nodeRects = nodes.mapIndexed { index, node ->
                Offset(PAD + node.depth * LEVEL_GAP, PAD + index * ROW_GAP)
            }

            Canvas(Modifier.fillMaxSize()) {
                val stroke = 1.6.dp.toPx()
                val px = deviceDensity.density
                nodes.forEachIndexed { index, node ->
                    val parent = node.parentIndex ?: return@forEachIndexed
                    val from = nodeRects[parent]
                    val to = nodeRects[index]
                    val start = Offset((from.x + NODE_WIDTH) * px, (from.y + NODE_HEIGHT / 2) * px)
                    val end = Offset(to.x * px, (to.y + NODE_HEIGHT / 2) * px)
                    val path = Path().apply {
                        moveTo(start.x, start.y)
                        val midX = (start.x + end.x) / 2f
                        cubicTo(midX, start.y, midX, end.y, end.x, end.y)
                    }
                    drawPath(
                        path = path,
                        color = MapPurple.copy(alpha = 0.30f),
                        style = Stroke(width = stroke),
                    )
                }
            }

            nodes.forEachIndexed { index, node ->
                val rect = nodeRects[index]
                MapNodeCard(
                    node = node,
                    selected = !node.isRoot && node.block.id == selectedBlockId,
                    modifier = Modifier
                        .offset(x = rect.x.dp, y = rect.y.dp)
                        .width(NODE_WIDTH.dp)
                        .height(NODE_HEIGHT.dp),
                    onClick = { onSelectBlock(if (node.isRoot) null else node.block.id) },
                    onLongClick = { menuBlockId = node.block.id },
                    menuExpanded = menuBlockId == node.block.id,
                    onDismissMenu = { menuBlockId = null },
                    onMenuAction = { action ->
                        menuBlockId = null
                        lastAction = action
                    },
                )
            }
        }

        // 右下角缩放条
        Surface(
            color = Surface,
            shape = RoundedCornerShape(10.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Border),
            modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                IconButton(onClick = { scale = (scale - 0.1f).coerceAtLeast(0.3f) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.Remove, contentDescription = "缩小", tint = Ink3, modifier = Modifier.size(15.dp))
                }
                Text(
                    text = "${(scale * 100).toInt()}%",
                    fontSize = 10.sp,
                    color = Ink2,
                    modifier = Modifier
                        .width(36.dp)
                        .testTag("zoom-percent"),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                IconButton(onClick = { scale = (scale + 0.1f).coerceAtMost(2.2f) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.Add, contentDescription = "放大", tint = Ink3, modifier = Modifier.size(15.dp))
                }
                VerticalDivider(
                    modifier = Modifier.height(16.dp),
                    color = Divider,
                )
                Text(
                    text = "适应画布",
                    fontSize = 11.sp,
                    color = AccentDeep,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .combinedClickable(onClick = { fitToViewport() })
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        // 左下角状态：手势提示 / 菜单执行结果 + 画布尺寸
        Surface(
            color = Surface.copy(alpha = 0.92f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
        ) {
            Text(
                text = lastAction?.let { "已执行：$it（占位）" }
                    ?: "双指缩放 · 长按菜单",
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (lastAction != null) AccentDeep else Ink3,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun MapNodeCard(
    node: MapNode,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    menuExpanded: Boolean,
    onDismissMenu: () -> Unit,
    onMenuAction: (String) -> Unit,
) {
    val background = when {
        node.isRoot -> AccentSoft
        selected -> AccentSoft
        else -> Surface
    }
    val borderColor = when {
        node.isRoot -> Accent.copy(alpha = 0.55f)
        selected -> Accent
        else -> Border
    }
    Box(modifier = modifier) {
        Surface(
            color = background,
            shape = RoundedCornerShape(10.dp),
            border = androidx.compose.foundation.BorderStroke(if (selected || node.isRoot) 1.5.dp else 1.dp, borderColor),
            shadowElevation = if (selected) 3.dp else 1.dp,
            modifier = Modifier.fillMaxSize(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp)
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(if (node.isRoot) 7.dp else 5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (node.isRoot || selected) Accent else MapPurple.copy(alpha = 0.55f)),
                )
                Spacer(Modifier.width(7.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = node.block.text,
                        fontSize = if (node.isRoot) 12.sp else 11.5.sp,
                        lineHeight = 14.sp,
                        color = if (node.isRoot) AccentDeep else Ink,
                        fontWeight = if (node.isRoot) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!node.isRoot && node.block.body != null) {
                        Text(
                            text = node.block.body ?: "",
                            fontSize = 9.5.sp,
                            lineHeight = 12.sp,
                            color = Ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (node.childCount > 0 && !node.isRoot) {
                    Text(
                        text = if (node.block.collapsed) "+${node.childCount}" else "${node.childCount}",
                        fontSize = 9.sp,
                        color = if (node.block.collapsed) AccentDeep else Ink3,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (node.block.collapsed) AccentSoft else MapPurpleSoft)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
        }

        // 长按菜单：手机端的块操作入口（占位动作）
        DropdownMenu(expanded = menuExpanded, onDismissRequest = onDismissMenu) {
            Text(
                text = node.block.text.take(18),
                fontSize = 10.sp,
                color = Ink3,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
            HorizontalDivider(color = Divider)
            MenuAction(Icons.Outlined.Add, "添加子块") { onMenuAction("添加子块") }
            MenuAction(Icons.Outlined.Edit, "重命名") { onMenuAction("重命名") }
            MenuAction(Icons.Outlined.Link, "转为引用块") { onMenuAction("转为引用块") }
            MenuAction(Icons.Outlined.ContentCopy, "复制块") { onMenuAction("复制块") }
            MenuAction(
                icon = if (node.block.collapsed) Icons.Outlined.UnfoldMore else Icons.Outlined.UnfoldLess,
                label = if (node.block.collapsed) "展开分支" else "折叠分支",
            ) { onMenuAction(if (node.block.collapsed) "展开分支" else "折叠分支") }
            HorizontalDivider(color = Divider)
            MenuAction(Icons.Outlined.Delete, "删除块", danger = true) { onMenuAction("删除块") }
        }
    }
}

@Composable
private fun MenuAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label, fontSize = 12.sp, color = if (danger) Color(0xFFD92D20) else Ink) },
        onClick = onClick,
        leadingIcon = {
            Icon(icon, contentDescription = null, tint = if (danger) Color(0xFFD92D20) else Ink3, modifier = Modifier.size(16.dp))
        },
    )
}
