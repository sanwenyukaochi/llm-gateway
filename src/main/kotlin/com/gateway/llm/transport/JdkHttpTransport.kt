package com.gateway.llm.transport

import com.gateway.llm.provider.ProviderException
import org.springframework.stereotype.Component
import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.nio.charset.StandardCharsets.UTF_8

@Component
class JdkHttpTransport(
    private val client: HttpClient,
) : HttpTransport {
    override fun exchange(request: UpstreamHttpRequest): UpstreamHttpResponse {
        val builder =
            HttpRequest
                .newBuilder(request.uri)
                .timeout(request.timeout)
                .POST(HttpRequest.BodyPublishers.ofString(request.body, UTF_8))
        request.headers.forEach { (name, value) -> builder.setHeader(name, value) }

        val response =
            try {
                client.send(builder.build(), HttpResponse.BodyHandlers.ofString(UTF_8))
            } catch (ex: HttpTimeoutException) {
                throw ProviderException(ProviderException.Kind.TIMEOUT, cause = ex)
            } catch (ex: IOException) {
                throw ProviderException(ProviderException.Kind.NETWORK, cause = ex)
            } catch (ex: InterruptedException) {
                Thread.currentThread().interrupt()
                throw ProviderException(ProviderException.Kind.INTERRUPTED, cause = ex)
            }
        return UpstreamHttpResponse(response.statusCode(), response.headers().map(), response.body())
    }
}
