package com.yasui

import com.yasui.data.history.ChatStore
import com.yasui.data.history.cleanTitle
import com.yasui.data.history.freeTitleModel
import com.yasui.data.opencode.ChatApi
import com.yasui.data.opencode.ChatModel
import com.yasui.domain.ActivityState
import com.yasui.domain.AgentPart
import com.yasui.domain.AiScore
import com.yasui.domain.BuyingOption
import com.yasui.domain.ChatBlock
import com.yasui.domain.ChatMessage
import com.yasui.domain.ChatMood
import com.yasui.domain.ChatTopic
import com.yasui.domain.ComparisonRow
import com.yasui.domain.Listing
import com.yasui.domain.Money
import com.yasui.domain.RatedListing
import com.yasui.domain.ResultItem
import com.yasui.domain.STALE_AFTER_MS
import com.yasui.domain.SavedChat
import com.yasui.domain.SellerRating
import com.yasui.domain.Specs
import com.yasui.domain.ToolActivity
import com.yasui.domain.ToolCall
import com.yasui.domain.Turn
import com.yasui.domain.expireToolResults
import com.yasui.domain.isStale
import com.yasui.domain.moodOf
import com.yasui.domain.refreshListings
import com.yasui.domain.summarize
import com.yasui.domain.withoutSellerKeys
import com.yasui.domain.forDisk
import com.yasui.domain.topicOf
import com.yasui.ui.history.DayGroup
import com.yasui.ui.history.filterChats
import com.yasui.ui.history.groupByDay
import java.io.File
import java.math.BigDecimal
import java.time.ZoneOffset
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Test

private fun gpu(id: String, price: String = "289.00", title: String = "AMD Radeon RX 6800 16GB") = Listing(
    itemId = id, title = title, price = Money(BigDecimal(price), "USD"), shipping = Money(BigDecimal("14.01"), "USD"),
    calculatedShipping = false, condition = "Used", conditionId = 3000, seller = SellerRating(99.8, 4100),
    locationCountry = "US", imageUrl = "https://i.ebayimg.com/$id.jpg", url = "https://www.ebay.com/itm/$id",
    buyingOptions = setOf(BuyingOption.FIXED_PRICE), categories = emptyList(), specs = Specs(),
)

private fun picks(score: Double?, vararg ids: String) = AgentPart.Block(
    ChatBlock.Products("Picks", ids.map { RatedListing(gpu(it), score?.let { s -> AiScore(s, 0.5, 0.9) }, "why") })
)

private fun agent(vararg parts: AgentPart, running: Boolean = false) = ChatMessage.Agent(1, parts.toList(), running = running)

class HistoryTest {
    private val dir = createTempDirectory("history").toFile()
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @After fun clean() {
        dir.deleteRecursively()
    }

    @Test fun diskCopyHasNothingAboutTheSeller() {
        val result = """{"results":[{"id":"a","title":"RX 6800","seller_positive_pct":99.8,"seller_ratings":4100,"total_usd":"303"}]}"""
        val chat = SavedChat(
            "c", "GPU", 0, 0, null,
            listOf(ChatMessage.User(0, "gpu", listOf(gpu("u"))), ChatMessage.Agent(1, parts = listOf(picks(8.0, "a")))),
            listOf(Turn.User("gpu", listOf(gpu("u")), pick = gpu("a")), Turn.ToolResult("t", "search_ebay", result)),
        ).forDisk()
        val text = Json.encodeToString(SavedChat.serializer(), chat)
        assertFalse("seller_" in text || "99.8" in text || "4100" in text, text)
        val kept = (chat.turns[1] as Turn.ToolResult).content
        assertTrue("\"total_usd\":\"303\"" in kept && "RX 6800" in kept, "el resto del resultado se conserva")
        assertEquals("not json", withoutSellerKeys("not json"))
    }

