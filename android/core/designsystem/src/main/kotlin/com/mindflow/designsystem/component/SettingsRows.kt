package com.mindflow.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 设置分组面板（全出血）。
 *
 * 对应 IMPROVEMENTS.md §1.4 的 `MindFlowSettingsGroup`，替代 §2.8 的
 * 「卡片堆」式 `SettingsCard`：
 * - 面板左右出血（无页边距），底色 `surface`，宽度占满；
 * - 可选分组标题，`caption` / `muted`，危险分组由调用方传 `danger` 标题；
 * - 行内容由 [content] 提供，通常为多个 [MindFlowSettingsRow]。
 */
@Composable
fun MindFlowSettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MindFlowTheme.colors
    val spacing = MindFlowTheme.spacing

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface),
    ) {
        if (title != null) {
            Text(
                text = title,
                style = MindFlowTheme.typography.caption,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(
                    start = spacing.xl,
                    end = spacing.xl,
                    top = spacing.lg,
                    bottom = spacing.sm,
                ),
            )
        }
        content()
    }
}

/**
 * 设置行。
 *
 * 对应 IMPROVEMENTS.md §1.4 的 `MindFlowSettingsRow`，用于 §2.8 设置页与账户页：
 * - 行高 `sizes.rowSm`（§1.2 定义为「设置行」；§1.4 写作 52dp，此处统一走令牌）；
 * - 可选 22dp 图标（`sizes.iconLg`）+ 15sp Medium 标题 + 右侧 value + chevron；
 * - 行底 1dp `rowDivider` 分隔线，左侧与内容对齐；
 * - [danger] 为真时图标与标题改用 `danger`（危险区，如「退出登录」）。
 *
 * @param onClick 为 null 时行不可点击，也不显示 chevron。
 * @param trailing 自定义右侧内容，非 null 时取代默认 chevron。
 */
@Composable
fun MindFlowSettingsRow(
    title: String,
    value: String? = null,
    @DrawableRes iconRes: Int? = null,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MindFlowTheme.colors
    val sizes = MindFlowTheme.sizes
    val spacing = MindFlowTheme.spacing
    val strokes = MindFlowTheme.strokes
    val contentColor = if (danger) colors.danger else colors.ink

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(sizes.rowSm)
                .then(
                    if (onClick != null) {
                        Modifier.clickable(role = Role.Button, onClick = onClick)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = spacing.xl),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (iconRes != null) {
                BrandIcon(
                    resId = iconRes,
                    contentDescription = null,
                    tint = if (danger) colors.danger else colors.muted,
                    size = sizes.iconLg,
                )
                Spacer(Modifier.width(spacing.lg))
            }
            Text(
                text = title,
                style = MindFlowTheme.typography.brand.copy(fontWeight = FontWeight.Medium),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (value != null) {
                Text(
                    text = value,
                    style = MindFlowTheme.typography.caption,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(spacing.sm))
            }
            if (trailing != null) {
                trailing()
            } else if (onClick != null) {
                BrandIcon(
                    resId = BrandIcons.Chevron,
                    contentDescription = null,
                    tint = colors.faint,
                    size = sizes.iconXs,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.xl)
                .height(strokes.hairline)
                .background(colors.rowDivider),
        )
    }
}
