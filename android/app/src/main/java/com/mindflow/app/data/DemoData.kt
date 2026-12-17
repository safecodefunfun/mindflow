package com.mindflow.app.data

/** 页面默认视图：导图 / 文档（与 Web 端 PageView 对应） */
enum class PageView(val label: String) {
    Map("导图"),
    Document("文档"),
}

enum class BlockKind { Text, Todo, Quote, Entry, Link }

/**
 * 块：页面的最小内容单位。
 * 字段与 mindflow Web 端 src/types.ts 的 Block 对齐，骨架阶段只用占位数据。
 */
data class Block(
    val id: String,
    val text: String,
    val body: String? = null,
    val collapsed: Boolean = false,
    val kind: BlockKind = BlockKind.Text,
    val children: List<Block> = emptyList(),
)

data class Page(
    val id: String,
    val title: String,
    val view: PageView,
    val folder: String,
    val updated: String,
    val inboundLinks: Int,
    val wordCount: Int,
    val blocks: List<Block>,
)

data class PageFolder(
    val name: String,
    val pageIds: List<String>,
)

/** 占位数据：结构参考 mindflow 的「页面 / 块」信息架构，不含业务逻辑 */
object DemoData {

    const val VaultName = "MindFlow 库"

    val folders = listOf(
        PageFolder("项目", listOf("p-roadmap", "p-adaptive")),
        PageFolder("阅读", listOf("p-reading")),
        PageFolder("归档", listOf("p-notes")),
    )

    val pages = listOf(
        Page(
            id = "p-roadmap",
            title = "产品路线图",
            view = PageView.Map,
            folder = "项目",
            updated = "刚刚",
            inboundLinks = 4,
            wordCount = 1284,
            blocks = listOf(
                Block(
                    id = "b1",
                    text = "Q1 目标",
                    body = "把本地优先的知识工作台带到移动端。",
                    children = listOf(
                        Block("b1-1", text = "安卓客户端骨架", kind = BlockKind.Todo),
                        Block("b1-2", text = "导图手势打通", kind = BlockKind.Todo),
                        Block("b1-3", text = "平板双栏适配", kind = BlockKind.Todo),
                    ),
                ),
                Block(
                    id = "b2",
                    text = "核心能力",
                    children = listOf(
                        Block("b2-1", text = "页面与块", body = "同一页面的导图 / 文档双视图。"),
                        Block("b2-2", text = "引用与入口", kind = BlockKind.Link),
                        Block("b2-3", text = "Ray 问答", body = "检索命中片段带引用编号。"),
                    ),
                ),
                Block(
                    id = "b3",
                    text = "风险",
                    children = listOf(
                        Block("b3-1", text = "折叠屏姿态差异"),
                        Block("b3-2", text = "大屏输入法遮挡", kind = BlockKind.Quote),
                    ),
                ),
            ),
        ),
        Page(
            id = "p-adaptive",
            title = "移动端适配方案",
            view = PageView.Map,
            folder = "项目",
            updated = "12 分钟前",
            inboundLinks = 2,
            wordCount = 962,
            blocks = listOf(
                Block(
                    id = "a1",
                    text = "四档断点",
                    children = listOf(
                        Block("a1-1", text = "Compact < 600dp", body = "底部导航 + 单栏 + 抽屉"),
                        Block("a1-2", text = "Medium 600–839dp", body = "Rail + 列表 + 内容双栏"),
                        Block("a1-3", text = "Expanded 840–1199dp", body = "三栏，追加属性面板"),
                        Block("a1-4", text = "Large ≥ 1200dp", body = "导图与文档并排"),
                    ),
                ),
                Block(
                    id = "a2",
                    text = "导航骨架",
                    children = listOf(
                        Block("a2-1", text = "Rail / 底部导航"),
                        Block("a2-2", text = "抽屉承载页面列表"),
                        Block("a2-3", text = "状态栏入链 / 字数"),
                    ),
                ),
                Block(
                    id = "a3",
                    text = "窗口与折叠",
                    children = listOf(
                        Block("a3-1", text = "resizeableActivity = true", body = "支持分屏与自由窗口"),
                        Block("a3-2", text = "FoldingFeature 分栏"),
                    ),
                ),
            ),
        ),
        Page(
            id = "p-reading",
            title = "阅读笔记：本地优先软件",
            view = PageView.Document,
            folder = "阅读",
            updated = "昨天",
            inboundLinks = 1,
            wordCount = 2140,
            blocks = listOf(
                Block("r1", text = "本地优先的七个理想", body = "快速、多设备、离线、协作、长寿命……"),
                Block("r2", text = "对 MindFlow 的启示", body = "数据留在本机，检索在端上完成。"),
            ),
        ),
        Page(
            id = "p-notes",
            title = "会议纪要 · 12/17",
            view = PageView.Document,
            folder = "归档",
            updated = "昨天",
            inboundLinks = 0,
            wordCount = 486,
            blocks = listOf(
                Block("n1", text = "结论", body = "先交付可构建的骨架，再补业务逻辑。"),
                Block("n2", text = "待办", children = listOf(
                    Block("n2-1", text = "补齐平板截图", kind = BlockKind.Todo),
                    Block("n2-2", text = "确认折叠屏验收口径", kind = BlockKind.Todo),
                )),
            ),
        ),
    )

    fun page(id: String): Page = pages.firstOrNull { it.id == id } ?: pages.first()

    /** 文档视图的占位正文 */
    val documentParagraphs = listOf(
        "MindFlow 把「页面」作为唯一的内容实体：一个页面既可以在导图视图里编辑块结构，也可以在文档视图里写作正文。",
        "移动端沿用同一套信息架构，但把交互压缩成手势力所能及的形式：轻点选中块、长按唤出菜单、双指缩放画布。",
        "下面的内容全部是占位文本，用于验证不同宽度下的排版密度、行宽与滚动表现。",
    )

    val documentBullets = listOf(
        "导图视图负责结构，文档视图负责叙述",
        "块正文与页面正文共用 Markdown 子集",
        "引用块保留虚线样式与跳转入口",
        "状态栏固定显示入链、块数、字数与保存状态",
    )
}
