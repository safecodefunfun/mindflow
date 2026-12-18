package com.mindflow.app.content

import com.mindflow.core.model.Block
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import java.util.UUID

/**
 * 阶段一的示例内容。
 *
 * 这些数据只是为了让空状态之后的双视图骨架可见：
 * - 页面、块结构直接使用 `core:model` 中与 PC 对齐的数据类；
 * - 不写入本地存储，也不参与同步；
 * - 阶段二接入库存储后，这个文件整体移除。
 */
object SampleContent {

    fun createPage(view: PageView, ordinal: Int): Page {
        val id = UUID.randomUUID().toString()
        val isMap = view == PageView.Map
        val title = if (isMap) "我的第一张导图" else "我的第一篇文档"
        val children = if (isMap) {
            listOf(
                Block(
                    id = "$id-b1",
                    text = "导图视图",
                    body = "同一页面在导图视图里编辑块结构，节点标题就是块的 text。",
                ),
                Block(
                    id = "$id-b2",
                    text = "文档视图",
                    body = "切到文档视图编辑页面正文，正文保存在根块的 body 里。",
                ),
                Block(
                    id = "$id-b3",
                    text = "后续阶段",
                    body = "本地存储、BM25 检索与 /sync-api 同步会在后续阶段接入。",
                ),
            )
        } else {
            emptyList()
        }

        return Page(
            id = id,
            title = "$title${if (ordinal > 1) " ${ordinal}" else ""}",
            view = view,
            root = Block(
                id = "$id-root",
                text = title,
                children = children,
                body = documentBody(),
            ),
            lastOpenedAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
    }

    private fun documentBody(): String = """
        这是一个页面，不是一份独立文件。导图和文档只是同一份块数据的两种视图：
        导图负责结构，文档负责正文，切换视图不会复制或覆盖内容。

        当前 Android 版本是阶段一的可运行骨架，已经具备应用外壳、
        导图 / 文档双视图入口、设置入口和空状态；编辑、检索与同步尚未接入。

        与 PC 端对齐的部分包括：页面与块的数据字段、顶栏的视图切换位置、
        图标栏的 Ray / 知识库 / 笔记 三个一级入口，以及设计令牌中的颜色、
        间距、圆角与字号层级。
    """.trimIndent()
}
