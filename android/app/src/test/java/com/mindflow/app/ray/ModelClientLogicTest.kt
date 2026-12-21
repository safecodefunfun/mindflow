package com.mindflow.app.ray

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 模型客户端的纯逻辑分支：地址归一、错误体提取、状态码分类、空内容说明。
 * 这些分支与 PC `model-client.ts` 一一对应，网络与 SSE 读取部分需要真机联调。
 */
class ModelClientLogicTest {

    private val settings = ModelSettings(
        providerId = "deepseek",
        baseUrl = "https://api.deepseek.com/v1",
        model = "deepseek-chat",
        apiKey = "sk-test",
    )

    @Test
    fun endpointNormalizesBaseAndFullUrl() {
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            endpointOf("https://api.deepseek.com/v1"),
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            endpointOf("https://api.deepseek.com/v1/"),
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            endpointOf("https://api.deepseek.com/v1/chat/completions"),
        )
        // 已是完整地址时原样返回（与 PC 一致，不改写大小写）
        assertEquals(
            "https://EXAMPLE.com/v1/CHAT/COMPLETIONS",
            endpointOf("https://EXAMPLE.com/v1/CHAT/COMPLETIONS"),
        )
        assertEquals("", endpointOf("   "))
    }

    @Test
    fun errorDetailReadsMessageField() {
        assertEquals(
            "Insufficient Balance",
            errorDetailOf("""{"error":{"message":"Insufficient Balance","type":"auth"}}"""),
        )
        assertEquals("模型不存在", errorDetailOf("""{"message":"模型不存在"}"""))
        assertEquals("无响应内容", errorDetailOf("   "))
        assertTrue(errorDetailOf("<html>bad gateway</html>").startsWith("<html>"))
        // 非 JSON 或超长文本截断到 200 字
        assertEquals(200, errorDetailOf("x".repeat(500)).length)
    }

    @Test
    fun httpErrorsMapToPcKinds() {
        val auth = classifyHttpError(401, "invalid api key", settings)
        assertEquals(ModelErrorKind.Auth, auth.kind)
        assertEquals(401, auth.status)
        assertTrue(auth.message.orEmpty().contains("鉴权失败"))
        assertEquals(ModelErrorKind.Auth, classifyHttpError(403, "forbidden", settings).kind)

        assertEquals(ModelErrorKind.Rate, classifyHttpError(402, "余额不足", settings).kind)
        assertEquals(ModelErrorKind.Rate, classifyHttpError(429, "too many", settings).kind)

        val missingModel = classifyHttpError(404, "model not found", settings)
        assertEquals(ModelErrorKind.Model, missingModel.kind)
        assertTrue(missingModel.message.orEmpty().contains("deepseek-chat"))

        val missingPath = classifyHttpError(404, "404 page not found", settings)
        assertEquals(ModelErrorKind.Http, missingPath.kind)
        assertTrue(missingPath.message.orEmpty().contains("/chat/completions"))

        assertEquals(
            ModelErrorKind.Model,
            classifyHttpError(400, "unsupported model: deepseek-chat", settings).kind,
        )
        assertEquals(ModelErrorKind.Http, classifyHttpError(400, "bad request", settings).kind)
        assertEquals(ModelErrorKind.Http, classifyHttpError(500, "upstream error", settings).kind)
        assertEquals(ModelErrorKind.Http, classifyHttpError(418, "teapot", settings).kind)
    }

    @Test
    fun modelIssueDetection() {
        assertTrue(looksLikeModelIssue("模型不存在"))
        assertTrue(looksLikeModelIssue("该模型未开通"))
        assertTrue(looksLikeModelIssue("无可用渠道"))
        assertTrue(looksLikeModelIssue("The model `gpt-x` does not exist"))
        assertTrue(looksLikeModelIssue("invalid_model"))
        assertFalse(looksLikeModelIssue("rate limit exceeded"))
        assertFalse(looksLikeModelIssue("page not found"))
    }

    @Test
    fun emptyFinishMessages() {
        assertTrue(describeEmptyFinish("length").contains("长度限制"))
        assertTrue(describeEmptyFinish("content_filter").contains("内容过滤"))
        assertTrue(describeEmptyFinish("").contains("空内容"))
    }

    @Test
    fun providerPresetsMatchPcDirectUrls() {
        val deepseek = ModelProviders.byId("deepseek")
        assertEquals("https://api.deepseek.com/v1", deepseek.baseUrl)
        assertEquals("deepseek-chat", deepseek.defaultModel)
        assertEquals("zhipu", ModelProviders.fromBaseUrl("https://open.bigmodel.cn/api/paas/v4/")?.id)
        assertNull(ModelProviders.fromBaseUrl(""))
        // 未知服务商回退到自定义，避免读到空预设
        assertEquals(ModelProviders.CUSTOM_ID, ModelProviders.byId("nope").id)
    }
}
