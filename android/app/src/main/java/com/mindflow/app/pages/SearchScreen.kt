package com.mindflow.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.search.NoteSearch
import com.mindflow.app.search.SearchHit
import com.mindflow.app.search.highlightedText
import com.mindflow.app.shell.IconTap
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowGroupHeader
import com.mindflow.designsystem.component.MindFlowListCard
import com.mindflow.designsystem.component.MindFlowQuickChip
import com.mindflow.designsystem.component.MindFlowTextChipRow
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView

/**
 * 检索页结果按视图筛选（全部 / 导图 / 文档）。
 *
 * 对应 IMPROVEMENTS.md §2.9「新增：按视图筛选」与 §3 的 F8：
 * 只影响本页展示，不写库，也不改变 [NoteSearch] 的召回结果。
 */
private enum class SearchViewFilter(val label: String) {
    All("全部"),
    Map("导图"),
    Document("文档"),
}

/**
 * 检索页。使用 [NoteSearch]（与 PC `src/lib/note-search.ts` 同一套分词 / 打分）
 * 的结果，列表展示页面标题、命中节点与摘要片段；点击结果回到页面并高亮命中。
 *
 * 查询与结果只在本页内存里保存，不写库；返回后还原到进入前的页面。
 *
 * 视觉按 IMPROVEMENTS.md §2.9 改造：
 * - 搜索框 `surfaceSunken` 底 + `radii.lg` + 40dp 高 + 聚焦 2dp `focusRing`；
 * - 结果卡片用 `MindFlowListCard`，标题 `titleMd` 15sp、片段 `bodyLg` `ink2`；
 * - 结果按「页面 / 知识库资料」分组，用 `MindFlowGroupHeader` + 计数；
 * - 新增按视图筛选（全部 / 导图 / 文档）。
 */
