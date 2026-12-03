package com.gateway.llm.provider.openai.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class OpenAiChatResponse(
    val id: String,
    @param:JsonProperty(required = true) val created: Long,
    val model: String,
    val choices: List<Choice?>,
    val usage: Usage? = null,
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Choice(
        @param:JsonProperty(required = true) val index: Int,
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
