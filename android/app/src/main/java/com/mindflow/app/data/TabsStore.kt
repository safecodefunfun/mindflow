package com.mindflow.app.data

import android.content.Context
import org.json.JSONArray

/**
 * 打开的标签列表。对应 PC 的 `mindflow.tabs.v1`：
 * 标签是会话状态，不进入 Library，也不参与 `/sync-api` 同步。
 */
class TabsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 从未保存过返回 null；已保存但为空返回空列表。 */
    fun load(): List<String>? {
        val raw = prefs.getString(KEY_TABS, null) ?: return null
        return runCatching {
            val array = JSONArray(raw)
            val result = ArrayList<String>(array.length())
            for (index in 0 until array.length()) {
                val id = array.optString(index, "")
                if (id.isNotBlank()) result += id
            }
            result
        }.getOrNull()
    }

    fun save(ids: List<String>) {
        val array = JSONArray()
        ids.forEach(array::put)
        prefs.edit().putString(KEY_TABS, array.toString()).apply()
    }

    private companion object {
        const val PREFS_NAME = "mindflow.android.tabs.v1"
        const val KEY_TABS = "tabs"
    }
}
