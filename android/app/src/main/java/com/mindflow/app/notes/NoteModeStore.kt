package com.mindflow.app.notes

import android.content.Context

/**
 * 节点模式（创造 / 流动 / 自由）的本地持久化。
 *
 * 与 PC 端 `src/lib/note-mode.ts` 的 `mindflow.notes.mode.v1` 对应，
 * Android 用独立的键名 `mindflow.android.notes.mode.v1`，避免与 Web 的
 * localStorage 混淆（两端不同步设置）。
 */
class NoteModeStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): NoteMode = NoteMode.fromKey(prefs.getString(KEY_MODE, null))

    fun save(mode: NoteMode) {
        prefs.edit().putString(KEY_MODE, mode.key).apply()
    }

    private companion object {
        const val PREFS_NAME = "mindflow.android.notes.mode.v1"
        const val KEY_MODE = "mode"
    }
}
