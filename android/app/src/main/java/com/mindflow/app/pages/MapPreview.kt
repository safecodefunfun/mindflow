package com.mindflow.app.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Block
import com.mindflow.core.model.Page

/**
 * 导图视图（阶段一只读预览）。
 *
 * 布局规则与 PC 端一致：纯白画布、根节点在上、子节点横向排布、
 * 圆角连线只连接父子，不画装饰。
 *
 * 没有实现：拖拽、框选、缩放、节点编辑。这些属于阶段二，
 * 界面上用「只读预览」明确标注，避免让骨架看起来已经可用。
 */
@Composable
fun MapPreview(page: Page, modifier: Modifier = Modifier) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        val width = maxWidth
        // 手机内容区高度有限，给画布一个最小高度并允许纵向滚动，
        // 避免根节点与子节点在小屏 / 大字号下被裁掉。
        val canvasHeight = maxHeight.coerceAtLeast(280.dp)
        val children = page.root.children.take(3)
        val pad = 16.dp
        val gap = 10.dp
        val childWidth = if (children.isEmpty()) {
            0.dp
        } else {
            ((width - pad * 2 - gap * (children.size - 1).toFloat()) / children.size.toFloat())
                .coerceAtMost(132.dp)
        }
        val groupWidth = if (children.isEmpty()) {
            0.dp
        } else {
            childWidth * children.size.toFloat() + gap * (children.size - 1).toFloat()
        }
        val startX = (width - groupWidth) / 2
        val rootWidth = (width - 56.dp).coerceAtMost(200.dp)
        val rootX = (width - rootWidth) / 2
        val rootY = 40.dp
        val rootHeight = 52.dp
        val childY = rootY + 106.dp
        val childHeight = 82.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(canvasHeight),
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

                NodeCard(
                    title = page.root.text,
                    subtitle = null,
                    width = rootWidth,
                    height = rootHeight,
                    root = true,
                    modifier = Modifier.offset(x = rootX, y = rootY),
                )

                children.forEachIndexed { index, block ->
                    val childX = startX + (childWidth + gap) * index.toFloat()
                    NodeCard(
                        title = block.text,
                        subtitle = block.body?.replace('\n', ' ')?.take(44),
                        width = childWidth,
                        height = childHeight,
                        root = false,
                        modifier = Modifier.offset(x = childX, y = childY),
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(5.dp).background(colors.brandGreen, CircleShape))
                    Text(
                        text = "导图视图 · 只读预览",
                        color = colors.muted,
                        style = MindFlowTheme.typography.micro,
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "拖拽、缩放与节点编辑将在阶段二接入",
                        color = colors.faint,
                        style = MindFlowTheme.typography.micro,
                        modifier = Modifier.widthIn(max = 240.dp),
                    )
                }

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
    }
}

@Composable
private fun NodeCard(
    title: String,
    subtitle: String?,
    width: Dp,
    height: Dp,
    root: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(if (root) 10.dp else 8.dp)
    Column(
        modifier = modifier
            .width(width)
            .height(height)
            .then(if (root) Modifier.shadow(2.dp, shape) else Modifier)
            .clip(shape)
            .background(colors.raised)
            .border(1.dp, if (root) colors.borderStrong else colors.border, shape)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = if (root) Arrangement.Center else Arrangement.Top,
        horizontalAlignment = if (root) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Text(
            text = title,
            color = colors.ink,
            style = if (root) {
                MindFlowTheme.typography.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            } else {
                MindFlowTheme.typography.nodeTitle
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (root) TextAlign.Center else TextAlign.Start,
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
