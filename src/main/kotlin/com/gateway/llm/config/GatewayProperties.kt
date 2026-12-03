package com.gateway.llm.config

import com.gateway.llm.routing.Deployment
import jakarta.validation.Valid
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated
import java.time.Duration

@Validated
@ConfigurationProperties("gateway")
data class GatewayProperties(
    @field:Valid val deployment: Deployment,
    val connectTimeout: Duration = Duration.ofSeconds(5),
    val requestTimeout: Duration = Duration.ofSeconds(60),
) {
    init {
        require(!connectTimeout.isNegative && !connectTimeout.isZero)
        require(!requestTimeout.isNegative && !requestTimeout.isZero)
    }
}