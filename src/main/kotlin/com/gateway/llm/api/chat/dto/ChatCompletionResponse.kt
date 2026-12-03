package com.gateway.llm.api.chat.dto

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonProperty
import com.gateway.llm.chat.model.ChatResponse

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
        fun from(response: ChatResponse): ChatCompletionResponse =
            ChatCompletionResponse(
                id = response.id,
                created = response.created,
                model = response.model,
                choices =
                    response.choices.map {
                        Choice(it.index, Message(content = it.content, refusal = it.refusal), it.finishReason)
                    },
                usage = response.usage?.let { Usage(it.promptTokens, it.completionTokens, it.totalTokens) },
            )
    }
}
