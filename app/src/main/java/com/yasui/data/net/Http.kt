package com.yasui.data.net

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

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

// Código HTTP no exitoso → error tipado. `message` es el texto del servicio.
fun errorFor(code: Int, message: String?, retryAfter: String? = null): ApiError = when (code) {
    401, 403 -> ApiError.InvalidCredentials
    402 -> ApiError.NoFunds
    429 -> ApiError.RateLimited(retryAfter?.toLongOrNull())
    else -> ApiError.Http(code, message)
}

// Ejecuta en IO y entrega el cuerpo de una respuesta 2xx a `parse`.
// Un fallo de `parse` es un error de formato, no de red.
suspend fun <T> OkHttpClient.call(request: Request, parse: (String) -> T): ApiResult<T> =
    withContext(Dispatchers.IO) {
        try {
            newCall(request).execute().use { r ->
                val body = r.body.string()
                if (!r.isSuccessful) {
                    ApiResult.Err(errorFor(r.code, body.take(300), r.header("Retry-After")))
                } else {
                    try {
                        ApiResult.Ok(parse(body))
                    } catch (e: RuntimeException) {
                        // Solo el parseo: JSON inesperado (SerializationException,
                        // campo ausente) es un error de formato, visible en la UI.
                        ApiResult.Err(ApiError.Parse(e.message))
                    }
                }
            }
        } catch (e: IOException) {
            ApiResult.Err(ApiError.Network(e.message))
        }
    }
