# Kotlin 模型网关：第一阶段

这是学习用的第一阶段实现：单个部署、纯文本、非流式 Chat Completions。
所有生产代码都在 `src/main/kotlin/cn/solara/gateway/`，包名与前面讨论保持一致。
构建固定使用 Java 21、Kotlin 2.2.21、Spring Boot 3.5.7、Gradle 8.14.3，版本用于复现本例，不代表最新版本。

## 1. 启动

需要安装 JDK 21。IDEA 的 Project SDK 与 Gradle JVM 都选择 21。
项目包含 Gradle Wrapper，无需另外安装 Gradle。首次执行需要下载 Gradle 和 Maven 依赖。

macOS / Linux / Git Bash：

```bash
export LLM_API_KEY='替换为供应商密钥'
export LLM_BASE_URL='https://api.deepseek.com'
export LLM_MODEL='deepseek-chat'
./gradlew bootRun
```

Windows PowerShell：

```powershell
$env:LLM_API_KEY='替换为供应商密钥'
$env:LLM_BASE_URL='https://api.deepseek.com'
$env:LLM_MODEL='deepseek-chat'
.\gradlew.bat bootRun
```

也可以在 IDEA 的 GatewayApplicationKt 运行配置里设置这些环境变量，然后运行 main。
示例中的 API 地址、模型名需要与你实际使用的供应商和账户匹配。

`LLM_BASE_URL` 填 API 基础路径，不包含 `/chat/completions`。适配器只做末尾斜杠清理，再追加 `/chat/completions`，不自动补 `/v1`。
例如 OpenAI 的基础路径是 `https://api.openai.com/v1`；其他兼容服务按其文档设置。
上游密钥由服务端配置，第一阶段不读取调用者 Authorization 来替代它。
未设置密钥时启动配置校验失败。

默认监听 `127.0.0.1:8080`。此阶段尚未实现调用者鉴权；默认在本机学习、调试。

## 2. 调用

在项目根目录执行（Windows 将 curl 替换为 curl.exe）：

```bash
curl http://127.0.0.1:8080/v1/chat/completions \
  -H 'Content-Type: application/json' \
  --data-binary '@examples/chat-request.json'
```

PowerShell 单行：

```powershell
curl.exe http://127.0.0.1:8080/v1/chat/completions -H 'Content-Type: application/json' --data-binary '@examples/chat-request.json'
```

成功响应形状：

```json
{
  "id": "chatcmpl-example",
  "object": "chat.completion",
  "created": 1700000000,
  "model": "my-chat",
  "choices": [
    {
      "index": 0,
      "message": {"role": "assistant", "content": "Kotlin 是一种面向 JVM 等平台的编程语言。"},
      "finish_reason": "stop"
    }
  ],
  "usage": {"prompt_tokens": 10, "completion_tokens": 15, "total_tokens": 25}
}
```

id、created、回答、用量取自供应商实际响应。供应商未提供用量时返回 `usage: null`，不伪造 0。
对外响应 model 使用请求中的 `my-chat`；上游真实模型名由部署配置决定。

## 3. 先读哪些文件

建议按下面的顺序读代码：

1. `chat/model/*`：先认识内部请求、响应、消息和用量。
2. `routing/Deployment.kt`：认识对外模型名、上游模型名、地址、凭证。
3. `provider/ChatProvider.kt`：认识供应商适配接口。
4. `transport/*`：理解 HTTP 请求怎样真正发出去。
5. `provider/openai/dto/*` 与 `OpenAiChatMapper.kt`：理解协议转换。
6. `OpenAiCompatibleProvider.kt`：把转换与 HTTP 调用组合起来。
7. `chat/ChatService.kt`：理解业务调用入口。
8. `api/chat/*`：理解 Controller 与对外 DTO。
9. `config/*` 与启动类：理解 Spring 如何创建和连接对象。
10. `api/error/*`：理解异常如何转换为 HTTP 错误。

## 4. 启动时对象怎样组装

`GatewayApplication` 启动 Spring Boot，并启用 GatewayProperties 配置绑定。
`GatewayProperties` 从 application.yml 读取配置，将单个部署绑定成 Deployment。
`HttpClientConfiguration` 创建一个可复用的 JDK HttpClient；应用关闭时关闭它。
Spring 扫描到 JdkHttpTransport 和 OpenAiChatMapper，创建它们。
`ProviderConfiguration` 使用这两个对象创建一个 ChatProvider Bean，具体实现为 OpenAiCompatibleProvider。
Spring 再将 ChatProvider 与 GatewayProperties 注入 ChatService，将 ChatService 注入 ChatController。

