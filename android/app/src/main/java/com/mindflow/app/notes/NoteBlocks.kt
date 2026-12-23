package com.mindflow.app.notes

/**
 * 子节点创建模式。与 PC 端 `src/lib/note-mode.ts` 逐项对齐：
 * - `creation`：每次添加子节点都直接新建一篇笔记，不提供链接选项；
 * - `flow`：添加子节点时优先选择已有笔记，也可以改为新建笔记（默认）；
 * - `free`：每次添加节点都先选择「新建笔记」还是「链接已有笔记」。
 *
 * 存储键 `mindflow.android.notes.mode.v1`，与 PC 的 `mindflow.notes.mode.v1` 区分。
 */
enum class NoteMode(
    val key: String,
    val label: String,
    val hint: String,
) {
    Creation(
        key = "creation",
        label = "创造",
        hint = "创造模式：每次添加子节点都直接新建一篇笔记，不提供链接选项",
    ),
    Flow(
        key = "flow",
        label = "流动",
        hint = "流动模式：添加子节点时优先选择已有笔记，也可以改为新建笔记",
    ),
    Free(
        key = "free",
        label = "自由",
        hint = "自由模式：每次添加节点都先选择「新建笔记」还是「链接已有笔记」",
    ),
    ;

    companion object {
        val default: NoteMode = Flow

        fun fromKey(value: String?): NoteMode =
            entries.firstOrNull { it.key == value } ?: default
    }
}

/** `/` 块菜单的分组，与 PC `SLASH_GROUPS` 一致。 */
enum class BlockGroup(val key: String, val label: String) {
    Basic("basic", "基本区块"),
    Media("media", "媒体"),
}

/**
 * 文档视图的块类型。逐项对齐 PC `src/lib/note-blocks.ts` 的 `SLASH_ITEMS`（21 项）。
 *
 * Android 的块最终落成 Markdown 源码（写在 `Block.body` 里），所以每项都给出
 * [markdownPrefix] / [markdownSuffix]：插入时按「前缀 + 示例文字 + 后缀」生成，
 * 与 PC 的 `insertBlock` 行为一致（文本类块保留源码编辑态并选中示例文字）。
 *
 * [needsInput] 为 true 的块插入后需要先问用户链接 / 名称（视频 / 音频 / 文件 / 书签 / 页面）。
 */
