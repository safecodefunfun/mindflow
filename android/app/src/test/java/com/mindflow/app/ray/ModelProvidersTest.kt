package com.mindflow.app.ray

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 服务商预设与限流文案测试。
 *
 * 对应 PC `src/lib/model-providers.ts` 的 `PROVIDER_PRESETS`：Android 之前漏了
 * `teleai`，这里锁死「预设集合与 PC 一致」以及「429 文案带限流规则」。
 */
class ModelProvidersTest {

    @Test
    fun `provider ids match PC preset order`() {
        assertEquals(
            listOf("deepseek", "zhipu", "moonshot", "dashscope", "openai", "teleai", "custom"),
            ModelProviders.all.map { it.id },
        )
    }

    @Test
    fun `teleai preset matches PC`() {
        val teleai = ModelProviders.byId("teleai")
        assertEquals("TeleAI", teleai.label)
        assertEquals("TeleAI", teleai.vendor)
        assertEquals("https://api-maas.teleai.com.cn/v1", teleai.baseUrl)
        assertEquals("Xing4.1-Preview", teleai.defaultModel)
        assertEquals(listOf("Xing4.1-Preview"), teleai.models)
        assertEquals("100 RPM / 2,000,000 TPM", teleai.rateLimit)
    }

    @Test
    fun `endpointOf builds chat completions url`() {
        assertEquals(
            "https://api-maas.teleai.com.cn/v1/chat/completions",
            endpointOf("https://api-maas.teleai.com.cn/v1"),
        )
        assertEquals(
            "https://api-maas.teleai.com.cn/v1/chat/completions",
            endpointOf("https://api-maas.teleai.com.cn/v1/"),
        )
        // 已经是完整地址时不重复拼接
        assertEquals(
            "https://api-maas.teleai.com.cn/v1/chat/completions",
            endpointOf("https://api-maas.teleai.com.cn/v1/chat/completions"),
        )
    }

    @Test
    fun `429 message includes provider rate limit`() {
        val settings = ModelSettings(
            providerId = "teleai",
            baseUrl = "https://api-maas.teleai.com.cn/v1",
            model = "Xing4.1-Preview",
            apiKey = "k",
        )
        val error = classifyHttpError(429, "Too Many Requests", settings)
        assertEquals(ModelErrorKind.Rate, error.kind)
        val message = error.message.orEmpty()
        assertTrue(message.contains("429"))
        assertTrue(message.contains("100 RPM / 2,000,000 TPM"))
        assertTrue(message.contains("Too Many Requests"))
    }

    @Test
    fun `429 message still works for providers without rate limit`() {
        val settings = ModelSettings(
            providerId = "deepseek",
            baseUrl = "https://api.deepseek.com/v1",
            model = "deepseek-chat",
            apiKey = "k",
        )
        val error = classifyHttpError(429, "rate limited", settings)
        assertEquals(ModelErrorKind.Rate, error.kind)
        assertNotNull(error.message)
        assertTrue(error.message.orEmpty().contains("rate limited"))
    }
}
