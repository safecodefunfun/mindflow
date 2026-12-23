package com.mindflow.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindflow.app.BuildConfig
import com.mindflow.app.auth.AuthClient
import com.mindflow.app.auth.AuthSession
import com.mindflow.app.auth.AuthStore
import com.mindflow.app.ray.ModelClient
import com.mindflow.app.ray.ModelError
import com.mindflow.app.ray.ModelProvider
import com.mindflow.app.ray.ModelProviders
import com.mindflow.app.ray.ModelSettings
import com.mindflow.app.shell.IconTap
import com.mindflow.app.shell.MindFlowViewModel
import com.mindflow.app.sync.SyncCode
import com.mindflow.app.sync.SyncSettings
import com.mindflow.app.sync.SyncStatus
import com.mindflow.designsystem.brand.BrandAssets
import com.mindflow.designsystem.brand.BrandIcon
import com.mindflow.designsystem.brand.BrandImage
import com.mindflow.designsystem.brand.BrandIcons
import com.mindflow.designsystem.component.MindFlowCircleIconButton
import com.mindflow.designsystem.component.MindFlowGhostButton
import com.mindflow.designsystem.component.MindFlowPrimaryButton
import com.mindflow.designsystem.component.MindFlowSegmentedControl
import com.mindflow.designsystem.component.SegmentOption
import com.mindflow.designsystem.theme.MindFlowTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * 全页设置。PC 端设置页从图标栏右侧铺满；Android 改为底部导航后，
 * 设置从顶栏齿轮进入，底栏隐藏，返回后回到进入前的页面。
 *
 * 当前提供外观（主题、字号）与本地存储说明；
 * 模型、同步、快捷键等设置项在后续阶段接入。
 */
