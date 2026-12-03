package com.gateway.llm.provider

class ProviderException(
    val kind: Kind,
    val upstreamStatus: Int? = null,
    cause: Throwable? = null,
) : RuntimeException("供应商调用失败: $kind", cause) {
    enum class Kind { HTTP_ERROR, TIMEOUT, NETWORK, INVALID_RESPONSE, INTERRUPTED }
}