package com.gateway.llm.api.chat

import com.gateway.llm.api.chat.dto.ChatCompletionRequest
import com.gateway.llm.api.chat.dto.ChatCompletionResponse
import com.gateway.llm.chat.ChatService
import com.gateway.llm.chat.model.ChatMessage
import com.gateway.llm.chat.model.ChatRequest
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@RestController
class ChatController(
    private val chatService: ChatService,
) {
    @PostMapping(
        "/v1/chat/completions",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun complete(
        @Valid @RequestBody request: ChatCompletionRequest,
    ): ChatCompletionResponse {
        require(!request.stream) { "第一阶段仅支持 stream=false" }
        val response =
            chatService.complete(
                ChatRequest(
                    model = request.model,
                    messages =
                        request.messages.map {
                            val message = requireNotNull(it) { "messages 不能包含 null" }
                            ChatMessage(message.role, message.content)
                        },
                    temperature = request.temperature,
                    maxTokens = request.maxTokens,
                ),
            )
        return ChatCompletionResponse.from(response)
    }
}
