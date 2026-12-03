package com.gateway.llm.chat

import com.gateway.llm.chat.model.ChatRequest
import com.gateway.llm.chat.model.ChatResponse
import com.gateway.llm.config.GatewayProperties
import com.gateway.llm.provider.ChatProvider
import org.springframework.stereotype.Service

@Service
class ChatService(
    private val provider: ChatProvider,
    private val properties: GatewayProperties,
) {
    fun complete(request: ChatRequest): ChatResponse {
        val deployment = properties.deployment
        // 第一阶段只配置一个部署；这里暂时承担最简单的模型选择。
        require(request.model == deployment.modelName) { "未配置请求中的 model" }
        return provider.complete(request, deployment)
    }
}
