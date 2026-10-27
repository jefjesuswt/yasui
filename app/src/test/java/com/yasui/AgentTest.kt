package com.yasui

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.yasui.data.AgentPrefs
import com.yasui.data.agent.AgentSession
import com.yasui.data.agent.AgentTools
import com.yasui.data.agent.ShoppingAgent
import com.yasui.data.agent.searchQueryFrom
import com.yasui.data.agent.showItemsFrom
import com.yasui.data.agent.systemPrompt
import kotlinx.serialization.json.jsonPrimitive
import com.yasui.data.opencode.jevRequest
import com.yasui.data.agent.scoringQuery
import com.yasui.data.builds.BuildStore
import com.yasui.data.hunts.HuntStore
import com.yasui.data.memory.MemoryStore
import com.yasui.data.ebay.Clock
import com.yasui.data.ebay.EbayAuth
import com.yasui.data.ebay.EbayBrowse
import com.yasui.data.ebay.EbayTokens
import com.yasui.data.net.Endpoints
import com.yasui.data.opencode.ChatApi
import com.yasui.domain.Specs
import com.yasui.domain.SellerRating
import com.yasui.domain.Money
import com.yasui.data.opencode.userText
import com.yasui.data.opencode.ChatModel
import com.yasui.data.opencode.JevScorer
import com.yasui.data.opencode.LlmClient
import com.yasui.data.opencode.OpenCodeChatClient
import com.yasui.data.opencode.OpenCodePlan
import com.yasui.data.opencode.SystemOneClient
import com.yasui.data.research.TavilyClient
import com.yasui.data.secrets.SecretStore
import com.yasui.data.secrets.SecretsSerializer
import com.yasui.domain.AgentEvent
import com.yasui.domain.AiScore
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.domain.ChatBlock
import com.yasui.domain.ConditionGroup
import com.yasui.domain.Listing
import com.yasui.domain.LlmEvent
import com.yasui.domain.Scorer
import com.yasui.domain.SearchSort
import com.yasui.domain.ToolActivity
import com.yasui.domain.ToolCall
import com.yasui.domain.ToolSpec
import com.yasui.domain.Turn
import com.yasui.domain.WebPage
import com.yasui.domain.WebResearch
import com.yasui.domain.WebResult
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

    @Test fun promptPinsAppLanguage() {
        val p = systemPrompt("US", "33101", "Spanish")
        assertTrue("in Spanish, even when tool results are in English" in p)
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
        val agent = browse(backgroundScope, Endpoints(ebay = server.url("/")), prefs).let { b -> ShoppingAgent(llm, b, scorer, NoWeb, prefs, memoryStore(), buildStore(b), huntStore(), { null }, json) }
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

    // Foto del usuario: el modelo con visión la recibe y search_by_photo la manda a eBay.
    @Test fun photoGoesToVisionModelAndToSearchByImage() = runTest {
        val posted = mutableListOf<String>()
        server.start()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.url.encodedPath.endsWith("/oauth2/token")) MockResponse.Builder().body("""{"access_token":"t","expires_in":7200}""").build()
                else {
                    posted += request.url.encodedPath + " " + request.body?.utf8()
                    MockResponse.Builder().body("""{"total":0,"offset":0,"itemSummaries":[]}""").build()
                }
        }
        val offered = mutableListOf<List<String>>()
        val llm = object : LlmClient {
            override fun stream(model: ChatModel, sessionId: String, system: String, turns: List<Turn>, tools: List<ToolSpec>): Flow<LlmEvent> {
                offered += tools.map { it.name }
                return flowOf(
                    if (offered.size == 1) LlmEvent.Completed("", listOf(ToolCall("p", AgentTools.SEARCH_BY_PHOTO, """{"photo":2}""")))
                    else LlmEvent.Completed("Nothing found.", emptyList()),
                )
            }
        }
        val scorer = object : Scorer { override suspend fun score(query: String, listing: Listing) = ApiResult.Ok(AiScore(5.0, 0.5, 0.9)) }
        val prefs = prefs(backgroundScope)
        val agent = browse(backgroundScope, Endpoints(ebay = server.url("/")), prefs).let { b ->
            ShoppingAgent(llm, b, scorer, NoWeb, prefs, memoryStore(), buildStore(b), huntStore(), { name -> name.toByteArray() }, json)
        }
        val session = AgentSession()
        agent.run(session, model("x").copy(vision = true), "what is this?", emptyList(), userPhotos = listOf("c/a.jpg", "c/b.jpg")).toList()

        val user = session.turns[0] as Turn.User
        assertEquals(listOf("Yy9hLmpwZw==", "Yy9iLmpwZw=="), user.photoData, "base64 de cada foto")
        assertTrue(AgentTools.SEARCH_BY_PHOTO in offered[0])
        assertTrue(posted.single().startsWith("/buy/browse/v1/item_summary/search_by_image"))
        assertTrue("Yy9iLmpwZw==" in posted.single(), "la foto 2")
        val blind = AgentSession()
        agent.run(blind, model("x"), "hola", emptyList()).toList()
        assertTrue(AgentTools.SEARCH_BY_PHOTO !in offered.last(), "sin fotos no se ofrece")
    }

    // Investigación: web_search en Reddit, read_pages, show_table; al final las fuentes.
    @Test fun researchShowsTableAndSources() = runTest {
        val offered = mutableListOf<List<String>>()
        val web = object : WebResearch {
            val searched = mutableListOf<Pair<String, List<String>>>()
            override suspend fun configured() = true
            override suspend fun search(query: String, domains: List<String>, recent: Boolean, max: Int): ApiResult<List<WebResult>> {
                searched += query to domains
                return ApiResult.Ok(listOf(
                    WebResult("Best VRAM per dollar used", "https://www.reddit.com/r/buildapc/1", "RX 6800 16GB is the value pick", null),
                    WebResult("Arc A770 drivers", "https://www.reddit.com/r/IntelArc/2", "drivers improved", null),
                ))
            }
            override suspend fun extract(urls: List<String>, focus: String?) =
                ApiResult.Ok(urls.map { WebPage(it, "full text about $focus") })
        }
        var step = 0
        val llm = object : LlmClient {
            override fun stream(model: ChatModel, sessionId: String, system: String, turns: List<Turn>, tools: List<ToolSpec>): Flow<LlmEvent> {
                offered += tools.map { it.name }
                step++
                return flowOf(when (step) {
                    1 -> LlmEvent.Completed("", listOf(ToolCall("w", AgentTools.WEB_SEARCH, """{"query":"best gpu vram per dollar","sites":["https://www.reddit.com/r/buildapc"]}""")))
                    2 -> LlmEvent.Completed("", listOf(ToolCall("r", AgentTools.READ_PAGES, """{"urls":["https://www.reddit.com/r/IntelArc/2","ftp:nope"],"focus":"drivers"}""")))
                    3 -> LlmEvent.Completed("", listOf(ToolCall("t", AgentTools.SHOW_TABLE,
                        """{"title":"Candidates","columns":["Model","VRAM","$/GB"],"rows":[["RX 6800","16 GB","18.1"],["Arc A770","16 GB"]],"highlight_row":0}""")))
                    else -> LlmEvent.Completed("Done.", emptyList())
                })
            }
        }
        val scorer = object : Scorer {
            override suspend fun score(query: String, listing: Listing) = ApiResult.Ok(AiScore(8.0, 0.5, 0.9))
        }
        val prefs = prefs(backgroundScope)
        val agent = browse(backgroundScope, Endpoints(), prefs).let { b -> ShoppingAgent(llm, b, scorer, web, prefs, memoryStore(), buildStore(b), huntStore(), { null }, json) }

        val events = agent.run(AgentSession(), model("x"), "gpu with most vram per dollar", emptyList()).toList()

        assertTrue(AgentTools.WEB_SEARCH in offered.first(), "con key se ofrecen las herramientas de investigación")
        assertEquals(listOf("best gpu vram per dollar" to listOf("reddit.com")), web.searched, "sites se reduce al dominio")
        val blocks = events.filterIsInstance<AgentEvent.Block>().map { it.block }
        val table = blocks.filterIsInstance<ChatBlock.Table>().single()
        assertEquals(listOf("Arc A770", "16 GB", ""), table.rows[1], "filas cortas se rellenan")
        assertEquals(0, table.highlight)
        val sources = blocks.last()
        assertIs<ChatBlock.Sources>(sources)
        assertEquals("https://www.reddit.com/r/IntelArc/2", sources.items.first().url, "lo leído va primero")
        assertEquals("Arc A770 drivers", sources.items.first().title)
        assertEquals(2, sources.items.size)
        assertTrue(events.filterIsInstance<AgentEvent.ToolStarted>().any { it.activity == ToolActivity.ResearchingWeb("best gpu vram per dollar", "reddit.com") })
        assertEquals(AgentEvent.Done, events.last())
    }

    @Test fun memoryIsSavedAndFrozenPerChat() = runTest {
        val systems = mutableListOf<String>()
        var step = 0
        val llm = object : LlmClient {
            override fun stream(model: ChatModel, sessionId: String, system: String, turns: List<Turn>, tools: List<ToolSpec>): Flow<LlmEvent> {
                systems += system
                step++
                return flowOf(when (step) {
                    1 -> LlmEvent.Completed("", listOf(ToolCall("m", AgentTools.MEMORY,
                        """{"target":"user","operations":[{"action":"add","content":"Prefiere usado"}]}""")))
                    else -> LlmEvent.Completed("Ok.", emptyList())
                })
            }
        }
        val scorer = object : Scorer {
            override suspend fun score(query: String, listing: Listing) = ApiResult.Ok(AiScore(8.0, 0.5, 0.9))
        }
        val prefs = prefs(backgroundScope)
        val store = memoryStore()
        val agent = browse(backgroundScope, Endpoints(), prefs).let { b -> ShoppingAgent(llm, b, scorer, NoWeb, prefs, store, buildStore(b), huntStore(), { null }, json) }
        val session = AgentSession()
        val events = agent.run(session, model("x"), "prefiero usado", emptyList()).toList()

        assertTrue(events.any { it == AgentEvent.ToolFinished(ToolActivity.Remembering("user"), ok = true) })
        assertEquals(listOf("Prefiere usado"), store.load().memory.user.map { it.text })
        agent.run(session, model("x"), "otra", emptyList()).toList()
        assertTrue(systems.all { "Prefiere usado" !in it }, "el mismo chat no ve el cambio (prompt congelado)")
        agent.run(AgentSession(), model("x"), "nuevo chat", emptyList()).toList()
        assertTrue("§ [1970-01-01] Prefiere usado" in systems.last(), "el siguiente chat sí")
    }

    @Test fun buildsAreEditedFromSeenListingsAndPickReachesTheModel() = runTest {
        val gpu = Listing(
            itemId = "v1|7|0", title = "RTX 3060 12GB", price = Money(BigDecimal("220"), "USD"), shipping = Money(BigDecimal("10"), "USD"),
            calculatedShipping = false, condition = "Used", conditionId = 3000, seller = SellerRating(99.0, 10), locationCountry = "US",
            imageUrl = null, url = "https://ebay.com/itm/7", buyingOptions = emptySet(), categories = emptyList(), specs = Specs(),
        )
        val prompts = mutableListOf<List<Turn>>()
        var step = 0
        val llm = object : LlmClient {
            override fun stream(model: ChatModel, sessionId: String, system: String, turns: List<Turn>, tools: List<ToolSpec>): Flow<LlmEvent> {
                prompts += turns.toList()
                step++
                return flowOf(when (step) {
                    1 -> LlmEvent.Completed("", listOf(ToolCall("e", AgentTools.EDIT_BUILD,
                        """{"operations":[{"action":"create","name":"PC gamer","budget_usd":900},{"action":"add_item","slot":"GPU","item_id":"v1|7|0","note":"12 GB"},{"action":"add_item","slot":"CPU","item_id":"nope"}]}""")))
                    2 -> LlmEvent.Completed("", listOf(ToolCall("e2", AgentTools.EDIT_BUILD,
                        """{"operations":[{"action":"create","name":"PC gamer","budget_usd":900},{"action":"add_item","slot":"GPU","item_id":"v1|7|0","note":"12 GB"}]}""")))
                    else -> LlmEvent.Completed("Listo.", emptyList())
                })
            }
        }
        val scorer = object : Scorer {
            override suspend fun score(query: String, listing: Listing) = ApiResult.Ok(AiScore(8.0, 0.5, 0.9))
        }
        val prefs = prefs(backgroundScope)
        val ebay = browse(backgroundScope, Endpoints(), prefs)
        val store = buildStore(ebay)
        val events = ShoppingAgent(llm, ebay, scorer, NoWeb, prefs, memoryStore(), store, huntStore(), { null }, json)
            .run(AgentSession(), model("x"), "armemos una pc", emptyList(), pick = gpu).toList()

        val firstResult = prompts[1].filterIsInstance<Turn.ToolResult>().single().content
        assertTrue("was not seen" in firstResult, "un id no visto rechaza el lote entero")
        val card = events.filterIsInstance<AgentEvent.Block>().map { it.block }.filterIsInstance<ChatBlock.BuildCard>().single()
        assertEquals("PC gamer", card.build.name)
        assertEquals(Money(BigDecimal("230"), "USD"), card.build.total, "total con envío")
        assertEquals(1, store.load().count { it.name == "PC gamer" })
        assertTrue("<user_pick>" in userText(prompts[0].filterIsInstance<Turn.User>().single()), "Mi elección viaja en el turno")
    }

    @Test fun jevScoresAgainstLookingForWhenGiven() {
        assertEquals("CPU for a Lenovo P720", scoringQuery(Json.parseToJsonElement("""{"looking_for":" CPU for a Lenovo P720 ","items":[]}""").jsonObject, "quiero armar una P720"))
        assertEquals("quiero armar una P720", scoringQuery(Json.parseToJsonElement("""{"items":[]}""").jsonObject, "quiero armar una P720"), "sin looking_for, el mensaje")
        val relevance = jevRequest("CPU for a P720", Listing(
            itemId = "x", title = "Xeon Gold 6134", price = Money(BigDecimal("50"), "USD"), shipping = null, calculatedShipping = false,
            condition = null, conditionId = null, seller = SellerRating(null, null), locationCountry = null, imageUrl = null,
            url = "u", buyingOptions = emptySet(), categories = emptyList(), specs = Specs(),
        ))["questions"]!!.jsonObject["relevant"]!!.jsonObject["instructions"]!!.jsonPrimitive.content
        assertTrue("part or component counts" in relevance, "una pieza cuenta si es lo que se busca")
    }

    @Test fun withoutKeyNoResearchTools() = runTest {
        val offered = mutableListOf<String>()
        val llm = object : LlmClient {
            override fun stream(model: ChatModel, sessionId: String, system: String, turns: List<Turn>, tools: List<ToolSpec>): Flow<LlmEvent> {
                offered += tools.map { it.name }
                return flowOf(LlmEvent.Completed("Hi", emptyList()))
            }
        }
        val scorer = object : Scorer {
            override suspend fun score(query: String, listing: Listing) = ApiResult.Ok(AiScore(8.0, 0.5, 0.9))
        }
        val prefs = prefs(backgroundScope)
        browse(backgroundScope, Endpoints(), prefs).let { b -> ShoppingAgent(llm, b, scorer, NoWeb, prefs, memoryStore(), buildStore(b), huntStore(), { null }, json) }
            .run(AgentSession(), model("x"), "hi", emptyList()).toList()
        assertTrue(AgentTools.WEB_SEARCH !in offered && AgentTools.SHOW_TABLE in offered)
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
        System.getenv("TAVILY_API_KEY")?.let { secrets.saveTavily(it) }
        val prefs = prefs(backgroundScope, "live")
        prefs.setPlan(OpenCodePlan.GO)
        prefs.setCourier("US", System.getenv("COURIER_ZIP") ?: "33126")
        val tokens = EbayTokens(EbayAuth(http, json, endpoints), secrets, Clock { System.currentTimeMillis() })
        val agent = ShoppingAgent(
            OpenCodeChatClient(http, json, endpoints, secrets, prefs),
            EbayBrowse(http, json, endpoints, tokens, prefs),
            JevScorer(SystemOneClient(http, json, endpoints), secrets),
            TavilyClient(http, json, endpoints, secrets),
            prefs,
            memoryStore(),
            buildStore(EbayBrowse(http, json, endpoints, tokens, prefs)),
            huntStore(),
            { null },
            json,
        )
        val liveId = System.getenv("LIVE_MODEL") ?: "deepseek-v4.1-flash"
        val api = if (System.getenv("LIVE_API") == "responses") ChatApi.RESPONSES else ChatApi.COMPLETIONS
        val live = ChatModel(liveId, liveId, api, toolCall = true, vision = false, costIn = null, costOut = null)
        val events = agent.run(AgentSession(), live, System.getenv("LIVE_PROMPT") ?: "Quiero una mini PC con 16GB de RAM, la más barata posible.", emptyList()).toList()
        val thought = events.filterIsInstance<AgentEvent.Reasoning>().joinToString("") { it.text }
        println("reasoning chars: ${thought.length} :: ${thought.take(160).replace('\n', ' ')}")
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

    private object NoWeb : WebResearch {
        override suspend fun configured() = false
        override suspend fun search(query: String, domains: List<String>, recent: Boolean, max: Int) = ApiResult.Err(ApiError.NotConfigured)
        override suspend fun extract(urls: List<String>, focus: String?) = ApiResult.Err(ApiError.NotConfigured)
    }

    private fun huntStore() = HuntStore(kotlin.io.path.createTempDirectory("hunts").toFile(), json) { 0L }

    private fun buildStore(ebay: EbayBrowse) = BuildStore(kotlin.io.path.createTempDirectory("builds").toFile(), json, { 0L }, ebay)

    private fun memoryStore() = MemoryStore(kotlin.io.path.createTempDirectory("mem").toFile(), json) { 0L }
}
