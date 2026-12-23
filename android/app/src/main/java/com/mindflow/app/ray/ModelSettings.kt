package com.mindflow.app.ray

/**
 * 模型配置。与 PC 端 `src/lib/model-providers.ts` / `model-client.ts` 对齐：
 *
 * - 服务商 id、展示名、默认模型、常用模型、key 提示都取自 PC 的预设表；
 * - 但 PC 内置服务商走 Vite 同源代理（`/model-proxy/...`），Android 没有这个代理，
 *   所以这里用 PC 预设里的 `directBaseUrl`（服务商官方 OpenAI 兼容地址）；
 * - 自定义服务商与 PC 一样允许填写 Base URL（…/v1）或完整地址（…/chat/completions）。
 */
data class ModelProvider(
    val id: String,
    val label: String,
    val vendor: String,
    val baseUrl: String,
    val defaultModel: String,
    val models: List<String>,
    val keyHint: String,
    val tip: String? = null,
    /**
     * 服务商公布的限流规则，仅用于界面提示与 429 文案，不参与请求逻辑。
     * 例如 TeleAI 的 Xing4.1-Preview 是「100 RPM / 2,000,000 TPM」。
     */
    val rateLimit: String? = null,
)

object ModelProviders {
    const val CUSTOM_ID = "custom"

    val all: List<ModelProvider> = listOf(
        ModelProvider(
            id = "deepseek",
            label = "DeepSeek",
            vendor = "DeepSeek",
            baseUrl = "https://api.deepseek.com/v1",
            defaultModel = "deepseek-chat",
            models = listOf("deepseek-chat", "deepseek-reasoner"),
            keyHint = "sk-…（DeepSeek 控制台创建）",
        ),
        ModelProvider(
            id = "zhipu",
            label = "智谱 GLM",
            vendor = "智谱",
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            defaultModel = "glm-4.6",
            models = listOf("glm-4.6", "glm-4.5", "glm-4.5-air", "glm-4.5-flash"),
            keyHint = "形如 xxxxxxxx.xxxxxxxx 的 API Key",
            tip = "智谱的接口路径是 /api/paas/v4，不是 /v1。",
        ),
        ModelProvider(
            id = "moonshot",
            label = "月之暗面 Kimi",
            vendor = "Kimi",
            baseUrl = "https://api.moonshot.cn/v1",
            defaultModel = "kimi-k2-thinking",
            models = listOf("kimi-k2-thinking", "kimi-k2-turbo-preview", "kimi-latest"),
            keyHint = "sk-…（Moonshot 控制台创建）",
        ),
        ModelProvider(
            id = "dashscope",
            label = "阿里云百炼",
            vendor = "通义千问",
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            defaultModel = "qwen3-max",
            models = listOf("qwen3-max", "qwen-plus", "qwen-long"),
            keyHint = "sk-…（百炼控制台创建）",
            tip = "百炼的 OpenAI 兼容路径是 /compatible-mode/v1。",
        ),
        ModelProvider(
            id = "openai",
            label = "OpenAI",
            vendor = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-5",
            models = listOf("gpt-5", "gpt-5-mini", "gpt-4.1", "o3"),
            keyHint = "sk-…（OpenAI Platform 创建）",
        ),
        ModelProvider(
            id = "teleai",
            label = "TeleAI",
            vendor = "TeleAI",
            baseUrl = "https://api-maas.teleai.com.cn/v1",
            defaultModel = "Xing4.1-Preview",
            models = listOf("Xing4.1-Preview"),
            keyHint = "TeleAI 平台创建的 API key",
            rateLimit = "100 RPM / 2,000,000 TPM",
            tip = "Xing4.1-Preview 的限流是 100 RPM（每分钟请求数）与 2,000,000 TPM（每分钟 token 数）。" +
                "连续提问过快会返回 429，请稍后再试。",
        ),
        ModelProvider(
            id = CUSTOM_ID,
            label = "自定义",
            vendor = "自定义",
            baseUrl = "",
            defaultModel = "",
            models = emptyList(),
            keyHint = "sk-…（按你的服务商填写）",
            tip = "填写任意 OpenAI 兼容地址：可以是 Base URL（…/v1）或完整地址（…/chat/completions）。" +
                "Android 没有 PC 的同源代理，地址必须是 HTTPS 直连地址。",
        ),
    )

    val default: ModelProvider = all.first()

    fun byId(id: String): ModelProvider = all.firstOrNull { it.id == id } ?: all.last()

    /** 与 PC `providerFromBaseUrl` 同义：按地址反推预设，用于切换服务商时回填。 */
    fun fromBaseUrl(raw: String): ModelProvider? {
        val value = raw.trim().trimEnd('/')
        if (value.isEmpty()) return null
        return all.firstOrNull { it.id != CUSTOM_ID && it.baseUrl.trimEnd('/') == value }
    }
}

data class ModelSettings(
    val providerId: String = ModelProviders.default.id,
    val baseUrl: String = ModelProviders.default.baseUrl,
    val model: String = ModelProviders.default.defaultModel,
    val apiKey: String = "",
) {
    val provider: ModelProvider get() = ModelProviders.byId(providerId)

    /** 与 PC `hasModelSettings` 一致：地址、模型名、key 三者齐全才算可用。 */
    fun isConfigured(): Boolean =
        baseUrl.isNotBlank() && model.isNotBlank() && apiKey.isNotBlank()

    /** 与 PC `describeModel` 一致的紧凑描述：「DeepSeek · deepseek-chat」。 */
    fun describe(): String =
        "${provider.vendor} · ${model.trim().ifEmpty { "未选择模型" }}"

}

