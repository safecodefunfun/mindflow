package com.mindflow.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mindflow.app.auth.AuthClient
import com.mindflow.app.auth.AuthSession
import com.mindflow.app.auth.AuthStore
import com.mindflow.app.shell.IconTap
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.component.MindFlowPrimaryButton
import com.mindflow.designsystem.component.MindFlowSegmentedControl
import com.mindflow.designsystem.component.SegmentOption
import com.mindflow.designsystem.theme.MindFlowTheme
import kotlinx.coroutines.launch

/**
 * 账户登录 / 注册页。登录成功后回调 onLoggedIn，由设置页切换回账户卡片。
 *
 * 视觉沿用设计令牌：品牌绿只用于主按钮与聚焦态，表单收进浅色卡片，
 * 服务器地址折叠在「服务器设置」里，默认收起。
 */
@Composable
fun AuthScreen(
    authStore: AuthStore,
    onLoggedIn: (AuthSession) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(AuthMode.LOGIN) }
    var serverBase by remember { mutableStateOf(authStore.serverBase()) }
    var serverExpanded by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val submit: () -> Unit = {
        if (username.isBlank() || password.isBlank()) {
            error = "请填写用户名和密码"
        } else if (!busy) {
            busy = true
            error = null
            scope.launch {
                val result = if (mode == AuthMode.LOGIN) {
                    AuthClient.login(serverBase, username.trim(), password)
                } else {
                    AuthClient.register(serverBase, username.trim(), password)
                        .mapCatching {
                            AuthClient.login(serverBase, username.trim(), password).getOrThrow()
                        }
                }
                busy = false
                result.onSuccess { session ->
                    authStore.saveServerBase(serverBase)
                    authStore.save(session)
                    onLoggedIn(session)
                }.onFailure { failure ->
                    error = failure.message ?: "请求失败"
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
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
            Text(text = "账户", color = colors.ink, style = MindFlowTheme.typography.emptyTitle)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.divider),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BrandImage(
                    resId = BrandAssets.Mark,
                    contentDescription = null,
                    size = 40.dp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "MindFlow",
                        color = colors.ink,
                        style = MindFlowTheme.typography.brand,
                    )
                    Text(
                        text = if (mode == AuthMode.LOGIN) {
                            "登录后同步你的笔记与知识库"
                        } else {
                            "创建账户，开始跨设备同步"
                        },
                        color = colors.faint,
                        style = MindFlowTheme.typography.caption,
                    )
                }
            }

            MindFlowSegmentedControl(
                options = AuthMode.entries.map { SegmentOption(it, it.label) },
                selected = mode,
                onSelect = {
                    mode = it
                    error = null
                },
                modifier = Modifier.fillMaxWidth(),
                height = 36.dp,
                equalWidth = true,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(radii.xl))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(radii.xl))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AuthField(
                    value = username,
                    onValueChange = { username = it },
                    label = "用户名",
                    placeholder = "字母、数字、下划线或中文，2-32 位",
                    imeAction = ImeAction.Next,
                )
                AuthField(
                    value = password,
                    onValueChange = { password = it },
                    label = "密码",
                    placeholder = "至少 6 位",
                    masked = !passwordVisible,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                    onDone = submit,
                    trailing = {
                        Text(
                            text = if (passwordVisible) "隐藏" else "显示",
                            color = colors.accentDeep,
                            style = MindFlowTheme.typography.caption,
                            modifier = Modifier
                                .clip(RoundedCornerShape(radii.sm))
                                .clickable { passwordVisible = !passwordVisible }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    },
                )
            }

            ServerSection(
                expanded = serverExpanded,
                onToggle = { serverExpanded = !serverExpanded },
                serverBase = serverBase,
                onServerBaseChange = { serverBase = it },
            )

            error?.let { message ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(radii.md))
                        .background(colors.danger.copy(alpha = 0.08f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = message,
                        color = colors.danger,
                        style = MindFlowTheme.typography.caption,
                    )
                }
            }

            MindFlowPrimaryButton(
                text = when {
                    busy -> "请稍候…"
                    mode == AuthMode.LOGIN -> "登录"
                    else -> "注册并登录"
                },
                onClick = submit,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = "账户令牌只保存在本机；未登录也能本地编辑，登录后才会同步。",
                color = colors.faint,
                style = MindFlowTheme.typography.caption,
            )
        }
    }
}

private enum class AuthMode(val label: String) {
    LOGIN("登录"),
    REGISTER("注册"),
}

/** 服务器地址折叠区：默认收起，展开后可改根地址或含 /auth-api 的前缀。 */
@Composable
private fun ServerSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    serverBase: String,
    onServerBaseChange: (String) -> Unit,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(radii.md))
                .clickable(onClick = onToggle)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "服务器设置",
                color = colors.muted,
                style = MindFlowTheme.typography.caption,
            )
            Text(
                text = serverBase,
                color = colors.faint,
                style = MindFlowTheme.typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            BrandIcon(
                resId = BrandIcons.Chevron,
                contentDescription = null,
                tint = colors.faint,
                size = 14.dp,
                modifier = Modifier.rotate(if (expanded) 90f else 0f),
            )
        }
        if (expanded) {
            AuthField(
                value = serverBase,
                onValueChange = onServerBaseChange,
                label = "服务器地址",
                placeholder = "http://IP 或域名",
                keyboardType = KeyboardType.Uri,
            )
            Text(
                text = "可填根地址（如 http://1.2.3.4），客户端会自动补 /auth-api。",
                color = colors.faint,
                style = MindFlowTheme.typography.caption,
            )
        }
    }
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    masked: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onDone: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MindFlowTheme.colors
    val radii = MindFlowTheme.radii
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(radii.md)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, color = colors.muted, style = MindFlowTheme.typography.caption)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, if (focused) colors.accentDeep else colors.border, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { focused = it.isFocused },
                textStyle = MindFlowTheme.typography.control.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accentDeep),
                visualTransformation = if (masked) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
                keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
                singleLine = true,
                decorationBox = { innerTextField ->
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = colors.faint,
                            style = MindFlowTheme.typography.control,
                        )
                    }
                    innerTextField()
                },
            )
            trailing?.invoke()
        }
    }
}
