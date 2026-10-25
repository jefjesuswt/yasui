package com.yasui.domain

// Errores de red como tipos: la UI decide el mensaje, nada se traga.
sealed interface ApiError {
    data object InvalidCredentials : ApiError
    // Faltan las credenciales en Ajustes.
    data object NotConfigured : ApiError
    // Key válida pero sin saldo (Zen) o sin cuota.
    data object NoFunds : ApiError
    data class RateLimited(val retryAfterSeconds: Long?) : ApiError
    data class Network(val message: String?) : ApiError
    data class Http(val code: Int, val message: String?) : ApiError
    data class Parse(val message: String?) : ApiError
}

sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    data class Err(val error: ApiError) : ApiResult<Nothing>
}

inline fun <T, R> ApiResult<T>.map(f: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Ok -> ApiResult.Ok(f(value))
    is ApiResult.Err -> this
}
