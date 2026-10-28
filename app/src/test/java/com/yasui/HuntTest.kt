package com.yasui

import com.yasui.domain.AiScore
import kotlinx.serialization.json.jsonObject
import com.yasui.data.agent.huntArgsFrom
import com.yasui.data.agent.HuntArgs
import com.yasui.domain.Hunt
import com.yasui.domain.HuntQuery
import com.yasui.domain.HuntRule
import com.yasui.domain.Listing
import com.yasui.domain.Money
import com.yasui.domain.SellerRating
import com.yasui.domain.Specs
import com.yasui.domain.afterRun
import com.yasui.domain.candidates
import com.yasui.domain.cheaperThanShare
import com.yasui.domain.pick
import com.yasui.ui.widget.featuredDeal
import com.yasui.ui.widget.widgetRows
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class HuntTest {
    private val hour = 60 * 60 * 1000L
    private fun usd(v: String) = Money(BigDecimal(v), "USD")
    private fun l(id: String, total: String) = Listing(
        itemId = id, title = "X100V $id", price = usd(total), shipping = usd("0"), calculatedShipping = false,
        condition = "Used", conditionId = 3000, seller = SellerRating(null, null), locationCountry = "US",
        imageUrl = null, url = "u/$id", buyingOptions = emptySet(), categories = emptyList(), specs = Specs(),
    )
    private fun hunt(rule: HuntRule) = Hunt("h", "X100V", HuntQuery("fujifilm x100v"), rule, everyHours = 6, createdAt = 0)

    @Test fun dueEveryNHoursWithSlackAndNotWhenPaused() {
        val h = hunt(HuntRule.AtOrBelow(usd("1100")))
        assertTrue(h.isDue(0), "nunca corrió")
        val ran = h.afterRun(0, null)
        assertFalse(ran.isDue(5 * hour))
        assertTrue(ran.isDue(6 * hour - 5 * 60 * 1000L), "unos minutos antes cuenta")
        assertFalse(ran.copy(paused = true).isDue(100 * hour))
        assertNull(ran.copy(paused = true).nextRunAt)
    }

    @Test fun priceRuleFiltersAndAlertedAreSkipped() {
        val all = listOf(l("a", "1200"), l("b", "1050"), l("c", "990"))
        val h = hunt(HuntRule.AtOrBelow(usd("1100")))
        assertEquals(listOf("c", "b"), h.candidates(all).map { it.itemId }, "los que pasan, del más barato")
        val after = h.afterRun(1, h.pick(h.candidates(all).map { it to null }, 1))
        assertEquals("c", after.lastMatch!!.itemId)
        assertEquals(listOf("b"), after.candidates(all).map { it.itemId }, "no avisa dos veces lo mismo")
        assertTrue(after.afterRun(31 * 24 * hour, null).alerted.isEmpty(), "a los 30 días se olvida")
    }

    @Test fun cheaperThanIsLiveAndScoreRuleNeedsJev() {
        val all = listOf(l("a", "100"), l("b", "200"), l("c", "300"), l("d", "400"), l("e", "500"))
        assertEquals(100, cheaperThanShare(all[0], all))
        assertEquals(50, cheaperThanShare(all[2], all))
        assertEquals(listOf("a", "b"), hunt(HuntRule.CheaperThan(75)).candidates(all).map { it.itemId })
        val score = hunt(HuntRule.MinScore(9.0))
        val picked = score.pick(listOf(all[0] to AiScore(8.0, 0.6, 0.9), all[1] to AiScore(9.2, 0.6, 0.9), all[2] to null), 5)
        assertEquals("b", picked!!.itemId, "el barato no llega a 9; sin puntaje no cuenta")
        assertNull(hunt(HuntRule.AtOrBelow(usd("1000"))).pick(listOf(all[0] to AiScore(9.0, 0.6, 0.05)), 5), "no es lo buscado")
    }

    @Test fun agentArgsAreValidated() {
        fun parse(j: String) = huntArgsFrom(kotlinx.serialization.json.Json.parseToJsonElement(j).jsonObject)
        val c = parse("""{"action":"create","name":"X100V","query":"fujifilm x100v","conditions":["used","nope"],"rule":"at_or_below","price_usd":1100,"every_hours":5}""")
        c as HuntArgs.Create
        assertEquals(HuntRule.AtOrBelow(usd("1100.0")), c.rule)
        assertEquals(6, c.everyHours, "una frecuencia que no existe vuelve a 6 h")
        assertEquals(setOf(com.yasui.domain.ConditionGroup.USED), c.query.conditions)
        assertTrue(parse("""{"action":"create","query":"x","rule":"min_score","score":11}""") is HuntArgs.Bad)
        assertTrue(parse("""{"action":"create","rule":"at_or_below","price_usd":10}""") is HuntArgs.Bad, "sin query")
        assertEquals(HuntArgs.Pause("h1", true), parse("""{"action":"pause","hunt_id":"h1"}"""))
    }

    @Test fun widgetShowsActiveHuntsWithTheNewestDealFirst() {
        val m = { at: Long -> com.yasui.domain.HuntMatch("i$at", "t", null, "u", usd("1"), null, null, at) }
        val rows = widgetRows(listOf(
            hunt(HuntRule.MinScore(8.0)).copy(id = "b", name = "B"),
            hunt(HuntRule.MinScore(8.0)).copy(id = "old", name = "Old", lastMatch = m(1)),
            hunt(HuntRule.MinScore(8.0)).copy(id = "new", name = "New", lastMatch = m(9)),
            hunt(HuntRule.MinScore(8.0)).copy(id = "p", name = "Paused", paused = true, lastMatch = m(20)),
            hunt(HuntRule.MinScore(8.0)).copy(id = "a", name = "A"),
        ))
        assertEquals(listOf("new", "old", "a", "b"), rows.map { it.id }, "sin pausadas; ofertas primero; el resto por nombre")
    }

    @Test fun dealWidgetShowsTheNewestDealOfAnActiveHunt() {
        val m = { at: Long -> com.yasui.domain.HuntMatch("i$at", "t", null, "u", usd("1"), null, null, at) }
        assertEquals(null, featuredDeal(listOf(hunt(HuntRule.MinScore(8.0)))), "sin ofertas")
        val deal = featuredDeal(listOf(
            hunt(HuntRule.MinScore(8.0)).copy(id = "old", lastMatch = m(1)),
            hunt(HuntRule.MinScore(8.0)).copy(id = "p", paused = true, lastMatch = m(20)),
            hunt(HuntRule.MinScore(8.0)).copy(id = "new", lastMatch = m(9)),
        ))
        assertEquals("i9", deal?.itemId, "la más reciente, sin contar las pausadas")
    }
}
