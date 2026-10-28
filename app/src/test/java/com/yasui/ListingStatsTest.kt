package com.yasui

import com.yasui.data.ebay.ItemDto
import com.yasui.data.ebay.toDetail
import com.yasui.domain.Auction
import com.yasui.domain.BuyingOption
import com.yasui.domain.Listing
import com.yasui.domain.Money
import com.yasui.domain.SellerRating
import com.yasui.domain.Spec
import com.yasui.domain.Specs
import com.yasui.domain.cheaperAlternatives
import com.yasui.domain.priceSpot
import com.yasui.domain.relevantTo
import com.yasui.domain.unitPrices
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.Test

class ListingStatsTest {
    private fun usd(v: String) = Money(BigDecimal(v), "USD")
    private fun l(id: String, total: Int, ram: Int? = null, cond: Int = 3000, auction: Boolean = false) = Listing(
        itemId = id, title = id, price = usd("$total"), shipping = usd("0"), calculatedShipping = false,
        condition = null, conditionId = cond, seller = SellerRating(null, null), locationCountry = null, imageUrl = null, url = "u",
        buyingOptions = if (auction) setOf(BuyingOption.AUCTION) else setOf(BuyingOption.FIXED_PRICE),
        categories = emptyList(), specs = Specs(ramGb = ram), auction = if (auction) Auction(usd("1"), 1, null) else null,
    )

    private val all = listOf(
        l("a", 100, ram = 8), l("b", 200, ram = 16), l("c", 300, ram = 16), l("d", 400, ram = 32), l("e", 500, ram = 16),
        l("new", 50, ram = 64, cond = 1000), l("auc", 10, ram = 64, auction = true),
    )

    @Test fun spotUsesSameConditionWithoutAuctions() {
        val s = priceSpot(all[1], all)!!
        assertEquals(5, s.count)
        assertEquals(usd("100"), s.min)
        assertEquals(usd("300"), s.median)
        assertEquals(usd("500"), s.max)
        assertEquals(BigDecimal("100"), s.belowMedian)
        assertNull(priceSpot(all[5], all), "solo 1 nuevo")
        assertNull(priceSpot(all[6], all), "subasta")
    }

    @Test fun unitPriceAndCheaperWithEqualOrBetterSpecs() {
        val u = unitPrices(all[2], all).single()
        assertEquals(Spec.RAM, u.spec)
        assertEquals(usd("18.75"), u.perGb, "300 / 16")
        assertEquals(usd("12.50"), u.medianPerGb, "12.5, 12.5, 12.5, 18.75, 31.25")
        assertEquals(listOf("b"), cheaperAlternatives(all[2], all).map { it.itemId }, "a tiene 8 GB; new y auc no son comparables")
        assertEquals(listOf("a", "b", "c", "d"), cheaperAlternatives(l("x", 450), all, max = 5).map { it.itemId }, "sin specs: solo precio")
    }

    @Test fun detailReadsImagesReturnsAndDelivery() {
        val d = Json { ignoreUnknownKeys = true }.decodeFromString<ItemDto>(
            """{"itemId":"1","title":"X","itemWebUrl":"u","price":{"value":"100","currency":"USD"},
               "image":{"imageUrl":"a"},"additionalImages":[{"imageUrl":"b"},{"imageUrl":"a"}],
               "shippingOptions":[{"shippingCost":{"value":"20","currency":"USD"},"minEstimatedDeliveryDate":"2026-11-02T08:00:00.000Z"},
                                  {"shippingCost":{"value":"5","currency":"USD"},"minEstimatedDeliveryDate":"2026-11-05T08:00:00.000Z","maxEstimatedDeliveryDate":"2026-11-09T08:00:00.000Z","importCharges":{"value":"0.00","currency":"USD"}}],
               "returnTerms":{"returnsAccepted":true,"returnPeriod":{"value":30,"unit":"DAY"},"returnShippingCostPayer":"SELLER"},
               "topRatedBuyingExperience":true}"""
        ).toDetail()!!
        assertEquals(listOf("a", "b"), d.images)
        assertEquals(30, d.returns!!.days)
        assertEquals(false, d.returns!!.buyerPays)
        assertTrue(d.deliveryFrom!! < d.deliveryTo!!, "la entrega de la opción más barata")
        assertEquals(1_793_865_600_000, d.deliveryFrom)
        assertNull(d.importCharges, "0 no es un cargo")
        assertTrue(d.topRated)
    }

    @Test fun relevantNeedsTheModelNumbersAndSkipsEmptyBoxes() {
        val gpus = listOf(l("PowerColor Red Devil RX 5700 XT 8GB", 300), l("PowerColor Red Devil RX 570 4GB", 60),
            l("BOX ONLY PowerColor Red Devil RX 5700 XT", 40), l("Sapphire Pulse RX 5700 XT", 280), l("Sapphire RX 5700 8GB", 150))
        assertEquals(listOf("PowerColor Red Devil RX 5700 XT 8GB", "Sapphire Pulse RX 5700 XT"), relevantTo("rx 5700 xt", gpus).map { it.itemId })
        assertEquals(4, relevantTo(null, gpus).size, "sin búsqueda: solo fuera las cajas")
    }
}
