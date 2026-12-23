package com.mindflow.app.data

import com.mindflow.core.model.Library

/**
 * 按页面隔离的撤销 / 重做栈。
 *
 * 语义对齐 PC 端 `src/App.tsx` 的 `commit()` / `undo()` / `redo()`
 * （PC 把栈内联在 App 组件里，Android 抽成独立类）：
 * - 栈条目 = 「变更前的整库快照 + 归属页面（scope）」，快照存引用即可
 *   （`Library` 是不可变 data class，每次编辑都产生新对象）；
 * - 上限 80 步，超出时从栈底丢弃最旧的（PC `slice(-80)`）；
 * - 700ms 内「同页面 + 同 coalesceKey」的连续输入合并为一步：
 *   合并时**不新增**条目，保留该次连续输入最早的那份快照，
 *   只刷新合并时间戳（PC 的 `lastCoalesceRef` 同理，时间戳随每次输入滑动）；
 * - 任何一次 `record` 都会清空重做栈（PC 的 `futureRef.current = []`）；
 * - 撤销 / 重做只认当前页面的记录：栈顶不是该页面时直接返回 null，
 *   不会去弹下面属于别的页面的记录（PC 的 `entry.scope !== activeId` 判断）。
 *
 * 与 PC 的一处刻意对齐：PC 在 `undo()` / `redo()` 里把 `lastCoalesceRef` 置空，
 * 因此「撤销后立刻用同一个 key 继续输入」不会再和撤销前的条目合并。
 * 本类用 [mergeArmed] 表达同一语义。
 *
 * 纯 Kotlin，不依赖 Android；线程安全由调用方（ViewModel 主线程）保证。
 */
class UndoStack(
    private val limit: Int = 80,
    private val mergeWindowMs: Long = 700L,
) {

    /** 一条历史记录：变更前的库快照 + 归属页面 + 合并键 + 记录时刻。 */
    private class Entry(
        val lib: Library,
        val pageId: String,
        val key: String?,
        var stamp: Long,
    )

    private val past = ArrayList<Entry>()
    private val future = ArrayList<Entry>()

    /**
     * 合并是否仍然有效。`record` 之后为 true；`undo` / `redo` / [clear] 之后为 false，
     * 对应 PC 把 `lastCoalesceRef.current` 置为 null 的行为。
     */
    private var mergeArmed = false

    /** 是否存在可撤销记录（任意页面）。实际撤销仍按 [undo] 的 pageId 过滤。 */
    val canUndo: Boolean
        get() = past.isNotEmpty()

    /** 是否存在可重做记录（任意页面）。实际重做仍按 [redo] 的 pageId 过滤。 */
    val canRedo: Boolean
        get() = future.isNotEmpty()

    /**
     * 记录一次「变更前」的快照。
     *
     * @param previous 变更前的库（整库快照，存引用）
     * @param pageId 归属页面；结构 / 文件夹 / 导入等全局操作传 [LIBRARY_SCOPE]
     * @param key 合并键（PC 的 `coalesceKey`）。同一页面、同一 key 且间隔小于
     *   [mergeWindowMs] 的连续记录会被合并成一步；为 null 时永不合并
     * @param now 当前时刻（毫秒），便于测试注入
     */
    fun record(
        previous: Library,
        pageId: String,
        key: String? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        val top = past.lastOrNull()
        val merge = key != null &&
            mergeArmed &&
            top != null &&
            top.pageId == pageId &&
            top.key == key &&
            now - top.stamp < mergeWindowMs
        if (merge) {
            // 合并：不新增条目，保留最早快照，只滑动时间戳（PC 的 merge 分支）
            top!!.stamp = now
        } else {
            past.add(Entry(previous, pageId, key, now))
            while (past.size > cap) past.removeAt(0)
        }
        // 新编辑发生：重做栈清空（合并分支同样清空，与 PC 一致）
        future.clear()
        mergeArmed = key != null
    }

    /**
     * 撤销：返回上一份 Library；没有可撤销内容时返回 null。
     *
     * 只弹 [pageId] 的记录；栈顶属于别的页面时返回 null（按页面隔离）。
     */
    fun undo(current: Library, pageId: String): Library? {
        val top = past.lastOrNull() ?: return null
        if (top.pageId != pageId) return null
        past.removeAt(past.lastIndex)
        future.add(0, Entry(current, top.pageId, null, top.stamp))
        while (future.size > cap) future.removeAt(future.lastIndex)
        mergeArmed = false
        return top.lib
    }

    /**
     * 重做：返回下一份 Library；没有可重做内容时返回 null。
     *
     * 只弹 [pageId] 的记录；栈顶属于别的页面时返回 null（按页面隔离）。
     */
    fun redo(current: Library, pageId: String): Library? {
        val top = future.firstOrNull() ?: return null
        if (top.pageId != pageId) return null
        future.removeAt(0)
        past.add(Entry(current, top.pageId, null, top.stamp))
        while (past.size > cap) past.removeAt(0)
        mergeArmed = false
        return top.lib
    }

    /** 清空（切换页面 / 导入 / 同步后调用）。 */
    fun clear() {
        past.clear()
        future.clear()
        mergeArmed = false
    }

    private val cap: Int
        get() = limit.coerceAtLeast(0)

    companion object {
        /**
         * 全局操作的 scope 名，与 PC 的 `'library'` 字符串一致
         * （文件夹增删、导入导出、同步等不属于单个页面的操作）。
         */
        const val LIBRARY_SCOPE: String = "library"
    }
}