    @Test fun titleIsCleanedAndPicksFreeModel() {
        assertEquals("Mini PC barato 16 GB", cleanTitle("  \"Mini PC barato 16 GB.\"\nextra"))
        assertNull(cleanTitle("  \n "))
        fun m(id: String, cost: Double?, api: ChatApi = ChatApi.COMPLETIONS) = ChatModel(id, id, api, true, false, cost, cost)
        assertEquals("glm-5.3-flash-free", freeTitleModel(listOf(m("paid", 1.0), m("big-pickle", 0.0), m("glm-5.3-flash-free", 0.0)))?.id)
        assertEquals("big-pickle", freeTitleModel(listOf(m("paid", 1.0), m("gem", 0.0, ChatApi.GOOGLE), m("big-pickle", 0.0)))?.id)
        assertEquals(null, freeTitleModel(listOf(m("paid", 1.0), m("unknown", null))))
    }

    @Test fun topicFromTitleAndListings() {
        assertEquals(ChatTopic.GPU, topicOf("Busco una GPU con la mayor VRAM"))
        assertEquals(ChatTopic.GPU, topicOf("cheap rx 6800 please"))
        assertEquals(ChatTopic.MINI_PC, topicOf("Mini PC con 16GB, la más barata"))
        assertEquals(ChatTopic.AUDIO, topicOf("Audífonos con ANC para viajar"))
        assertEquals(ChatTopic.OTHER, topicOf("una silla de oficina"))
        assertEquals(ChatTopic.MONITOR, topicOf("monitor 27 1440p"))
    }

    @Test fun moodFromResults() {
        val user = ChatMessage.User(0, "gpu", emptyList())
        assertEquals(ChatMood.GREAT, moodOf(listOf(user, agent(picks(8.7, "a")))))
        assertEquals(ChatMood.GOOD, moodOf(listOf(user, agent(picks(7.0, "a")))))
        assertEquals(ChatMood.TOUGH, moodOf(listOf(user, agent(picks(4.2, "a")))))
        assertEquals(ChatMood.GOOD, moodOf(listOf(user, agent(picks(null, "a")))), "sin Jev no se castiga")
        assertEquals(ChatMood.NONE, moodOf(listOf(user, agent(AgentPart.Activity(ToolActivity.Searching("x"), ActivityState.OK), AgentPart.Text("Nada.")))))
        assertEquals(ChatMood.OPEN, moodOf(listOf(user)), "sin respuesta")
        assertEquals(ChatMood.OPEN, moodOf(listOf(user, agent(running = true))))
        val results = AgentPart.Block(
            ChatBlock.Results("t", "v", emptyList(), null, emptyList(), null,
                listOf(ResultItem(gpu("a"), AiScore(7.4, null, 0.9), 11.4, emptyList(), emptyList())),
                emptyList(), emptyList(), emptyList(), emptyList())
        )
        assertEquals(ChatMood.GOOD, moodOf(listOf(user, agent(AgentPart.Activity(ToolActivity.Searching("x"), ActivityState.OK), results))), "resultados cuentan como elecciones")
    }

    @Test fun summaryPreviewAndBest() {
        val chat = SavedChat(
            "c1", "GPU con más VRAM por dólar", 0, 10, 5,
            listOf(ChatMessage.User(0, "gpu", emptyList()), agent(AgentPart.Text("Voy a buscar."), picks(8.7, "a", "b"), AgentPart.Text("La **RX 6800**   es la mejor."))),
            emptyList(),
        )
        val s = summarize(chat)
        assertEquals("La RX 6800 es la mejor.", s.preview)
        assertFalse(s.previewIsUser)
        assertEquals(ChatTopic.GPU, s.topic)
        assertEquals(BigDecimal("303.01"), s.bestTotal!!.amount)
        assertEquals(2, s.thumbs.size)
        val open = summarize(chat.copy(messages = chat.messages + ChatMessage.User(2, "¿y blower?", emptyList())))
        assertTrue(open.previewIsUser)
        assertEquals("¿y blower?", open.preview)
    }

    @Test fun staleAfterSixHours() {
        assertFalse(isStale(null, 1_000))
        assertFalse(isStale(0, STALE_AFTER_MS))
        assertTrue(isStale(0, STALE_AFTER_MS + 1))
    }

