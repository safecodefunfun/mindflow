package com.mindflow.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// 品牌色取自 mindflow Web 端 index.css 的 CSS 变量，保证安卓端与桌面端观感一致
val Accent = Color(0xFFBE36D3)
val AccentDeep = Color(0xFFA21CAF)
val AccentSoft = Color(0xFFFBEFFD)
val AccentTint = Color(0xFFFAF3FD)
val AccentLine = Color(0xFFE8C3F2)

val Bg = Color(0xFFF6F7F9)
val Surface = Color(0xFFFFFFFF)
val Surface2 = Color(0xFFFBFBFD)
val Surface3 = Color(0xFFF4F5F8)
val Hover = Color(0xFFF2F3F7)

val Ink = Color(0xFF1F2937)
val Ink2 = Color(0xFF4B5563)
val Ink3 = Color(0xFF6B7280)
val Faint = Color(0xFF9AA0AB)

val Border = Color(0xFFE6E9EF)
val BorderStrong = Color(0xFFD9DEE7)
val Divider = Color(0xFFEEF0F4)

val MapPurple = Color(0xFF7E22CE)
val MapPurpleSoft = Color(0xFFF3E8FF)
val DocBlue = Color(0xFF0369A1)
val DocBlueSoft = Color(0xFFE0F2FE)
val Success = Color(0xFF15803D)
val SuccessSoft = Color(0xFFECFDF5)
val Warn = Color(0xFFB45309)
val WarnSoft = Color(0xFFFFFBEB)
val Danger = Color(0xFFD92D20)
val DangerSoft = Color(0xFFFEF2F2)

private val LightColors = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = AccentSoft,
    onPrimaryContainer = AccentDeep,
    secondary = MapPurple,
    onSecondary = Color.White,
    secondaryContainer = MapPurpleSoft,
    onSecondaryContainer = MapPurple,
    tertiary = DocBlue,
    tertiaryContainer = DocBlueSoft,
    onTertiaryContainer = DocBlue,
    background = Bg,
    onBackground = Ink,
    surface = Surface,
    onSurface = Ink,
    surfaceVariant = Surface3,
    onSurfaceVariant = Ink2,
    surfaceContainer = Surface2,
    surfaceContainerHigh = Surface3,
    surfaceContainerLow = Surface,
    outline = BorderStrong,
    outlineVariant = Divider,
    error = Danger,
    errorContainer = DangerSoft,
    onErrorContainer = Danger,
)

private val AppTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun MindFlowTheme(content: @Composable () -> Unit) {
    // 骨架阶段只做浅色主题，与桌面端默认浅色一致
    isSystemInDarkTheme()
    MaterialTheme(colorScheme = LightColors, typography = AppTypography, content = content)
}