enum class BlockType(
    val id: String,
    val label: String,
    val hint: String,
    val group: BlockGroup,
    val keywords: List<String>,
    val description: String,
    val markdownPrefix: String = "",
    val markdownSuffix: String = "",
    val sample: String = "",
    val needsInput: Boolean = false,
) {
    Text(
        id = "text",
        label = "文本",
        hint = "",
        group = BlockGroup.Basic,
        keywords = listOf("text", "paragraph", "wenben"),
        description = "从纯文本开始撰写",
    ),
    H1(
        id = "h1",
        label = "标题 1",
        hint = "#",
        group = BlockGroup.Basic,
        keywords = listOf("h1", "heading", "biaoti"),
        description = "大标题，概括整篇内容",
        markdownPrefix = "# ",
        sample = "标题",
    ),
    H2(
        id = "h2",
        label = "标题 2",
        hint = "##",
        group = BlockGroup.Basic,
        keywords = listOf("h2", "heading", "biaoti"),
        description = "中标题，划分主要章节",
        markdownPrefix = "## ",
        sample = "标题",
    ),
    H3(
        id = "h3",
        label = "标题 3",
        hint = "###",
        group = BlockGroup.Basic,
        keywords = listOf("h3", "heading", "biaoti"),
        description = "小节标题，组织细节",
        markdownPrefix = "### ",
        sample = "标题",
    ),
    H4(
        id = "h4",
        label = "标题 4",
        hint = "####",
        group = BlockGroup.Basic,
        keywords = listOf("h4", "heading", "biaoti"),
        description = "更小标题，补充层级",
        markdownPrefix = "#### ",
        sample = "标题",
    ),
    BulletList(
        id = "ul",
        label = "项目符号列表",
        hint = "-",
        group = BlockGroup.Basic,
        keywords = listOf("ul", "bullet", "list", "liebiao"),
        description = "用项目符号整理要点",
        markdownPrefix = "- ",
        sample = "要点",
    ),
    OrderedList(
        id = "ol",
        label = "有序列表",
        hint = "1.",
        group = BlockGroup.Basic,
        keywords = listOf("ol", "ordered", "list", "liebiao"),
        description = "用数字顺序列出步骤",
        markdownPrefix = "1. ",
        sample = "步骤",
    ),
    Todo(
        id = "todo",
        label = "待办事项",
        hint = "[]",
        group = BlockGroup.Basic,
        keywords = listOf("todo", "task", "check", "daiban"),
        description = "跟踪需要完成的任务",
        markdownPrefix = "- [ ] ",
        sample = "待办",
    ),
    Toggle(
        id = "toggle",
        label = "折叠列表",
        hint = ">",
        group = BlockGroup.Basic,
        keywords = listOf("toggle", "collapse", "fold", "zhedie"),
        description = "把细节收进可折叠分组",
        markdownPrefix = "> ",
        sample = "折叠内容",
    ),
    Page(
        id = "page",
        label = "页面",
        hint = "",
        group = BlockGroup.Basic,
        keywords = listOf("page", "yemian"),
        description = "创建子页面存放更多内容",
        needsInput = true,
    ),
    Callout(
        id = "callout",
        label = "标注",
        hint = "",
        group = BlockGroup.Basic,
        keywords = listOf("callout", "note", "biaozhu"),
        description = "醒目显示文字",
        markdownPrefix = "> [!NOTE] ",
        sample = "标注内容",
    ),
    Quote(
        id = "quote",
        label = "引用",
        hint = "\"",
        group = BlockGroup.Basic,
        keywords = listOf("quote", "yinyong"),
        description = "引用他人的话或来源",
        markdownPrefix = "> ",
        sample = "引用内容",
    ),
    Table(
        id = "table",
        label = "表格",
        hint = "",
        group = BlockGroup.Basic,
        keywords = listOf("table", "biaoge"),
        description = "用行列整理结构化信息",
        markdownPrefix = "| 列 1 | 列 2 |\n| --- | --- |\n| 内容 | 内容 |",
    ),
    Divider(
        id = "divider",
        label = "分隔线",
        hint = "---",
        group = BlockGroup.Basic,
        keywords = listOf("divider", "hr", "fengexian"),
        description = "分隔不同段落",
        markdownPrefix = "---",
    ),
    LinkPage(
        id = "link-page",
        label = "链接到页面",
        hint = "",
        group = BlockGroup.Basic,
        keywords = listOf("link", "page", "lianjie"),
        description = "链接到其他页面",
        needsInput = true,
    ),
    Image(
        id = "image",
        label = "图片",
        hint = "",
        group = BlockGroup.Media,
        keywords = listOf("image", "img", "picture", "tupian"),
        description = "选择本地文件，或直接在正文粘贴",
    ),
    Video(
        id = "video",
        label = "视频",
        hint = "",
        group = BlockGroup.Media,
        keywords = listOf("video", "shipin"),
        description = "从 YouTube、Vimeo 等嵌入视频",
        needsInput = true,
    ),
    Audio(
        id = "audio",
        label = "音频",
        hint = "",
        group = BlockGroup.Media,
        keywords = listOf("audio", "yinpin"),
        description = "嵌入音频文件",
        needsInput = true,
    ),
    Code(
        id = "code",
        label = "代码",
        hint = "```",
        group = BlockGroup.Media,
        keywords = listOf("code", "daima"),
        description = "插入代码块并保留格式",
        markdownPrefix = "```\n",
        markdownSuffix = "\n```",
        sample = "// code",
    ),
    File(
        id = "file",
        label = "文件",
        hint = "",
        group = BlockGroup.Media,
        keywords = listOf("file", "wenjian"),
        description = "附加可下载的文件",
        needsInput = true,
    ),
    Bookmark(
        id = "bookmark",
        label = "网页书签",
        hint = "",
        group = BlockGroup.Media,
        keywords = listOf("bookmark", "link", "shuqian"),
        description = "用卡片保存网页链接",
        needsInput = true,
    ),
    ;

    /** 插入后生成的 Markdown 源码。 */
    fun buildMarkdown(input: String = ""): String {
        if (markdownPrefix.isEmpty() && markdownSuffix.isEmpty()) return input
        val body = input.ifBlank { sample }
        return "$markdownPrefix$body$markdownSuffix"
    }

    companion object {
        val all: List<BlockType> = entries.toList()

        fun byId(id: String): BlockType? = entries.firstOrNull { it.id == id }

        /** 与 PC `filterSlashItems` 一致：按名称或关键字子串过滤。 */
        fun filter(query: String): List<BlockType> {
            val value = query.trim().lowercase()
            if (value.isEmpty()) return all
            return all.filter { type ->
                type.label.lowercase().contains(value) ||
                    type.keywords.any { it.contains(value) }
            }
        }
    }
}