@Composable
fun SettingsScreen(
    settings: UserSettings,
    onSettingsChange: (UserSettings) -> Unit,
    viewModel: MindFlowViewModel,
    modelSettings: ModelSettings,
    onModelSettingsChange: (ModelSettings) -> Unit,
    onSelectModelProvider: (ModelProvider) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MindFlowTheme.colors
    val context = LocalContext.current
    val authStore = remember { AuthStore(context) }
    var authSession by remember { mutableStateOf(authStore.load()) }
    var authOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MindFlowTheme.sizes.topBarHeight)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MindFlowCircleIconButton(
                    onClick = onBack,
                    contentDescription = "返回",
                ) {
                    BrandIcon(
                        resId = BrandIcons.Chevron,
                        contentDescription = null,
                        tint = colors.ink2,
                        size = 20.dp,
                        modifier = Modifier.rotate(180f),
                    )
                }
                Column {
                    Text(
                        text = "设置",
                        color = colors.ink,
                        style = MindFlowTheme.typography.titleLg,
                    )
                    Text(
                        text = "MindFlow for Android · 本地编辑",
                        color = colors.faint,
                        style = MindFlowTheme.typography.caption,
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.divider),
            )
        }

        if (authOpen) {
            AuthScreen(
                authStore = authStore,
                onLoggedIn = { session ->
                    authSession = session
                    authOpen = false
                    // 登录即默认开启自动同步并补一次：不用再手动拨开关 / 点「立即同步」。
                    viewModel.enableAutoSyncAfterLogin()
                },
                onBack = { authOpen = false },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingsCard(
                            title = "账户",
                            description = "登录后同步与文件上传按账户隔离 · 令牌只保存在本机",
                        ) {
                            if (authSession != null) {
                                val name = authSession?.user?.username?.takeIf { it.isNotBlank() } ?: "已登录用户"
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(colors.accentSoft),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = name.take(1).uppercase(),
                                            color = colors.accentDeep,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = name,
                                            color = colors.ink,
                                            style = MindFlowTheme.typography.control,
                                        )
                                        Text(
                                            text = "已登录 · 同步数据按账户隔离",
                                            color = colors.faint,
                                            style = MindFlowTheme.typography.caption,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                SettingsValueRow(label = "服务器", value = authStore.serverBase())
                                SettingsDivider()
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MindFlowGhostButton(
                                        text = "修改密码",
                                        onClick = { authOpen = true },
                                        modifier = Modifier.weight(1f),
                                    )
                                    MindFlowGhostButton(
                                        text = "退出登录",
                                        danger = true,
                                        onClick = {
                                            val token = authSession?.token.orEmpty()
                                            scope.launch {
                                                AuthClient.logout(authStore.serverBase(), token)
                                            }
                                            authStore.clearSession()
                                            authSession = null
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(colors.surface2),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BrandIcon(
                                            resId = BrandIcons.Note,
                                            contentDescription = null,
                                            tint = colors.muted,
                                            size = 20.dp,
                                        )
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "登录后跨设备同步",
                                            color = colors.ink,
                                            style = MindFlowTheme.typography.control,
                                        )
                                        Text(
                                            text = "未登录也能本地编辑；登录后同步笔记与知识库。",
                                            color = colors.faint,
                                            style = MindFlowTheme.typography.caption,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                MindFlowPrimaryButton(
                                    text = "登录 / 注册",
                                    onClick = { authOpen = true },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        SettingsCard(
                            title = "外观",
                        description = "颜色、间距、字号来自 PC 端设计令牌；深色档为 Android 新增，待视觉工程师校准。",
                    ) {
                        SettingsLabel("主题")
                        MindFlowSegmentedControl(
                            options = ThemeMode.entries.map { SegmentOption(it, it.label) },
                            selected = settings.themeMode,
                            onSelect = { onSettingsChange(settings.copy(themeMode = it)) },
                            modifier = Modifier.fillMaxWidth(),
                            height = 36.dp,
                            equalWidth = true,
                        )
                        Spacer(Modifier.height(14.dp))
                        SettingsLabel("界面字号")
                        MindFlowSegmentedControl(
                            options = FontScaleOptions.map { SegmentOption(it.first, it.second) },
                            selected = settings.fontScale,
                            onSelect = { onSettingsChange(settings.copy(fontScale = it)) },
                            modifier = Modifier.fillMaxWidth(),
                            height = 36.dp,
                            equalWidth = true,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "字号按 PC 的 0.9 / 1 / 1.1 / 1.2 档位整体缩放界面。",
                            color = colors.faint,
                            style = MindFlowTheme.typography.caption,
                        )
                    }

                    ModelSettingsCard(
                        modelSettings = modelSettings,
                        onModelSettingsChange = onModelSettingsChange,
                        onSelectModelProvider = onSelectModelProvider,
                    )

                    SyncSettingsCard(
                        viewModel = viewModel,
                        authSession = authSession,
                        accountServer = authStore.serverBase(),
                    )

                    SettingsCard(
                        title = "存储与同步",
                        description = "页面、块、文件夹与标签保存在本机；主题与字号保存在 SharedPreferences。",
                    ) {
                        SettingsValueRow(label = "本地库", value = "library.json")
                        SettingsDivider()
                        SettingsValueRow(label = "上一版备份", value = "library.backup.json")
                        SettingsDivider()
                        SettingsValueRow(label = "标签会话", value = "mindflow.android.tabs.v1")
                        SettingsDivider()
                        SettingsValueRow(label = "模型配置", value = "mindflow.android.model.v1")
                        SettingsDivider()
                        SettingsValueRow(label = "API Key", value = "noBackupFilesDir")
                        SettingsDivider()
                        SettingsValueRow(label = "Ray 会话", value = "ray/sessions.json")
                        SettingsDivider()
                        SettingsValueRow(label = "库格式", value = "mindflow-library v4")
                        SettingsDivider()
                        SettingsValueRow(label = "同步接口", value = "/sync-api · /auth-api（登录后可用）")
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "库 JSON 字段与 PC 导出格式一致；标签只属于会话，不进入库或同步载荷。" +
                                "API Key 存在应用私有目录且不参与系统备份，不写日志、不进库文件与同步请求体。",
                            color = colors.faint,
                            style = MindFlowTheme.typography.caption,
                        )
                    }

                    SettingsCard(
                        title = "品牌与关于",
                        description = "图标、Ray 与启动图标均从仓库内的品牌物料派生，不另做一套视觉。",
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            BrandImage(
                                resId = BrandAssets.Mark,
                                contentDescription = null,
                                size = 34.dp,
                            )
                            Column {
                                Text(
                                    text = "MindFlow",
                                    color = colors.ink,
                                    style = MindFlowTheme.typography.brand,
                                )
                                Text(
                                    text = "Android ${BuildConfig.VERSION_NAME} · 本地编辑",
                                    color = colors.faint,
                                    style = MindFlowTheme.typography.caption,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        SettingsValueRow(
                            label = "应用版本",
                            value = "${BuildConfig.VERSION_NAME}（versionCode ${BuildConfig.VERSION_CODE}）",
                        )
                        SettingsDivider()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "品牌源：public/brand（运行期 /brand 绝对路径）与 assets/ray-brand-kit（设计交付物料）。" +
                                "Android 资源由 android/scripts/sync-brand-assets.mjs 生成，命名与来源见生成文件头部注释。",
                            color = colors.muted,
                            style = MindFlowTheme.typography.caption.copy(lineHeight = 18.sp),
                        )
                    }

                    Text(
                        text = "构建版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Kotlin + Jetpack Compose · 本地 JSON + 多标签",
                        color = colors.faint,
                        style = MindFlowTheme.typography.micro,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 16.dp),
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ModelSettingsCard(
    modelSettings: ModelSettings,
    onModelSettingsChange: (ModelSettings) -> Unit,
    onSelectModelProvider: (ModelProvider) -> Unit,
) {
    val colors = MindFlowTheme.colors
    val scope = rememberCoroutineScope()
    val provider = modelSettings.provider
    var keyVisible by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    SettingsCard(
        title = "模型",
        description = "对应 PC「模型设置」：服务商、接口地址、模型名与 API Key。Ray 问答使用这里的配置，" +
            "地址取服务商官方 OpenAI 兼容地址（Android 没有 PC 的同源代理）。",
    ) {
        SettingsLabel("服务商")
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ModelProviders.all.forEach { item ->
                val active = item.id == provider.id
                Text(
                    text = item.label,
                    color = if (active) colors.accentDeep else colors.muted,
                    style = MindFlowTheme.typography.micro,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) colors.accentSoft else colors.surface2)
                        .border(
                            1.dp,
                            if (active) colors.accentDeep else colors.border,
                            RoundedCornerShape(999.dp),
                        )
                        .clickable { onSelectModelProvider(item) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        provider.tip?.let { tip ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = tip,
                color = colors.faint,
                style = MindFlowTheme.typography.caption.copy(lineHeight = 17.sp),
            )
        }
        // 限流提示：对应 IMPROVEMENTS.md §2.8。TeleAI 的 Xing4.1-Preview 是 100 RPM / 2,000,000 TPM。
        provider.rateLimit?.let { limit ->
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(colors.warn),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "限流：$limit，连续提问过快会返回 429",
                    color = colors.muted,
                    style = MindFlowTheme.typography.caption,
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        SettingsLabel("接口地址")
        SettingsTextField(
            value = modelSettings.baseUrl,
            placeholder = "https://…/v1",
            onValueChange = { onModelSettingsChange(modelSettings.copy(baseUrl = it)) },
        )

        Spacer(Modifier.height(10.dp))
        SettingsLabel("模型名")
        SettingsTextField(
            value = modelSettings.model,
            placeholder = provider.defaultModel.ifBlank { "模型名" },
            onValueChange = { onModelSettingsChange(modelSettings.copy(model = it)) },
        )
        if (provider.models.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                provider.models.forEach { name ->
                    val active = name == modelSettings.model
                    Text(
                        text = name,
                        color = if (active) colors.accentDeep else colors.muted,
                        style = MindFlowTheme.typography.micro,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.surface2)
                            .border(
                                1.dp,
                                if (active) colors.accentDeep else colors.border,
                                RoundedCornerShape(999.dp),
                            )
                            .clickable { onModelSettingsChange(modelSettings.copy(model = name)) }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsLabel("API Key")
            Spacer(Modifier.weight(1f))
            Text(
                text = if (keyVisible) "隐藏" else "显示",
                color = colors.muted,
                style = MindFlowTheme.typography.micro,
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .clickable { keyVisible = !keyVisible }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        SettingsTextField(
            value = modelSettings.apiKey,
            placeholder = provider.keyHint,
            masked = !keyVisible,
            onValueChange = { onModelSettingsChange(modelSettings.copy(apiKey = it)) },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "密钥只保存在本机应用私有目录（noBackupFilesDir/model-keys.json），不参与系统备份，" +
                "不写日志，不进库文件与同步请求体。PC 对应 localStorage 的 mindflow.model.keys.v1。",
            color = colors.faint,
            style = MindFlowTheme.typography.caption.copy(lineHeight = 17.sp),
        )

        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MindFlowGhostButton(
                text = if (testing) "测试中…" else "测试连接",
                enabled = !testing,
                onClick = {
                    testing = true
                    testResult = null
                    scope.launch {
                        testResult = try {
                            val text = ModelClient.testConnection(modelSettings)
                            true to text
                        } catch (error: ModelError) {
                            false to (error.message ?: "测试失败")
                        } catch (error: Exception) {
                            false to "测试失败：${error.message ?: error::class.simpleName ?: "未知错误"}"
                        }
                        testing = false
                    }
                },
            )
            testResult?.let { (ok, text) ->
                Text(
                    text = text,
                    color = if (ok) colors.success else colors.danger,
                    style = MindFlowTheme.typography.caption.copy(lineHeight = 17.sp),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SettingsTextField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    masked: Boolean = false,
) {
    val colors = MindFlowTheme.colors
    val shape = RoundedCornerShape(MindFlowTheme.radii.md)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MindFlowTheme.typography.control.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.accentDeep),
        visualTransformation = if (masked) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (masked) KeyboardType.Password else KeyboardType.Text,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface2)
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        decorationBox = { innerTextField ->
            Box {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.faint,
                        style = MindFlowTheme.typography.control,
                    )
                }
                innerTextField()
            }
        },
    )
}

/**
 * 设置分组面板。对应 IMPROVEMENTS.md §2.8 / §3.9：
 * 全宽 `surface` 面板 + `radii.xl` 圆角、无描边，标题 `titleMd`、说明 `bodyLg`，
 * 行内容由调用方用 [SettingsValueRow] / `SettingsTextField` 组织。
 */
@Composable
private fun SettingsCard(
    title: String,
    description: String,
    content: @Composable () -> Unit,
) {
    val colors = MindFlowTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MindFlowTheme.radii.xl))
            .background(colors.surface)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = title,
            color = colors.ink,
            style = MindFlowTheme.typography.titleMd,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = description,
            color = colors.muted,
            style = MindFlowTheme.typography.bodyLg.copy(fontSize = 12.sp, lineHeight = 18.sp),
        )
        Spacer(Modifier.height(14.dp))
        content()
    }
}

/** 分组内的小节标签：`caption` + 字距，对应 ima 的分组标题。 */
@Composable
private fun SettingsLabel(text: String) {
    Text(
        text = text,
        color = MindFlowTheme.colors.muted,
        style = MindFlowTheme.typography.caption.copy(letterSpacing = 0.6.sp),
        modifier = Modifier.padding(bottom = 7.dp),
    )
}

/** 分组行：52dp 高、15sp 标题、右侧 value + chevron，行间 1dp `rowDivider`。 */
@Composable
private fun SettingsValueRow(label: String, value: String) {
    val colors = MindFlowTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MindFlowTheme.sizes.rowSm)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = colors.ink,
            style = MindFlowTheme.typography.bodyLg,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = colors.muted,
            style = MindFlowTheme.typography.control,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        BrandIcon(
            resId = BrandIcons.Chevron,
            contentDescription = null,
            tint = colors.faint,
            size = 16.dp,
        )
    }
}

@Composable
private fun SettingsDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MindFlowTheme.colors.divider),
    )
}

