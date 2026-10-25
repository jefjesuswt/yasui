package com.yasui.data.net

import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

// Código HTTP no exitoso → error tipado. `message` es el texto del servicio.
fun errorFor(code: Int, message: String?, retryAfter: String? = null): ApiError = when (code) {
    401, 403 -> ApiError.InvalidCredentials
    // 432: Tavily, límite del plan agotado.
    402, 432 -> ApiError.NoFunds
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

// Bytes de una respuesta 2xx (imágenes).
suspend fun OkHttpClient.bytes(request: Request): ApiResult<ByteArray> =
    withContext(Dispatchers.IO) {
        try {
            newCall(request).execute().use { r ->
                if (r.isSuccessful) ApiResult.Ok(r.body.bytes())
                else ApiResult.Err(errorFor(r.code, null, r.header("Retry-After")))
            }
        } catch (e: IOException) {
            ApiResult.Err(ApiError.Network(e.message))
        }
    }
