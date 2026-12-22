package com.mindflow.app.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mindflow.app.auth.AuthClient
import com.mindflow.app.auth.AuthSession
import com.mindflow.app.auth.AuthStore
import com.mindflow.app.shell.IconTap
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowPrimaryButton
import com.mindflow.designsystem.component.MindFlowSegmentedControl
import com.mindflow.designsystem.component.SegmentOption
import com.mindflow.designsystem.theme.MindFlowTheme
import kotlinx.coroutines.launch

/**
 * 账户登录 / 注册页。登录成功后回调 onLoggedIn，由设置页切换回账户卡片。
 * 服务器地址可修改，默认指向已部署的同步服务器。
 */
@Composable
fun AuthScreen(
    authStore: AuthStore,
    onLoggedIn: (AuthSession) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(AuthMode.LOGIN) }
    var serverBase by remember { mutableStateOf(authStore.serverBase()) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconTap(onClick = onBack, description = "返回") {
                BrandIcon(
                    resId = BrandIcons.Chevron,
                    contentDescription = null,
                    tint = colors.ink2,
                    size = 18.dp,
                    modifier = Modifier.rotate(180f),
                )
            }
            Text(text = "账户登录", color = colors.ink, style = MindFlowTheme.typography.emptyTitle)
        }

        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MindFlowSegmentedControl(
                options = AuthMode.entries.map { SegmentOption(it, it.label) },
                selected = mode,
                onSelect = { mode = it },
                modifier = Modifier.fillMaxWidth(),
                height = 36.dp,
                equalWidth = true,
            )

            AuthField(
                value = serverBase,
                onValueChange = { serverBase = it },
                label = "服务器地址",
                placeholder = "http://111.229.195.154",
            )
            AuthField(
                value = username,
                onValueChange = { username = it },
                label = "用户名",
                placeholder = "字母、数字、下划线或中文，2-32 位",
                keyboardType = KeyboardType.Text,
            )
            AuthField(
                value = password,
                onValueChange = { password = it },
                label = "密码",
                placeholder = "至少 6 位",
                masked = true,
                keyboardType = KeyboardType.Password,
            )

            MindFlowPrimaryButton(
                text = if (busy) "请稍候…" else mode.label,
                onClick = {
                    if (username.isBlank() || password.isBlank()) {
                        error = "请填写用户名和密码"
                        return@MindFlowPrimaryButton
                    }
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
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )

            error?.let {
                Text(text = it, color = colors.muted, style = MindFlowTheme.typography.caption)
            }
        }
    }
}

private enum class AuthMode(val label: String) {
    LOGIN("登录"),
    REGISTER("注册"),
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    masked: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val colors = MindFlowTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = label, color = colors.faint, style = MindFlowTheme.typography.caption)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            textStyle = MindFlowTheme.typography.control.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.accentDeep),
            visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            singleLine = true,
            decorationBox = { innerTextField ->
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.faint,
                        style = MindFlowTheme.typography.control,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
                innerTextField()
            },
        )
    }
}
