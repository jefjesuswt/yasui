package com.yasui

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.yasui.data.AgentPrefs
import com.yasui.data.agent.AgentSession
import com.yasui.data.agent.AgentTools
import com.yasui.data.agent.ShoppingAgent
import com.yasui.data.agent.searchQueryFrom
import com.yasui.data.agent.showItemsFrom
import com.yasui.data.ebay.Clock
import com.yasui.data.ebay.EbayAuth
import com.yasui.data.ebay.EbayBrowse
import com.yasui.data.ebay.EbayTokens
import com.yasui.data.net.Endpoints
import com.yasui.data.opencode.ChatApi
import com.yasui.data.opencode.ChatModel
import com.yasui.data.opencode.JevScorer
import com.yasui.data.opencode.LlmClient
import com.yasui.data.opencode.OpenCodeChatClient
import com.yasui.data.opencode.OpenCodePlan
import com.yasui.data.opencode.SystemOneClient
import com.yasui.data.secrets.SecretStore
import com.yasui.data.secrets.SecretsSerializer
import com.yasui.domain.AgentEvent
import com.yasui.domain.AiScore
import com.yasui.domain.ApiResult
import com.yasui.domain.ChatBlock
import com.yasui.domain.ConditionGroup
import com.yasui.domain.Listing
import com.yasui.domain.LlmEvent
import com.yasui.domain.Scorer
import com.yasui.domain.SearchSort
import com.yasui.domain.ToolCall
import com.yasui.domain.ToolSpec
import com.yasui.domain.Turn
import java.io.File
import java.math.BigDecimal
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test

class AgentTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val dir = createTempDirectory().toFile()
    private val server = MockWebServer()

    @After fun stop() {
        server.close()
        dir.deleteRecursively()
    }

    @Test fun searchArgsAreSanitized() {
        val q = searchQueryFrom(
            json.parseToJsonElement(
                """{"query":"m920q","max_price":300,"conditions":["used","refurbished","broken"],
                   "category_id":"179; drop","sort":"total_low","limit":999}"""
            ).jsonObject
        )
        assertEquals("m920q", q.q)
        assertEquals(BigDecimal("300.0"), q.priceMax)
        assertEquals(setOf(ConditionGroup.USED, ConditionGroup.REFURBISHED), q.conditions)
        assertEquals(emptyList(), q.categoryIds, "solo dígitos")
        assertEquals(SearchSort.TOTAL_ASC, q.sort)
        assertEquals(AgentTools.MAX_SEARCH_LIMIT, q.limit)
        val items = showItemsFrom(json.parseToJsonElement("""{"items":[{"item_id":"a","reason":"r"},{"reason":"no id"}]}""").jsonObject)
        assertEquals(1, items.size)
    }

    // Modelo falso: 1) pide search_ebay, 2) pide show_products, 3) contesta.
    @Test fun loopSearchesScoresShowsAndAnswers() = runTest {
        server.start()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.url.encodedPath.endsWith("/oauth2/token")) MockResponse.Builder().body("""{"access_token":"t","expires_in":7200}""").build()
                else MockResponse.Builder().body(
                    """{"total":1,"offset":0,"itemSummaries":[{"itemId":"v1|1|0","title":"Lenovo M920q i5 16GB 256GB",
                    "price":{"value":"200.00","currency":"USD"},"shippingOptions":[{"shippingCostType":"FIXED","shippingCost":{"value":"0.00","currency":"USD"}}],
                    "itemWebUrl":"https://www.ebay.com/itm/1"}]}"""
                ).build()
        }
        val calls = mutableListOf<List<Turn>>()
        val llm = object : LlmClient {
            override fun stream(model: ChatModel, sessionId: String, system: String, turns: List<Turn>, tools: List<ToolSpec>): Flow<LlmEvent> {
                calls += turns.toList()
                val reply = when (calls.size) {
                    1 -> LlmEvent.Completed("", listOf(ToolCall("c1", AgentTools.SEARCH, """{"query":"lenovo m920q 16gb"}""")))
                    2 -> LlmEvent.Completed("", listOf(ToolCall("c2", AgentTools.SHOW_PRODUCTS, """{"title":"Picks","items":[{"item_id":"v1|1|0","reason":"Cheapest 16GB"},{"item_id":"nope","reason":"x"}]}""")))
                    else -> LlmEvent.Completed("Best pick: the M920q.", emptyList())
                }
                return if (reply.text.isEmpty()) flowOf(reply) else flowOf(LlmEvent.TextDelta(reply.text), reply)
            }
        }
        val scorer = object : Scorer {
            override suspend fun score(query: String, listing: Listing) = ApiResult.Ok(AiScore(8.6, 0.6, 0.97))
        }
        val prefs = prefs(backgroundScope)
        val agent = ShoppingAgent(llm, browse(backgroundScope, Endpoints(ebay = server.url("/")), prefs), scorer, prefs, json)
        val session = AgentSession()

        val events = agent.run(session, model("x"), "mini pc 16gb cheapest", emptyList()).toList()

        val block = events.filterIsInstance<AgentEvent.Block>().single().block
        assertIs<ChatBlock.Products>(block)
        assertEquals("Picks", block.title)
        assertEquals(1, block.items.size, "el id desconocido se ignora")
        assertEquals(8.6, block.items[0].score!!.rating)
        assertEquals("Cheapest 16GB", block.items[0].reason)
        assertEquals("Best pick: the M920q.", events.filterIsInstance<AgentEvent.TextDelta>().joinToString("") { it.text })
        assertEquals(AgentEvent.Done, events.last())
        assertEquals(2, events.filterIsInstance<AgentEvent.ToolFinished>().size)
        // Historial: user, assistant(search), tool, assistant(show), tool, assistant(text).
        assertEquals(6, session.turns.size)
        val searchResult = session.turns[2] as Turn.ToolResult
        assertTrue("v1|1|0" in searchResult.content)
    }

    // En vivo: DeepSeek por OpenCode Go + eBay + Jev. Solo con claves en el entorno.
    @Test fun liveAgentFindsAndShowsDeals() = runTest(timeout = kotlin.time.Duration.parse("180s")) {
        val key = System.getenv("OPENCODE_GO_API_KEY")
        val id = System.getenv("EBAY_CLIENT_ID")
        val secret = System.getenv("EBAY_CLIENT_SECRET")
        assumeTrue(key != null && id != null && secret != null)
        val http = OkHttpClient.Builder().readTimeout(java.time.Duration.ofSeconds(120)).build()
        val endpoints = Endpoints()
        val secrets = SecretStore(DataStoreFactory.create(SecretsSerializer, scope = backgroundScope) { File(dir, "live.json") })
        secrets.saveEbay(id!!, secret!!)
        secrets.saveOpenCode(key!!)
        val prefs = prefs(backgroundScope, "live")
        prefs.setPlan(OpenCodePlan.GO)
        prefs.setCourier("US", System.getenv("COURIER_ZIP") ?: "33126")
        val tokens = EbayTokens(EbayAuth(http, json, endpoints), secrets, Clock { System.currentTimeMillis() })
        val agent = ShoppingAgent(
            OpenCodeChatClient(http, json, endpoints, secrets, prefs),
            EbayBrowse(http, json, endpoints, tokens, prefs),
            JevScorer(SystemOneClient(http, json, endpoints), secrets),
            prefs,
            json,
        )
        val events = agent.run(AgentSession(), model("deepseek-v4.1-flash"), "Quiero una mini PC con 16GB de RAM, la más barata posible.", emptyList()).toList()
        events.filterIsInstance<AgentEvent.ToolStarted>().forEach { println("tool: ${it.activity}") }
        events.filterIsInstance<AgentEvent.Failed>().forEach { println("failed: ${it.error}") }
        val products = events.filterIsInstance<AgentEvent.Block>().map { it.block }.filterIsInstance<ChatBlock.Products>()
        products.flatMap { it.items }.forEach { println("card: ${it.score?.rating} ${it.listing.total?.amount} ${it.listing.title.take(60)} | ${it.reason}") }
        println("text: " + events.filterIsInstance<AgentEvent.TextDelta>().joinToString("") { it.text })
        assertTrue(products.isNotEmpty(), "el agente muestra tarjetas")
        assertEquals(AgentEvent.Done, events.last())
    }

    private fun model(id: String) = ChatModel(id, id, ChatApi.COMPLETIONS, toolCall = true, vision = false, costIn = null, costOut = null)

    private fun prefs(scope: CoroutineScope, name: String = "p") =
        AgentPrefs(PreferenceDataStoreFactory.create(scope = scope) { File(dir, "$name.preferences_pb") })

    private suspend fun browse(scope: CoroutineScope, endpoints: Endpoints, prefs: AgentPrefs): EbayBrowse {
        val http = OkHttpClient()
        val secrets = SecretStore(DataStoreFactory.create(SecretsSerializer, scope = scope) { File(dir, "s.json") })
        secrets.saveEbay("id", "secret")
        return EbayBrowse(http, json, endpoints, EbayTokens(EbayAuth(http, json, endpoints), secrets, Clock { 0 }), prefs)
    }
}
