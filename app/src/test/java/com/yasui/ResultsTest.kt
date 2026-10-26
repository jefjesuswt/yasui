package com.yasui

import com.yasui.data.agent.resultsFrom
import com.yasui.domain.AgentPart
import com.yasui.domain.AiScore
import com.yasui.domain.BuyingOption
import com.yasui.domain.ChatBlock
import com.yasui.domain.ChatMessage
import com.yasui.domain.ComparisonRow
import com.yasui.domain.Listing
import com.yasui.domain.Metric
import com.yasui.domain.Money
import com.yasui.domain.ResultItem
import com.yasui.domain.SellerRating
import com.yasui.domain.Specs
import com.yasui.domain.WebSource
import com.yasui.domain.listingsIn
import com.yasui.domain.refreshListings
import com.yasui.ui.results.ItemSort
import com.yasui.ui.results.formatMetric
import com.yasui.ui.results.sortItems
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

private fun card(id: String, price: String) = Listing(
    itemId = id, title = "GPU $id", price = Money(BigDecimal(price), "USD"), shipping = Money(BigDecimal.ZERO, "USD"),
    calculatedShipping = false, condition = "Used", conditionId = 3000, seller = SellerRating(99.0, 100),
    locationCountry = "US", imageUrl = null, url = "https://www.ebay.com/itm/$id",
    buyingOptions = setOf(BuyingOption.FIXED_PRICE), categories = emptyList(), specs = Specs(),
)

class ResultsTest {
    private val json = Json
    private val seen = mapOf("a" to card("a", "289"), "b" to card("b", "232"), "c" to card("c", "209"))

    @Test fun parsesResultsAndKeepsOnlyKnownListings() {
        val args = json.parseToJsonElement(
            """{"title":"GPU con más VRAM por dólar","verdict":"RX 6800.","criteria":["Máxima VRAM","Blower: sí"],
            "metric":{"name":"$ por GB de VRAM","unit":"$/GB","lower_is_better":true},
            "candidates":[{"model":"RX 6800","detail":"16 GB","metric":18.1},{"model":"MI50","metric":5.9,"rejected":true,"note":"sin video"},{"detail":"no model"}],
            "items":[{"item_id":"a","metric":18.1,"pros":["rápida"],"cons":["250 W"]},{"item_id":"zzz"},{"item_id":"b","metric":14.5}],
            "compare":{"item_ids":["a","b","nope"],"rows":[{"label":"Total","values":["$289","$232"],"best":1}]},
            "follow_ups":["¿Y solo Nvidia?"]}"""
        ).jsonObject
        val r = resultsFrom(args, seen, mapOf("a" to AiScore(8.7, 0.5, 0.9)), listOf(WebSource("Reddit", "https://reddit.com/r/x")))!!
        assertEquals(listOf("a", "b"), r.items.map { it.listing.itemId })
        assertEquals(8.7, r.items[0].score!!.rating, "el puntaje lo pone la app")
        assertNull(r.items[1].score)
        assertEquals(2, r.candidates.size)
        assertTrue(r.candidates[1].rejected)
        assertEquals(listOf("a", "b"), r.compareIds)
        assertEquals(1, r.rows.single().best)
        assertEquals(1, r.sources.size)
        assertEquals("$/GB", r.metric!!.unit)
        assertNull(resultsFrom(json.parseToJsonElement("""{"title":"x","verdict":"y","items":[{"item_id":"zzz"}]}""").jsonObject, seen, emptyMap(), emptyList()))
    }

    @Test fun sortsByScoreMetricOrTotal() {
        val items = listOf(
            ResultItem(card("a", "289"), AiScore(8.7, null, 0.9), 18.1, emptyList(), emptyList()),
            ResultItem(card("b", "232"), AiScore(7.9, null, 0.9), 14.5, emptyList(), emptyList()),
            ResultItem(card("c", "209"), null, null, emptyList(), emptyList()),
        )
        assertEquals(listOf("a", "b", "c"), sortItems(items, ItemSort.SCORE, true).map { it.listing.itemId })
        assertEquals(listOf("b", "a", "c"), sortItems(items, ItemSort.METRIC, true).map { it.listing.itemId }, "sin métrica al final")
        assertEquals(listOf("a", "b", "c"), sortItems(items, ItemSort.METRIC, false).map { it.listing.itemId })
        assertEquals(listOf("c", "b", "a"), sortItems(items, ItemSort.TOTAL, true).map { it.listing.itemId })
        assertEquals("$18.1/GB", formatMetric(18.1, Metric("x", "$/GB", true)))
    }

    @Test fun refreshTouchesResultsToo() {
        val block = ChatBlock.Results(
            "t", "v", emptyList(), null, emptyList(), null,
            listOf(ResultItem(card("a", "289"), null, null, emptyList(), emptyList()), ResultItem(card("b", "232"), null, null, emptyList(), emptyList())),
            listOf("a", "b"), listOf(ComparisonRow("Total", listOf("1", "2"), best = 1)), emptyList(), emptyList(),
        )
        val msgs = listOf(ChatMessage.Agent(1, listOf(AgentPart.Block(block))))
        assertEquals(listOf("a", "b"), listingsIn(msgs).map { it.itemId })
        val out = ((refreshListings(msgs, mapOf("a" to card("a", "250")), setOf("b"))[0] as ChatMessage.Agent).parts[0] as AgentPart.Block).block as ChatBlock.Results
        assertEquals(listOf("a"), out.items.map { it.listing.itemId })
        assertEquals(BigDecimal("250"), out.items[0].listing.price.amount)
        assertTrue(out.rows.isEmpty(), "con un solo anuncio no hay comparación")
    }
}