这就是构造函数注入。例如 `class ChatService(private val provider: ChatProvider, ...)` 中，
你声明“我需要一个 ChatProvider”，Spring 根据容器中的 Bean，把 OpenAiCompatibleProvider 对象传进来。
这里不是每次请求都创建 HttpClient 或适配器，它们默认是复用的单例；每次调用的数据放在方法局部变量中。

ProviderConfiguration 上的 @Bean 与 OpenAiCompatibleProvider 上的 @Component 不要重复使用。本例只通过 @Bean 创建适配器。

## 5. 请求时对象怎样合作

以用户请求 `model=my-chat` 为例：

1. Spring 将 JSON 解析为 ChatCompletionRequest，@Valid 检查 model、messages 等字段。
2. ChatController 明确拒绝 stream=true，将对外 DTO 转成内部 ChatRequest。
3. ChatService 对照 Deployment.modelName 检查 my-chat 是否已配置，然后调用 ChatProvider。
4. 实际执行的是 OpenAiCompatibleProvider.complete。
5. OpenAiChatMapper.encode 把内部请求转换为 OpenAiChatRequest，把 model 替换为 Deployment.upstreamModel，然后序列化 JSON。
6. 适配器用 Deployment.baseUrl 拼接请求 URL，并设置服务端供应商凭证。
7. HttpTransport 接口的实际对象 JdkHttpTransport 使用 HttpClient 发起 POST，返回状态码、响应头和正文。
8. 适配器先检查状态码；非 2xx 抛 ProviderException，不当作成功响应解析。
9. OpenAiChatMapper.decode 把供应商 JSON 解析成 OpenAiChatResponse，再转成内部 ChatResponse。
10. ChatController 调用 ChatCompletionResponse.from，把内部响应转成对外协议，Spring 序列化后返回。

返回响应沿方法调用栈逐层返回。HttpTransport 不直接给客户端写数据，ChatProvider 也不操作 HttpServletResponse。

## 6. 为什么有三种请求和响应

| 类型 | 所属边界 | 谁使用 |
| --- | --- | --- |
| ChatCompletionRequest / Response | 网关对外 HTTP 协议 | Controller |
| ChatRequest / Response | 内部调用契约 | ChatService、ChatProvider |
| OpenAiChatRequest / Response | 上游供应商协议 | OpenAI 适配器、Mapper |

第一阶段三者看起来接近，但职责独立。下一阶段接 Anthropic，只需要写新的上游 DTO 与适配器，Controller 的请求协议仍可保持稳定。
这是教学用的边界设计；实际项目也可以按复杂度减少重复 DTO。

## 7. Kotlin 与 Spring 的几个关键语法

- `class ChatService(private val provider: ChatProvider, ...)`：主构造函数声明依赖，并保存为私有只读属性。Spring 从容器里找匹配对象传入。
- `data class`：适合保存数据，自动生成 equals/hashCode/copy 等；有凭证的 Deployment 额外覆盖 toString 以避免直接打印密钥。
- `: ChatProvider`：实现接口；`override fun complete` 实现接口方法。
- `map { ... }`：把列表中的每个元素转换成另一种对象。
- `?.let { ... }`：只有对象不为 null 时才转换，null 时保留 null。
- `@field:NotBlank`：把校验注解放到 JVM 字段上，让 Bean Validation 能找到它。
- `@param:JsonProperty`：告诉 Jackson 反序列化时，构造参数对应哪个 JSON 字段。
- `@get:JsonProperty`：告诉 Jackson 序列化时，getter 对应哪个 JSON 字段。
- `companion object`：这里用来放响应转换工厂，调用方式为 ChatCompletionResponse.from(...)。
- `require(...)`：条件不满足时抛 IllegalArgumentException。本例只在明确的输入检查和配置检查中使用。

## 8. 错误处理约定

| 场景 | 网关状态 |
| --- | --- |
| JSON 无效、参数校验失败、未知 model、stream=true、不支持的请求字段 | 400 |
| 上游 429 | 429 |
| 上游其他非 2xx，包括上游密钥无效的 401 | 502 |
| 无法连接上游、上游返回无效 JSON 或缺少必要字段 | 502 |
| 上游请求超时 | 504 |
| 执行线程被中断 | 503 |

这里将上游 401 映射为 502，是因为失败的是网关配置的供应商凭证，不是调用者登录网关的身份。
HTTP 状态映射是本例的策略，并非宣称与 LiteLLM 完全一致。
不将供应商原始错误正文直接返回用户，也不在日志中输出原始请求、密钥或响应。
本例只统一了业务输入与供应商异常；框架级 404、405、415 等仍使用 Spring 默认处理。

## 9. 范围与后续阶段

