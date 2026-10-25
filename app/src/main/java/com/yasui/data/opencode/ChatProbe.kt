package com.yasui.data.opencode

import com.yasui.data.net.ApiResult
import com.yasui.data.net.Endpoints
import com.yasui.data.net.call
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

// "Probar conexión" del chat: un mensaje de 1 token al modelo más barato que
// tienen los dos planes. Valida key + plan + saldo/cuota.
// ponytail: se reemplaza por el cliente de chat real en la etapa 4.
@Singleton
class ChatProbe @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val endpoints: Endpoints,
) {
    suspend fun probe(key: String, plan: OpenCodePlan): ApiResult<JsonObject> {
        val body = buildJsonObject {
            put("model", MODEL)
            put("max_tokens", 1)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", "ping")
                }
            }
        }
        val req = Request.Builder()
            .url(endpoints.openCode.resolve("${plan.pathPrefix}openai/v1/chat/completions")!!)
            .header("Authorization", "Bearer ${key.trim()}")
            .apply { if (plan == OpenCodePlan.GO) header(SESSION_HEADER, UUID.randomUUID().toString()) }
            .post(body.toString().toRequestBody(JSON))
            .build()
        return http.call(req) { json.decodeFromString(JsonObject.serializer(), it) }
    }

    companion object {
        const val MODEL = "deepseek-v4.1-flash"
        const val SESSION_HEADER = "x-opencode-session"
        private val JSON = "application/json".toMediaType()
    }
}

