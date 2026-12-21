package com.mindflow.app.auth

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.designsystem.component.MindFlowGhostButton
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 「我的」用户管理页面：查看用户信息、修改密码、退出登录。
 */
@Composable
fun ProfileScreen(
    authStore: AuthStore,
    onLogout: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val session = remember { authStore.loadSession() }
    val user = session?.let { authStore.findUserById(it.userId) }

    if (session == null || user == null) {
        Surface(modifier = modifier.fillMaxSize(), color = colors.background) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                    Text("用户信息不可用", color = colors.muted)
                }
        }
        return
    }

    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var changing by remember { mutableStateOf(false) }

    Surface(modifier = modifier.fillMaxSize(), color = colors.background) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            // 头部
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.Text(
                    text = "←",
                    color = colors.ink2,
                    style = MindFlowTheme.typography.control,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onBack() }
                        .padding(8.dp),
                )
                Spacer(Modifier.weight(1f))
                Text("我的", color = colors.ink, style = MindFlowTheme.typography.brand)
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 用户信息卡片
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(MindFlowTheme.radii.xxl))
                        .background(colors.surface)
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(colors.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = user.username.firstOrNull()?.uppercase() ?: "?",
                            color = colors.onAccent,
                            style = MindFlowTheme.typography.docTitle,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = user.username,
                        color = colors.ink,
                        style = MindFlowTheme.typography.label,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "ID: ${user.id.take(8)}…",
                        color = colors.faint,
                        style = MindFlowTheme.typography.caption,
                    )
                }

                // 修改密码
                Column(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "修改密码",
                        color = colors.ink,
                        style = MindFlowTheme.typography.brand.copy(fontSize = 14.sp),
                    )

                    Spacer(Modifier.height(12.dp))
                    ProfileTextField(
                        value = oldPassword,
                        onValueChange = { oldPassword = it },
                        label = "当前密码",
                        masked = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    ProfileTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        label = "新密码（至少 6 个字符）",
                        masked = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    ProfileTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = "确认新密码",
                        masked = true,
                    )

                    error?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = it,
                            color = colors.danger,
                            style = MindFlowTheme.typography.caption,
                        )
                    }
                    success?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = it,
                            color = colors.success,
                            style = MindFlowTheme.typography.caption,
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    MindFlowGhostButton(
                        text = if (changing) "请稍候…" else "修改密码",
                        enabled = !changing,
                        onClick = {
                            changing = true
                            error = null
                            success = null
                            if (newPassword.length < 6) {
                                error = "新密码至少 6 个字符"
                                changing = false
                                return@MindFlowGhostButton
                            }
                            if (newPassword != confirmPassword) {
                                error = "两次输入的新密码不一致"
                                changing = false
                                return@MindFlowGhostButton
                            }
                            if (!authStore.verifyPassword(user, oldPassword)) {
                                error = "旧密码不正确"
                                changing = false
                                return@MindFlowGhostButton
                            }
                            // 更新密码
                            val users = authStore.getUsers()
                            val updated = users.map {
                                if (it.id == user.id) {
                                    val newSalt = generateSalt()
                                    val newHash = hashPassword(newPassword, newSalt)
                                    it.copy(passwordHash = newHash, salt = newSalt)
                                } else it
                            }
                            // 直接写入
                            authStore.saveUsersDirect(updated)
                            success = "密码修改成功"
                            oldPassword = ""
                            newPassword = ""
                            confirmPassword = ""
                            changing = false
                        },
                    )
                }

                // 退出登录
                MindFlowGhostButton(
                    text = "退出登录",
                    onClick = onLogout,
                )
            }
        }
    }
}

@Composable
private fun ProfileTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    masked: Boolean,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.md)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MindFlowTheme.typography.control.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.accentDeep),
        visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (masked) KeyboardType.Password else KeyboardType.Text),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface2)
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        decorationBox = { innerTextField ->
            Column {
                Text(
                    text = label,
                    color = colors.ink2,
                    style = MindFlowTheme.typography.caption,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = label,
                            color = colors.faint,
                            style = MindFlowTheme.typography.control,
                        )
                    }
                    innerTextField()
                }
            }
        },
    )
}

private fun generateSalt(): String {
    val bytes = ByteArray(16)
    java.security.SecureRandom().nextBytes(bytes)
    return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
}

private fun hashPassword(password: String, salt: String): String {
    val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val spec = javax.crypto.spec.PBEKeySpec(
        password.toCharArray(),
        android.util.Base64.decode(salt, android.util.Base64.NO_WRAP),
        10000,
        256,
    )
    val key = factory.generateSecret(spec)
    return android.util.Base64.encodeToString(key.encoded, android.util.Base64.NO_WRAP)
}
