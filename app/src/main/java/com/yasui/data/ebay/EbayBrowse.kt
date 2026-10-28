package com.yasui.data.ebay

import com.yasui.data.AgentPrefs
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.data.net.Endpoints
import com.yasui.data.net.bytes
import com.yasui.data.net.call
import com.yasui.data.secrets.SecretStore
import com.yasui.domain.ConditionGroup
import com.yasui.domain.BuyingOption
import com.yasui.domain.Listing
import com.yasui.domain.map
import com.yasui.domain.SearchPage
import com.yasui.domain.SearchQuery
import com.yasui.domain.legacyIdIn
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

// Token de aplicación cacheado: se pide una vez y se renueva 5 min antes de
// expirar (eBay da 2 h). `invalidate()` tras un 401 fuerza uno nuevo.
@Singleton
class EbayTokens @Inject constructor(
    private val auth: EbayAuth,
    private val secrets: SecretStore,
    private val clock: Clock,
) {
    private val lock = Mutex()
    private var token: String? = null
    private var expiresAtMs = 0L

    suspend fun get(): ApiResult<String> = lock.withLock {
        token?.takeIf { clock.nowMs() < expiresAtMs }?.let { return ApiResult.Ok(it) }
        val s = secrets.secrets.first()
        if (!s.hasEbay) return ApiResult.Err(ApiError.NotConfigured)
        when (val r = auth.requestToken(s.ebayClientId, s.ebayClientSecret)) {
            is ApiResult.Err -> r
            is ApiResult.Ok -> {
                token = r.value.accessToken
                expiresAtMs = clock.nowMs() + (r.value.expiresInSeconds - 300).coerceAtLeast(60) * 1000
                ApiResult.Ok(r.value.accessToken)
            }
        }
    }

    suspend fun invalidate() = lock.withLock { token = null }
}

// Reloj inyectable para probar la caducidad del token sin esperar 2 h.
fun interface Clock {
    fun nowMs(): Long
}

@Singleton
class EbayBrowse @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val endpoints: Endpoints,
    private val tokens: EbayTokens,
    private val agent: AgentPrefs,
) {
    suspend fun search(query: SearchQuery): ApiResult<SearchPage> =
        authed(Request.Builder().url(searchUrl(endpoints.ebay, withAuctionsSetting(query))).get()) {
            json.decodeFromString(SearchResponse.serializer(), it).toPage()
        }

    suspend fun getItem(itemId: String): ApiResult<ItemDetail> {
        val url = endpoints.ebay.newBuilder().addPathSegments("buy/browse/v1/item").addPathSegment(itemId).build()
        return authed(Request.Builder().url(url).get()) {
            json.decodeFromString(ItemDto.serializer(), it).toDetail() ?: error("item sin precio o URL")
        }
    }

    // Foto (JPEG/PNG) → anuncios parecidos. Mismos filtros que search (q no aplica).
    suspend fun searchByImage(image: ByteArray, query: SearchQuery): ApiResult<SearchPage> {
        val url = searchUrl(endpoints.ebay, withAuctionsSetting(query), path = "buy/browse/v1/item_summary/search_by_image")
        val body = buildJsonObject { put("image", Base64.getEncoder().encodeToString(image)) }.toString()
        return authed(Request.Builder().url(url).post(body.toRequestBody(JSON))) {
            json.decodeFromString(SearchResponse.serializer(), it).toPage()
        }
    }

    // "Más como este": la foto del anuncio (a 500 px; el resumen trae 225) en
    // su misma categoría. Sin foto, por título en la categoría.
    // `filters` = los del catálogo (condición, precio...); q y categoría se ignoran.
    suspend fun searchSimilar(listing: Listing, filters: SearchQuery = SearchQuery("")): ApiResult<SearchPage> {
        val base = filters.copy(q = "", categoryIds = listing.categoryIds.take(1), offset = 0)
        val page = listing.imageUrl?.let { img ->
            when (val bytes = http.bytes(Request.Builder().url(largerImage(img)).build())) {
                is ApiResult.Err -> return bytes
                is ApiResult.Ok -> searchByImage(bytes.value, base)
            }
        } ?: search(base.copy(q = listing.title))
        return page.map { p -> p.copy(listings = p.listings.filterNot { it.itemId == listing.itemId }) }
    }

    // Enlace compartido desde la app de eBay → el anuncio. Los cortos (ebay.us)
    // se resuelven siguiendo su redirección hasta /itm/<id>.
    suspend fun sharedItem(link: String): ApiResult<ItemDetail> {
        val legacy = legacyIdIn(link) ?: when (val r = legacyIdBehind(link)) {
            is ApiResult.Err -> return r
            is ApiResult.Ok -> r.value ?: return ApiResult.Err(ApiError.Parse("el enlace no es de un anuncio"))
        }
        val byId = endpoints.ebay.newBuilder().addPathSegments("buy/browse/v1/item/get_item_by_legacy_id")
            .addQueryParameter("legacy_item_id", legacy).build()
        val item = authed(Request.Builder().url(byId).get()) {
            json.decodeFromString(ItemDto.serializer(), it).toDetail() ?: error("item sin precio o URL")
        }
        // Con variantes eBay pide el grupo: la primera variante sirve de muestra.
        if (item !is ApiResult.Err || item.error !is ApiError.Http) return item
        val group = endpoints.ebay.newBuilder().addPathSegments("buy/browse/v1/item/get_items_by_item_group")
            .addQueryParameter("item_group_id", legacy).build()
        return authed(Request.Builder().url(group).get()) {
            json.decodeFromString(ItemGroupResponse.serializer(), it).items.firstNotNullOfOrNull { i -> i.toDetail() } ?: error("grupo sin anuncios")
        }
    }

    // Los saltos del enlace corto a mano, leyendo solo `Location`: en cuanto
    // aparece /itm/<id> se para, sin bajar la página del anuncio (lenta).
    private val noRedirects by lazy { http.newBuilder().followRedirects(false).followSslRedirects(false).build() }

    private suspend fun legacyIdBehind(link: String): ApiResult<String?> = withContext(Dispatchers.IO) {
        try {
            var url = link.toHttpUrl()
            repeat(MAX_HOPS) {
                val next = noRedirects.newCall(Request.Builder().url(url).get().build()).execute().use { r ->
                    r.header("Location")?.takeIf { r.isRedirect }?.let { url.resolve(it) }
                } ?: return@withContext ApiResult.Ok(null)
                legacyIdIn(next.toString())?.let { return@withContext ApiResult.Ok(it) }
                url = next
            }
            ApiResult.Ok(null)
        } catch (e: IOException) {
            ApiResult.Err(ApiError.Network(e.message))
        } catch (e: IllegalArgumentException) {
            ApiResult.Err(ApiError.Parse(e.message))
        }
    }

    // Todas las búsquedas pasan por aquí: sin subastas, solo "cómpralo ya"
    // (salvo que la consulta ya pida opciones concretas).
    private suspend fun withAuctionsSetting(q: SearchQuery): SearchQuery =
        if (q.buyingOptions.isNotEmpty() || agent.settings.first().showAuctions) q
        else q.copy(buyingOptions = setOf(BuyingOption.FIXED_PRICE))

    // Un 401 con token cacheado puede ser caducidad anticipada: se renueva y
    // se reintenta una vez.
    private suspend fun <T> authed(builder: Request.Builder, parse: (String) -> T): ApiResult<T> {
        val first = attempt(builder, parse)
        if (first is ApiResult.Err && first.error == ApiError.InvalidCredentials) {
            tokens.invalidate()
            return attempt(builder, parse)
        }
        return first
    }

    // Token + cabeceras de mercado y dirección del courier (envío real).
    private suspend fun <T> attempt(builder: Request.Builder, parse: (String) -> T): ApiResult<T> {
        val token = when (val t = tokens.get()) {
            is ApiResult.Err -> return t
            is ApiResult.Ok -> t.value
        }
        val settings = agent.settings.first()
        val req = builder
            .header("Authorization", "Bearer $token")
            .header("X-EBAY-C-MARKETPLACE-ID", MARKETPLACE)
            .apply {
                endUserContext(settings.courierCountry, settings.courierZip)?.let { header("X-EBAY-C-ENDUSERCTX", it) }
            }
            .build()
        return http.call(req, parse)
    }

    companion object {
        const val MARKETPLACE = "EBAY_US"
        private const val MAX_HOPS = 5
        private val JSON = "application/json".toMediaType()
    }
}

