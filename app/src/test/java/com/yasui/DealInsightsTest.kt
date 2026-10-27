package com.yasui

import com.yasui.data.ebay.ItemDto
import com.yasui.data.ebay.toListing
import com.yasui.domain.Auction
import com.yasui.domain.BuyingOption
import com.yasui.domain.Listing
import com.yasui.domain.Money
import com.yasui.domain.SellerRating
import com.yasui.domain.Specs
import com.yasui.domain.cheaperThanShare
import com.yasui.domain.goodPrices
import com.yasui.domain.toAgentJson
import com.yasui.ui.common.timeLeft
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class DealInsightsTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun usd(v: Int) = Money(BigDecimal(v), "USD")
    private fun l(id: String, total: Int, conditionId: Int = 3000, auction: Auction? = null, options: Set<BuyingOption> = setOf(BuyingOption.FIXED_PRICE)) = Listing(
        itemId = id, title = "X100V $id", price = usd(total), shipping = usd(0), calculatedShipping = false,
        condition = null, conditionId = conditionId, seller = SellerRating(null, null), locationCountry = "US",
        imageUrl = null, url = "u/$id", buyingOptions = options, categories = emptyList(), specs = Specs(), auction = auction,
    )

    @Test fun auctionWithoutPriceTakesTheCurrentBid() {
        val dto = json.decodeFromString<ItemDto>(
            """{"itemId":"1","title":"X100V","itemWebUrl":"u","buyingOptions":["AUCTION"],
               "currentBidPrice":{"value":"410.00","currency":"USD"},"bidCount":7,"itemEndDate":"2026-10-28T12:00:00.000Z"}"""
        )
        val a = dto.toListing()!!
        assertEquals(BigDecimal("410.00"), a.price.amount)
        assertEquals(7, a.auction!!.bids)
        assertEquals(1_793_188_800_000, a.auction!!.endsAt)
        assertTrue(a.auctionOnly)
        val bin = json.decodeFromString<ItemDto>(
            """{"itemId":"2","itemWebUrl":"u","price":{"value":"900","currency":"USD"},"buyingOptions":["AUCTION","FIXED_PRICE"],
               "currentBidPrice":{"value":"300","currency":"USD"}}"""
        ).toListing()!!
        assertEquals(BigDecimal("900"), bin.price.amount, "con cómpralo ya, el precio es ese")
        assertFalse(bin.auctionOnly)
        val agent = a.toAgentJson(now = 1_793_188_800_000 - 90 * 60_000)["auction"]!!.jsonObject
        assertEquals("1.5", agent["ends_in_hours"].toString())
        assertEquals("false", agent["buy_it_now"].toString())
    }

    @Test fun goodPriceNeedsEnoughComparablesAndSkipsAuctions() {
        val used = (1..8).map { l("u$it", it * 100) }
        val auction = l("a", 10, auction = Auction(usd(10), 2, null), options = setOf(BuyingOption.AUCTION))
        val newOnes = (1..3).map { l("n$it", it * 100, conditionId = 1000) }
        val g = goodPrices(used + auction + newOnes)
        assertEquals(mapOf("u1" to 100, "u2" to 85), g, "el 75% de arriba; la subasta no cuenta")
        assertNull(cheaperThanShare(auction, used))
        assertTrue(newOnes.none { it.itemId in g }, "solo 3 nuevos: muy pocos para comparar")
    }

    @Test fun timeLeftIsCompact() {
        val m = 60_000L
        assertEquals("", timeLeft(0))
        assertEquals("1m", timeLeft(10_000))
        assertEquals("5h 10m", timeLeft(310 * m))
        assertEquals("2d 4h", timeLeft((2 * 1440 + 4 * 60) * m))
        assertEquals("3h", timeLeft(180 * m))
    }
}
