package com.gateway.llm.api

import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

@SpringBootTest
@AutoConfigureMockMvc
class ChatCompletionIntegrationTest {
    @Autowired lateinit var mvc: MockMvc

    @Autowired lateinit var mapper: ObjectMapper

    @BeforeEach
    fun reset() {
        reply.set(Reply(200, SUCCESS_RESPONSE))
        observed.set(null)
    }

    @Test
    fun `完整链路转换模型名称请求字段与响应字段`() {
        mvc
            .perform(
                post("/v1/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization", "Bearer caller-only-key")
                    .content(
                        """{"model":"my-chat","messages":[{"role":"user","content":"你好"}],"temperature":0.5,"max_tokens":32}""",
                    ),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.model").value("my-chat"))
            .andExpect(jsonPath("$.object").value("chat.completion"))
            .andExpect(jsonPath("$.choices[0].message.content").value("你好，Kotlin！"))
            .andExpect(jsonPath("$.choices[0].finish_reason").value("stop"))
            .andExpect(jsonPath("$.usage.prompt_tokens").value(8))

        val upstream = requireNotNull(observed.get())
        val body = mapper.readTree(upstream.body)
        assertThat(upstream.path).isEqualTo("/v1/chat/completions")
        assertThat(upstream.authorization).isEqualTo("Bearer test-only-key")
        assertThat(body["model"].asString()).isEqualTo("real-model")
        assertThat(body["messages"][0]["content"].asString()).isEqualTo("你好")
        assertThat(body["max_tokens"].asInt()).isEqualTo(32)
        assertThat(body.has("maxTokens")).isFalse()
        assertThat(body["stream"].asBoolean()).isFalse()
    }

    @Test
    fun `可选参数缺省时不向上游发送 null`() {
        invoke().andExpect(status().isOk)
        val body = mapper.readTree(requireNotNull(observed.get()).body)
        assertThat(body.has("temperature")).isFalse()
        assertThat(body.has("max_tokens")).isFalse()
    }

    @Test
    fun `上游没有用量时保留未知而不伪造零`() {
        reply.set(
            Reply(
                200,
                SUCCESS_RESPONSE.replace(
                    """, "usage":{"prompt_tokens":8,"completion_tokens":4,"total_tokens":12}""",
                    "",
                ),
            ),
        )
        val result = invoke().andExpect(status().isOk).andReturn()
        assertThat(mapper.readTree(result.response.contentAsString)["usage"].isNull).isTrue()
    }

    @ParameterizedTest
    @CsvSource("401,502", "429,429", "500,502")
    fun `上游错误映射为网关错误且不泄漏响应体`(
        upstreamStatus: Int,
        gatewayStatus: Int,
    ) {
        reply.set(Reply(upstreamStatus, """{"error":{"message":"private provider details"}}"""))
        val result =
            invoke()
                .andExpect(status().`is`(gatewayStatus))
                .andExpect(jsonPath("$.error.type").value("upstream_error"))
                .andReturn()
        assertThat(result.response.contentAsString).doesNotContain("private provider details", "test-only-key")
    }

    @ParameterizedTest
    @CsvSource("not-json", "{}", "'null'")
    fun `上游二百但响应无效时返回五零二`(body: String) {
        reply.set(Reply(200, body))
        invoke()
            .andExpect(status().isBadGateway)
            .andExpect(jsonPath("$.error.code").value("upstream_invalid_response"))
    }

    @Test
    fun `上游缺少创建时间或选择项为空时返回五零二`() {
        for (body in listOf(
            SUCCESS_RESPONSE.replace(""""created":1700000000,""", ""),
            """{"id":"chatcmpl-test","created":1700000000,"model":"real-model","choices":[null]}""",
        )) {
            reply.set(Reply(200, body))
            invoke()
                .andExpect(status().isBadGateway)
                .andExpect(jsonPath("$.error.code").value("upstream_invalid_response"))
        }
    }

    @Test
    fun `未知模型不调用上游`() {
        invoke(VALID_REQUEST.replace("my-chat", "unknown"))
            .andExpect(status().isBadRequest)
        assertThat(observed.get()).isNull()
    }

    @Test
    fun `流式请求明确拒绝且不调用上游`() {
        invoke(VALID_REQUEST.dropLast(1) + """, "stream":true}""")
            .andExpect(status().isBadRequest)
        assertThat(observed.get()).isNull()
    }

    @Test
    fun `空消息列表与不支持字段返回四百`() {
        invoke("""{"model":"my-chat","messages":[]}""")
            .andExpect(status().isBadRequest)
        invoke(VALID_REQUEST.dropLast(1) + """, "tools":[]}""")
            .andExpect(status().isBadRequest)
        assertThat(observed.get()).isNull()
    }

    @ParameterizedTest
    @CsvSource(
        """'[null]'""",
        """'[{"role":"tool","content":"text"}]'""",
        """'[{"role":"user","content":123}]'""",
        """'[{"role":"user","content":[{"type":"text","text":"hi"}]}]'""",
    )
    fun `非文本消息和不支持的角色返回四百`(messages: String) {
        invoke("""{"model":"my-chat","messages":$messages}""").andExpect(status().isBadRequest)
        assertThat(observed.get()).isNull()
    }

    @Test
    fun `上游迟迟不返回时触发请求超时`() {
        reply.set(Reply(200, SUCCESS_RESPONSE, delayMillis = 2000))
        invoke()
            .andExpect(status().isGatewayTimeout)
            .andExpect(jsonPath("$.error.code").value("upstream_timeout"))
    }

    private fun invoke(body: String = VALID_REQUEST) =
        mvc.perform(
            post("/v1/chat/completions").contentType(MediaType.APPLICATION_JSON).content(body),
        )

    companion object {
        private const val VALID_REQUEST = """{"model":"my-chat","messages":[{"role":"user","content":"你好"}]}"""

        // 含额外字段，验证上游 DTO 能容忍供应商扩展字段。
        private const val SUCCESS_RESPONSE =
            """{"id":"chatcmpl-test","created":1700000000,"model":"real-model","system_fingerprint":"extra",""" +
                """ "choices":[{"index":0,"message":{"role":"assistant","content":"你好，Kotlin！"},"finish_reason":"stop"}],""" +
                """ "usage":{"prompt_tokens":8,"completion_tokens":4,"total_tokens":12}}"""

        private data class Reply(
            val status: Int,
            val body: String,
            val delayMillis: Long = 0,
        )

        private data class Observed(
            val path: String,
            val authorization: String?,
            val body: String,
        )

        private val reply = AtomicReference(Reply(200, SUCCESS_RESPONSE))
        private val observed = AtomicReference<Observed?>()
        private val executor = Executors.newCachedThreadPool()
        private val server =
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                this.executor = Companion.executor
                createContext("/") { exchange ->
                    val selected = reply.get()
                    observed.set(
                        Observed(
                            exchange.requestURI.path,
                            exchange.requestHeaders.getFirst("Authorization"),
                            exchange.requestBody.readAllBytes().toString(Charsets.UTF_8),
                        ),
                    )
                    try {
                        if (selected.delayMillis > 0) Thread.sleep(selected.delayMillis)
                        val bytes = selected.body.toByteArray(Charsets.UTF_8)
                        exchange.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
                        exchange.sendResponseHeaders(selected.status, bytes.size.toLong())
                        exchange.responseBody.use { it.write(bytes) }
                    } catch (_: IOException) {
                        // 超时测试中，调用端可能已经断开。
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                    } finally {
                        exchange.close()
                    }
                }
                start()
            }

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("gateway.deployment.base-url") { "http://127.0.0.1:${server.address.port}/v1/" }
            registry.add("gateway.deployment.api-key") { "test-only-key" }
            registry.add("gateway.deployment.upstream-model") { "real-model" }
            registry.add("gateway.request-timeout") { "1s" }
        }

        @JvmStatic
        @AfterAll
        fun stopServer() {
            server.stop(0)
            executor.shutdownNow()
        }
    }
}
