package com.mindflow.app.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandActiveIcons
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 底部导航：Ray / 知识库 / 笔记。
 *
 * 深色面板在两个主题下都使用 `rail` 令牌，保持「深色导航」的品牌外观；
 * 选中态用双色 active 矢量 + `railInk` 浅色底片，未选中用 line 图标 +
 * `railInk` tint。设置入口不在这里，已移到顶栏齿轮。
 *
 * 导航栏自身处理 `navigationBarsPadding()`：手势 / 三键导航的 inset 由
 * 深色底片覆盖，内容列只占剩余高度，因此列表、导图、文档、Ray 与搜索页
 * 都不会被底栏遮挡。
 */
@Composable
fun MindFlowBottomBar(
    selected: ShellDestination,
    onSelect: (ShellDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.rail)
            .navigationBarsPadding()
            .height(MindFlowTheme.sizes.bottomBarHeight)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BottomBarItem(
            label = "Ray",
            selected = selected == ShellDestination.Ray,
            onClick = { onSelect(ShellDestination.Ray) },
        ) {
            // Ray 没有线性图标，选中 / 未选中继续用深浅两版头像，底片由容器绘制。
            BrandImage(
                resId = if (selected == ShellDestination.Ray) {
                    BrandAssets.RayAvatar
                } else {
                    BrandAssets.RayAvatarDark
                },
                contentDescription = null,
                size = 24.dp,
            )
        }

        BottomBarItem(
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

        BottomBarItem(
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
    }
}

@Composable
private fun RowScope.BottomBarItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    // active 矢量固定为浅底配色，因此深色底栏始终配 railInk 浅色底片。
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(RoundedCornerShape(radii.lg))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(MindFlowTheme.sizes.bottomBarIconBox)
                .clip(RoundedCornerShape(radii.lg))
                .background(if (selected) colors.railInk else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = if (selected) colors.accent else colors.railInk,
            style = MindFlowTheme.typography.navLabel,
            maxLines = 1,
        )
    }
}