支持的请求字段只有 model、messages、stream=false、temperature、max_tokens。
messages 只支持 system/user/assistant 与字符串 content。
只保证此处声明的 Chat Completions 字段子集，不代表完整 OpenAI 兼容实现。
未知请求字段直接返回 400，避免把未实现的能力静默忽略。
供应商响应中的额外字段会忽略；当前保留文本、拒绝说明、结束原因与基础 Token 用量。
特定模型可能不支持 temperature 或 max_tokens；请省略或按其协议在后续适配器中扩展。

本阶段使用阻塞式 Spring MVC + JDK HttpClient.send，没有引入协程、WebFlux 或虚拟线程。
普通 JSON 响应整体读入内存，适用于小规模学习验证；大响应与生产级限制留到后续阶段处理。
下一阶段应增加 SSE 流式支持，再接入第二种不同协议的供应商，以验证适配边界。
数据库、Redis、RabbitMQ、重试、降级、任务调度均不属于本阶段。

## 10. 测试与构建

```bash
./gradlew test
./gradlew bootJar
java -jar build/libs/litellm-kotlin-stage1-0.1.0.jar
```

测试自动启动本地 JDK HttpServer 模拟供应商，使用虚拟凭证，不调用真实供应商、不产生模型费用。
测试验证请求与响应字段转换、基础路径保留、模型别名、未知字段、错误状态、无效响应和超时。

## 参考资料

- Spring Boot Kotlin 支持：https://docs.spring.io/spring-boot/3.5/reference/features/kotlin.html
- JDK 21 HttpRequest.Builder：https://docs.oracle.com/en/java/javase/21/docs/api/java.net.http/java/net/http/HttpRequest.Builder.html
- OpenAI Chat API：https://developers.openai.com/api/reference/resources/chat
- LiteLLM 架构：https://github.com/BerriAI/litellm/blob/main/ARCHITECTURE.md

## 本次验证结果

- 25 个生产 Kotlin 源文件编译通过。
- `test` 与 `bootJar` 成功。
- 12 项本地模拟供应商集成测试全部通过，失败 0，错误 0。
- 未使用真实供应商凭证，尚未进行真实供应商联调。

# 逐文件完整源码

以下内容直接从项目文件生成，包含 package、import 和全部实现。

## 1. `settings.gradle.kts`

```kotlin
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "litellm-kotlin-stage1"
```

## 2. `build.gradle.kts`

```kotlin
plugins {
    kotlin("jvm") version "2.2.21"
    kotlin("plugin.spring") version "2.2.21"
    id("org.springframework.boot") version "3.5.7"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "cn.solara"
version = "0.1.0"

repositories { mavenCentral() }

kotlin {
    jvmToolchain(21)
    compilerOptions { freeCompilerArgs.add("-Xjsr305=strict") }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    testImplementation("org.springframework.boot:spring-boot-starter-test") {
        // 使用本地 HTTP 模拟供应商，本例不需要 Mockito 或动态 Java Agent。
        exclude(group = "org.mockito")
    }
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> { useJUnitPlatform() }
```

## 3. `src/main/resources/application.yml`

```yaml
server:
  port: 8080
  address: ${GATEWAY_BIND_ADDRESS:127.0.0.1}

spring:
  application:
    name: litellm-kotlin-stage1
  jackson:
    deserialization:
      fail-on-unknown-properties: true
      fail-on-null-for-primitives: true

gateway:
  connect-timeout: 5s
  request-timeout: 60s
  deployment:
    id: primary
    model-name: my-chat
    upstream-model: ${LLM_MODEL:deepseek-chat}
    # 填 API 基础路径，不包含 /chat/completions；末尾 / 可有可无。
    base-url: ${LLM_BASE_URL:https://api.deepseek.com}
    api-key: ${LLM_API_KEY:}
```

## 4. `src/main/kotlin/cn/solara/gateway/GatewayApplication.kt`

```kotlin
package cn.solara.gateway

import cn.solara.gateway.config.GatewayProperties
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication

@SpringBootApplication
@EnableConfigurationProperties(GatewayProperties::class)
class GatewayApplication

fun main(args: Array<String>) {
    runApplication<GatewayApplication>(*args)
}
```

## 5. `src/main/kotlin/cn/solara/gateway/routing/Deployment.kt`

```kotlin
package cn.solara.gateway.routing

import jakarta.validation.constraints.NotBlank
import java.net.URI

data class Deployment(
    @field:NotBlank val id: String,
    @field:NotBlank val modelName: String,
    @field:NotBlank val upstreamModel: String,
    val baseUrl: URI,
    @field:NotBlank val apiKey: String,
) {
    init {
        require(baseUrl.scheme in setOf("http", "https") && baseUrl.host != null) {
            "base-url 必须是完整的 HTTP/HTTPS 地址"
        }
        require(baseUrl.rawQuery == null && baseUrl.rawFragment == null && baseUrl.rawUserInfo == null) {
            "base-url 不能包含查询参数、片段或用户信息"
        }
        require('\r' !in apiKey && '\n' !in apiKey) { "api-key 不能包含换行符" }
    }

    override fun toString(): String =
        "Deployment(id=$id, modelName=$modelName, upstreamModel=$upstreamModel, baseUrl=$baseUrl, apiKey=***)"
}
```