// Las URLs de imagen de eBay llevan el tamaño en el nombre (s-l225.jpg).
fun largerImage(url: String, px: Int = 500): String = url.replace(Regex("""s-l\d+\."""), "s-l$px.")

// contextualLocation va URL-encoded dentro de la cabecera (doc de eBay).
fun endUserContext(country: String, zip: String): String? =
    if (zip.isBlank()) null
    else "contextualLocation=country%3D${country.uppercase()}%2Czip%3D${zip.trim()}"

// Pura: SearchQuery → URL de la Browse API.
fun searchUrl(base: HttpUrl, q: SearchQuery, path: String = "buy/browse/v1/item_summary/search"): HttpUrl {
    val filters = buildList {
        if (q.priceMin != null || q.priceMax != null) {
            add("price:[${q.priceMin?.toPlainString().orEmpty()}..${q.priceMax?.toPlainString().orEmpty()}]")
            add("priceCurrency:USD")
        }
        // Sin condición elegida: todo menos "para piezas".
        val conditions = q.conditions.ifEmpty { ConditionGroup.entries - ConditionGroup.FOR_PARTS }
        add("conditionIds:{${conditions.flatMap { it.ids }.sorted().joinToString("|")}}")
        if (q.buyingOptions.isNotEmpty()) add("buyingOptions:{${q.buyingOptions.joinToString("|") { it.name }}}")
        if (q.freeShipping) add("maxDeliveryCost:0")
    }
    return base.newBuilder().addPathSegments(path).apply {
        if (q.q.isNotBlank()) addQueryParameter("q", q.q.trim())
        if (q.categoryIds.isNotEmpty()) addQueryParameter("category_ids", q.categoryIds.joinToString(","))
        if (filters.isNotEmpty()) addQueryParameter("filter", filters.joinToString(","))
        if (q.aspects.isNotEmpty() && q.categoryIds.isNotEmpty()) {
            val aspects = q.aspects.entries.joinToString(",") { (k, v) -> "$k:{${v.joinToString("|")}}" }
            addQueryParameter("aspect_filter", "categoryId:${q.categoryIds.first()},$aspects")
        }
        q.sort.param?.let { addQueryParameter("sort", it) }
        addQueryParameter("limit", q.limit.coerceIn(1, 200).toString())
        if (q.offset > 0) addQueryParameter("offset", q.offset.toString())
    }.build()
}
