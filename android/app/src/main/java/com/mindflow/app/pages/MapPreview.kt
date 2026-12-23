package com.mindflow.app.pages

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.mindflow.app.search.NoteSearch
import com.mindflow.app.search.highlightedText
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowGhostButton
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Block
import com.mindflow.core.model.Page
import kotlin.math.roundToInt

private const val MIN_ZOOM = 0.25f
private const val MAX_ZOOM = 2f
private const val DOUBLE_TAP_TIMEOUT_MS = 320L

/**
 * 导图交互画布。
 *
 * - 单指拖动平移，双指捏合以手势中心缩放，范围 0.25–2.0；
 * - 双击节点进入标题编辑，双击空白复位到「适应画布」；
 * - 单击节点选中，底部出现编辑 / 子节点 / 折叠操作；
 * - 页面切换或重新进入导图时复位，不持久化缩放与平移。
 *
 * 布局使用 [computeMapLayout] 的固定层级坐标；节点卡片本身不消费手势，
 * 由画布统一做命中测试，避免缩放 / 平移与点击互相抢事件。
 */
@Composable
fun MapPreview(
    page: Page,
    onTitleChange: (String) -> Unit,
    onBlockTextChange: (String, String) -> Unit,
    onAddBlock: () -> Unit,
    onAddChild: (String) -> String?,
    onToggleCollapsed: (String) -> Unit,
    modifier: Modifier = Modifier,
    focusNodeId: String? = null,
    highlightQuery: String? = null,
    highlightSnippet: String? = null,
    focusNonce: Int = 0,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current

    val layout = remember(page.root) { computeMapLayout(page.root) }
    val layoutState = rememberUpdatedState(layout)
    val viewportState = remember { mutableStateOf(IntSize.Zero) }
    var scale by remember(page.id) { mutableFloatStateOf(1f) }
    val offsetState = remember(page.id) { mutableStateOf(Offset.Zero) }
    var didFit by remember(page.id) { mutableStateOf(false) }
    var selectedId by remember(page.id) { mutableStateOf<String?>(null) }
    var editingId by remember(page.id) { mutableStateOf<String?>(null) }
    var lastTapAt by remember(page.id) { mutableLongStateOf(0L) }
    var lastTapNodeId by remember(page.id) { mutableStateOf<String?>(null) }
    var fitNonce by remember { mutableIntStateOf(0) }

    val highlightTerms = remember(highlightQuery) {
        if (highlightQuery.isNullOrBlank()) emptyList() else NoteSearch.highlightTerms(highlightQuery)
    }

    fun fitView() {
        val viewport = viewportState.value
        if (viewport.width == 0 || viewport.height == 0) return
        val world = layoutState.value
        val pad = with(density) { 48.dp.toPx() }
        val worldWidth = with(density) { world.width.dp.toPx() }
        val worldHeight = with(density) { world.height.dp.toPx() }
        val k = minOf(
            (viewport.width - pad * 2f) / worldWidth.coerceAtLeast(1f),
            (viewport.height - pad * 2f) / worldHeight.coerceAtLeast(1f),
        ).coerceIn(MIN_ZOOM, 1f)
        scale = k
        offsetState.value = Offset(
            x = (viewport.width - worldWidth * k) / 2f,
            y = (viewport.height - worldHeight * k) / 2f,
        )
    }

    fun zoomBy(factor: Float) {
        val viewport = viewportState.value
        if (viewport.width == 0 || viewport.height == 0) return
        val old = scale
        val next = (old * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (next == old) return
        val ratio = next / old
        val center = Offset(viewport.width / 2f, viewport.height / 2f)
        offsetState.value = center - (center - offsetState.value) * ratio
        scale = next
    }

    fun resetToHundred() {
        val viewport = viewportState.value
        if (viewport.width == 0 || viewport.height == 0) return
        val old = scale
        val ratio = 1f / old
        val center = Offset(viewport.width / 2f, viewport.height / 2f)
        offsetState.value = center - (center - offsetState.value) * ratio
        scale = 1f
    }

    LaunchedEffect(page.id, viewportState.value, focusNodeId, focusNonce, layout.width, layout.height) {
        val viewport = viewportState.value
        if (viewport.width == 0 || viewport.height == 0) return@LaunchedEffect
        if (!didFit) {
            fitView()
            didFit = true
        }
        if (!focusNodeId.isNullOrEmpty()) {
            val node = layout.byId[focusNodeId] ?: return@LaunchedEffect
            selectedId = focusNodeId
            editingId = null
            val k = scale.coerceAtLeast(0.85f)
            scale = k
            offsetState.value = Offset(
                x = viewport.width / 2f - (node.x + node.width / 2f) * density.density * k,
                y = viewport.height / 2f - (node.y + node.height / 2f) * density.density * k,
            )
        }
    }

    LaunchedEffect(fitNonce) {
        if (fitNonce > 0) fitView()
    }

    val selectedNode = selectedId?.let(layout.byId::get)
    LaunchedEffect(layout) {
        if (selectedId != null && selectedId !in layout.byId) {
            selectedId = null
            editingId = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surface)
            .onSizeChanged { viewportState.value = it }
            .clipToBounds(),
    ) {
        // 手势层单独铺满画布、位于世界层之下；节点不做点击，由画布命中测试。
        if (editingId == null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(page.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var start = down.position
                            var pastSlop = false
                            var anyPressed: Boolean
                            do {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size >= 2) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    if (zoom != 1f || pan != Offset.Zero) {
                                        val old = scale
                                        val next = (old * zoom).coerceIn(MIN_ZOOM, MAX_ZOOM)
                                        val ratio = next / old
                                        offsetState.value =
                                            centroid - (centroid - offsetState.value) * ratio + pan
                                        scale = next
                                        pastSlop = true
                                        event.changes.forEach { if (it.pressed) it.consume() }
                                    }
                                } else if (pressed.size == 1) {
                                    val change = pressed.first()
                                    val delta = change.position - change.previousPosition
                                    if (!pastSlop &&
                                        (change.position - start).getDistance() > viewConfiguration.touchSlop
                                    ) {
                                        pastSlop = true
                                    }
                                    if (pastSlop) {
                                        offsetState.value += delta
                                        change.consume()
                                    }
                                }
                                anyPressed = event.changes.any { it.pressed }
                            } while (anyPressed)

                            if (!pastSlop) {
                                val world = layoutState.value
                                val point = (start - offsetState.value) / scale / density.density
                                val hit = world.nodes.lastOrNull { node ->
                                    point.x >= node.x &&
                                        point.x <= node.x + node.width &&
                                        point.y >= node.y &&
                                        point.y <= node.y + node.height
                                }
                                val now = System.currentTimeMillis()
                                val isDouble = now - lastTapAt <= DOUBLE_TAP_TIMEOUT_MS &&
                                    hit?.block?.id == lastTapNodeId
                                if (isDouble) {
                                    if (hit == null) {
                                        selectedId = null
                                        editingId = null
                                        fitView()
                                    } else {
                                        selectedId = hit.block.id
                                        editingId = hit.block.id
                                    }
                                    lastTapAt = 0L
                                    lastTapNodeId = null
                                } else {
                                    selectedId = hit?.block?.id
                                    editingId = null
                                    lastTapAt = now
                                    lastTapNodeId = hit?.block?.id
                                }
                            }
                        }
                    },
            )
        }

        val worldWidth = layout.width.dp
        val worldHeight = layout.height.dp
        Box(
            modifier = Modifier
                .graphicsLayer {
                    translationX = offsetState.value.x
                    translationY = offsetState.value.y
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                }
                .width(worldWidth)
                .height(worldHeight),
        ) {
            Canvas(Modifier.matchParentSize()) {
                // §2.4：画布 16dp 点阵，faint 10% 透明度。
                val step = 16.dp.toPx()
                val dotRadius = 1.dp.toPx()
                val dotColor = colors.faint.copy(alpha = 0.1f)
                var dotX = 0f
                while (dotX <= size.width) {
                    var dotY = 0f
                    while (dotY <= size.height) {
                        drawCircle(color = dotColor, radius = dotRadius, center = Offset(dotX, dotY))
                        dotY += step
                    }
                    dotX += step
                }
                layout.edges.forEach { (from, to) ->
                    val x1 = (from.x + from.width) * density.density
                    val y1 = (from.y + from.height / 2f) * density.density
                    val x2 = to.x * density.density
                    val y2 = (to.y + to.height / 2f) * density.density
                    val midX = (x1 + x2) / 2f
                    val path = Path().apply {
                        moveTo(x1, y1)
                        cubicTo(midX, y1, midX, y2, x2, y2)
                    }
                    drawPath(
                        path = path,
                        color = colors.borderStrong,
                        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }

            layout.nodes.forEach { node ->
                val editing = editingId == node.block.id
                MapNodeCard(
                    node = node,
                    selected = selectedId == node.block.id,
                    editing = editing,
                    highlightTerms = highlightTerms,
                    onTextChange = { value ->
                        if (node.block.id == page.root.id) {
                            onTitleChange(value)
                        } else {
                            onBlockTextChange(node.block.id, value)
                        }
                    },
                    onFinishEdit = {
                        editingId = null
                        focusManager.clearFocus()
                    },
                    modifier = Modifier.offset(x = node.x.dp, y = node.y.dp),
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
                .clip(RoundedCornerShape(radii.sm))
                .background(colors.surface.copy(alpha = 0.94f))
                .border(1.dp, colors.border, RoundedCornerShape(radii.sm))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(5.dp).background(colors.faint, CircleShape))
            Text(
                text = "导图 · 拖动平移 · 双指缩放 · 双击复位",
                color = colors.muted,
                style = MindFlowTheme.typography.micro,
            )
        }

        if (!highlightSnippet.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 52.dp, start = 12.dp, end = 12.dp)
                    .widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(radii.sm))
                    .background(colors.accentSoft)
                    .border(1.dp, colors.border, RoundedCornerShape(radii.sm))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = highlightedText(
                        text = highlightSnippet,
                        terms = highlightTerms,
                        background = colors.raised,
                    ),
                    color = colors.ink2,
                    style = MindFlowTheme.typography.micro,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        MindFlowGhostButton(
            text = "添加块",
            onClick = {
                onAddBlock()
                fitNonce += 1
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
            leading = {
                BrandIcon(
                    resId = BrandIcons.Plus,
                    contentDescription = null,
                    tint = colors.ink2,
                    size = 16.dp,
                )
            },
        )

        if (selectedNode != null) {
            MapActionBar(
                node = selectedNode.block,
                editing = editingId == selectedNode.block.id,
                onEdit = { editingId = selectedNode.block.id },
                onDone = {
                    editingId = null
                    focusManager.clearFocus()
                },
                onAddChild = {
                    val newId = onAddChild(selectedNode.block.id)
                    if (newId != null) {
                        selectedId = newId
                        editingId = newId
                    }
                },
                onToggle = {
                    onToggleCollapsed(selectedNode.block.id)
                    editingId = null
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 58.dp),
            )
        } else if (editingId == null) {
            Text(
                text = "单击节点选中 · 双击节点编辑",
                color = colors.faint,
                style = MindFlowTheme.typography.micro,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 18.dp),
            )
        }

        MapZoomBar(
            scale = scale,
            onZoomOut = { zoomBy(1f / 1.2f) },
            onReset = { resetToHundred() },
            onZoomIn = { zoomBy(1.2f) },
            onFit = { fitView() },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
        )
    }
}