## 6. `src/main/kotlin/cn/solara/gateway/config/GatewayProperties.kt`

```kotlin
package cn.solara.gateway.config

import cn.solara.gateway.routing.Deployment
import jakarta.validation.Valid
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated
import java.time.Duration

@Validated
@ConfigurationProperties("gateway")
data class GatewayProperties(
    @field:Valid val deployment: Deployment,
    val connectTimeout: Duration = Duration.ofSeconds(5),
    val requestTimeout: Duration = Duration.ofSeconds(60),
) {
    init {
        require(!connectTimeout.isNegative && !connectTimeout.isZero)
        require(!requestTimeout.isNegative && !requestTimeout.isZero)
    }
}
```

## 7. `src/main/kotlin/cn/solara/gateway/chat/model/ChatMessage.kt`

```kotlin
package cn.solara.gateway.chat.model

data class ChatMessage(val role: String, val content: String)
```

## 8. `src/main/kotlin/cn/solara/gateway/chat/model/ChatRequest.kt`

```kotlin
package cn.solara.gateway.chat.model

data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double? = null,
    val maxTokens: Int? = null,
)
```

## 9. `src/main/kotlin/cn/solara/gateway/chat/model/TokenUsage.kt`

```kotlin
package cn.solara.gateway.chat.model

data class TokenUsage(
    val promptTokens: Long?,
    val completionTokens: Long?,
    val totalTokens: Long?,
)
```

## 10. `src/main/kotlin/cn/solara/gateway/chat/model/ChatResponse.kt`

```kotlin
package cn.solara.gateway.chat.model

data class ChatResponse(
    val id: String,
    val created: Long,
    val model: String,
    val choices: List<Choice>,
    val usage: TokenUsage?,
) {
    data class Choice(
        val index: Int,
        val content: String?,
        val refusal: String?,
        val finishReason: String?,
    )
}
```

## 11. `src/main/kotlin/cn/solara/gateway/provider/ChatProvider.kt`

```kotlin
package cn.solara.gateway.provider

import cn.solara.gateway.chat.model.ChatRequest
import cn.solara.gateway.chat.model.ChatResponse
import cn.solara.gateway.routing.Deployment

interface ChatProvider {
    fun complete(request: ChatRequest, deployment: Deployment): ChatResponse
}
```

## 12. `src/main/kotlin/cn/solara/gateway/provider/ProviderException.kt`

```kotlin
package cn.solara.gateway.provider

class ProviderException(
    val kind: Kind,
    val upstreamStatus: Int? = null,
    cause: Throwable? = null,
) : RuntimeException("供应商调用失败: $kind", cause) {
    enum class Kind { HTTP_ERROR, TIMEOUT, NETWORK, INVALID_RESPONSE, INTERRUPTED }
}
```

## 13. `src/main/kotlin/cn/solara/gateway/transport/UpstreamHttpRequest.kt`

```kotlin
package cn.solara.gateway.transport

import java.net.URI
import java.time.Duration

data class UpstreamHttpRequest(
    val uri: URI,
    val headers: Map<String, String>,
    val body: String,
    val timeout: Duration,
) {
    // headers 中含供应商凭证，不输出到日志。
    override fun toString(): String = "UpstreamHttpRequest(uri=$uri, timeout=$timeout)"
}
```

## 14. `src/main/kotlin/cn/solara/gateway/transport/UpstreamHttpResponse.kt`

```kotlin
package cn.solara.gateway.transport

data class UpstreamHttpResponse(
    val status: Int,
    val headers: Map<String, List<String>>,
    val body: String,
)
```

## 15. `src/main/kotlin/cn/solara/gateway/transport/HttpTransport.kt`

```kotlin
package cn.solara.gateway.transport

interface HttpTransport {
    fun exchange(request: UpstreamHttpRequest): UpstreamHttpResponse
}
```

## 16. `src/main/kotlin/cn/solara/gateway/transport/JdkHttpTransport.kt`

