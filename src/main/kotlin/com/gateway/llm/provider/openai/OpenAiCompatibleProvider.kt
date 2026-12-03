package com.gateway.llm.provider.openai


import com.gateway.llm.chat.model.ChatRequest
import com.gateway.llm.chat.model.ChatResponse
import com.gateway.llm.provider.ChatProvider
import com.gateway.llm.provider.ProviderException
import com.gateway.llm.routing.Deployment
import com.gateway.llm.transport.HttpTransport
import com.gateway.llm.transport.UpstreamHttpRequest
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