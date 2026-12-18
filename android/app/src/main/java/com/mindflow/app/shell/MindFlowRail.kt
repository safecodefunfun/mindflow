package com.mindflow.app.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 最左侧深色图标栏。对齐 PC 端 `Ribbon`：
 * - 顶部反白 logo；
 * - Ray / 知识库 / 笔记 三个一级入口；
 * - 底部设置入口（PC 在底部菜单里，Android 直接露出，减少一次点击）。
 *
 * 选中态沿用 PC 的「浅色底片 + 墨色图标」，不用绿色块，
 * 绿色只留给品牌标记、Ray 与状态点缀。
 */
@Composable
fun MindFlowRail(
    selected: ShellDestination,
    settingsOpen: Boolean,
    onSelect: (ShellDestination) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    Column(
        modifier = modifier
            .width(MindFlowTheme.sizes.railWidth)
            .fillMaxHeight()
            .background(colors.rail)
            .padding(top = 10.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
    ) {
        BrandImage(
            resId = BrandAssets.MarkInverse,
            contentDescription = "MindFlow",
            size = 24.dp,
            modifier = Modifier.padding(bottom = 14.dp),
        )

        RailItem(
            label = "Ray",
            selected = selected == ShellDestination.Ray,
            onClick = { onSelect(ShellDestination.Ray) },
        ) {
            // PC：未选中用深色背景版头像，选中后用浅色底片 + 常规头像。
            BrandImage(
                resId = if (selected == ShellDestination.Ray) BrandAssets.RayAvatar else BrandAssets.RayAvatarDark,
                contentDescription = null,
                size = 24.dp,
            )
        }

        RailItem(
            label = "知识库",
            selected = selected == ShellDestination.KnowledgeBase,
            onClick = { onSelect(ShellDestination.KnowledgeBase) },
        ) {
            BrandIcon(
                resId = BrandIcons.KnowledgeBase,
                contentDescription = null,
                tint = if (selected == ShellDestination.KnowledgeBase) colors.railInkActive else colors.railInk,
                size = 24.dp,
            )
        }

        RailItem(
            label = "笔记",
            selected = selected == ShellDestination.Notes,
            onClick = { onSelect(ShellDestination.Notes) },
        ) {
            BrandIcon(
                resId = BrandIcons.Note,
                contentDescription = null,
                tint = if (selected == ShellDestination.Notes) colors.railInkActive else colors.railInk,
                size = 24.dp,
            )
        }

        Spacer(Modifier.weight(1f))

        RailItem(
            label = "设置",
            selected = settingsOpen,
            onClick = onSettings,
        ) {
            BrandIcon(
                resId = BrandIcons.Settings,
                contentDescription = null,
                tint = if (settingsOpen) colors.railInkActive else colors.railInk,
                size = 20.dp,
            )
        }
    }
}

@Composable
private fun RailItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    Column(
        modifier = Modifier
            .width(48.dp)
            .clip(RoundedCornerShape(radii.lg))
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(MindFlowTheme.sizes.railIconBox)
                .clip(RoundedCornerShape(9.dp))
                .background(if (selected) colors.railInk else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = if (selected) colors.railInkActive else colors.railInk,
            style = MindFlowTheme.typography.railLabel,
            maxLines = 1,
        )
    }
}