```kotlin
package cn.solara.gateway.transport

import cn.solara.gateway.provider.ProviderException
import org.springframework.stereotype.Component
import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.nio.charset.StandardCharsets.UTF_8

@Component
class JdkHttpTransport(private val client: HttpClient) : HttpTransport {
    override fun exchange(request: UpstreamHttpRequest): UpstreamHttpResponse {
        val builder = HttpRequest.newBuilder(request.uri)
            .timeout(request.timeout)
            .POST(HttpRequest.BodyPublishers.ofString(request.body, UTF_8))
        request.headers.forEach { (name, value) -> builder.setHeader(name, value) }

        val response = try {
            client.send(builder.build(), HttpResponse.BodyHandlers.ofString(UTF_8))
        } catch (ex: HttpTimeoutException) {
            throw ProviderException(ProviderException.Kind.TIMEOUT, cause = ex)
        } catch (ex: IOException) {
            throw ProviderException(ProviderException.Kind.NETWORK, cause = ex)
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ProviderException(ProviderException.Kind.INTERRUPTED, cause = ex)
        }
        return UpstreamHttpResponse(response.statusCode(), response.headers().map(), response.body())
    }
}
```

## 17. `src/main/kotlin/cn/solara/gateway/provider/openai/dto/OpenAiChatRequest.kt`

```kotlin
package cn.solara.gateway.provider.openai.dto

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonProperty

@JsonInclude(JsonInclude.Include.NON_NULL)
data class OpenAiChatRequest(
    val model: String,
    val messages: List<Message>,
    val stream: Boolean = false,
    val temperature: Double? = null,
    @get:JsonProperty("max_tokens") val maxTokens: Int? = null,
) {
    data class Message(val role: String, val content: String)
}
```

## 18. `src/main/kotlin/cn/solara/gateway/provider/openai/dto/OpenAiChatResponse.kt`

```kotlin
package cn.solara.gateway.provider.openai.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class OpenAiChatResponse(
    val id: String,
    val created: Long,
    val model: String,
    val choices: List<Choice>,
    val usage: Usage? = null,
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Choice(
        val index: Int,
        val message: Message,
        @param:JsonProperty("finish_reason") val finishReason: String? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Message(
        val role: String,
        val content: String? = null,
        val refusal: String? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Usage(
        @param:JsonProperty("prompt_tokens") val promptTokens: Long? = null,
        @param:JsonProperty("completion_tokens") val completionTokens: Long? = null,
        @param:JsonProperty("total_tokens") val totalTokens: Long? = null,
    )
}
```

## 19. `src/main/kotlin/cn/solara/gateway/provider/openai/OpenAiChatMapper.kt`

```kotlin
package cn.solara.gateway.provider.openai

import cn.solara.gateway.chat.model.ChatRequest
import cn.solara.gateway.chat.model.ChatResponse
import cn.solara.gateway.chat.model.TokenUsage
import cn.solara.gateway.provider.ProviderException
import cn.solara.gateway.provider.openai.dto.OpenAiChatRequest
import cn.solara.gateway.provider.openai.dto.OpenAiChatResponse
import cn.solara.gateway.routing.Deployment
import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Component

@Component
class OpenAiChatMapper(private val objectMapper: ObjectMapper) {
    fun encode(request: ChatRequest, deployment: Deployment): String = objectMapper.writeValueAsString(
        OpenAiChatRequest(
            model = deployment.upstreamModel,
            messages = request.messages.map { OpenAiChatRequest.Message(it.role, it.content) },
            temperature = request.temperature,
            maxTokens = request.maxTokens,
        ),
    )

    fun decode(body: String, publicModel: String): ChatResponse {
        val response = try {
            objectMapper.readValue(body, OpenAiChatResponse::class.java)
        } catch (ex: JsonProcessingException) {
            throw ProviderException(ProviderException.Kind.INVALID_RESPONSE, cause = ex)
        }
        if (response.id.isBlank() || response.choices.isEmpty() ||
            response.choices.any { it.message.role != "assistant" }
        ) {
            throw ProviderException(ProviderException.Kind.INVALID_RESPONSE)
        }
        return ChatResponse(
            id = response.id,
            created = response.created,
            model = publicModel,
            choices = response.choices.map {
                ChatResponse.Choice(it.index, it.message.content, it.message.refusal, it.finishReason)
            },
            usage = response.usage?.let {
                TokenUsage(it.promptTokens, it.completionTokens, it.totalTokens)
            },
        )
    }
}
```

## 20. `src/main/kotlin/cn/solara/gateway/provider/openai/OpenAiCompatibleProvider.kt`

