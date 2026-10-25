package com.yasui.data.opencode

import com.yasui.data.net.ApiResult
import com.yasui.data.net.Endpoints
import com.yasui.data.net.call
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

// Cómo se habla con cada modelo en OpenCode (según su paquete AI SDK).
enum class ChatApi { COMPLETIONS, MESSAGES, RESPONSES, GOOGLE }

data class ChatModel(
    val id: String,
    val name: String,
    val api: ChatApi,
    val toolCall: Boolean,
    val vision: Boolean,
    // USD por millón de tokens; null = sin precio publicado.
    val costIn: Double?,
    val costOut: Double?,
) {
    // Adaptadores hechos: chat/completions y messages. El agente necesita tools.
    val usable: Boolean get() = toolCall && (api == ChatApi.COMPLETIONS || api == ChatApi.MESSAGES)
    val free: Boolean get() = costIn == 0.0 && costOut == 0.0
}

// Pura: ids disponibles en el plan cruzados con su sección de models.dev
// (`opencode` u `opencode-go`). Fuera: Jev (no conversa), deprecados y lo que models.dev no
// describe. Orden: usables primero, luego por nombre.
fun buildCatalog(available: Set<String>, modelsDevOpenCode: JsonObject): List<ChatModel> {
    val models = modelsDevOpenCode["models"]?.jsonObject ?: return emptyList()
    return models.mapNotNull { (id, el) ->
        val m = el.jsonObject
        if (id !in available || id.startsWith("jev-")) return@mapNotNull null
        if (m["status"]?.jsonPrimitive?.content == "deprecated") return@mapNotNull null
        val npm = m["provider"]?.jsonObject?.get("npm")?.jsonPrimitive?.content
        val input = m["modalities"]?.jsonObject?.get("input")?.jsonArray
            ?.map { it.jsonPrimitive.content }.orEmpty()
        val cost = m["cost"]?.jsonObject
        ChatModel(
            id = id,
            name = m["name"]?.jsonPrimitive?.content ?: id,
            api = apiFor(npm),
            toolCall = m["tool_call"]?.jsonPrimitive?.booleanOrNull == true,
            vision = "image" in input,
            costIn = cost?.get("input")?.jsonPrimitive?.doubleOrNull,
            costOut = cost?.get("output")?.jsonPrimitive?.doubleOrNull,
        )
    }.sortedWith(compareBy<ChatModel> { !it.usable }.thenBy { it.name.lowercase() })
}

// Sin override, el proveedor opencode usa @ai-sdk/openai-compatible.
// Mistral en OpenCode va por chat/completions (tabla de la doc de Zen).
fun apiFor(npm: String?): ChatApi = when (npm) {
    "@ai-sdk/anthropic" -> ChatApi.MESSAGES
    "@ai-sdk/openai" -> ChatApi.RESPONSES
    "@ai-sdk/google" -> ChatApi.GOOGLE
    else -> ChatApi.COMPLETIONS
}

@Singleton
class ModelCatalog @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val endpoints: Endpoints,
) {
    private val lock = Mutex()
    private val cached = mutableMapOf<OpenCodePlan, List<ChatModel>>()

    // ponytail: caché solo en memoria. models.dev pesa ~6 MB; si molesta,
    // guardar el resultado en disco con fecha y refrescar a mano.
    suspend fun models(plan: OpenCodePlan, refresh: Boolean = false): ApiResult<List<ChatModel>> = lock.withLock {
        cached[plan]?.takeIf { !refresh }?.let { return ApiResult.Ok(it) }
        val (ids, catalog) = coroutineScope {
            val ids = async {
                http.call(Request.Builder().url(endpoints.openCode.resolve("${plan.pathPrefix}v1/models")!!).build()) { body ->
                    (json.parseToJsonElement(body).jsonObject["data"] ?: error("models: sin data")).jsonArray
                        .mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.content }.toSet()
                }
            }
            val catalog = async {
                http.call(Request.Builder().url(endpoints.modelsDev.resolve("api.json")!!).build()) { body ->
                    (json.parseToJsonElement(body).jsonObject[plan.modelsDevKey]
                        ?: error("models.dev: sin ${plan.modelsDevKey}")).jsonObject
                }
            }
            ids.await() to catalog.await()
        }
        when {
            ids is ApiResult.Err -> ids
            catalog is ApiResult.Err -> catalog
            else -> {
                val list = buildCatalog((ids as ApiResult.Ok).value, (catalog as ApiResult.Ok).value)
                cached[plan] = list
                ApiResult.Ok(list)
            }
        }
    }
}
