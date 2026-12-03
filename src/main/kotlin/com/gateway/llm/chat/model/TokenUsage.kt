package com.gateway.llm.chat.model

data class TokenUsage(
    val promptTokens: Long?,
    val completionTokens: Long?,
    val totalTokens: Long?,
)