/**
 * 服务器同步卡片。与 PC 端设置页「服务器同步」同一套语义：
 * 连接码 → 测试连接 → 自动同步 / 立即同步 → 同步状态。
 *
 * 令牌优先使用账户会话（登录后按用户隔离），没有会话时才用这里填的访问令牌。
 */
@Composable
private fun SyncSettingsCard(
    viewModel: MindFlowViewModel,
    authSession: AuthSession?,
    accountServer: String,
) {
    val colors = MindFlowTheme.colors
    val scope = rememberCoroutineScope()
    val settings: SyncSettings = viewModel.syncSettings
    val status: SyncStatus = viewModel.syncStatus
    var code by remember { mutableStateOf("") }
    var codeMessage by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var syncing by remember { mutableStateOf(false) }
    var syncResult by remember { mutableStateOf<String?>(null) }

    SettingsCard(
        title = "服务器同步",
        description = "页面与知识库自动双向同步；地址与令牌只保存在本机，登录后使用账户令牌。",
    ) {
        SettingsLabel("连接码（推荐）")
        SettingsTextField(
            value = code,
            placeholder = "粘贴部署完成后输出的 MFSYNC:...",
            onValueChange = { code = it },
        )
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MindFlowGhostButton(
                text = "解析连接码",
                enabled = code.isNotBlank(),
                onClick = {
                    val parsed = SyncCode.parse(code)
                    if (parsed == null) {
                        codeMessage = "连接码格式不正确，请确认整行复制"
                    } else {
                        viewModel.updateSyncSettings(
                            settings.copy(baseUrl = parsed.baseUrl, token = parsed.token),
                        )
                        codeMessage = "已填入服务器地址与令牌，建议先点「测试连接」"
                    }
                },
            )
            codeMessage?.let { message ->
                Text(
                    text = message,
                    color = colors.muted,
                    style = MindFlowTheme.typography.caption.copy(lineHeight = 17.sp),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        SettingsLabel("同步服务器")
        SettingsTextField(
            value = settings.baseUrl,
            placeholder = accountServer.ifBlank { "http://服务器IP 或 /sync-api" },
            onValueChange = { viewModel.updateSyncSettings(settings.copy(baseUrl = it)) },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            // Android 没有同源 /sync-api：相对地址时回退到账户服务器
            text = "实际使用：${viewModel.syncServer.ifBlank { "未配置" }}",
            color = colors.faint,
            style = MindFlowTheme.typography.micro,
        )

        Spacer(Modifier.height(10.dp))
        SettingsLabel("访问令牌（可选）")
        SettingsTextField(
            value = settings.token,
            placeholder = "服务端启用 SYNC_TOKEN 时填写；账户登录后可不填",
            onValueChange = { viewModel.updateSyncSettings(settings.copy(token = it)) },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (authSession != null) {
                "已登录 ${authSession.user.username}：同步使用账户令牌，数据按用户隔离。"
            } else {
                "未登录：只能使用上面的访问令牌；登录后同步与文件上传按账户隔离。"
            },
            color = colors.faint,
            style = MindFlowTheme.typography.caption.copy(lineHeight = 17.sp),
        )

        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "自动同步",
                color = colors.ink2,
                style = MindFlowTheme.typography.control,
            )
            Spacer(Modifier.weight(1f))
            Switch(
                checked = settings.auto,
                onCheckedChange = { viewModel.setAutoSync(it) },
            )
        }
        Text(
            text = "开启后编辑停止约 6 秒自动合并上传，启动应用时也会自动拉取一次。",
            color = colors.faint,
            style = MindFlowTheme.typography.micro.copy(lineHeight = 15.sp),
        )

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsLabel("同步状态")
            Spacer(Modifier.weight(1f))
            Text(
                text = status.lastRevision?.let { "r$it" }.orEmpty(),
                color = colors.faint,
                style = MindFlowTheme.typography.micro,
            )
        }
        Text(
            text = syncStatusText(status, syncResult),
            color = if (status.lastError != null) colors.danger else colors.ink2,
            style = MindFlowTheme.typography.caption.copy(lineHeight = 18.sp),
        )

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MindFlowGhostButton(
                text = if (testing) "测试中…" else "测试连接",
                enabled = !testing && !syncing,
                onClick = {
                    testing = true
                    testResult = null
                    scope.launch {
                        testResult = viewModel.testSyncConnection()
                        testing = false
                    }
                },
                modifier = Modifier.weight(1f),
            )
            MindFlowPrimaryButton(
                text = if (syncing) "同步中…" else "立即同步",
                enabled = !testing && !syncing && viewModel.syncConfigured,
                onClick = {
                    syncing = true
                    syncResult = null
                    scope.launch {
                        syncResult = viewModel.runSyncNow()
                        syncing = false
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
        testResult?.let { (ok, message) ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                color = if (ok) colors.success else colors.danger,
                style = MindFlowTheme.typography.caption.copy(lineHeight = 17.sp),
            )
        }
    }
}

/** 同步状态文案：运行中 / 出错 / 上次结果 / 尚未同步。 */
private fun syncStatusText(status: SyncStatus, override: String?): String {
    if (override != null) return override
    if (status.running) return "正在同步…"
    status.lastError?.let { return it }
    val at = status.lastSyncAt?.let {
        SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.CHINA).format(Date(it))
    }
    val message = status.lastMessage ?: "尚未同步"
    return if (at != null) "$at · $message" else message
}
