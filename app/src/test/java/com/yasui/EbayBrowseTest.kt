package com.yasui

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.yasui.data.AgentPrefs
import com.yasui.data.ebay.Clock
import com.yasui.data.ebay.EbayAuth
import com.yasui.data.ebay.EbayBrowse
import com.yasui.data.ebay.EbayTokens
import com.yasui.data.ebay.endUserContext
import com.yasui.data.ebay.searchUrl
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.data.net.Endpoints
import com.yasui.data.secrets.SecretStore
import com.yasui.data.secrets.SecretsSerializer
import com.yasui.domain.BuyingOption
import com.yasui.domain.ConditionGroup
import com.yasui.domain.SearchQuery
import com.yasui.domain.SearchSort
import com.yasui.domain.dedupe
import java.io.File
import java.math.BigDecimal
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

class EbayBrowseTest {
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val dir = createTempDirectory().toFile()
    private var now = 0L

    @Before fun start() = server.start()

    @After fun stop() {
        server.close()
        dir.deleteRecursively()
    }

    private suspend fun browse(scope: CoroutineScope, endpoints: Endpoints, id: String = "id", secret: String = "secret", zip: String = "33126"): EbayBrowse {
        val http = OkHttpClient()
        val secrets = SecretStore(DataStoreFactory.create(SecretsSerializer, scope = scope) { File(dir, "s.json") })
        secrets.saveEbay(id, secret)
        val agent = AgentPrefs(PreferenceDataStoreFactory.create(scope = scope) { File(dir, "p.preferences_pb") })
        agent.setCourier("US", zip)
        val tokens = EbayTokens(EbayAuth(http, json, endpoints), secrets, Clock { now })
        return EbayBrowse(http, json, endpoints, tokens, agent)
    }

    private fun token(expires: Int = 7200) =
        MockResponse.Builder().body("""{"access_token":"tok-${server.requestCount}","expires_in":$expires}""").build()

    private fun ok(body: String) = MockResponse.Builder().body(body).build()

    @Test fun urlCarriesFiltersSortAndAspects() {
        val url = searchUrl(
            "https://api.ebay.com/".toHttpUrl(),
            SearchQuery(
                q = " lenovo m920q ",
                categoryIds = listOf("179"),
                priceMax = BigDecimal("300"),
                conditions = setOf(ConditionGroup.USED, ConditionGroup.REFURBISHED),
                buyingOptions = setOf(BuyingOption.FIXED_PRICE),
                freeShipping = true,
                aspects = mapOf("RAM Size" to listOf("16 GB")),
                sort = SearchSort.TOTAL_ASC,
                limit = 500,
                offset = 50,
            ),
        )
        assertEquals("/buy/browse/v1/item_summary/search", url.encodedPath)
        assertEquals("lenovo m920q", url.queryParameter("q"))
        assertEquals("179", url.queryParameter("category_ids"))
        assertEquals(
            "price:[..300],priceCurrency:USD,conditionIds:{2000|2010|2020|2030|2500|3000|4000|5000|6000}," +
                "buyingOptions:{FIXED_PRICE},maxDeliveryCost:0",
            url.queryParameter("filter"),
        )
        assertEquals("categoryId:179,RAM Size:{16 GB}", url.queryParameter("aspect_filter"))
        assertEquals("price", url.queryParameter("sort"))
        assertEquals("200", url.queryParameter("limit"), "eBay acepta hasta 200")
        assertEquals("50", url.queryParameter("offset"))
    }

    @Test fun aspectsNeedCategory() {
        val url = searchUrl("https://api.ebay.com/".toHttpUrl(), SearchQuery("x", aspects = mapOf("RAM Size" to listOf("16 GB"))))
        assertNull(url.queryParameter("aspect_filter"))
        assertEquals(
            "conditionIds:{1000|1500|2000|2010|2020|2030|2500|3000|4000|5000|6000}",
            url.queryParameter("filter"),
            "por defecto fuera 'para piezas' (7000)",
        )
        assertNull(url.queryParameter("sort"))
    }

    @Test fun endUserContextIsEncoded() {
        assertEquals("contextualLocation=country%3DUS%2Czip%3D33126", endUserContext("us", " 33126 "))
        assertNull(endUserContext("US", ""))
    }

