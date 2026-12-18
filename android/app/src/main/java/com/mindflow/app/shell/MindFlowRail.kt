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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandActiveIcons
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
            // Ray 不是线性图标，选中时仍用常规头像；底片由 RailItem 容器绘制。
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
            if (selected == ShellDestination.KnowledgeBase) {
                // 双色 active 矢量：不加 tint，底片由容器绘制。
                BrandImage(
                    resId = BrandActiveIcons.KnowledgeBase,
                    contentDescription = null,
                    size = 24.dp,
                )
            } else {
                BrandIcon(
                    resId = BrandIcons.KnowledgeBase,
                    contentDescription = null,
                    tint = colors.railInk,
                    size = 24.dp,
                )
            }
        }

        RailItem(
            label = "笔记",
            selected = selected == ShellDestination.Notes,
            onClick = { onSelect(ShellDestination.Notes) },
        ) {
            if (selected == ShellDestination.Notes) {
                BrandImage(
                    resId = BrandActiveIcons.Note,
                    contentDescription = null,
                    size = 24.dp,
                )
            } else {
                BrandIcon(
                    resId = BrandIcons.Note,
                    contentDescription = null,
                    tint = colors.railInk,
                    size = 24.dp,
                )
            }
        }

        Spacer(Modifier.weight(1f))

        RailItem(
            label = "设置",
            selected = settingsOpen,
            onClick = onSettings,
        ) {
            if (settingsOpen) {
                BrandImage(
                    resId = BrandActiveIcons.Settings,
                    contentDescription = null,
                    size = 20.dp,
                )
            } else {
                BrandIcon(
                    resId = BrandIcons.Settings,
                    contentDescription = null,
                    tint = colors.railInk,
                    size = 20.dp,
                )
            }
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
    // active 矢量固定为浅底配色（#1E7A46 / #2E9E60）。
    // 浅色界面用 accentSoft 底片；深色图标栏改用 railInk 浅底，避免深绿压在深绿上。
    val selectedPlate = if (colors.background.luminance() < 0.5f) colors.railInk else colors.accentSoft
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
                .background(if (selected) selectedPlate else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = if (selected) colors.accent else colors.railInk,
            style = MindFlowTheme.typography.railLabel,
            maxLines = 1,
        )
    }
}
