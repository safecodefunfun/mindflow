package com.mindflow.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

val LocalMindFlowColors = staticCompositionLocalOf { MindFlowLightColors }
val LocalMindFlowSpacing = staticCompositionLocalOf { MindFlowSpacing() }
val LocalMindFlowRadii = staticCompositionLocalOf { MindFlowRadii() }
val LocalMindFlowSizes = staticCompositionLocalOf { MindFlowSizes() }
val LocalMindFlowStrokes = staticCompositionLocalOf { MindFlowStrokes() }
val LocalMindFlowTypography = staticCompositionLocalOf { MindFlowTypography() }

/**
 * MindFlow 主题入口。
 *
 * @param darkTheme 浅色 / 深色。设置页可选「跟随系统 / 浅色 / 深色」。
 * @param fontScale 界面整体缩放，对齐 PC 端 `mindflow.ui.v1` 的字号档位
 *                  （0.9 / 1 / 1.1 / 1.2）。PC 用 CSS zoom 等比放大整体，
 *                  Android 通过缩放 Density 实现同样效果：dp 与 sp 一起放大，
 *                  不会出现只放大文字导致按钮装不下、图标错位。
 */
@Composable
fun MindFlowTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    fontScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) MindFlowDarkColors else MindFlowLightColors
    val spacing = remember { MindFlowSpacing() }
    val radii = remember { MindFlowRadii() }
    val sizes = remember { MindFlowSizes() }
    val strokes = remember { MindFlowStrokes() }
    val typography = remember { MindFlowTypography() }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, fontScale) {
        Density(
            density = baseDensity.density * fontScale,
            fontScale = baseDensity.fontScale * fontScale,
        )
    }

    CompositionLocalProvider(
        LocalMindFlowColors provides colors,
        LocalMindFlowSpacing provides spacing,
        LocalMindFlowRadii provides radii,
        LocalMindFlowSizes provides sizes,
        LocalMindFlowStrokes provides strokes,
        LocalMindFlowTypography provides typography,
        LocalDensity provides scaledDensity,
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterialColorScheme(darkTheme),
            content = content,
        )
    }
}

/**
 * 供 Compose 组件读取的 token 入口：`MindFlowTheme.colors.ink`。
 */
object MindFlowTheme {
    val colors: MindFlowColors
        @Composable
        @ReadOnlyComposable
        get() = LocalMindFlowColors.current

    val spacing: MindFlowSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalMindFlowSpacing.current

    val radii: MindFlowRadii
        @Composable
        @ReadOnlyComposable
        get() = LocalMindFlowRadii.current

    val sizes: MindFlowSizes
        @Composable
        @ReadOnlyComposable
        get() = LocalMindFlowSizes.current

    val strokes: MindFlowStrokes
        @Composable
        @ReadOnlyComposable
        get() = LocalMindFlowStrokes.current

    val typography: MindFlowTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalMindFlowTypography.current
}

private fun MindFlowColors.toMaterialColorScheme(dark: Boolean) =
    if (dark) {
        darkColorScheme(
            primary = accentDeep,
            onPrimary = onAccent,
            primaryContainer = accentSoft,
            onPrimaryContainer = accentDeep,
            secondary = accent,
            onSecondary = onAccent,
            background = background,
            onBackground = ink,
            surface = surface,
            onSurface = ink,
            surfaceVariant = surface2,
            onSurfaceVariant = ink2,
            outline = border,
            outlineVariant = divider,
            error = danger,
            onError = surface,
        )
    } else {
        lightColorScheme(
            primary = accentDeep,
            onPrimary = onAccent,
            primaryContainer = accentSoft,
            onPrimaryContainer = accentDeep,
            secondary = accent,
            onSecondary = onAccent,
            background = background,
            onBackground = ink,
            surface = surface,
            onSurface = ink,
            surfaceVariant = surface2,
            onSurfaceVariant = ink2,
            outline = border,
            outlineVariant = divider,
            error = danger,
            onError = surface,
        )
    }