    // Subastas ocultas por defecto: toda búsqueda pide "cómpralo ya", salvo
    // que la consulta ya diga qué opciones quiere.
    @Test fun auctionsHiddenByDefault() = runTest {
        val b = browse(backgroundScope, Endpoints(ebay = server.url("/")))
        server.enqueue(token())
        server.enqueue(ok(SEARCH_FIXTURE))
        server.enqueue(ok(SEARCH_FIXTURE))
        b.search(SearchQuery("m920q"))
        b.search(SearchQuery("m920q", buyingOptions = setOf(BuyingOption.AUCTION)))
        server.takeRequest()
        assertTrue("buyingOptions:{FIXED_PRICE}" in server.takeRequest().url.queryParameter("filter").orEmpty())
        assertTrue("buyingOptions:{AUCTION}" in server.takeRequest().url.queryParameter("filter").orEmpty())
    }

    @Test fun searchParsesCheapestShippingAndSpecs() = runTest {
        val b = browse(backgroundScope, Endpoints(ebay = server.url("/")))
        server.enqueue(token())
        server.enqueue(ok(SEARCH_FIXTURE))

        val page = (b.search(SearchQuery("m920q")) as ApiResult.Ok).value
        assertEquals(2, page.total)
        assertEquals(2, page.listings.size, "el anuncio sin precio se descarta")
        val a = page.listings[0]
        assertEquals(BigDecimal("4.99"), a.shipping?.amount, "la opción de envío más barata")
        assertTrue(a.calculatedShipping)
        assertEquals(BigDecimal("254.99"), a.total?.amount)
        assertEquals(16, a.specs.ramGb)
        assertEquals(512, a.specs.storageGb)
        assertEquals(99.8, a.seller.feedbackPercent)
        assertEquals(setOf(BuyingOption.FIXED_PRICE, BuyingOption.OTHER), a.buyingOptions)
        assertNull(page.listings[1].total, "sin shippingOptions: total desconocido")
        assertTrue(page.listings[1].hasVariations)
        assertTrue(!a.hasVariations)

        server.takeRequest() // token
        val search = server.takeRequest()
        assertEquals("Bearer tok-0", search.headers["Authorization"])
        assertEquals("EBAY_US", search.headers["X-EBAY-C-MARKETPLACE-ID"])
        assertEquals("contextualLocation=country%3DUS%2Czip%3D33126", search.headers["X-EBAY-C-ENDUSERCTX"])
    }

    @Test fun tokenIsCachedUntilNearExpiry() = runTest {
        val b = browse(backgroundScope, Endpoints(ebay = server.url("/")))
        server.enqueue(token(expires = 7200))
        server.enqueue(ok(EMPTY))
        server.enqueue(ok(EMPTY))
        b.search(SearchQuery("a"))
        now += 60 * 60 * 1000 // 1 h: sigue valiendo
        b.search(SearchQuery("b"))
        assertEquals(3, server.requestCount, "un solo token para dos búsquedas")

        now += 56 * 60 * 1000 // 1 h 56 min: dentro del margen de 5 min, se renueva
        server.enqueue(token())
        server.enqueue(ok(EMPTY))
        b.search(SearchQuery("c"))
        assertEquals(5, server.requestCount)
    }

    @Test fun unauthorizedRenewsTokenOnce() = runTest {
        val b = browse(backgroundScope, Endpoints(ebay = server.url("/")))
        server.enqueue(token())
        server.enqueue(MockResponse.Builder().code(401).body("{}").build())
        server.enqueue(token())
        server.enqueue(ok(EMPTY))
        assertTrue(b.search(SearchQuery("a")) is ApiResult.Ok)
        assertEquals(4, server.requestCount)
    }

    @Test fun missingKeysIsNotConfigured() = runTest {
        val b = browse(backgroundScope, Endpoints(ebay = server.url("/")), id = "", secret = "")
        assertEquals(ApiError.NotConfigured, (b.search(SearchQuery("a")) as ApiResult.Err).error)
        assertEquals(0, server.requestCount)
    }

    @Test fun dedupeKeepsFirstSeen() = runTest {
        val b = browse(backgroundScope, Endpoints(ebay = server.url("/")))
        server.enqueue(token())
        server.enqueue(ok(SEARCH_FIXTURE))
        val l = (b.search(SearchQuery("a")) as ApiResult.Ok).value.listings
        val merged = dedupe(listOf(l, l.reversed()))
        assertEquals(l.map { it.itemId }, merged.map { it.itemId })
    }

