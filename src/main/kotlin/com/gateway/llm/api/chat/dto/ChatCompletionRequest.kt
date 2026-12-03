package com.gateway.llm.api.chat.dto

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
    @field:NotEmpty @field:Valid val messages: List<Message?>,
    val stream: Boolean = false,
    @field:DecimalMin("0.0") @field:DecimalMax("2.0") val temperature: Double? = null,
    @param:JsonProperty("max_tokens") @field:Min(1) val maxTokens: Int? = null,
) {
    data class Message(
        @field:Pattern(regexp = "system|user|assistant") val role: String,
        @field:NotBlank val content: String,
    )
}
