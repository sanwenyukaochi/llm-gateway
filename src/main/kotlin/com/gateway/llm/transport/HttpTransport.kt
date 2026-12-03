package com.gateway.llm.transport

interface HttpTransport {
    fun exchange(request: UpstreamHttpRequest): UpstreamHttpResponse
}