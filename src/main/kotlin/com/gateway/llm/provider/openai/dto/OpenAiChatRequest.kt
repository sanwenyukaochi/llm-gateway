package com.gateway.llm.provider.openai.dto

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