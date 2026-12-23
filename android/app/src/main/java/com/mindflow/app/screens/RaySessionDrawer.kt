package com.mindflow.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.ray.RaySession
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowCircleIconButton
import com.mindflow.designsystem.component.MindFlowDrawer
import com.mindflow.designsystem.theme.MindFlowTheme
import kotlinx.coroutines.delay

/** §3 F5：抽屉底部提示「为你保留最近 50 个会话」。 */
private const val SESSION_LIMIT_HINT = "为你保留最近 50 个会话"

/** §3 F5：删除二次确认的自动取消时长。 */
private const val DELETE_CONFIRM_MILLIS = 2600L

/**
 * Ray 会话历史抽屉（§2.6 新增 / §3 F5 多会话 / §3.10）。
 *
 * 容器用 §1.4 的 `MindFlowDrawer`（78% 宽、`scrimSoft` 遮罩、220ms 缓动），
 * 结构：
 * - 顶部：标题「会话历史」`titleLg` + 右侧 40dp 圆形「新建会话」按钮（`Plus`）；
 * - 列表：每个会话一行（高 52dp）—— `AiChat` 18dp + 标题 `control` 12sp 单行省略
 *   + 右侧删除按钮（`Close`，二次确认）；当前会话用 `accentSoft` 底片 + `accentDeep` 文字；
 * - 底部居中提示「为你保留最近 50 个会话」`caption` `faint`；
 * - 空列表时显示空状态。
 *
 * 返回键由调用方用 `BackHandler` 兜底（`MindFlowDrawer` 自身不处理）。
 */
@Composable
fun RaySessionDrawer(
    visible: Boolean,
    sessions: List<RaySession>,
    currentId: String,
    onDismiss: () -> Unit,
    onNewSession: () -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    MindFlowDrawer(
        visible = visible,
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        RaySessionDrawerHeader(onNewSession = onNewSession)
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))

        if (sessions.isEmpty()) {
            RaySessionEmptyState(Modifier.fillMaxWidth().weight(1f))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(sessions, key = { it.id }) { session ->
                    RaySessionRow(
                        session = session,
                        current = session.id == currentId,
                        onSelect = { onSelect(session.id) },
                        onDelete = { onDelete(session.id) },
                    )
                }
            }
        }

        Text(
            text = SESSION_LIMIT_HINT,
            color = colors.faint,
            style = MindFlowTheme.typography.caption,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
        )
    }
}

/** 抽屉顶部：标题 + 40dp 圆形「新建会话」按钮。 */
@Composable
private fun RaySessionDrawerHeader(onNewSession: () -> Unit) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(MindFlowTheme.sizes.topBarHeight)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "会话历史",
            color = colors.ink,
            style = MindFlowTheme.typography.titleLg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        MindFlowCircleIconButton(
            onClick = onNewSession,
            contentDescription = "新建会话",
        ) {
            BrandIcon(
                resId = BrandIcons.Plus,
                contentDescription = null,
                tint = colors.ink2,
                size = MindFlowTheme.sizes.iconMd,
            )
        }
    }
}

/**
 * 会话行（高 52dp）。删除需要二次确认：
 * 第一次点击把按钮切成「确认」（`danger`），再次点击才真正删除；
 * 2.6s 内没有第二次点击则自动还原。
 */
@Composable
private fun RaySessionRow(
    session: RaySession,
    current: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    var confirming by remember(session.id) { mutableStateOf(false) }

    LaunchedEffect(confirming) {
        if (confirming) {
            delay(DELETE_CONFIRM_MILLIS)
            confirming = false
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(radii.lg))
            .background(if (current) colors.accentSoft else Color.Transparent)
            .clickable(role = Role.Button, onClick = onSelect)
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BrandIcon(
            resId = BrandIcons.AiChat,
            contentDescription = null,
            tint = if (current) colors.accentDeep else colors.muted,
            size = MindFlowTheme.sizes.iconSm,
        )
        Text(
            text = session.title.ifBlank { "新会话" },
            color = if (current) colors.accentDeep else colors.ink2,
            style = MindFlowTheme.typography.control.copy(fontSize = 12.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .height(28.dp)
                .widthIn(min = 32.dp)
                .clip(RoundedCornerShape(radii.sm))
                .clickable(role = Role.Button) {
                    if (confirming) {
                        confirming = false
                        onDelete()
                    } else {
                        confirming = true
                    }
                }
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (confirming) {
                Text(
                    text = "确认",
                    color = colors.danger,
                    style = MindFlowTheme.typography.micro.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            } else {
                BrandIcon(
                    resId = BrandIcons.Close,
                    contentDescription = "删除会话",
                    tint = colors.faint,
                    size = 14.dp,
                )
            }
        }
    }
}

/** 空列表状态。 */
@Composable
private fun RaySessionEmptyState(modifier: Modifier = Modifier) {
    val colors = MindFlowTheme.colors
    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(colors.surfaceSunken),
            contentAlignment = Alignment.Center,
        ) {
            BrandIcon(
                resId = BrandIcons.AiChat,
                contentDescription = null,
                tint = colors.muted,
                size = 22.dp,
            )
        }
        Text(
            text = "还没有会话",
            color = colors.ink2,
            style = MindFlowTheme.typography.control,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text(
            text = "点击右上角的 + 新建会话，Ray 会按首问自动命名。",
            color = colors.faint,
            style = MindFlowTheme.typography.caption,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
