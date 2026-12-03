package com.gateway.llm.transport

import java.net.URI
import java.time.Duration

data class UpstreamHttpRequest(
    val uri: URI,
    val headers: Map<String, String>,
    val body: String,
    val timeout: Duration,
) {
    // headers 中含供应商凭证，不输出到日志。
    override fun toString(): String = "UpstreamHttpRequest(uri=$uri, timeout=$timeout)"
}