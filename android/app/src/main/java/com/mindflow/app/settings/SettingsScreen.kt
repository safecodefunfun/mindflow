package com.mindflow.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.shell.IconTap
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowSegmentedControl
import com.mindflow.designsystem.component.SegmentOption
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 全页设置。PC 端设置页从图标栏右侧铺满，Android 沿用同一层级：
 * 图标栏保留，内容列整体切换为设置页。
 *
 * 当前提供外观（主题、字号）与本地存储说明；
 * 模型、同步、快捷键等设置项在后续阶段接入。
 */
@Composable
fun SettingsScreen(
    settings: UserSettings,
    onSettingsChange: (UserSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconTap(onClick = onBack, description = "返回") {
                    BrandIcon(
                        resId = BrandIcons.Chevron,
                        contentDescription = null,
                        tint = colors.ink2,
                        size = 18.dp,
                        modifier = Modifier.rotate(180f),
                    )
                }
                Column {
                    Text(
                        text = "设置",
                        color = colors.ink,
                        style = MindFlowTheme.typography.emptyTitle,
                    )
                    Text(
                        text = "MindFlow for Android · 本地编辑",
                        color = colors.faint,
                        style = MindFlowTheme.typography.caption,
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.divider),
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SettingsCard(
                        title = "外观",
                        description = "颜色、间距、字号来自 PC 端设计令牌；深色档为 Android 新增，待视觉工程师校准。",
                    ) {
                        SettingsLabel("主题")
                        MindFlowSegmentedControl(
                            options = ThemeMode.entries.map { SegmentOption(it, it.label) },
                            selected = settings.themeMode,
                            onSelect = { onSettingsChange(settings.copy(themeMode = it)) },
                            modifier = Modifier.fillMaxWidth(),
                            height = 36.dp,
                            equalWidth = true,
                        )
                        Spacer(Modifier.height(14.dp))
                        SettingsLabel("界面字号")
                        MindFlowSegmentedControl(
                            options = FontScaleOptions.map { SegmentOption(it.first, it.second) },
                            selected = settings.fontScale,
                            onSelect = { onSettingsChange(settings.copy(fontScale = it)) },
                            modifier = Modifier.fillMaxWidth(),
                            height = 36.dp,
                            equalWidth = true,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "字号按 PC 的 0.9 / 1 / 1.1 / 1.2 档位整体缩放界面。",
                            color = colors.faint,
                            style = MindFlowTheme.typography.caption,
                        )
                    }

                    SettingsCard(
                        title = "存储与同步",
                        description = "页面、块、文件夹与标签保存在本机；主题与字号保存在 SharedPreferences。",
                    ) {
                        SettingsValueRow(label = "本地库", value = "library.json")
                        SettingsDivider()
                        SettingsValueRow(label = "上一版备份", value = "library.backup.json")
                        SettingsDivider()
                        SettingsValueRow(label = "标签会话", value = "mindflow.android.tabs.v1")
                        SettingsDivider()
                        SettingsValueRow(label = "库格式", value = "mindflow-library v4")
                        SettingsDivider()
                        SettingsValueRow(label = "同步接口", value = "/sync-api（预留）")
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "库 JSON 字段与 PC 导出格式一致；标签只属于会话，不进入库或同步载荷。同步将沿用 SYNC_TOKEN 鉴权与三方合并契约，具体字段以服务端与同步工程师确认的版本为准。",
                            color = colors.faint,
                            style = MindFlowTheme.typography.caption,
                        )
                    }

                    SettingsCard(
                        title = "品牌与关于",
                        description = "图标、Ray 与启动图标均从仓库内的品牌物料派生，不另做一套视觉。",
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            BrandImage(
                                resId = BrandAssets.Mark,
                                contentDescription = null,
                                size = 34.dp,
                            )
                            Column {
                                Text(
                                    text = "MindFlow",
                                    color = colors.ink,
                                    style = MindFlowTheme.typography.brand,
                                )
                                Text(
                                    text = "Android 0.1.0 · 阶段三 · 页面组织与 Markdown",
                                    color = colors.faint,
                                    style = MindFlowTheme.typography.caption,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "品牌源：public/brand（运行期 /brand 绝对路径）与 assets/ray-brand-kit（设计交付物料）。" +
                                "Android 资源由 android/scripts/sync-brand-assets.mjs 生成，命名与来源见生成文件头部注释。",
                            color = colors.muted,
                            style = MindFlowTheme.typography.caption.copy(lineHeight = 18.sp),
                        )
                    }

                    Text(
                        text = "构建版本 0.1.0 (1) · Kotlin + Jetpack Compose · 本地 JSON + 多标签",
                        color = colors.faint,
                        style = MindFlowTheme.typography.micro,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    description: String,
    content: @Composable () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.xxl)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, colors.border, shape)
            .background(colors.surface, shape)
            .padding(16.dp),
    ) {
        Text(
            text = title,
            color = colors.ink,
            style = MindFlowTheme.typography.brand.copy(fontSize = 14.sp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = description,
            color = colors.faint,
            style = MindFlowTheme.typography.caption.copy(lineHeight = 17.sp),
        )
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
private fun SettingsLabel(text: String) {
    Text(
        text = text,
        color = MindFlowTheme.colors.ink2,
        style = MindFlowTheme.typography.control,
        modifier = Modifier.padding(bottom = 7.dp),
    )
}

@Composable
private fun SettingsValueRow(label: String, value: String) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = colors.ink2,
            style = MindFlowTheme.typography.control,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            color = colors.muted,
            style = MindFlowTheme.typography.caption,
        )
    }
}

@Composable
private fun SettingsDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MindFlowTheme.colors.divider),
    )
}
