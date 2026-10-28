package com.yasui

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import com.yasui.data.AgentPrefs
import com.yasui.data.builds.BuildStore
import com.yasui.data.hunts.HuntStore
import com.yasui.data.DataStoreAppearanceRepository
import com.yasui.data.SearchHistory
import com.yasui.data.matchRecent
import com.yasui.data.pushRecent
import com.yasui.data.chat.ChatDraft
import com.yasui.data.chat.CatalogResults
import com.yasui.data.chat.RecentListings
import com.yasui.data.ebay.Clock
import com.yasui.data.ebay.EbayAuth
import com.yasui.data.ebay.EbayBrowse
import com.yasui.data.ebay.EbayTokens
import com.yasui.data.ebay.largerImage
import com.yasui.data.net.Endpoints
import com.yasui.data.opencode.jevRequest
import com.yasui.data.opencode.parseJevScore
import com.yasui.data.secrets.SecretStore
import com.yasui.data.secrets.SecretsSerializer
import com.yasui.domain.AiScore
import com.yasui.domain.ScoreWeights
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.domain.BuyingOption
import com.yasui.domain.CatalogLayout
import com.yasui.domain.ConditionGroup
import com.yasui.domain.Listing
import com.yasui.domain.Money
import com.yasui.domain.Scorer
import com.yasui.domain.SearchSort
import com.yasui.domain.SellerRating
import com.yasui.domain.Specs
import com.yasui.domain.scoreAll
import com.yasui.ui.search.Results
import com.yasui.ui.search.SearchEvent
import com.yasui.ui.search.SearchFilters
import com.yasui.ui.search.SearchUiState
import com.yasui.ui.search.SearchViewModel
import com.yasui.ui.search.Source
import com.yasui.ui.search.toQuery
import java.io.File
import java.math.BigDecimal
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

private fun listing(id: String, title: String = "Lenovo M920q i5-8500T 16GB 256GB SSD", total: String = "250") = Listing(
    itemId = id, title = title, price = Money(BigDecimal(total), "USD"), shipping = Money(BigDecimal.ZERO, "USD"),
    calculatedShipping = false, condition = "Used", conditionId = 3000, seller = SellerRating(99.5, 1200),
    locationCountry = "US", imageUrl = null, url = "https://www.ebay.com/itm/$id",
    buyingOptions = setOf(BuyingOption.FIXED_PRICE), categories = emptyList(), specs = Specs(16, 256, "i5-8500T"),
)

class CatalogTest {
    @Test fun filtersBecomeQuery() {
        val q = SearchFilters(
            conditions = setOf(ConditionGroup.REFURBISHED),
            buyNowOnly = true,
            freeShipping = true,
            priceMax = BigDecimal("300"),
            sort = SearchSort.TOTAL_ASC,
        ).toQuery("  m920q  ", offset = 50)
        assertEquals("m920q", q.q)
        assertEquals(setOf(BuyingOption.FIXED_PRICE), q.buyingOptions)
        assertEquals(setOf(ConditionGroup.REFURBISHED), q.conditions)
        assertTrue(q.freeShipping)
        assertEquals(50, q.offset)
        assertEquals(3, SearchFilters(conditions = setOf(ConditionGroup.NEW), freeShipping = true, priceMin = BigDecimal.ONE).active)
    }

    @Test fun recentSearchesMoveToTopWithoutRepeats() {
        val l = pushRecent(listOf("dell micro", "M920Q", "rtx 3060"), "m920q")
        assertEquals(listOf("m920q", "dell micro", "rtx 3060"), l)
        assertEquals(3, pushRecent(listOf("a", "b", "c"), "d", max = 3).size)
        assertEquals(listOf("m920q tiny"), matchRecent(listOf("m920q tiny", "dell micro", "m920q"), "m920q"))
        assertEquals(listOf("a", "b"), matchRecent(listOf("a", "b"), " "))
    }

    @Test fun ebayImagesAskForBiggerSize() {
        assertEquals("https://i.ebayimg.com/images/g/abc/s-l500.jpg", largerImage("https://i.ebayimg.com/images/g/abc/s-l225.jpg"))
        assertEquals("https://x/y.png", largerImage("https://x/y.png"))
    }

