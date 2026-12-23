package com.mindflow.app.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 浮动页面级底栏：Obsidian 移动端截图一底部胶囊的逐按钮对应
 * （对应差距分析文档的 G3 / P0-3）。
 *
 * 与固定占高的 [MindFlowBottomBar]（Ray / 知识库 / 笔记应用级导航）分层：
 * 笔记页（导图 / 文档）显示本胶囊，列表页 / 知识库页 / Ray 页保留应用级底栏。
 *
 * 视觉规格（与 Obsidian 的浮动胶囊一致）：
 * - 高 52dp、圆角 `radii.pill` 的胶囊，`surface` 底 + 1dp `border` + 8dp 阴影；
 * - 外层 `navigationBarsPadding()` 之上再留 12dp 底部间距，浮在内容区上；
 * - 内容左→右与截图一一对应：← 返回 / → 前进 / 🔍 搜索 / ＋ 新建 /
 *   ⑨ 标签数徽标 / ☰ 菜单；
 * - 返回 / 前进不可用时（图标 tint `faint`）不可点；
 * - 按钮 40dp 热区、间距 4dp、左右内边距 8dp。
 *
 * @param canBack 是否有可返回的上一页（由界面层的 NavHistory 提供）。
 * @param canForward 是否有可前进的下一页。
 * @param tabCount 当前打开的标签页数量（⑨ 徽标的数字）。
 */
@Composable
fun BoxScope.MindFlowFloatBar(
    canBack: Boolean,
    canForward: Boolean,
    tabCount: Int,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onSearch: () -> Unit,
    onCreate: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val sizes = MindFlowTheme.sizes
    val pillShape = RoundedCornerShape(MindFlowTheme.radii.pill)

    Box(
        modifier = modifier
            .align(Alignment.BottomCenter)
            // 胶囊浮在内容之上：先避开系统手势导航条，再留 12dp 呼吸间距。
            .navigationBarsPadding()
            .padding(bottom = MindFlowTheme.spacing.lg),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = pillShape,
            color = colors.surface,
            border = BorderStroke(MindFlowTheme.strokes.hairline, colors.border),
            shadowElevation = 8.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = MindFlowTheme.spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MindFlowTheme.spacing.xs),
            ) {
                // ← 返回：品牌图标集没有独立 arrow-left，Chevron 旋转 180° 复用
                //（与 MindFlowTopBar.TopBarLeading 同一手法）。
                FloatBarButton(
                    enabled = canBack,
                    onClick = onBack,
                    description = "返回",
                ) {
                    BrandIcon(
                        BrandIcons.Chevron,
                        contentDescription = null,
                        tint = if (canBack) colors.ink2 else colors.faint,
                        size = sizes.iconMd,
                        modifier = Modifier.rotate(180f),
                    )
                }
                FloatBarButton(
                    enabled = canForward,
                    onClick = onForward,
                    description = "前进",
                ) {
                    BrandIcon(
                        BrandIcons.Chevron,
                        contentDescription = null,
                        tint = if (canForward) colors.ink2 else colors.faint,
                        size = sizes.iconMd,
                    )
                }
                FloatBarButton(onClick = onSearch, description = "搜索") {
                    BrandIcon(BrandIcons.Search, null, tint = colors.ink2, size = sizes.iconMd)
                }
                FloatBarButton(onClick = onCreate, description = "新建") {
                    BrandIcon(BrandIcons.Plus, null, tint = colors.ink2, size = sizes.iconMd)
                }
                // ⑨ 标签数徽标：方框数字（surfaceSunken 底、6dp 圆角），
                // 与 Obsidian 截图里的方框数字一致。
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(MindFlowTheme.radii.sm))
                        .background(colors.surfaceSunken)
                        .clickable(onClick = onTabs),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$tabCount",
                        color = colors.ink2,
                        style = MindFlowTheme.typography.control,
                    )
                }
                FloatBarButton(onClick = onMenu, description = "菜单") {
                    BrandIcon(BrandIcons.More, null, tint = colors.ink2, size = sizes.iconMd)
                }
            }
        }
    }
}

/**
 * 浮动胶囊里的单个图标按钮：40dp 圆角热区，图标 20dp 居中。
 * 禁用（返回 / 前进到头）时 `clickable(enabled = false)` 不响应点击。
 */
@Composable
private fun FloatBarButton(
    enabled: Boolean = true,
    onClick: () -> Unit,
    description: String,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(MindFlowTheme.radii.md))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