    @Test fun refreshUpdatesPricesAndRemovesEnded() {
        val cmp = AgentPart.Block(
            ChatBlock.Comparison("C", listOf(gpu("a"), gpu("b"), gpu("c")), listOf(ComparisonRow("Total", listOf("1", "2", "3"), best = 2)))
        )
        val msgs = listOf(ChatMessage.User(0, "x", listOf(gpu("b"))), agent(picks(8.0, "a", "b"), cmp))
        val out = refreshListings(msgs, fresh = mapOf("a" to gpu("a", "250.00")), ended = setOf("b"))
        assertTrue((out[0] as ChatMessage.User).attachments.isEmpty())
        val parts = (out[1] as ChatMessage.Agent).parts
        val p = (parts[0] as AgentPart.Block).block as ChatBlock.Products
        assertEquals(listOf("a"), p.items.map { it.listing.itemId })
        assertEquals(BigDecimal("250.00"), p.items[0].listing.price.amount)
        val c = (parts[1] as AgentPart.Block).block as ChatBlock.Comparison
        assertEquals(listOf("a", "c"), c.listings.map { it.itemId })
        assertEquals(listOf("1", "3"), c.rows[0].values)
        assertEquals(1, c.rows[0].best, "el ganador sigue a su columna")
        // Sin dos anuncios no hay comparación.
        val gone = refreshListings(msgs, emptyMap(), setOf("a", "b"))
        assertTrue((gone[1] as ChatMessage.Agent).parts.none { it is AgentPart.Block && it.block is ChatBlock.Comparison })
    }

    @Test fun oldToolResultsAreExpired() {
        val t = expireToolResults(listOf(Turn.User("x"), Turn.ToolResult("c", "search_ebay", """{"items":[1]}""")))
        assertEquals(Turn.User("x"), t[0])
        assertTrue("old result removed" in (t[1] as Turn.ToolResult).content)
    }

    @Test fun storeRoundTripsAndRebuildsIndex() = runTest {
        val store = ChatStore(dir, json)
        store.load()
        assertEquals(emptyList(), store.summaries.value)
        val chat = SavedChat(
            "abc-1", "GPU", 1, 2, 3,
            listOf(
                ChatMessage.User(0, "gpu", listOf(gpu("a"))),
                agent(AgentPart.Thinking("hmm", 0, 1500), picks(8.7, "a"), AgentPart.Activity(ToolActivity.Comparing, ActivityState.OK)),
            ),
            listOf(Turn.User("gpu"), Turn.Assistant("", listOf(ToolCall("c", "search_ebay", "{}")))),
        )
        store.save(chat)
        assertEquals(chat.forDisk(), store.get("abc-1"), "ida y vuelta exacta (sin vendedor), BigDecimal incluido")
        assertEquals(listOf("abc-1"), store.summaries.value!!.map { it.id })

        File(dir, "index.json").writeText("not json")
        val again = ChatStore(dir, json)
        again.load()
        assertEquals(listOf("abc-1"), again.summaries.value!!.map { it.id }, "índice roto: se rehace")
        assertTrue("\"version\"" in File(dir, "index.json").readText(), "y se guarda, para no rehacerlo en cada arranque")

        again.delete("abc-1")
        assertNull(again.get("abc-1"))
        assertEquals(emptyList(), again.summaries.value)
    }

    @Test fun filterAndGroupByDay() {
        val base = summarize(SavedChat("x", "GPU barata", 0, 0, null, listOf(ChatMessage.User(0, "gpu", emptyList()), agent(picks(9.0, "a"))), emptyList()))
        val day = 24 * 60 * 60 * 1000L
        val now = 10 * day + 12 * 60 * 60 * 1000L
        val chats = listOf(
            base.copy(id = "t", updatedAt = now - 1000),
            base.copy(id = "y", updatedAt = now - day),
            base.copy(id = "w", updatedAt = now - 3 * day, title = "Monitor"),
            base.copy(id = "o", updatedAt = now - 30 * day, mood = ChatMood.NONE),
        )
        val groups = groupByDay(chats, now, ZoneOffset.UTC)
        assertEquals(listOf(DayGroup.TODAY, DayGroup.YESTERDAY, DayGroup.WEEK, DayGroup.OLDER), groups.map { it.first })
        assertEquals(listOf("w"), filterChats(chats, null, "moni").map { it.id })
        assertEquals(listOf("o"), filterChats(chats, ChatMood.NONE, "").map { it.id })
    }
}
