package com.mindflow.app.content

import com.mindflow.core.model.Block
import com.mindflow.core.model.Page

data class PageStats(
    val words: Int,
    val chars: Int,
    val blocks: Int,
)

/**
 * 状态栏统计。PC 端在文档视图显示「词 / 字符」，在导图视图显示节点数。
 * 这里沿用同一口径：
 * - 字符数：去掉空白后的字符数
 * - 词数：CJK 字符按单字计，拉丁字母 / 数字按连续串计（与 PC 的近似口径一致）
 */
fun Page.stats(): PageStats {
    val builder = StringBuilder()
    var blocks = 0
    fun visit(block: Block) {
        blocks += 1
        builder.append(block.text).append('\n')
        block.body?.let { builder.append(it).append('\n') }
        block.children.forEach(::visit)
    }
    visit(root)

    val text = builder.toString().trim()
    val chars = text.count { !it.isWhitespace() }
    val cjk = Regex("[\\u3400-\\u9FFF]").findAll(text).count()
    val latin = Regex("[A-Za-z0-9]+(?:['’.-][A-Za-z0-9]+)*").findAll(text).count()
    return PageStats(words = cjk + latin, chars = chars, blocks = blocks)
}