enum class ModelErrorKind {
    Config,
    Auth,
    Rate,
    Model,
    Timeout,
    Http,
    Network,
    Abort,
    Empty,
}

/** 与 PC `ModelError` 对应；`kind` 决定界面文案分支。 */
class ModelError(
    val kind: ModelErrorKind,
    message: String,
    val status: Int? = null,
) : Exception(message)

/** 允许填写 base（…/v1）或完整接口地址（…/chat/completions），与 PC `endpointOf` 一致。 */
fun endpointOf(baseUrl: String): String {
    val value = baseUrl.trim().trimEnd('/')
    if (value.isEmpty()) return ""
    if (Regex("/chat/completions$", RegexOption.IGNORE_CASE).containsMatchIn(value)) return value
    return "$value/chat/completions"
}

private val MESSAGE_FIELD =
    Regex("\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"", RegexOption.IGNORE_CASE)

/**
 * 从错误响应体里取可读信息。PC 用 `JSON.parse` 后读 `error.message` / `message`；
 * Android 这里用正则取第一个 `message` 字段，避免为非 2xx 响应引入额外解析依赖，
 * 同时保证单元测试不依赖 Android 的 `org.json` 桩实现。
 */
fun errorDetailOf(body: String): String {
    val text = body.trim()
    if (text.isEmpty()) return "无响应内容"
    val match = MESSAGE_FIELD.find(text) ?: return text.take(200)
    val raw = match.groupValues[1]
    return unescapeJson(raw).take(200).ifBlank { "无响应内容" }
}

private fun unescapeJson(value: String): String = value
    .replace("\\n", "\n")
    .replace("\\r", "")
    .replace("\\t", " ")
    .replace("\\\"", "\"")
    .replace("\\\\", "\\")

/** 与 PC `looksLikeModelIssue` 一致：服务商在说「模型不存在 / 不支持」。 */
fun looksLikeModelIssue(detail: String): Boolean {
    if (Regex("模型").containsMatchIn(detail) &&
        Regex("(不存在|未开通|不支持|无可用)").containsMatchIn(detail)
    ) {
        return true
    }
    if (Regex("无可用渠道").containsMatchIn(detail)) return true
    if (!Regex("model", RegexOption.IGNORE_CASE).containsMatchIn(detail)) return false
    return Regex(
        "(not[\\s_-]*(found|exist|supported|available)" +
            "|does[\\s_-]*not[\\s_-]*exist" +
            "|invalid[\\s_-]*model" +
            "|unsupported[\\s_-]*model" +
            "|no[\\s_-]*such[\\s_-]*model" +
            "|unknown[\\s_-]*model)",
        RegexOption.IGNORE_CASE,
    ).containsMatchIn(detail)
}

/** 与 PC `httpError` 一致的状态码分类；`detail` 已由 [errorDetailOf] 提取。 */
fun classifyHttpError(status: Int, detail: String, settings: ModelSettings): ModelError {
    val model = settings.model.trim().ifEmpty { "（未填写模型）" }
    val note = "服务商：${settings.provider.label}，模型：$model"
    return when {
        status == 401 || status == 403 -> ModelError(
            ModelErrorKind.Auth,
            "鉴权失败（$status）：key 无效、已过期，或没有该模型的权限。$note。$detail",
            status,
        )

        status == 402 -> ModelError(
            ModelErrorKind.Rate,
            "账户额度或余额不足（402）：$detail",
            status,
        )

        status == 429 -> ModelError(
            ModelErrorKind.Rate,
            "请求被限流（429）：调用过于频繁或额度不足，请稍后重试。" +
                (settings.provider.rateLimit?.let { "该服务商限流规则：$it。" } ?: "") +
                detail,
            status,
        )

        status == 404 && looksLikeModelIssue(detail) -> ModelError(
            ModelErrorKind.Model,
            "模型不存在（404）：${settings.provider.label} 没有模型「$model」，请确认模型名或开通权限。$detail",
            status,
        )

        status == 404 -> ModelError(
            ModelErrorKind.Http,
            "接口地址不存在（404）：请检查地址是否包含正确的版本路径。当前地址：${endpointOf(settings.baseUrl)}",
            status,
        )

        status == 400 && looksLikeModelIssue(detail) -> ModelError(
            ModelErrorKind.Model,
            "模型不可用（400）：${settings.provider.label} 拒绝了模型「$model」。$detail",
            status,
        )

        status >= 500 -> ModelError(
            ModelErrorKind.Http,
            "服务商返回 $status（服务端异常或网络不可达），请稍后重试。$detail",
            status,
        )

        else -> ModelError(ModelErrorKind.Http, "接口返回 $status：$detail", status)
    }
}

/** 与 PC `describeEmptyFinish` 一致的空内容说明。 */
fun describeEmptyFinish(finishReason: String): String = when (finishReason) {
    "length" -> "模型输出被长度限制截断，没有返回内容，请缩短资料或换用上下文更长的模型"
    "content_filter" -> "模型输出被内容过滤拦截，没有返回内容"
    else -> "模型返回了空内容，请检查模型名、账户额度或该服务商是否支持流式输出"
}
