package com.gateway.llm.routing

import jakarta.validation.constraints.NotBlank
import java.net.URI

data class Deployment(
    @field:NotBlank val id: String,
    @field:NotBlank val modelName: String,
    @field:NotBlank val upstreamModel: String,
    val baseUrl: URI,
    @field:NotBlank val apiKey: String,
) {
    init {
        require(baseUrl.scheme in setOf("http", "https") && baseUrl.host != null) {
            "base-url 必须是完整的 HTTP/HTTPS 地址"
        }
        require(baseUrl.rawQuery == null && baseUrl.rawFragment == null && baseUrl.rawUserInfo == null) {
            "base-url 不能包含查询参数、片段或用户信息"
        }
        require('\r' !in apiKey && '\n' !in apiKey) { "api-key 不能包含换行符" }
    }

    override fun toString(): String =
        "Deployment(id=$id, modelName=$modelName, upstreamModel=$upstreamModel, baseUrl=$baseUrl, apiKey=***)"
}