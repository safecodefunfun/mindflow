package com.mindflow.app.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/**
 * 登录 / 注册页面。
 * 与 PC 端 `AuthPage.tsx` 对应：未认证用户看到此页面，认证后进入主应用。
 */
@Composable
fun AuthScreen(
    authStore: AuthStore,
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var mode by remember { mutableStateOf(AuthMode.LOGIN) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // 品牌标题
            Text(
                text = "MindFlow",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "页面与块知识库",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(32.dp))

            // 登录/注册切换
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                FilterChip(
                    selected = mode == AuthMode.LOGIN,
                    onClick = { mode = AuthMode.LOGIN; error = null },
                    label = { Text("登录") },
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                FilterChip(
                    selected = mode == AuthMode.REGISTER,
                    onClick = { mode = AuthMode.REGISTER; error = null },
                    label = { Text("注册") },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 表单
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("用户名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("密码") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            )

            if (mode == AuthMode.REGISTER) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("确认密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                )
            }

            // 错误提示
            error?.let {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = {
                    busy = true
                    error = null
                    val trimmedUsername = username.trim()
                    if (trimmedUsername.length < 2) {
                        error = "用户名至少 2 个字符"
                        busy = false
                        return@Button
                    }
                    if (password.length < 6) {
                        error = "密码至少 6 个字符"
                        busy = false
                        return@Button
                    }
                    if (mode == AuthMode.REGISTER && password != confirmPassword) {
                        error = "两次输入的密码不一致"
                        busy = false
                        return@Button
                    }

                    if (mode == AuthMode.LOGIN) {
                        val user = authStore.findUserByUsername(trimmedUsername)
                        if (user == null || !authStore.verifyPassword(user, password)) {
                            error = "用户名或密码不正确"
                            busy = false
                            return@Button
                        }
                        val session = AuthStore.Session(
                            token = java.util.UUID.randomUUID().toString(),
                            userId = user.id,
                            username = user.username,
                            createdAt = System.currentTimeMillis(),
                        )
                        authStore.saveSession(session)
                        onAuthSuccess()
                    } else {
                        val added = authStore.addUser(trimmedUsername, password)
                        if (added == null) {
                            error = "用户名已存在"
                            busy = false
                            return@Button
                        }
                        val session = AuthStore.Session(
                            token = java.util.UUID.randomUUID().toString(),
                            userId = added.id,
                            username = added.username,
                            createdAt = System.currentTimeMillis(),
                        )
                        authStore.saveSession(session)
                        onAuthSuccess()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            ) {
                Text(if (busy) "请稍候…" else if (mode == AuthMode.LOGIN) "登 录" else "注 册")
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 切换链接
            Text(
                text = if (mode == AuthMode.LOGIN) {
                    "还没有账号？点击注册"
                } else {
                    "已有账号？点击登录"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private enum class AuthMode { LOGIN, REGISTER }
