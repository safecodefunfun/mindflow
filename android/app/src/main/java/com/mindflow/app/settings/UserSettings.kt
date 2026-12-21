package com.mindflow.app.settings

import android.content.Context

/**
 * 主题模式。PC 端目前只有浅色；Android 端按需求补上深色，
 * 默认「跟随系统」，避免首次启动就与系统设置冲突。
 */
enum class ThemeMode(val label: String) {
    System("跟随系统"),
    Light("浅色"),
    Dark("深色"),
}

/**
 * 界面设置。字段与 PC 端 `src/lib/ui-settings.ts` 的 `UiSettings` 对齐：
 * - fontScale：0.9 / 1 / 1.1 / 1.2，对应 PC 的小 / 标准 / 大 / 特大
 * - 深色主题是 Android 新增字段
 *
 * 存储键使用 `mindflow.android.ui.v1`，与 PC 的 `mindflow.ui.v1` 区分，
 * 后续如需跨端同步设置，再单独定义同步契约。
 */
data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val fontScale: Float = 1f,
)

val FontScaleOptions: List<Pair<Float, String>> = listOf(
    0.9f to "小",
    1f to "标准",
    1.1f to "大",
    1.2f to "特大",
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): UserSettings {
        val theme = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.System.name) ?: ThemeMode.System.name)
        }.getOrDefault(ThemeMode.System)
        val scale = prefs.getFloat(KEY_FONT_SCALE, 1f).takeIf { it in 0.8f..1.4f } ?: 1f
        return UserSettings(themeMode = theme, fontScale = scale)
    }

    fun save(settings: UserSettings) {
        prefs.edit()
            .putString(KEY_THEME, settings.themeMode.name)
            .putFloat(KEY_FONT_SCALE, settings.fontScale)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "mindflow.android.ui.v1"
        const val KEY_THEME = "themeMode"
        const val KEY_FONT_SCALE = "fontScale"
    }
}
