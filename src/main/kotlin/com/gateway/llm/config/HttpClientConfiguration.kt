package com.gateway.llm.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.net.http.HttpClient

@Configuration
class HttpClientConfiguration {
    @Bean(destroyMethod = "close")
    fun httpClient(properties: GatewayProperties): HttpClient =
        HttpClient
            .newBuilder()
            .connectTimeout(properties.connectTimeout)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build()
}
