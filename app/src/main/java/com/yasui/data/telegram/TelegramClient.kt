package com.yasui.data.telegram

import com.yasui.data.net.Endpoints
import com.yasui.data.net.call
import com.yasui.domain.ApiResult
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

// API de bots de Telegram, directo desde el teléfono (sin servidor). El
// token vive cifrado en SecretStore; aquí solo se usa para cada petición.
@Singleton
class TelegramClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val endpoints: Endpoints,
) {
    // Usuario del bot (sin @): sirve de prueba del token y para el enlace t.me.
    suspend fun botName(token: String): ApiResult<String> = post(token, "getMe", buildJsonObject {}) { body ->
        result(body).jsonObject["username"]?.jsonPrimitive?.contentOrNull ?: error("getMe sin username")
    }

    // El chat privado del último /start que recibió el bot; null si nadie lo mandó.
    suspend fun startChat(token: String): ApiResult<Long?> = post(token, "getUpdates", buildJsonObject { put("limit", 100) }) { body ->
        lastStartChat(result(body) as JsonArray)
    }

    suspend fun send(token: String, chatId: Long, text: String): ApiResult<Unit> =
        post(token, "sendMessage", buildJsonObject { put("chat_id", chatId); put("text", text) }) { result(it); Unit }

    private fun result(body: String) = json.parseToJsonElement(body).jsonObject.let { o ->
        check(o["ok"]?.jsonPrimitive?.contentOrNull == "true") { o["description"]?.jsonPrimitive?.contentOrNull ?: "telegram: ok=false" }
        o["result"] ?: error("telegram: sin result")
    }

    private suspend fun <T> post(token: String, method: String, body: JsonObject, parse: (String) -> T): ApiResult<T> {
        val req = Request.Builder()
            // Por segmentos: con resolve(), los ":" del token se leían como esquema de URL.
            .url(endpoints.telegram.newBuilder().addPathSegment("bot${token.trim()}").addPathSegment(method).build())
            .post(body.toString().toRequestBody(JSON))
            .build()
        return http.call(req, parse)
    }

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}

// Pura: de getUpdates, el chat privado del /start más reciente.
fun lastStartChat(updates: JsonArray): Long? = updates.asReversed().firstNotNullOfOrNull { u ->
    val m = (u as? JsonObject)?.get("message") as? JsonObject ?: return@firstNotNullOfOrNull null
    val chat = m["chat"] as? JsonObject ?: return@firstNotNullOfOrNull null
    val text = m["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
    if (chat["type"]?.jsonPrimitive?.contentOrNull == "private" && text.startsWith("/start")) chat["id"]?.jsonPrimitive?.longOrNull else null
}
