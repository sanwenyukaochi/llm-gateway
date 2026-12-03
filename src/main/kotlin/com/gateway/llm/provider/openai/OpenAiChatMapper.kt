package com.gateway.llm.provider.openai

import com.gateway.llm.chat.model.ChatRequest
import com.gateway.llm.chat.model.ChatResponse
import com.gateway.llm.chat.model.TokenUsage
import com.gateway.llm.provider.ProviderException
import com.gateway.llm.provider.openai.dto.OpenAiChatRequest
import com.gateway.llm.provider.openai.dto.OpenAiChatResponse
import com.gateway.llm.routing.Deployment
import org.springframework.stereotype.Component
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper

@Component
class OpenAiChatMapper(
    private val objectMapper: ObjectMapper,
) {
    fun encode(
        request: ChatRequest,
        deployment: Deployment,
    ): String =
        objectMapper.writeValueAsString(
            OpenAiChatRequest(
                model = deployment.upstreamModel,
                messages = request.messages.map { OpenAiChatRequest.Message(it.role, it.content) },
                temperature = request.temperature,
                maxTokens = request.maxTokens,
            ),
        )

    fun decode(
        body: String,
        publicModel: String,
    ): ChatResponse {
        val response =
            try {
                objectMapper.readValue(body, OpenAiChatResponse::class.java)
            } catch (ex: JacksonException) {
                throw ProviderException(ProviderException.Kind.INVALID_RESPONSE, cause = ex)
            }
        if (response == null || response.id.isBlank() || response.choices.isEmpty() ||
            response.choices.any { it?.message?.role != "assistant" }
        ) {
            throw ProviderException(ProviderException.Kind.INVALID_RESPONSE)
        }
        return ChatResponse(
            id = response.id,
            created = response.created,
            model = publicModel,
            choices =
                response.choices.filterNotNull().map {
                    ChatResponse.Choice(it.index, it.message.content, it.message.refusal, it.finishReason)
                },
            usage =
                response.usage?.let {
                    TokenUsage(it.promptTokens, it.completionTokens, it.totalTokens)
                },
        )
    }
}
