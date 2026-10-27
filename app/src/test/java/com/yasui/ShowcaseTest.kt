package com.yasui

import com.yasui.domain.BuildItem
import com.yasui.domain.Hunt
import com.yasui.domain.HuntMatch
import com.yasui.domain.HuntQuery
import com.yasui.domain.HuntRule
import com.yasui.domain.Listing
import com.yasui.domain.Money
import com.yasui.domain.SellerRating
import com.yasui.domain.Specs
import com.yasui.ui.search.ShowcaseTag
import com.yasui.ui.search.showcase
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertIs
import org.junit.Test

class ShowcaseTest {
    private val hour = 60 * 60 * 1000L
    private fun usd(v: Int) = Money(BigDecimal(v), "USD")
    private fun hunt(name: String, foundAt: Long?, paused: Boolean = false) = Hunt(
        name, name, HuntQuery(name), HuntRule.AtOrBelow(usd(100)), everyHours = 6, createdAt = 0, paused = paused,
        lastMatch = foundAt?.let { HuntMatch("m-$name", name, "img", "u", usd(90), null, null, it) },
    )
    private fun seen(id: String, img: String? = "img") = Listing(
        itemId = id, title = id, price = usd(50), shipping = usd(5), calculatedShipping = false, condition = null, conditionId = null,
        seller = SellerRating(null, null), locationCountry = null, imageUrl = img, url = "u", buyingOptions = emptySet(),
        categories = emptyList(), specs = Specs(),
    )
    private fun saved(id: String, pricedAt: Long) = BuildItem(id, id, "img", "u", null, usd(70), pricedAt)

    @Test fun dealsFirstThenSeenThenFreshSaved() {
        val now = 100 * hour
        val items = showcase(
            hunts = listOf(hunt("old", 10 * hour), hunt("new", 90 * hour), hunt("paused", 99 * hour, paused = true), hunt("none", null)),
            saved = listOf(saved("fresh", now - hour), saved("stale", now - 7 * hour), saved("m-new", now)),
            seen = listOf(seen("s1"), seen("noimg", img = null)),
            now = now,
        )
        assertEquals(listOf("m-new", "m-old", "s1", "fresh"), items.map { it.itemId }, "sin pausadas, sin foto, sin precio viejo ni repetidos")
        assertIs<ShowcaseTag.Deal>(items[0].tag)
        assertEquals(usd(55), items[2].total, "visto: total con envío")
    }
}