@Composable
private fun MapNodeCard(
    node: MapNodeLayout,
    selected: Boolean,
    editing: Boolean,
    highlightTerms: List<String>,
    onTextChange: (String) -> Unit,
    onFinishEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.xl)
    val focusRequester = remember(node.block.id) { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // §2.4：标题统一 13sp，中心主题加粗。
    val textStyle = if (node.depth == 0) {
        MindFlowTheme.typography.label.copy(
            color = colors.ink,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
        )
    } else {
        MindFlowTheme.typography.nodeTitle.copy(
            color = colors.ink,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    }

    LaunchedEffect(editing) {
        if (editing) runCatching { focusRequester.requestFocus() }
    }

    Box(
        modifier = modifier
            .width(node.width.dp)
            .height(node.height.dp)
            .shadow(
                elevation = if (node.depth == 0) 2.dp else 1.dp,
                shape = shape,
                clip = false,
            )
            .clip(shape)
            .background(if (selected) colors.accentSoft else colors.raised)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.accentDeep else colors.border,
                shape = shape,
            )
            .padding(10.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
        ) {
            if (editing) {
                BasicTextField(
                    value = node.block.text,
                    onValueChange = onTextChange,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(colors.accentDeep),
                    maxLines = 2,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            onFinishEdit()
                            focusManager.clearFocus()
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    decorationBox = { innerTextField ->
                        Box {
                            if (node.block.text.isEmpty()) {
                                Text(
                                    text = if (node.depth == 0) "中心主题" else "输入内容…",
                                    color = colors.faint,
                                    style = textStyle,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
            } else {
                Text(
                    text = highlightedText(
                        text = node.block.text.ifEmpty {
                            if (node.depth == 0) "中心主题" else "空白节点"
                        },
                        terms = highlightTerms,
                        background = colors.accentSoft,
                        foreground = colors.accentDeep,
                    ),
                    color = colors.ink,
                    style = textStyle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // §2.4 / F2：节点关联了笔记（noteId 非空）时显示笔记图标。
        if (!editing && node.block.noteId != null) {
            BrandIcon(
                resId = BrandIcons.Note,
                contentDescription = "关联笔记",
                tint = colors.accentDeep,
                size = 12.dp,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }

        if (!editing && node.hasChildren && node.block.collapsed) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = node.hiddenCount.toString(),
                    color = colors.muted,
                    style = MindFlowTheme.typography.micro,
                )
                BrandIcon(
                    resId = BrandIcons.Chevron,
                    contentDescription = null,
                    tint = colors.muted,
                    size = 9.dp,
                )
            }
        }
    }
}

/**
 * 选中节点的操作条。对应 IMPROVEMENTS.md §2.4。
 *
 * 按钮为 40dp 圆形、`surfaceSunken` 底、图标 20dp、间距 8dp。
 * 品牌图标里没有铅笔 / 对勾，因此「编辑 / 完成」用 `Markdown` / `Reading`
 * 两个文档类图标表达，其余动作沿用 `Plus` / `Chevron`。
 */
@Composable
private fun MapActionBar(
    node: Block,
    editing: Boolean,
    onEdit: () -> Unit,
    onDone: () -> Unit,
    onAddChild: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.pill)
    Row(
        modifier = modifier
            .shadow(3.dp, shape, clip = false)
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border, shape)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MapActionButton(
            label = if (editing) "完成" else "编辑",
            icon = if (editing) BrandIcons.Reading else BrandIcons.Markdown,
            accent = editing,
            onClick = if (editing) onDone else onEdit,
        )
        if (!editing) {
            MapActionButton(
                label = "子节点",
                icon = BrandIcons.Plus,
                onClick = onAddChild,
            )
            if (node.children.isNotEmpty()) {
                MapActionButton(
                    label = if (node.collapsed) "展开" else "收起",
                    icon = BrandIcons.Chevron,
                    rotationZ = if (node.collapsed) 0f else 180f,
                    onClick = onToggle,
                )
            }
        }
    }
}

@Composable
private fun MapActionButton(
    label: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    accent: Boolean = false,
    rotationZ: Float = 0f,
) {
    val colors = MindFlowTheme.colors
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(colors.surfaceSunken)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BrandIcon(
            resId = icon,
            contentDescription = label,
            tint = if (accent) colors.accentDeep else colors.ink2,
            size = 20.dp,
            modifier = Modifier.graphicsLayer { this.rotationZ = rotationZ },
        )
    }
}

/** 右下角缩放浮层。对应 IMPROVEMENTS.md §2.4：pill 浮层、高 36dp、按钮 32dp。 */
@Composable
private fun MapZoomBar(
    scale: Float,
    onZoomOut: () -> Unit,
    onReset: () -> Unit,
    onZoomIn: () -> Unit,
    onFit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.pill)
    Row(
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MapZoomButton(text = "−", onClick = onZoomOut)
        Text(
            text = "${(scale * 100).roundToInt()}%",
            color = colors.muted,
            style = MindFlowTheme.typography.micro,
            modifier = Modifier
                .clip(RoundedCornerShape(MindFlowTheme.radii.pill))
                .clickable(role = Role.Button, onClick = onReset)
                .padding(horizontal = 6.dp, vertical = 9.dp),
        )
        MapZoomButton(text = "＋", onClick = onZoomIn)
        Box(
            Modifier
                .width(1.dp)
                .height(16.dp)
                .background(colors.border),
        )
        MapZoomButton(text = "适应", onClick = onFit)
    }
}

@Composable
private fun MapZoomButton(
    text: String,
    onClick: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.ink2,
            style = MindFlowTheme.typography.micro,
        )
    }
}
