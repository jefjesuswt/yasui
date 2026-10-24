package com.yasui.data.opencode

import com.yasui.data.net.ApiResult
import com.yasui.data.net.Endpoints
import com.yasui.data.net.call
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

// Jev (TypeSafe AI) por OpenCode: state + preguntas tipadas → respuestas con
// probabilidades. Misma API key que el chat.
@Singleton
class SystemOneClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val endpoints: Endpoints,
) {
    suspend fun evaluate(key: String, body: JsonObject): ApiResult<JsonObject> {
        val req = Request.Builder()
            .url(endpoints.openCode.resolve("systemone/v1/systemone")!!)
            .header("Authorization", "Bearer ${key.trim()}")
            .post(body.toString().toRequestBody(JSON))
            .build()
        return http.call(req) { json.decodeFromString(JsonObject.serializer(), it) }
    }

    // "Probar conexión": una pregunta noul mínima al modelo de pago. El gratis
    // contesta sin key, así que no sirve para validarla.
    suspend fun probe(key: String): ApiResult<JsonObject> = evaluate(
        key,
        buildJsonObject {
            put("model", MODEL)
            put("state", "Connection test from the Yasui app.")
            putJsonObject("questions") {
                putJsonObject("is_test") {
                    put("type", "noul")
                    put("instructions", "This message is a connection test")
                }
            }
        }
    )

    companion object {
        const val MODEL = "jev-1.13"
        private val JSON = "application/json".toMediaType()
    }
}
