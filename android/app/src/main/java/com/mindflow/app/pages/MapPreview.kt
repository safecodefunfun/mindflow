package com.mindflow.app.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowGhostButton
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Page

/**
 * 导图视图。
 *
 * 与 PC 端共享同一棵块树：根节点编辑的是 `Page.title` / `root.text`，
 * 子节点编辑的是 `Block.text`。新增块追加到根块的 children，文档视图会立即看到。
 * 布局保持 PC 的「根在上、子节点横向排布、圆角连线」，超过一屏时横向滚动。
 */
@Composable
fun MapPreview(
    page: Page,
    onTitleChange: (String) -> Unit,
    onBlockTextChange: (String, String) -> Unit,
    onAddBlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()
    val children = page.root.children

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        val viewportWidth = maxWidth
        val viewportHeight = maxHeight
        val pad = 16.dp
        val gap = 10.dp
        val childWidth = 116.dp
        val childHeight = 98.dp
        val groupWidth = if (children.isEmpty()) {
            0.dp
        } else {
            childWidth * children.size.toFloat() + gap * (children.size - 1).toFloat()
        }
        val contentWidth = (groupWidth + pad * 2).coerceAtLeast(viewportWidth)
        val startX = (contentWidth - groupWidth) / 2
        val rootWidth = (contentWidth - 64.dp).coerceAtMost(220.dp)
        val rootX = (contentWidth - rootWidth) / 2
        val rootY = 48.dp
        val rootHeight = 58.dp
        val childY = rootY + rootHeight + 54.dp
        val contentHeight = (childY + childHeight + 88.dp).coerceAtLeast(viewportHeight)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(verticalScroll)
                .horizontalScroll(horizontalScroll),
        ) {
            Box(
                modifier = Modifier
                    .width(contentWidth)
                    .height(contentHeight),
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    if (children.isEmpty()) return@Canvas
                    val start = Offset(
                        x = rootX.toPx() + rootWidth.toPx() / 2,
                        y = rootY.toPx() + rootHeight.toPx(),
                    )
                    val midY = (start.y + childY.toPx()) / 2
                    children.forEachIndexed { index, _ ->
                        val childX = startX + (childWidth + gap) * index.toFloat()
                        val end = Offset(
                            x = childX.toPx() + childWidth.toPx() / 2,
                            y = childY.toPx(),
                        )
                        val path = Path().apply {
                            moveTo(start.x, start.y)
                            cubicTo(start.x, midY, end.x, midY, end.x, end.y)
                        }
                        drawPath(
                            path = path,
                            color = colors.borderStrong,
                            style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }

                EditableNodeCard(
                    text = page.title,
                    onTextChange = onTitleChange,
                    placeholder = "未命名页面",
                    subtitle = null,
                    width = rootWidth,
                    height = rootHeight,
                    root = true,
                    modifier = Modifier.offset(x = rootX, y = rootY),
                )

                if (children.isEmpty()) {
                    Text(
                        text = "还没有文本块\n点击下方按钮添加",
                        color = colors.faint,
                        style = MindFlowTheme.typography.caption.copy(lineHeight = 18.sp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .offset(x = (contentWidth - 180.dp) / 2, y = childY + 8.dp)
                            .width(180.dp),
                    )
                }

                children.forEachIndexed { index, block ->
                    val childX = startX + (childWidth + gap) * index.toFloat()
                    EditableNodeCard(
                        text = block.text,
                        onTextChange = { onBlockTextChange(block.id, it) },
                        placeholder = "文本块",
                        subtitle = block.body?.replace('\n', ' ')?.trim()?.take(44)?.ifEmpty { null },
                        width = childWidth,
                        height = childHeight,
                        root = false,
                        modifier = Modifier.offset(x = childX, y = childY),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(5.dp).background(colors.faint, CircleShape))
            Text(
                text = "导图视图 · 点击节点编辑",
                color = colors.muted,
                style = MindFlowTheme.typography.micro,
            )
        }

        MindFlowGhostButton(
            text = if (children.isEmpty()) "添加第一个文本块" else "添加文本块",
            onClick = onAddBlock,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
            leading = {
                BrandIcon(
                    resId = BrandIcons.Plus,
                    contentDescription = null,
                    tint = colors.ink2,
                    size = 16.dp,
                )
            },
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .clip(RoundedCornerShape(radii.sm))
                .background(colors.surface2)
                .border(1.dp, colors.border, RoundedCornerShape(radii.sm))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                text = "100%",
                color = colors.muted,
                style = MindFlowTheme.typography.micro,
            )
        }
    }
}

@Composable
private fun EditableNodeCard(
    text: String,
    onTextChange: (String) -> Unit,
    placeholder: String,
    subtitle: String?,
    width: Dp,
    height: Dp,
    root: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(if (root) 10.dp else 8.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val focusManager = LocalFocusManager.current
    val textStyle: TextStyle = if (root) {
        MindFlowTheme.typography.label.copy(
            color = colors.ink,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    } else {
        MindFlowTheme.typography.nodeTitle.copy(color = colors.ink)
    }

    Column(
        modifier = modifier
            .width(width)
            .height(height)
            .then(if (root) Modifier.shadow(2.dp, shape) else Modifier)
            .clip(shape)
            .background(colors.raised)
            .border(
                width = if (focused) 1.5.dp else 1.dp,
                color = if (focused) colors.focusRing else if (root) colors.borderStrong else colors.border,
                shape = shape,
            )
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = if (root) Arrangement.Center else Arrangement.Top,
        horizontalAlignment = if (root) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            textStyle = textStyle,
            cursorBrush = SolidColor(colors.accentDeep),
            maxLines = 2,
            interactionSource = interactionSource,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { innerTextField ->
                Box {
                    if (text.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = colors.faint,
                            style = textStyle,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
        )
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = colors.muted,
                style = MindFlowTheme.typography.caption.copy(lineHeight = 15.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