```kotlin
package cn.solara.gateway.provider.openai

import cn.solara.gateway.chat.model.ChatRequest
import cn.solara.gateway.chat.model.ChatResponse
import cn.solara.gateway.provider.ChatProvider
import cn.solara.gateway.provider.ProviderException
import cn.solara.gateway.routing.Deployment
import cn.solara.gateway.transport.HttpTransport
import cn.solara.gateway.transport.UpstreamHttpRequest
import java.net.URI
import java.time.Duration

class OpenAiCompatibleProvider(
    private val transport: HttpTransport,
    private val mapper: OpenAiChatMapper,
    private val timeout: Duration,
) : ChatProvider {
    override fun complete(request: ChatRequest, deployment: Deployment): ChatResponse {
        val response = transport.exchange(
            UpstreamHttpRequest(
                uri = URI.create(deployment.baseUrl.toString().trimEnd('/') + "/chat/completions"),
                headers = mapOf(
                    "Authorization" to "Bearer ${deployment.apiKey}",
                    "Content-Type" to "application/json",
                    "Accept" to "application/json",
                ),
                body = mapper.encode(request, deployment),
                timeout = timeout,
            ),
        )
        if (response.status !in 200..299) {
            throw ProviderException(ProviderException.Kind.HTTP_ERROR, response.status)
        }
        return mapper.decode(response.body, request.model)
    }
}
```

## 21. `src/main/kotlin/cn/solara/gateway/config/HttpClientConfiguration.kt`

```kotlin
package cn.solara.gateway.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.net.http.HttpClient

@Configuration
class HttpClientConfiguration {
    @Bean(destroyMethod = "close")
    fun httpClient(properties: GatewayProperties): HttpClient = HttpClient.newBuilder()
        .connectTimeout(properties.connectTimeout)
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()
}
```

## 22. `src/main/kotlin/cn/solara/gateway/config/ProviderConfiguration.kt`

```kotlin
package cn.solara.gateway.config

import cn.solara.gateway.provider.ChatProvider
import cn.solara.gateway.provider.openai.OpenAiChatMapper
import cn.solara.gateway.provider.openai.OpenAiCompatibleProvider
import cn.solara.gateway.transport.HttpTransport
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class ProviderConfiguration {
    @Bean
    fun chatProvider(
        transport: HttpTransport,
        mapper: OpenAiChatMapper,
        properties: GatewayProperties,
    ): ChatProvider = OpenAiCompatibleProvider(transport, mapper, properties.requestTimeout)
}
```

## 23. `src/main/kotlin/cn/solara/gateway/chat/ChatService.kt`

```kotlin
package cn.solara.gateway.chat

import cn.solara.gateway.chat.model.ChatRequest
import cn.solara.gateway.chat.model.ChatResponse
import cn.solara.gateway.config.GatewayProperties
import cn.solara.gateway.provider.ChatProvider
import org.springframework.stereotype.Service

@Service
class ChatService(
    private val provider: ChatProvider,
    private val properties: GatewayProperties,
) {
    fun complete(request: ChatRequest): ChatResponse {
        val deployment = properties.deployment
        // 第一阶段只配置一个部署；这里暂时承担最简单的模型选择。
        require(request.model == deployment.modelName) { "未配置请求中的 model" }
        return provider.complete(request, deployment)
    }
}
```

## 24. `src/main/kotlin/cn/solara/gateway/api/chat/dto/ChatCompletionRequest.kt`

```kotlin
package cn.solara.gateway.api.chat.dto

import com.fasterxml.jackson.annotation.JsonProperty
import jakarta.validation.Valid
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Pattern

data class ChatCompletionRequest(
    @field:NotBlank val model: String,
    @field:NotEmpty @field:Valid val messages: List<Message>,
    val stream: Boolean = false,
    @field:DecimalMin("0.0") @field:DecimalMax("2.0") val temperature: Double? = null,
    @param:JsonProperty("max_tokens") @field:Min(1) val maxTokens: Int? = null,
) {
    data class Message(
        @field:Pattern(regexp = "system|user|assistant") val role: String,
        @field:NotBlank val content: String,
    )
}
```

## 25. `src/main/kotlin/cn/solara/gateway/api/chat/dto/ChatCompletionResponse.kt`

```kotlin
package cn.solara.gateway.api.chat.dto

import cn.solara.gateway.chat.model.ChatResponse
import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonProperty

data class ChatCompletionResponse(
    val id: String,
    @get:JsonProperty("object") val objectType: String = "chat.completion",
    val created: Long,
    val model: String,
    val choices: List<Choice>,
    val usage: Usage?,
) {
    data class Choice(
        val index: Int,
        val message: Message,
        @get:JsonProperty("finish_reason") val finishReason: String?,
    )

    data class Message(
        val role: String = "assistant",
        val content: String?,
        @get:JsonInclude(JsonInclude.Include.NON_NULL) val refusal: String? = null,
    )

    data class Usage(
        @get:JsonProperty("prompt_tokens") val promptTokens: Long?,
        @get:JsonProperty("completion_tokens") val completionTokens: Long?,
        @get:JsonProperty("total_tokens") val totalTokens: Long?,
    )

    companion object {
        fun from(response: ChatResponse): ChatCompletionResponse = ChatCompletionResponse(
            id = response.id,
            created = response.created,
            model = response.model,
            choices = response.choices.map {
                Choice(it.index, Message(content = it.content, refusal = it.refusal), it.finishReason)
            },
            usage = response.usage?.let { Usage(it.promptTokens, it.completionTokens, it.totalTokens) },
        )
    }
}
```