    // Contra eBay real: solo si hay credenciales en el entorno
    // (`set -a; . ~/.config/yasui/ebay.env; set +a` antes de gradlew).
    // Enlace corto → redirección a /itm/<id> → legacy da 400 (variantes) → grupo.
    @Test fun sharedShortLinkResolvesAndFallsBackToGroup() = runTest {
        val seen = mutableListOf<String>()
        server.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                seen += path + (request.url.query?.let { "?$it" } ?: "")
                return when {
                    path.endsWith("/oauth2/token") -> token()
                    path == "/m/abc" -> MockResponse.Builder().code(302).addHeader("Location", server.url("/itm/Some-Title/123456789012?mkcid=16").toString()).build()
                    path.startsWith("/itm/") -> ok("<html></html>")
                    path.endsWith("get_item_by_legacy_id") -> MockResponse.Builder().code(400).body("""{"errors":[{"errorId":11006}]}""").build()
                    path.endsWith("get_items_by_item_group") -> ok("""{"items":[{"itemId":"v1|123456789012|5","title":"Variant","itemWebUrl":"u","price":{"value":"99.00","currency":"USD"}}]}""")
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        val b = browse(backgroundScope, Endpoints(ebay = server.url("/")))
        val r = b.sharedItem(server.url("/m/abc").toString())
        assertTrue(r is ApiResult.Ok, "$r")
        assertEquals("v1|123456789012|5", (r as ApiResult.Ok).value.listing.itemId)
        assertTrue(seen.any { it.endsWith("get_item_by_legacy_id?legacy_item_id=123456789012") })
        assertTrue(seen.any { it.endsWith("get_items_by_item_group?item_group_id=123456789012") })
    }

    @Test fun liveSearchAndItem() = runTest {
        val id = System.getenv("EBAY_CLIENT_ID")
        val secret = System.getenv("EBAY_CLIENT_SECRET")
        assumeTrue(id != null && secret != null)
        val b = browse(backgroundScope, Endpoints(), id!!, secret!!, System.getenv("COURIER_ZIP") ?: "33126")

        val page = b.search(
            SearchQuery(
                "lenovo m920q 16gb",
                categoryIds = listOf("179"),
                conditions = setOf(ConditionGroup.USED, ConditionGroup.REFURBISHED),
                buyingOptions = setOf(BuyingOption.FIXED_PRICE),
                sort = SearchSort.TOTAL_ASC,
                limit = 20,
            )
        )
        val listings = (page as ApiResult.Ok).value.listings
        assertTrue(listings.isNotEmpty())
        val withTotal = listings.mapNotNull { it.total?.amount }
        assertTrue(withTotal.size >= listings.size / 2, "la mayoría trae envío a la dirección del courier")
        assertTrue(listings.count { it.specs.ramGb != null } >= listings.size / 2, "specs de RAM en la mayoría de títulos")

        val detail = (b.getItem(listings.first().itemId) as ApiResult.Ok).value
        assertTrue(detail.aspects.isNotEmpty())
        println("live: ${listings.size} anuncios; primero ${detail.listing.title} -> ${detail.listing.specs}")
    }

    private companion object {
        val EMPTY = """{"total":0,"offset":0}"""
        val SEARCH_FIXTURE = """
        {"total":2,"offset":0,"itemSummaries":[
          {"itemId":"v1|111|0","title":"LENOVO ThinkCentre M920q i7-8700T 16 GB 512 GB Mini PC Win11",
           "price":{"value":"250.00","currency":"USD"},
           "shippingOptions":[
             {"shippingCostType":"CALCULATED","shippingCost":{"value":"4.99","currency":"USD"}},
             {"shippingCostType":"FIXED","shippingCost":{"value":"12.00","currency":"USD"}}],
           "condition":"Used","conditionId":"3000",
           "seller":{"username":"seller-a","feedbackPercentage":"99.8","feedbackScore":5405},
           "itemLocation":{"country":"US"},"image":{"imageUrl":"https://i.example/a.jpg"},
           "itemWebUrl":"https://www.ebay.com/itm/111","buyingOptions":["FIXED_PRICE","SOMETHING_NEW"],
           "categories":[{"categoryName":"Desktops & All-In-Ones"}]},
          {"itemId":"v1|222|0","title":"Lenovo M920Q (Intel Core i7-8700) for parts",
           "price":{"value":"125.00","currency":"USD"},"condition":"For parts or not working","conditionId":"7000",
           "itemGroupType":"SELLER_DEFINED_VARIATIONS",
           "itemWebUrl":"https://www.ebay.com/itm/222"},
          {"itemId":"v1|333|0","title":"No price","itemWebUrl":"https://www.ebay.com/itm/333"}
        ]}
        """
    }
}
