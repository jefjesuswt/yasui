package com.yasui

import com.yasui.domain.Build
import com.yasui.domain.choices
import com.yasui.domain.inUse
import com.yasui.domain.changes
import com.yasui.domain.budgetStatus
import com.yasui.domain.BudgetStatus
import com.yasui.domain.BuildEdit
import com.yasui.domain.BuildOp
import com.yasui.domain.Listing
import com.yasui.domain.MAX_SLOT_ITEMS
import com.yasui.domain.Money
import com.yasui.domain.SellerRating
import com.yasui.domain.Specs
import com.yasui.domain.isStale
import com.yasui.domain.edit
import com.yasui.domain.refreshed
import com.yasui.domain.savedBuild
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class BuildTest {
    private fun listing(id: String, usd: String) = Listing(
        itemId = id, title = "Item $id", price = Money(BigDecimal(usd), "USD"), shipping = Money(BigDecimal.ZERO, "USD"),
        calculatedShipping = false, condition = "Used", conditionId = 3000, seller = SellerRating(99.0, 100),
        locationCountry = "US", imageUrl = null, url = "https://ebay.com/itm/$id", buyingOptions = emptySet(),
        categories = emptyList(), specs = Specs(),
    )
    private fun ok(r: BuildEdit) = (r as BuildEdit.Ok)
    private fun usd(v: String) = Money(BigDecimal(v), "USD")

    @Test fun createAddChooseAndTotals() {
        val r = ok(emptyList<Build>().edit(null, listOf(
            BuildOp.Create("PC gamer", BigDecimal("900")),
            BuildOp.AddItem("CPU", listing("c1", "150")),
            BuildOp.AddItem("CPU", listing("c2", "120")),
            BuildOp.AddItem("GPU", listing("g1", "300"), note = "16 GB"),
        ), now = 1, newId = { "b1" }))
        val b = r.build
        assertEquals(usd("450"), b.total, "sin elegido cuenta el primero de cada parte")
        val chose = ok(r.builds.edit("b1", listOf(BuildOp.Choose("cpu", "c2")), 2) { "x" }).build
        assertEquals(usd("420"), chose.total, "la parte se encuentra sin importar mayúsculas")
        assertEquals("16 GB", chose.slots[1].items[0].note)
        assertEquals(usd("900"), chose.budget)
    }

    @Test fun packsHaveTheirOwnTotalsAndSurviveRemovals() {
        val base = ok(emptyList<Build>().edit(null, listOf(
            BuildOp.Create("PC"),
            BuildOp.AddItem("CPU", listing("c1", "150")), BuildOp.AddItem("CPU", listing("c2", "120")),
            BuildOp.AddItem("GPU", listing("g1", "300")), BuildOp.AddItem("GPU", listing("g2", "200")),
            BuildOp.SetPack("Económico", mapOf("CPU" to "c2", "GPU" to "g2")),
        ), 1) { "b" })
        val pack = base.build.packs.single()
        assertEquals(usd("320"), base.build.total(pack))
        val removed = ok(base.builds.edit("b", listOf(BuildOp.RemoveItem("GPU", "g2")), 2) { "x" }).build
        assertEquals(mapOf("CPU" to "c2"), removed.packs.single().picks, "la elección borrada sale del pack")
        assertEquals(usd("420"), removed.total(removed.packs.single()), "la parte sin elección usa el elegido")
    }

    @Test fun batchIsAllOrNothingAndLimitsHold() {
        val base = ok(emptyList<Build>().edit(null, listOf(BuildOp.Create("PC"), BuildOp.AddItem("CPU", listing("c1", "1"))), 1) { "b" }).builds
        assertIs<BuildEdit.Rejected>(base.edit("b", listOf(BuildOp.AddItem("RAM", listing("r1", "1")), BuildOp.Choose("RAM", "nope")), 2) { "x" })
        assertIs<BuildEdit.Rejected>(base.edit(null, listOf(BuildOp.Rename("x")), 2) { "x" }, "sin build_id hace falta create")
        assertIs<BuildEdit.Rejected>(base.edit("b", listOf(BuildOp.SetPack("A", mapOf("GPU" to "c1"))), 2) { "x" })
        val full = (1..MAX_SLOT_ITEMS).fold(base) { acc, k -> ok(acc.edit("b", listOf(BuildOp.AddItem("RAM", listing("r$k", "1"))), 2) { "x" }).builds }
        assertIs<BuildEdit.Rejected>(full.edit("b", listOf(BuildOp.AddItem("RAM", listing("r99", "1"))), 3) { "x" })
        val again = ok(full.edit("b", listOf(BuildOp.AddItem("RAM", listing("r1", "5"))), 3) { "x" }).build
        assertEquals(usd("5"), again.slots[1].items[0].total, "el mismo anuncio se actualiza, no se duplica")
    }

    @Test fun savedOnlyAddsAndRemoves() {
        val saved = listOf(savedBuild("s", 0))
        val r = ok(saved.edit("s", listOf(BuildOp.AddItem("whatever", listing("a", "10"))), 1) { "x" }).build
        assertEquals("Saved", r.slots.single().name)
        assertIs<BuildEdit.Rejected>(saved.edit("s", listOf(BuildOp.SetPack("A", emptyMap())), 1) { "x" })
        val empty = ok(listOf(r).edit("s", listOf(BuildOp.RemoveItem("Saved", "a")), 2) { "x" }).build
        assertEquals(1, empty.slots.size, "Guardados conserva su parte vacía")
    }

    @Test fun refreshUpdatesPricesAndDropsEnded() {
        val b = ok(emptyList<Build>().edit(null, listOf(
            BuildOp.Create("PC"), BuildOp.AddItem("CPU", listing("c1", "150")), BuildOp.AddItem("GPU", listing("g1", "300")),
            BuildOp.Choose("GPU", "g1"),
        ), 0) { "b" }).build
        val day = 24 * 60 * 60 * 1000L
        assertTrue(b.isStale(day))
        val r = b.refreshed(mapOf("c1" to listing("c1", "140")), ended = setOf("g1"), now = day)
        assertEquals(listOf("CPU"), r.slots.map { it.name }, "la parte que quedó vacía sale")
        assertEquals(usd("140"), r.total)
        assertEquals(day, r.slots[0].items[0].pricedAt)
        assertNull(r.budget)
    }

    @Test fun statusPackChangesAndScores() {
        assertEquals(BudgetStatus.NONE, budgetStatus(usd("10"), null))
        assertEquals(BudgetStatus.OK, budgetStatus(usd("80"), usd("100")))
        assertEquals(BudgetStatus.NEAR, budgetStatus(usd("90"), usd("100")), "90 % ya es cerca")
        assertEquals(BudgetStatus.OVER, budgetStatus(usd("100.01"), usd("100")))
        val b = ok(emptyList<Build>().edit(null, listOf(
            BuildOp.Create("PC"),
            BuildOp.AddItem("CPU", listing("c1", "150"), score = 8.6), BuildOp.AddItem("CPU", listing("c2", "120")),
            BuildOp.AddItem("GPU", listing("g1", "300")),
            BuildOp.SetPack("Ahorro", mapOf("CPU" to "c2", "GPU" to "g1")),
        ), 1) { "b" }).build
        val c = b.changes(b.packs.single()).single()
        assertEquals("CPU", c.slot)
        assertEquals(BigDecimal("-30"), c.delta, "el pack ahorra 30 en CPU; la GPU no cambia")
        assertEquals(false, b.inUse(b.packs.single()))
        assertEquals(8.6, b.slots[0].items[0].score)
        assertEquals(mapOf("CPU" to "c1", "GPU" to "g1"), b.choices())
    }
}