## 26. `src/main/kotlin/cn/solara/gateway/api/chat/ChatController.kt`

```kotlin
package cn.solara.gateway.api.chat

import cn.solara.gateway.api.chat.dto.ChatCompletionRequest
import cn.solara.gateway.api.chat.dto.ChatCompletionResponse
import cn.solara.gateway.chat.ChatService
import cn.solara.gateway.chat.model.ChatMessage
import cn.solara.gateway.chat.model.ChatRequest
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@RestController
class ChatController(private val chatService: ChatService) {
    @PostMapping(
        "/v1/chat/completions",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun complete(@Valid @RequestBody request: ChatCompletionRequest): ChatCompletionResponse {
        require(!request.stream) { "第一阶段仅支持 stream=false" }
        val response = chatService.complete(
            ChatRequest(
                model = request.model,
                messages = request.messages.map { ChatMessage(it.role, it.content) },
                temperature = request.temperature,
                maxTokens = request.maxTokens,
            ),
        )
        return ChatCompletionResponse.from(response)
    }
}
```

## 27. `src/main/kotlin/cn/solara/gateway/api/error/ApiErrorResponse.kt`

```kotlin
package cn.solara.gateway.api.error

data class ApiErrorResponse(val error: ErrorDetail) {
    data class ErrorDetail(val message: String, val type: String, val code: String)
}
```

## 28. `src/main/kotlin/cn/solara/gateway/api/error/ApiExceptionHandler.kt`

```kotlin
package cn.solara.gateway.api.error

import cn.solara.gateway.provider.ProviderException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class ApiExceptionHandler {
    private val logger = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun validation(ex: MethodArgumentNotValidException): ResponseEntity<ApiErrorResponse> {
        val message = ex.bindingResult.fieldErrors.joinToString("; ") {
            "${it.field}: ${it.defaultMessage}"
        }
        return error(HttpStatus.BAD_REQUEST, message, "invalid_request_error", "validation_error")
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun unreadable(): ResponseEntity<ApiErrorResponse> = error(
        HttpStatus.BAD_REQUEST,
        "请求 JSON 无效、缺少必填字段、字段类型不正确或包含暂不支持的字段",
        "invalid_request_error", "invalid_json",
    )

    @ExceptionHandler(IllegalArgumentException::class)
    fun invalid(ex: IllegalArgumentException): ResponseEntity<ApiErrorResponse> = error(
        HttpStatus.BAD_REQUEST, ex.message ?: "请求参数无效", "invalid_request_error", "invalid_argument",
    )

    @ExceptionHandler(ProviderException::class)
    fun provider(ex: ProviderException): ResponseEntity<ApiErrorResponse> {
        // 不记录凭证、原始请求、原始响应或可能含敏感信息的异常 cause。
        logger.warn("Provider failure: kind={}, upstreamStatus={}", ex.kind, ex.upstreamStatus)
        val (status, message) = when (ex.kind) {
            ProviderException.Kind.TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT to "供应商调用超时"
            ProviderException.Kind.INTERRUPTED -> HttpStatus.SERVICE_UNAVAILABLE to "供应商调用被中断"
            ProviderException.Kind.HTTP_ERROR -> if (ex.upstreamStatus == 429) {
                HttpStatus.TOO_MANY_REQUESTS to "供应商请求限额已达到"
            } else {
                HttpStatus.BAD_GATEWAY to "供应商返回非成功状态: ${ex.upstreamStatus}"
            }
            ProviderException.Kind.NETWORK -> HttpStatus.BAD_GATEWAY to "无法连接供应商"
            ProviderException.Kind.INVALID_RESPONSE -> HttpStatus.BAD_GATEWAY to "供应商响应格式不符合约定"
        }
        return error(status, message, "upstream_error", "upstream_${ex.kind.name.lowercase()}")
    }

    private fun error(
        status: HttpStatus, message: String, type: String, code: String,
    ): ResponseEntity<ApiErrorResponse> = ResponseEntity.status(status).body(
        ApiErrorResponse(ApiErrorResponse.ErrorDetail(message, type, code)),
    )
}
```

## 集成测试：`src/test/kotlin/cn/solara/gateway/api/ChatCompletionIntegrationTest.kt`

