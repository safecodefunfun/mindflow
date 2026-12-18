package com.mindflow.app.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import com.mindflow.app.data.Block
import com.mindflow.app.data.DemoData
import com.mindflow.app.data.Page
import com.mindflow.app.data.PageFolder
import com.mindflow.app.data.PageView
import java.util.UUID

/** 左侧图标栏的三个一级入口，对应 Web 端 Ribbon 的 Ray / 知识库 / 笔记 */
enum class NavSection(val label: String) {
    Ray("Ray"),
    KnowledgeBase("知识库"),
    Pages("页面"),
}

/** 新建页面时使用的占位块 */
private fun placeholderBlocks(): List<Block> = listOf(
    Block(id = UUID.randomUUID().toString(), text = "从这里开始", body = "轻点块选中，长按唤出菜单。"),
)

@Stable
class MindFlowState {
    var section by mutableStateOf(NavSection.Pages)
    var selectedPageId by mutableStateOf(DemoData.pages.first().id)
    var viewMode by mutableStateOf(PageView.Map)
    var selectedBlockId by mutableStateOf<String?>("b1")
    var debugTier by mutableStateOf<String?>(null)
    var newPageSeq by mutableStateOf(0)

    /** 840–999dp 双栏下属性栏的展开状态，默认收起 */
    var inspectorOpen by mutableStateOf(false)

    val pages = mutableStateListOf<Page>().apply { addAll(DemoData.pages) }

    val folders: List<PageFolder>
        get() {
            val grouped = DemoData.folders.map { folder ->
                folder.copy(pageIds = pages.filter { it.folder == folder.name }.map { it.id })
            }
            val loose = pages.filter { page -> DemoData.folders.none { it.name == page.folder } }
            return if (loose.isEmpty()) grouped else grouped + PageFolder("未分组", loose.map { it.id })
        }

    val currentPage: Page
        get() = pages.firstOrNull { it.id == selectedPageId } ?: pages.first()

    fun selectPage(page: Page) {
        selectedPageId = page.id
        viewMode = page.view
        selectedBlockId = page.blocks.firstOrNull()?.id
    }

    fun createPage() {
        newPageSeq += 1
        val page = Page(
            id = "p-new-$newPageSeq",
            title = "未命名页面 $newPageSeq",
            view = PageView.Map,
            folder = "未分组",
            updated = "刚刚",
            inboundLinks = 0,
            wordCount = 0,
            blocks = placeholderBlocks(),
        )
        pages.add(page)
        selectPage(page)
        section = NavSection.Pages
    }
}

@Composable
fun rememberMindFlowState(): MindFlowState = remember { MindFlowState() }
