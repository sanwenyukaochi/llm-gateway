package com.gateway.llm.chat.model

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