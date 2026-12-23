package com.mindflow.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme

/** §1.4：分组标题行高 44dp（无对应尺寸令牌，集中在此声明）。 */
private val GroupHeaderHeight: Dp = 44.dp

/** §1.4：折叠动画 180ms。 */
private const val GroupHeaderAnimMillis = 180

/**
 * 分组标题行。
 *
 * 对应 IMPROVEMENTS.md §1.4 的 `MindFlowGroupHeader`，用于 §2.3 页面列表、
 * §2.7 知识库分组（个人 / 共享 / 订阅）、§2.9 搜索结果分组：
 * - 高 44dp，标题 15sp Medium + 可选计数（`caption` / `muted`）；
 * - 右侧可选 `+` 添加按钮与 chevron，chevron 按 [expanded] 旋转 90°；
 * - **折叠动画由调用方负责**，本组件只提供 header（`AnimatedVisibility` 180ms）。
 *
 * @param onToggle 整行点击回调，null 时整行不可点击。
 * @param onAdd 右侧 `+` 回调，null 时不显示 `+`。
 */
@Composable
fun MindFlowGroupHeader(
    title: String,
    count: Int? = null,
    expanded: Boolean = true,
    onToggle: (() -> Unit)? = null,
    onAdd: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val sizes = MindFlowTheme.sizes
    val spacing = MindFlowTheme.spacing
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(GroupHeaderAnimMillis),
        label = "groupHeaderChevron",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(GroupHeaderHeight)
            .then(
                if (onToggle != null) {
                    Modifier.clickable(role = Role.Button, onClick = onToggle)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = spacing.xl),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MindFlowTheme.typography.brand.copy(fontWeight = FontWeight.Medium),
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (count != null) {
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = count.toString(),
                style = MindFlowTheme.typography.caption,
                color = colors.muted,
                maxLines = 1,
            )
        }
        Spacer(Modifier.weight(1f))
        if (onAdd != null) {
            Box(
                modifier = Modifier
                    .size(sizes.touchTarget)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) {
                BrandIcon(
                    resId = BrandIcons.Plus,
                    contentDescription = "添加",
                    tint = colors.muted,
                    size = sizes.iconSm,
                )
            }
        }
        BrandIcon(
            resId = BrandIcons.Chevron,
            contentDescription = null,
            tint = colors.faint,
            size = sizes.iconXs,
            modifier = Modifier.rotate(rotation),
        )
    }
}