    @Test fun chatDraftSkipsRepeats() {
        val d = ChatDraft()
        assertEquals(2, d.attach(listOf(listing("a"), listing("b"))))
        assertEquals(1, d.attach(listOf(listing("b"), listing("c"))))
        assertEquals(listOf("a", "b", "c"), d.attached.value.map { it.itemId })
        d.remove("b")
        assertEquals(listOf("a", "c"), d.attached.value.map { it.itemId })
    }

    @Test fun jevRequestIsCompactAndTyped() {
        val body = jevRequest("mini pc 16gb", listing("a").copy(hasVariations = true))
        assertEquals("jev-1.13", body["model"]!!.jsonPrimitive.content)
        val state = body["state"]!!.jsonObject
        assertEquals("mini pc 16gb", state["shopper_request"]!!.jsonPrimitive.content)
        val l = state["listing"]!!.jsonObject
        assertEquals("16", l["ram_gb_parsed"]!!.jsonPrimitive.content)
        assertTrue("note" in l, "aviso de variantes para Jev")
        val q = body["questions"]!!.jsonObject
        assertEquals("noul", q["relevant"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(10, q["fit"]!!.jsonObject["criteria"]!!.jsonArray.size)
    }

    // Respuesta real de Jev (anuncio M720Q 16 GB, oct 2026).
    @Test fun jevScoreIsIndexPlusOne() {
        val s = parseJevScore(
            Json.parseToJsonElement(
                """{"model":"jev-1.13","answers":{
                   "relevant":{"type":"noul","noul":0.97},
                   "fit":{"type":"score","score":7.59,"confidence":0.56,"probabilities":{"8":0.39,"9":0.3}}}}"""
            ).jsonObject
        )
        assertEquals(8.59, s.rating, 1e-9)
        assertEquals(0.56, s.confidence)
        assertFalse(s.irrelevant)
        assertTrue(AiScore(3.0, null, 0.05).irrelevant)
    }

    @Test fun weightsDampenUnsureOrOffTargetRatings() {
        val w = ScoreWeights()
        assertEquals(9.0, w.adjust(9.0, confidence = 0.56, relevant = 0.97), 1e-9, "seguro y relevante: intacto")
        assertEquals(9.0, w.adjust(9.0, confidence = null, relevant = 0.9), 1e-9, "sin confianza: no se castiga")
        assertEquals(7.25, w.adjust(9.0, confidence = 0.25, relevant = 1.0), 1e-9, "media confianza: a medio camino de 5.5")
        assertEquals(5.0, w.adjust(9.0, confidence = 1.0, relevant = 0.25), 1e-9, "dudoso: a medio camino de 1")
        assertEquals(1.0, w.adjust(9.0, confidence = 1.0, relevant = 0.0), 1e-9)
    }

    @Test fun scoreAllKeepsPerItemResults() = runTest {
        val scorer = object : Scorer {
            override suspend fun score(query: String, listing: Listing): ApiResult<AiScore> =
                if (listing.itemId == "bad") ApiResult.Err(ApiError.RateLimited(null)) else ApiResult.Ok(AiScore(8.0, 0.9, 0.9))
        }
        val r = scorer.scoreAll("q", listOf(listing("a"), listing("bad"), listing("c")))
        assertEquals(setOf("a", "bad", "c"), r.keys)
        assertIs<ApiResult.Err>(r["bad"])
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val dir = createTempDirectory().toFile()

    @Before fun start() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server.start()
    }

    @After fun stop() {
        Dispatchers.resetMain()
        server.close()
        dir.deleteRecursively()
    }

    // eBay simulado: token + páginas de 2 anuncios; la segunda repite uno.
    private fun ebay() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                if (path.endsWith("/oauth2/token")) return MockResponse.Builder().body("""{"access_token":"t","expires_in":7200}""").build()
                val offset = request.url.queryParameter("offset")?.toInt() ?: 0
                val ids = if (offset == 0) listOf("1", "2") else listOf("2", "3")
                val items = ids.joinToString(",") {
                    """{"itemId":"$it","title":"Lenovo M920q i5 16GB $it","price":{"value":"2$it.00","currency":"USD"},
                       "shippingOptions":[{"shippingCostType":"FIXED","shippingCost":{"value":"0.00","currency":"USD"}}],
                       "itemWebUrl":"https://www.ebay.com/itm/$it"}"""
                }
                return MockResponse.Builder().body("""{"total":3,"offset":$offset,"itemSummaries":[$items]}""").build()
            }
        }
    }

    private suspend fun vm(scope: CoroutineScope, draft: ChatDraft = ChatDraft()): SearchViewModel {
        val http = OkHttpClient()
        val endpoints = Endpoints(ebay = server.url("/"))
        val secrets = SecretStore(DataStoreFactory.create(SecretsSerializer, scope = scope) { File(dir, "s.json") })
        secrets.saveEbay("id", "secret")
        val prefs = PreferenceDataStoreFactory.create(scope = scope) { File(dir, "p.preferences_pb") }
        val agent = AgentPrefs(prefs)
        val browse = EbayBrowse(http, json, endpoints, EbayTokens(EbayAuth(http, json, endpoints), secrets, Clock { 0 }), agent)
        return SearchViewModel(browse, draft, RecentListings(), CatalogResults(), NoPhotos, SearchHistory(prefs), DataStoreAppearanceRepository(prefs),
            BuildStore(kotlin.io.path.createTempDirectory("builds").toFile(), Json, { 0L }, browse),
            HuntStore(kotlin.io.path.createTempDirectory("hunts").toFile(), Json) { 0L }, agent, SavedStateHandle())
    }

    // Espera real (la red simulada corre en IO), con tope para no colgar el test.
    private suspend fun SearchViewModel.settle(until: (SearchUiState) -> Boolean) {
        withContext(Dispatchers.Default) { withTimeout(5_000) { state.first(until) } }
    }

    @Test fun searchPagesWithoutRepeatsAndSendsSelection() = runTest {
        ebay()
        val draft = ChatDraft()
        val vm = vm(backgroundScope, draft)
        val collector = backgroundScope.launchCollect(vm)

        vm.search("  m920q 16gb ")
        vm.settle { it.results is Results.Loaded }
        assertEquals(listOf("1", "2"), vm.state.value.listings.map { it.itemId })
        assertEquals(Source.Text("m920q 16gb"), vm.state.value.source)
        assertEquals("m920q 16gb", vm.query.text.toString())
        vm.settle { it.recent == listOf("m920q 16gb") }

        vm.loadMore()
        vm.settle { it.listings.size == 3 }
        assertEquals(listOf("1", "2", "3"), vm.state.value.listings.map { it.itemId }, "sin repetidos")
        assertTrue((vm.state.value.results as Results.Loaded).endReached)

        vm.toggleSelect("1")
        vm.toggleSelect("2")
        assertTrue(vm.state.value.selecting)
        vm.sendSelectionToChat()
        assertFalse(vm.state.value.selecting)
        assertEquals(setOf("1", "2"), draft.attached.value.map { it.itemId }.toSet())
        assertEquals(SearchEvent.Attached(2, 2), vm.oneShot.first())

        // Rejilla / lista: se guarda como apariencia.
        assertEquals(CatalogLayout.GRID, vm.state.value.layout)
        vm.toggleLayout()
        vm.settle { it.layout == CatalogLayout.LIST }
        collector.cancel()
    }

    @Test fun missingKeysSurfaceAsTypedError() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse.Builder().code(401).body("{}").build()
        }
        val vm = vm(backgroundScope)
        val collector = backgroundScope.launchCollect(vm)
        vm.search("x")
        vm.settle { it.results is Results.Failed }
        assertEquals(ApiError.InvalidCredentials, (vm.state.value.results as Results.Failed).error)
        collector.cancel()
    }
}

// `state` es WhileSubscribed: hace falta un suscriptor para que combine corra.
private fun CoroutineScope.launchCollect(vm: SearchViewModel) =
    launch(Dispatchers.Unconfined) { vm.state.collect {} }

private object NoPhotos : com.yasui.data.chat.PhotoInput {
    override suspend fun jpeg(uri: android.net.Uri): ByteArray? = null
    override fun cameraUri(): android.net.Uri = error("sin cámara en tests")
}
