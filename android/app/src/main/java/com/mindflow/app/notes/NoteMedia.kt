package com.mindflow.app.notes

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * 笔记插入用的纯文本生成与光标改写。
 *
 * 待办 / 标签 / 图片 / 附件四类插入的「文本生成」集中在这里：只依赖
 * [TextFieldValue]，不依赖 Android 与 Compose 运行时，因此可以直接在
 * JVM 单测里覆盖（`NoteMediaTest`）。
 *
 * 设计边界（与差距分析 `docs/android-vs-obsidian-gap-2026-12-23.md` 一致）：
 * - 标签只插入 `#标签 ` 文本，不建标签索引 —— PC 端没有标签体系，Android
 *   也不应造出跨端不同步的语义；
 * - 图片 / 附件生成为 Markdown 链接语法，上传得到的 URL 由上层注入；
 * - 插入一律走 [insertAt]：在光标处插入（有选区时替换选区），光标落在
 *   snippet 之后，与 Obsidian 的「打字即插入」一致。
 */
object NoteMedia {

    /** 待办行首标记：`- [ ] `。 */
    fun todoSnippet(): String = "- [ ] "

    /**
     * 标签片段：`#标签 `。
     *
     * - tag 为空（或只有空白）时返回 `"# "`，用户接着打字即可；
     * - 去掉开头已有的 `#`，避免敲出 `##标签`；
     * - 内部空格替换成 `-`，保证标签是一个连续词（`#my tag` → `#my-tag`）。
     */
    fun tagSnippet(tag: String): String {
        val cleaned = tag.trim().removePrefix("#").replace(' ', '-')
        return "#$cleaned "
    }

    /** 图片 Markdown：`![alt](url)`；alt 为空时用「图片」。 */
    fun imageMarkdown(alt: String, url: String): String {
        return "![${alt.ifBlank { "图片" }}]($url)"
    }

    /** 附件 Markdown：`[name](url)`。 */
    fun attachmentMarkdown(name: String, url: String): String = "[$name]($url)"

    /**
     * 在光标处插入 [snippet]：有选区时替换选区，无选区时直接插入；
     * 插入后光标（collapsed）落在 snippet 之后。
     *
     * 与 `DocumentPreview` 的 `wrapSelection` 语义一致：只改文本与选区，
     * 不触碰 composition；写回仍由调用方走 `BodyFieldHandle`，保持防抖保存。
     */
    fun insertAt(value: TextFieldValue, snippet: String): TextFieldValue {
        val text = value.text
        val start = value.selection.min.coerceIn(0, text.length)
        val end = value.selection.max.coerceIn(start, text.length)
        val nextText = text.substring(0, start) + snippet + text.substring(end)
        val caret = start + snippet.length
        return TextFieldValue(text = nextText, selection = TextRange(caret))
    }

    /**
     * 切换光标所在行的行首前缀（待办用）：已有前缀则去掉，否则加上。
     *
     * `DocumentPreview.toggleLinePrefix` 的可复用版本（不依赖其私有可见性）。
     * 待办场景下 `- [ ] ` 与 `- [x] ` 都算「已有待办」，去掉时一并处理；
     * 光标随前缀长度平移，只看光标所在行。
     */
    fun insertLinePrefixAt(value: TextFieldValue, prefix: String): TextFieldValue {
        val text = value.text
        val caret = value.selection.max.coerceIn(0, text.length)
        val lineStart = if (caret == 0) 0 else text.lastIndexOf('\n', caret - 1) + 1
        val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        // 待办有两个等价前缀；传进来的 prefix 是「加」的那个（`- [ ] `），
        // 去掉时 `- [x] ` 也一并认，避免点两次待办变成「加→去→加」的抖动。
        val donePrefix = if (prefix == todoSnippet()) "- [x] " else null
        val existing = when {
            donePrefix != null && line.startsWith(donePrefix) -> donePrefix
            line.startsWith(prefix) -> prefix
            else -> null
        }
        val nextLine = if (existing != null) line.removePrefix(existing) else prefix + line
        val delta = nextLine.length - line.length
        val nextText = text.substring(0, lineStart) + nextLine + text.substring(lineEnd)
        val nextCaret = (caret + delta).coerceIn(lineStart, lineStart + nextLine.length)
        return TextFieldValue(text = nextText, selection = TextRange(nextCaret))
    }
}