```kotlin
package cn.solara.gateway.api

import com.fasterxml.jackson.databind.ObjectMapper
import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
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
        reply.set(Reply(200, success))
        observed.set(null)
    }

    @Test
    fun `完整链路转换模型名称请求字段与响应字段`() {
        mvc.perform(post("/v1/chat/completions").contentType(MediaType.APPLICATION_JSON).content(
            """{"model":"my-chat","messages":[{"role":"user","content":"你好"}],"temperature":0.5,"max_tokens":32}""",
        ))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.model").value("my-chat"))
            .andExpect(jsonPath("$.object").value("chat.completion"))
            .andExpect(jsonPath("$.choices[0].message.content").value("你好，Kotlin！"))
            .andExpect(jsonPath("$.choices[0].finish_reason").value("stop"))
            .andExpect(jsonPath("$.usage.prompt_tokens").value(8))

        val upstream = requireNotNull(observed.get())
        val body = mapper.readTree(upstream.body)
        assertThat(upstream.path).isEqualTo("/v1/chat/completions")
        assertThat(upstream.authorization).isEqualTo("Bearer test-only-key")
        assertThat(body["model"].asText()).isEqualTo("real-model")
        assertThat(body["messages"][0]["content"].asText()).isEqualTo("你好")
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
        reply.set(Reply(200, success.replace(
            """, "usage":{"prompt_tokens":8,"completion_tokens":4,"total_tokens":12}""", "",
        )))
        val result = invoke().andExpect(status().isOk).andReturn()
        assertThat(mapper.readTree(result.response.contentAsString)["usage"].isNull).isTrue()
    }

    @ParameterizedTest
    @CsvSource("401,502", "429,429", "500,502")
    fun `上游错误映射为网关错误且不泄漏响应体`(upstreamStatus: Int, gatewayStatus: Int) {
        reply.set(Reply(upstreamStatus, """{"error":{"message":"private provider details"}}"""))
        val result = invoke().andExpect(status().`is`(gatewayStatus))
            .andExpect(jsonPath("$.error.type").value("upstream_error")).andReturn()
        assertThat(result.response.contentAsString).doesNotContain("private provider details", "test-only-key")
    }

    @ParameterizedTest
    @CsvSource("not-json", "{}")
    fun `上游二百但响应无效时返回五零二`(body: String) {
        reply.set(Reply(200, body))
        invoke().andExpect(status().isBadGateway)
            .andExpect(jsonPath("$.error.code").value("upstream_invalid_response"))
    }

    @Test
    fun `未知模型不调用上游`() {
        invoke(validRequest.replace("my-chat", "unknown"))
            .andExpect(status().isBadRequest)
        assertThat(observed.get()).isNull()
    }

    @Test
    fun `流式请求明确拒绝且不调用上游`() {
        invoke(validRequest.dropLast(1) + """, "stream":true}""")
            .andExpect(status().isBadRequest)
        assertThat(observed.get()).isNull()
    }

    @Test
    fun `空消息列表与不支持字段返回四百`() {
        invoke("""{"model":"my-chat","messages":[]}""")
            .andExpect(status().isBadRequest)
        invoke(validRequest.dropLast(1) + """, "tools":[]}""")
            .andExpect(status().isBadRequest)
        assertThat(observed.get()).isNull()
    }

    @Test
    fun `上游迟迟不返回时触发请求超时`() {
        reply.set(Reply(200, success, delayMillis = 2000))
        invoke().andExpect(status().isGatewayTimeout)
            .andExpect(jsonPath("$.error.code").value("upstream_timeout"))
    }

    private fun invoke(body: String = validRequest) = mvc.perform(
        post("/v1/chat/completions").contentType(MediaType.APPLICATION_JSON).content(body),
    )

    companion object {
        private const val validRequest = """{"model":"my-chat","messages":[{"role":"user","content":"你好"}]}"""
        // 含额外字段，验证上游 DTO 能容忍供应商扩展字段。
        private val success = """{"id":"chatcmpl-test","created":1700000000,"model":"real-model","system_fingerprint":"extra","choices":[{"index":0,"message":{"role":"assistant","content":"你好，Kotlin！"},"finish_reason":"stop"}], "usage":{"prompt_tokens":8,"completion_tokens":4,"total_tokens":12}}"""
        private data class Reply(val status: Int, val body: String, val delayMillis: Long = 0)
        private data class Observed(val path: String, val authorization: String?, val body: String)
        private val reply = AtomicReference(Reply(200, success))
        private val observed = AtomicReference<Observed?>()
        private val executor = Executors.newCachedThreadPool()
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            this.executor = Companion.executor
            createContext("/") { exchange ->
                val selected = reply.get()
                observed.set(Observed(
                    exchange.requestURI.path,
                    exchange.requestHeaders.getFirst("Authorization"),
                    exchange.requestBody.readAllBytes().toString(Charsets.UTF_8),
                ))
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
```
