package com.mindflow.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 格式工具条上的一个动作，取值与 PC `NoteEditor.tsx:980-1063` 逐项对齐。
 *
 * 从 `DocumentPreview.kt` 移到本文件：文档内工具条与浮动工具条共用同一份
 * 动作定义，避免两套枚举漂移。
 */
internal enum class FormatAction(
    val label: String,
    val before: String,
    val after: String,
    val placeholder: String,
    val linePrefix: Boolean,
    val emphasis: FormatEmphasis = FormatEmphasis.None,
    val linkIcon: Boolean = false,
) {
    Bold("B", "**", "**", "文本", false, FormatEmphasis.Bold),
    Italic("I", "*", "*", "文本", false, FormatEmphasis.Italic),
    Strike("S", "~~", "~~", "文本", false, FormatEmphasis.Strike),
    Code("</>", "`", "`", "code", false),
    H1("H1", "# ", "# ", "", true),
    H2("H2", "## ", "## ", "", true),
    Bullet("列表", "- ", "- ", "", true),
    Quote("引用", "> ", "> ", "", true),
    Link("链接", "[", "](https://)", "文字", false, linkIcon = true),
}

internal enum class FormatEmphasis { None, Bold, Italic, Strike }

/**
 * 键盘感知的浮动格式工具条。对应差距分析 P0-1（`docs/android-vs-obsidian-gap-2026-12-23.md`）。
 *
 * 与文档内 `FormatToolbar` 的分工：正文输入框聚焦后由本工具条接管（文档内
 * 那条隐藏），键盘弹出时它贴着键盘上沿，永远可达 —— 不再随 `verticalScroll`
 * 滚走、不再被键盘遮挡。
 *
 * 用法：放进内容 `Box`，调用方传 `modifier = Modifier.align(Alignment.BottomCenter)`
 * 定位；`imePadding()` 已在内部应用（`MainActivity` 已 `enableEdgeToEdge()`，
 * API 30+ 的 softInputMode 为 ADJUST_RESIZE，`WindowInsets.ime` 可用），
 * 键盘弹出时自动顶到键盘上沿，不需要调用方再处理键盘。
 *
 * 动作序列（左→右，与 Obsidian 截图三对齐）：
 * 撤销 / 重做 / 待办 / 标签 / 图片 / 附件 / H1 / B / I / S / 代码 / 列表 / 引用 / 链接 / 插入块(+)
 *
 * @param canUndo / [canRedo] 撤销 / 重做可用性；false 时图标 tint 走 `colors.faint`
 *   且不可点（与顶栏按钮的置灰语义一致）。
 * @param onImage / [onAttachment] 点击后由调用方起文件选择器（`DocumentPreview`
 *   负责），本条只负责回调，不直接碰 Android 文件系统。
 */
@Composable
internal fun MindFlowFormatBar(
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTodo: () -> Unit,
    onTag: () -> Unit,
    onImage: () -> Unit,
    onAttachment: () -> Unit,
    onAction: (FormatAction) -> Unit,
    onOpenBlocks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    val shape = RoundedCornerShape(radii.pill)

    // 胶囊本体：surface 底 + 1dp border + 阴影；横向可滚动；高 44dp。
    // imePadding 放在链尾：键盘弹出时把整条顶到键盘上沿。
    Row(
        modifier = modifier
            .shadow(6.dp, shape)
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border, shape)
            .imePadding()
            .horizontalScroll(rememberScrollState())
            .height(44.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // 历史：撤销 / 重做（禁用时 tint faint、不可点）
        FormatBarButton(
            contentDescription = "撤销",
            onClick = onUndo,
            enabled = canUndo,
            icon = BrandIcons.Undo,
        )
        FormatBarButton(
            contentDescription = "重做",
            onClick = onRedo,
            enabled = canRedo,
            icon = BrandIcons.Redo,
        )
        // 插入：待办 / 标签 / 图片 / 附件
        FormatBarButton(contentDescription = "待办", onClick = onTodo, label = "☑")
        FormatBarButton(
            contentDescription = "标签",
            onClick = onTag,
            icon = BrandIcons.Tag,
        )
        FormatBarButton(contentDescription = "图片", onClick = onImage, label = "图片")
        FormatBarButton(
            contentDescription = "附件",
            onClick = onAttachment,
            icon = BrandIcons.Attachment,
        )
        // 文本：H1 / B / I / S / 代码 / 列表 / 引用 / 链接
        FormatBarButton(
            contentDescription = "标题 1",
            onClick = { onAction(FormatAction.H1) },
            label = "H1",
        )
        FormatBarButton(
            contentDescription = "粗体",
            onClick = { onAction(FormatAction.Bold) },
            label = "B",
            emphasis = FormatEmphasis.Bold,
        )
        FormatBarButton(
            contentDescription = "斜体",
            onClick = { onAction(FormatAction.Italic) },
            label = "I",
            emphasis = FormatEmphasis.Italic,
        )
        FormatBarButton(
            contentDescription = "删除线",
            onClick = { onAction(FormatAction.Strike) },
            label = "S",
            emphasis = FormatEmphasis.Strike,
        )
        FormatBarButton(
            contentDescription = "代码",
            onClick = { onAction(FormatAction.Code) },
            label = "</>",
        )
        FormatBarButton(
            contentDescription = "列表",
            onClick = { onAction(FormatAction.Bullet) },
            label = "列表",
        )
        FormatBarButton(
            contentDescription = "引用",
            onClick = { onAction(FormatAction.Quote) },
            label = "引用",
        )
        FormatBarButton(
            contentDescription = "链接",
            onClick = { onAction(FormatAction.Link) },
            icon = BrandIcons.Link,
        )
        // 末尾「插入块」：accentSoft 底片，与文档内工具条的 `+` 一致。
        FormatBarBlocksButton(onClick = onOpenBlocks)
    }
}

/**
 * 浮动工具条按钮：36dp 圆角方块，`surfaceSunken` 底；禁用时 tint 走
 * `colors.faint` 且不可点。
 *
 * 图标（[icon] 非空）与文字（[label]）二选一；文字按钮的字形按 [emphasis]
 * 加粗 / 斜体 / 删除线，让 B/I/S 自解释。
 */
@Composable
private fun FormatBarButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Int? = null,
    label: String? = null,
    emphasis: FormatEmphasis = FormatEmphasis.None,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    val tint = if (enabled) colors.ink2 else colors.faint
    val style = MindFlowTheme.typography.control.copy(
        color = tint,
        fontWeight = if (emphasis == FormatEmphasis.Bold) FontWeight.Bold else FontWeight.Medium,
        fontStyle = if (emphasis == FormatEmphasis.Italic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = if (emphasis == FormatEmphasis.Strike) {
            TextDecoration.LineThrough
        } else {
            TextDecoration.None
        },
    )
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(radii.md))
            .background(colors.surfaceSunken)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            BrandIcon(resId = icon, contentDescription = null, tint = tint, size = 18.dp)
        } else {
            Text(text = label.orEmpty(), style = style)
        }
    }
}

/** 末尾「插入块」按钮：accentSoft 底片 + Plus 图标，打开 `/` 块菜单。 */
@Composable
private fun FormatBarBlocksButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(radii.md))
            .background(colors.accentSoft)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BrandIcon(
            resId = BrandIcons.Plus,
            contentDescription = "插入块",
            tint = colors.accentDeep,
            size = 18.dp,
        )
    }
}
