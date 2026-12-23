package com.mindflow.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 字号 token。对应 PC 端 `--fs-*` 与最终收敛层的字号层级：
 *
 * | Token        | PC 值     | 用途                         |
 * | ------------ | --------- | ---------------------------- |
 * | micro        | 10px      | 状态栏、极简辅助信息          |
 * | caption      | 11px      | 元信息、提示                  |
 * | control      | 12px      | 按钮、标签页                  |
 * | label        | 12.5px    | 侧栏标题、顶栏页面名、控件     |
 * | body         | 13px      | 正文（PC body 基准）          |
 * | brand        | 15px      | 品牌名 / 空状态标题           |
 * | docTitle     | 26px      | 文档视图大标题                |
 * | navLabel     | 10.5px    | 底部导航文字                  |
 * | titleLg      | 18px      | 顶栏标题、页面大标题（§1.3）   |
 * | titleMd      | 16px      | 卡片标题、分组标题（§1.3）     |
 * | bodyLg       | 14px      | 描述、正文、输入占位（§1.3）   |
 *
 * 字体使用系统默认无衬线，与 PC 端 `-apple-system / Segoe UI / PingFang SC`
 * 一样走平台字体栈，不额外打包字体文件。
 */
@Immutable
data class MindFlowTypography(
    /** 顶栏标题、页面大标题。对应 IMPROVEMENTS.md §1.3：18sp / 24sp / SemiBold / -0.2sp。 */
    val titleLg: TextStyle = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    /** 卡片标题、分组标题。对应 IMPROVEMENTS.md §1.3：16sp / 22sp / SemiBold。 */
    val titleMd: TextStyle = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    /** 描述、正文、输入占位。对应 IMPROVEMENTS.md §1.3：14sp / 21sp。 */
    val bodyLg: TextStyle = TextStyle(
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    val navLabel: TextStyle = TextStyle(
        fontSize = 10.5.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.2.sp,
        fontWeight = FontWeight.Normal,
    ),
    val micro: TextStyle = TextStyle(
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.2.sp,
    ),
    val caption: TextStyle = TextStyle(
        fontSize = 11.sp,
        lineHeight = 16.sp,
    ),
    val control: TextStyle = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    val label: TextStyle = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
    ),
    val body: TextStyle = TextStyle(
        fontSize = 13.sp,
        lineHeight = 22.sp,
    ),
    val brand: TextStyle = TextStyle(
        fontSize = 15.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    val emptyTitle: TextStyle = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    val docTitle: TextStyle = TextStyle(
        fontSize = 26.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.5).sp,
    ),
    val nodeTitle: TextStyle = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Medium,
    ),
    val fontFamily: FontFamily = FontFamily.Default,
)
