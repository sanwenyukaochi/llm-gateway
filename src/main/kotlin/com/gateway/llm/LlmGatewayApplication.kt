package com.gateway.llm

import com.gateway.llm.config.GatewayProperties
import org.springframework.boot.Banner.Mode.OFF
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication

@SpringBootApplication
@EnableConfigurationProperties(GatewayProperties::class)
class LlmGatewayApplication

fun main(args: Array<String>) {
    runApplication<LlmGatewayApplication>(*args) {
        setBannerMode(OFF)
    }
}
