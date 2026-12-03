package com.gateway.llm.config

import com.gateway.llm.provider.ChatProvider
import com.gateway.llm.provider.openai.OpenAiChatMapper
import com.gateway.llm.provider.openai.OpenAiCompatibleProvider
import com.gateway.llm.transport.HttpTransport
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class ProviderConfiguration {
    @Bean
    fun chatProvider(
        transport: HttpTransport,
        mapper: OpenAiChatMapper,
        properties: GatewayProperties,
    ): ChatProvider = OpenAiCompatibleProvider(transport, mapper, properties.requestTimeout)
}
