package com.yasui.data.research

import com.yasui.data.net.Endpoints
import com.yasui.data.net.call
import com.yasui.data.secrets.SecretStore
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.domain.WebPage
import com.yasui.domain.WebResearch
import com.yasui.domain.WebResult
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

// Investigación web del agente (Tavily): buscar (1 crédito, modo basic) y leer
// páginas (1 crédito por cada 5). La key vive en el SecretStore.
@Singleton
class TavilyClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val endpoints: Endpoints,
    private val secrets: SecretStore,
) : WebResearch {
    override suspend fun configured(): Boolean = secrets.secrets.first().hasTavily

    // `domains` vacío = toda la web; si no, solo esos sitios (p. ej. reddit.com).
    override suspend fun search(query: String, domains: List<String>, recent: Boolean, max: Int): ApiResult<List<WebResult>> =
        withKey { key -> search(key, query, domains, recent, max) }

    override suspend fun extract(urls: List<String>, focus: String?): ApiResult<List<WebPage>> = withKey { key ->
        post(key, "extract", buildJsonObject {
            putJsonArray("urls") { urls.forEach { add(it) } }
            put("extract_depth", "basic")
            put("format", "markdown")
            if (!focus.isNullOrBlank()) {
                put("query", focus)
                put("chunks_per_source", 3)
            }
        }) { parseExtract(json, it) }
    }

    // "Probar conexión": una búsqueda de un resultado (1 crédito).
    suspend fun probe(key: String): ApiResult<List<WebResult>> = search(key, "ebay", emptyList(), recent = false, max = 1)

    private suspend fun search(key: String, query: String, domains: List<String>, recent: Boolean, max: Int) =
        post(key, "search", buildJsonObject {
            put("query", query)
            put("search_depth", "basic")
            put("max_results", max.coerceIn(1, 10))
            put("chunks_per_source", 3)
            if (recent) put("time_range", "year")
            if (domains.isNotEmpty()) putJsonArray("include_domains") { domains.forEach { add(it) } }
        }) { parseSearch(json, it) }

    private suspend fun <T> withKey(block: suspend (String) -> ApiResult<T>): ApiResult<T> {
        val key = secrets.secrets.first().tavilyKey
        return if (key.isBlank()) ApiResult.Err(ApiError.NotConfigured) else block(key)
    }

    private suspend fun <T> post(key: String, path: String, body: JsonObject, parse: (String) -> T): ApiResult<T> {
        val req = Request.Builder()
            .url(endpoints.tavily.resolve(path)!!)
            .header("Authorization", "Bearer ${key.trim()}")
            .post(body.toString().toRequestBody(JSON))
            .build()
        return http.call(req, parse)
    }

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}

fun parseSearch(json: Json, body: String): List<WebResult> =
    json.parseToJsonElement(body).let { it as JsonObject }["results"]?.jsonArray.orEmpty().mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val url = o.text("url") ?: return@mapNotNull null
        WebResult(o.text("title").orEmpty().ifBlank { url }, url, o.text("content").orEmpty(), o.text("published_date"))
    }

fun parseExtract(json: Json, body: String): List<WebPage> =
    json.parseToJsonElement(body).let { it as JsonObject }["results"]?.jsonArray.orEmpty().mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        WebPage(o.text("url") ?: return@mapNotNull null, o.text("raw_content").orEmpty())
    }

private fun JsonObject.text(k: String): String? = this[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
