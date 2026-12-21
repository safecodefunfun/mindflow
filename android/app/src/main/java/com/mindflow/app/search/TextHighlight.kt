package com.mindflow.app.search

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import java.util.Locale

/** 把查询词在文本里标成品牌绿浅底；大小写不敏感，允许重叠。 */
fun highlightedText(
    text: String,
    terms: List<String>,
    background: Color,
    foreground: Color? = null,
): AnnotatedString {
    if (terms.isEmpty() || text.isEmpty()) return AnnotatedString(text)
    val lower = text.lowercase(Locale.ROOT)
    return buildAnnotatedString {
        append(text)
        terms.forEach { term ->
            val needle = term.lowercase(Locale.ROOT)
            if (needle.isEmpty()) return@forEach
            var start = lower.indexOf(needle)
            while (start >= 0) {
                addStyle(
                    SpanStyle(
                        background = background,
                        color = foreground ?: Color.Unspecified,
                    ),
                    start,
                    start + needle.length,
                )
                start = lower.indexOf(needle, start + needle.length)
            }
        }
    }
}

/**
 * 给已渲染的富文本（Markdown 阅读模式）叠加命中高亮。
 * 只追加背景 / 前景 SpanStyle，不动原有粗体、链接等样式。
 */
fun AnnotatedString.withHighlight(
    terms: List<String>,
    background: Color,
    foreground: Color? = null,
): AnnotatedString {
    if (terms.isEmpty() || text.isEmpty()) return this
    val lower = text.lowercase(Locale.ROOT)
    val ranges = ArrayList<IntRange>()
    terms.forEach { term ->
        val needle = term.lowercase(Locale.ROOT)
        if (needle.isEmpty()) return@forEach
        var start = lower.indexOf(needle)
        while (start >= 0) {
            ranges += start until start + needle.length
            start = lower.indexOf(needle, start + needle.length)
        }
    }
    if (ranges.isEmpty()) return this
    return buildAnnotatedString {
        append(this@withHighlight)
        ranges.forEach { range ->
            addStyle(
                SpanStyle(
                    background = background,
                    color = foreground ?: Color.Unspecified,
                ),
                range.first,
                range.last + 1,
            )
        }
    }
}
