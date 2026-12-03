package com.gateway.llm.api.error

import com.gateway.llm.provider.ProviderException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class ApiExceptionHandler {
    private val logger = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun validation(ex: MethodArgumentNotValidException): ResponseEntity<ApiErrorResponse> {
        val message =
            ex.bindingResult.fieldErrors.joinToString("; ") {
                "${it.field}: ${it.defaultMessage}"
            }
        return error(HttpStatus.BAD_REQUEST, message, "invalid_request_error", "validation_error")
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun unreadable(): ResponseEntity<ApiErrorResponse> =
        error(
            HttpStatus.BAD_REQUEST,
            "请求 JSON 无效、缺少必填字段、字段类型不正确或包含暂不支持的字段",
            "invalid_request_error",
            "invalid_json",
        )

    @ExceptionHandler(IllegalArgumentException::class)
    fun invalid(ex: IllegalArgumentException): ResponseEntity<ApiErrorResponse> =
        error(
            HttpStatus.BAD_REQUEST,
            ex.message ?: "请求参数无效",
            "invalid_request_error",
            "invalid_argument",
        )

    @ExceptionHandler(ProviderException::class)
    fun provider(ex: ProviderException): ResponseEntity<ApiErrorResponse> {
        // 不记录凭证、原始请求、原始响应或可能含敏感信息的异常 cause。
        logger.warn("Provider failure: kind={}, upstreamStatus={}", ex.kind, ex.upstreamStatus)
        val (status, message) =
            when (ex.kind) {
                ProviderException.Kind.TIMEOUT -> {
                    HttpStatus.GATEWAY_TIMEOUT to "供应商调用超时"
                }

                ProviderException.Kind.INTERRUPTED -> {
                    HttpStatus.SERVICE_UNAVAILABLE to "供应商调用被中断"
                }

                ProviderException.Kind.HTTP_ERROR -> {
                    if (ex.upstreamStatus == 429) {
                        HttpStatus.TOO_MANY_REQUESTS to "供应商请求限额已达到"
                    } else {
                        HttpStatus.BAD_GATEWAY to "供应商返回非成功状态: ${ex.upstreamStatus}"
                    }
                }

                ProviderException.Kind.NETWORK -> {
                    HttpStatus.BAD_GATEWAY to "无法连接供应商"
                }

                ProviderException.Kind.INVALID_RESPONSE -> {
                    HttpStatus.BAD_GATEWAY to "供应商响应格式不符合约定"
                }
            }
        return error(status, message, "upstream_error", "upstream_${ex.kind.name.lowercase()}")
    }

    private fun error(
        status: HttpStatus,
        message: String,
        type: String,
        code: String,
    ): ResponseEntity<ApiErrorResponse> =
        ResponseEntity.status(status).body(
            ApiErrorResponse(ApiErrorResponse.ErrorDetail(message, type, code)),
        )
}
