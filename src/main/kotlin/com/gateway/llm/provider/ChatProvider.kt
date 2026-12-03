package com.gateway.llm.provider

import com.gateway.llm.chat.model.ChatRequest
import com.gateway.llm.chat.model.ChatResponse
import com.gateway.llm.routing.Deployment


interface ChatProvider {
    fun complete(request: ChatRequest, deployment: Deployment): ChatResponse
}