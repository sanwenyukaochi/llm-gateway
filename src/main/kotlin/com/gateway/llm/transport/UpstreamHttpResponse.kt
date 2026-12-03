package com.gateway.llm.transport

data class UpstreamHttpResponse(
    val status: Int,
    val headers: Map<String, List<String>>,
    val body: String,
)