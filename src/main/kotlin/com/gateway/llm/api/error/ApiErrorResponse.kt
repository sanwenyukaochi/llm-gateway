package com.gateway.llm.api.error

data class ApiErrorResponse(
    val error: ErrorDetail,
) {
    data class ErrorDetail(
        val message: String,
        val type: String,
        val code: String,
    )
}