@Composable
fun SearchScreen(
    pages: List<Page>,
    onBack: () -> Unit,
    onOpenHit: (SearchHit, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val spacing = MindFlowTheme.spacing
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(SearchViewFilter.All) }
    val trimmed = query.trim()
    val results = remember(pages, trimmed) {
        if (trimmed.isEmpty()) emptyList() else NoteSearch.search(pages, trimmed, limit = 20)
    }
    val filtered = remember(results, filter) {
        when (filter) {
            SearchViewFilter.All -> results
            SearchViewFilter.Map -> results.filter { hit -> pageViewOf(pages, hit) == PageView.Map }
            SearchViewFilter.Document ->
                results.filter { hit -> pageViewOf(pages, hit) == PageView.Document }
        }
    }
    val pageHits = remember(filtered) { filtered.filter { it.nodeId == null } }
    val mapHits = remember(filtered) { filtered.filter { it.nodeId != null } }
    val terms = remember(trimmed) { NoteSearch.highlightTerms(trimmed) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Column(Modifier.fillMaxWidth().background(colors.surface)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MindFlowTheme.sizes.topBarHeight)
                    .padding(horizontal = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                IconTap(onClick = onBack, description = "返回") {
                    BrandIcon(
                        resId = BrandIcons.Chevron,
                        contentDescription = null,
                        tint = colors.ink2,
                        size = MindFlowTheme.sizes.iconSm,
                        modifier = Modifier.rotate(180f),
                    )
                }
                SearchField(
                    query = query,
                    onQueryChange = { query = it },
                    focusRequester = focusRequester,
                    onClear = { query = "" },
                    onSearch = { focusManager.clearFocus() },
                    modifier = Modifier.weight(1f),
                )
            }
            Box(Modifier.fillMaxWidth().height(MindFlowTheme.strokes.hairline).background(colors.divider))
        }

        MindFlowTextChipRow(
            options = SearchViewFilter.entries.map { it to it.label },
            selected = filter,
            onSelect = { filter = it },
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(horizontal = spacing.xl),
        )
        Box(Modifier.fillMaxWidth().height(MindFlowTheme.strokes.hairline).background(colors.divider))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = spacing.xl,
                end = spacing.xl,
                top = spacing.md,
                bottom = spacing.xxl,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            if (trimmed.isEmpty()) {
                item {
                    SearchHint(
                        title = "输入关键词开始检索",
                        detail = "分词、打分与字段权重与 PC 端一致：中文二元切分、英文按词，" +
                            "标题与节点名命中会额外加权；结果按相关度排序。",
                        suggestions = listOf("会议", "需求", "复盘"),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (filtered.isEmpty()) {
                item {
                    SearchHint(
                        title = "没有匹配「$trimmed」的内容",
                        detail = if (results.isEmpty()) {
                            "可以换一个更短的关键词，或检查页面是否已被归档到其他文件夹。"
                        } else {
                            "当前筛选下没有结果，试试切回「全部」。"
                        },
                        suggestions = listOf("会议", "需求", "复盘"),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                item {
                    Text(
                        text = "命中 ${filtered.size} 个片段 · 点击跳转并高亮",
                        color = colors.muted,
                        style = MindFlowTheme.typography.caption,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (pageHits.isNotEmpty()) {
                    item {
                        MindFlowGroupHeader(
                            title = "页面",
                            count = pageHits.size,
                        )
                    }
                    items(pageHits, key = { "page-${it.docId}-${it.text.hashCode()}" }) { hit ->
                        SearchResultCard(
                            hit = hit,
                            terms = terms,
                            onClick = {
                                focusManager.clearFocus()
                                onOpenHit(hit, trimmed)
                            },
                        )
                    }
                }
                if (mapHits.isNotEmpty()) {
                    item {
                        MindFlowGroupHeader(
                            title = "知识库资料",
                            count = mapHits.size,
                        )
                    }
                    items(mapHits, key = { "node-${it.docId}-${it.nodeId}-${it.text.hashCode()}" }) { hit ->
                        SearchResultCard(
                            hit = hit,
                            terms = terms,
                            onClick = {
                                focusManager.clearFocus()
                                onOpenHit(hit, trimmed)
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 搜索输入框。对应 IMPROVEMENTS.md §2.9：
 * `surfaceSunken` 底 + `radii.lg` + 40dp 高，聚焦时 2dp `focusRing` 描边，
 * 右侧 32dp 清除按钮。
 */
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    onClear: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val spacing = MindFlowTheme.spacing
    val focused = remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(MindFlowTheme.radii.lg)

    Row(
        modifier = modifier
            .height(40.dp)
            .clip(shape)
            .background(colors.surfaceSunken)
            .border(
                width = if (focused.value) 2.dp else 1.dp,
                color = if (focused.value) colors.focusRing else colors.surfaceSunkenBorder,
                shape = shape,
            )
            .padding(horizontal = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        BrandIcon(
            resId = BrandIcons.Search,
            contentDescription = null,
            tint = colors.muted,
            size = MindFlowTheme.sizes.iconSm,
        )
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = "搜索页面与块",
                    color = colors.faint,
                    style = MindFlowTheme.typography.bodyLg,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MindFlowTheme.typography.bodyLg.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accentDeep),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                BrandIcon(
                    resId = BrandIcons.Close,
                    contentDescription = "清除",
                    tint = colors.muted,
                    size = MindFlowTheme.sizes.iconXs,
                )
            }
        }
    }
}

/**
 * 空结果 / 未输入时的提示。对应 IMPROVEMENTS.md §2.9：图标 + 标题 + 建议 chip 行。
 */
@Composable
private fun SearchHint(
    title: String,
    detail: String,
    suggestions: List<String>,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val spacing = MindFlowTheme.spacing
    Column(
        modifier = modifier
            .padding(top = spacing.xl),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        BrandIcon(
            resId = BrandIcons.Search,
            contentDescription = null,
            tint = colors.faint,
            size = 40.dp,
        )
        Spacer(Modifier.height(spacing.xxs))
        Text(
            text = title,
            color = colors.ink,
            style = MindFlowTheme.typography.titleMd,
        )
        Text(
            text = detail,
            color = colors.muted,
            style = MindFlowTheme.typography.bodyLg,
        )
        if (suggestions.isNotEmpty()) {
            Spacer(Modifier.height(spacing.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                suggestions.forEach { word ->
                    MindFlowQuickChip(
                        text = word,
                        onClick = { },
                        iconRes = BrandIcons.Search,
                    )
                }
            }
        }
    }
}

/**
 * 搜索结果卡片。对应 IMPROVEMENTS.md §2.9：
 * 容器改用 `MindFlowListCard`；标题 `titleMd` 15sp；命中片段 `bodyLg` `ink2`；
 * 高亮沿用 `highlightedText`，`accentSoft` 底 + `accentDeep` 文字。
 */
@Composable
private fun SearchResultCard(
    hit: SearchHit,
    terms: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val spacing = MindFlowTheme.spacing
    MindFlowListCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            BrandIcon(
                resId = if (hit.nodeId != null) BrandIcons.Mindmap else BrandIcons.Markdown,
                contentDescription = null,
                tint = colors.muted,
                size = MindFlowTheme.sizes.iconXs,
            )
            Text(
                text = hit.docTitle.ifBlank { "未命名页面" },
                color = colors.ink,
                style = MindFlowTheme.typography.titleMd.copy(fontSize = 15.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (hit.nodeId != null) "导图节点" else "文档段落",
                color = colors.faint,
                style = MindFlowTheme.typography.caption,
            )
        }
        if (!hit.nodeLabel.isNullOrEmpty()) {
            Spacer(Modifier.height(spacing.xxs))
            Text(
                text = highlightedText(
                    text = hit.nodeLabel,
                    terms = terms,
                    background = colors.accentSoft,
                    foreground = colors.accentDeep,
                ),
                color = colors.ink2,
                style = MindFlowTheme.typography.control,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(spacing.xxs))
        Text(
            text = highlightedText(
                text = hit.snippet,
                terms = terms,
                background = colors.accentSoft,
                foreground = colors.accentDeep,
            ),
            color = colors.ink2,
            style = MindFlowTheme.typography.bodyLg,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 命中所属页面的视图类型，用于按视图筛选（§2.9）。 */
private fun pageViewOf(pages: List<Page>, hit: SearchHit): PageView? =
    pages.firstOrNull { it.id == hit.docId }?.view
