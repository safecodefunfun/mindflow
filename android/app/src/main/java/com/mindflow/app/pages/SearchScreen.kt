package com.mindflow.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.mindflow.app.search.NoteSearch
import com.mindflow.app.search.SearchHit
import com.mindflow.app.search.highlightedText
import com.mindflow.app.shell.IconTap
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.theme.MindFlowTheme
import com.mindflow.core.model.Page

/**
 * 检索页。使用 [NoteSearch]（与 PC `src/lib/note-search.ts` 同一套分词 / 打分）
 * 的结果，列表展示页面标题、命中节点与摘要片段；点击结果回到页面并高亮命中。
 *
 * 查询与结果只在本页内存里保存，不写库；返回后还原到进入前的页面。
 */
@Composable
fun SearchScreen(
    pages: List<Page>,
    onBack: () -> Unit,
    onOpenHit: (SearchHit, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var query by rememberSaveable { mutableStateOf("") }
    val trimmed = query.trim()
    val results = remember(pages, trimmed) {
        if (trimmed.isEmpty()) emptyList() else NoteSearch.search(pages, trimmed, limit = 20)
    }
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
                    .height(60.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconTap(onClick = onBack, description = "返回") {
                    BrandIcon(
                        resId = BrandIcons.Chevron,
                        contentDescription = null,
                        tint = colors.ink2,
                        size = 18.dp,
                        modifier = Modifier.rotate(180f),
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(MindFlowTheme.radii.md))
                        .background(colors.surface2)
                        .border(
                            1.dp,
                            if (query.isEmpty()) colors.border else colors.focusRing,
                            RoundedCornerShape(MindFlowTheme.radii.md),
                        )
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BrandIcon(
                        resId = BrandIcons.Search,
                        contentDescription = null,
                        tint = colors.faint,
                        size = 15.dp,
                    )
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "搜索页面与块",
                                color = colors.faint,
                                style = MindFlowTheme.typography.control,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MindFlowTheme.typography.control.copy(color = colors.ink),
                            cursorBrush = SolidColor(colors.accentDeep),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { focusManager.clearFocus() },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Text(
                            text = "清除",
                            color = colors.muted,
                            style = MindFlowTheme.typography.micro,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { query = "" }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (trimmed.isEmpty()) {
                item {
                    SearchHint(
                        title = "输入关键词开始检索",
                        detail = "分词、打分与字段权重与 PC 端一致：中文二元切分、英文按词，" +
                            "标题与节点名命中会额外加权；结果按相关度排序。",
                    )
                }
            } else if (results.isEmpty()) {
                item {
                    SearchHint(
                        title = "没有匹配「$trimmed」的内容",
                        detail = "可以换一个更短的关键词，或检查页面是否已被归档到其他文件夹。",
                    )
                }
            } else {
                item {
                    Text(
                        text = "命中 ${results.size} 个片段 · 点击跳转并高亮",
                        color = colors.faint,
                        style = MindFlowTheme.typography.micro,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                    )
                }
                items(results) { hit ->
                    SearchResultCard(
                        hit = hit,
                        terms = terms,
                        onClick = {
                            focusManager.clearFocus()
                            onOpenHit(hit, trimmed)
                        },
                        modifier = Modifier.widthIn(max = 720.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchHint(title: String, detail: String) {
    val colors = MindFlowTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp)
            .padding(top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            color = colors.ink2,
            style = MindFlowTheme.typography.label,
        )
        Text(
            text = detail,
            color = colors.faint,
            style = MindFlowTheme.typography.caption,
        )
    }
}

@Composable
private fun SearchResultCard(
    hit: SearchHit,
    terms: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.md)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.raised)
            .border(1.dp, colors.border, shape)
            .clickable(onClickLabel = "打开命中页面", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BrandIcon(
                resId = if (hit.nodeId != null) BrandIcons.Mindmap else BrandIcons.Markdown,
                contentDescription = null,
                tint = colors.muted,
                size = 13.dp,
            )
            Text(
                text = hit.docTitle.ifBlank { "未命名页面" },
                color = colors.ink,
                style = MindFlowTheme.typography.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (hit.nodeId != null) "导图节点" else "文档段落",
                color = colors.faint,
                style = MindFlowTheme.typography.micro,
            )
        }
        if (!hit.nodeLabel.isNullOrEmpty()) {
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
        Text(
            text = highlightedText(
                text = hit.snippet,
                terms = terms,
                background = colors.accentSoft,
                foreground = colors.accentDeep,
            ),
            color = colors.muted,
            style = MindFlowTheme.typography.caption,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
