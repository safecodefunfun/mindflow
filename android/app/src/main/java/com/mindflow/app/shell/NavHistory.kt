package com.mindflow.app.shell

/**
 * 页面级导航历史：Obsidian 移动端底部浮动胶囊「← / →」的数据源
 * （对应差距分析文档的 G3 / P0-3）。
 *
 * 语义与浏览器前进 / 后退一致：
 * - [visit] 在「后退后又打开新页面」时截断 index 之后的历史（新开分支）；
 * - 连续 visit 同一个 id 不重复入栈，只把 index 移到它上面；
 * - 超过 [limit] 条时丢弃最旧的一条，index 相应前移；
 * - [back] / [forward] 移动 index 并返回新的 current，到头返回 null 且不动 index。
 *
 * 纯 Kotlin 类：不依赖 Android / Compose，可直接在 JVM 上单测。
 * 界面层（LibraryShell）持有它，不写进库文件、不进同步载荷。
 *
 * @param limit 历史上限，默认 50（与 PC `App.tsx` 的前进 / 后退栈一致）。
 */
class NavHistory(private val limit: Int = 50) {
    private val entries = mutableListOf<String>()
    private var index = -1

    /** 当前所在页面 id；空历史时为 null。 */
    fun current(): String? = entries.getOrNull(index)

    /**
     * 打开一个页面。
     *
     * 若当前不在历史末尾（刚后退过），先截断 index 之后的历史再入栈，
     * 与浏览器「后退后新建分支」一致；连续 visit 同一个 id 不会重复入栈。
     */
    fun visit(pageId: String) {
        // 不在末尾：先丢掉「前进方向」上已经失效的历史。
        if (index < entries.size - 1) {
            entries.subList(index + 1, entries.size).clear()
        }
        // 连续打开同一页：只把 index 移到它上面，不产生重复条目。
        if (index >= 0 && entries[index] == pageId) return
        entries.add(pageId)
        index = entries.size - 1
        // 超上限丢最旧；index 跟着前移，保证 current 仍然指向最后一条。
        while (entries.size > limit) {
            entries.removeAt(0)
            index -= 1
        }
    }

    /** 后退一格并返回新的 current；到头返回 null 且 index 不动。 */
    fun back(): String? {
        if (index <= 0) return null
        index -= 1
        return entries[index]
    }

    /** 前进一步并返回新的 current；到头返回 null 且 index 不动。 */
    fun forward(): String? {
        if (index >= entries.size - 1) return null
        index += 1
        return entries[index]
    }

    /** 是否还能后退。 */
    val canBack: Boolean get() = index > 0

    /** 是否还能前进。 */
    val canForward: Boolean get() = index < entries.size - 1

    /** 历史条目总数（用于界面层序列化与测试）。 */
    val size: Int get() = entries.size

    /**
     * 序列化快照：首项是 index 的字符串，其后按顺序是历史条目。
     *
     * 界面层的 `rememberSaveable` 存不了自定义类，用这个方法配合
     * `listSaver` 把整个历史存成 `List<String>`，进程重启后原样还原。
     */
    fun snapshot(): List<String> = listOf(index.toString()) + entries.toList()

    /** 从 [snapshot] 恢复（进程重启后还原页面级历史）。 */
    fun restore(snapshot: List<String>) {
        entries.clear()
        val parsedIndex = snapshot.firstOrNull()?.toIntOrNull() ?: -1
        entries.addAll(snapshot.drop(1))
        index = if (entries.isEmpty()) {
            -1
        } else {
            parsedIndex.coerceIn(0, entries.lastIndex)
        }
    }
}
