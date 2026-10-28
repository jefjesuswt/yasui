package com.yasui.domain

import java.math.BigDecimal
import java.math.RoundingMode

// Estadísticas del detalle de un anuncio, calculadas en el momento contra los
// resultados de la búsqueda actual. Nunca se guardan (licencia de eBay: nada
// de historial de precios).

// Dónde cae el total frente a los comparables (misma condición, sin
// subastas, misma moneda; incluye al propio anuncio).
data class PriceSpot(val min: Money, val median: Money, val max: Money, val value: Money, val count: Int) {
    // Positivo = más barato que la mediana.
    val belowMedian: BigDecimal get() = median.amount - value.amount
}

// $ por GB de una spec frente a la mediana de los que la informan.
data class UnitPrice(val spec: Spec, val perGb: Money, val medianPerGb: Money, val count: Int)

enum class Spec { RAM, STORAGE }

// Solo lo que de verdad es lo buscado: cada término con números de la
// búsqueda ("5700", "m920q") tiene que estar en el título, y fuera las cajas
// vacías. Sin esto, "rx 5700 xt" compara contra una RX 470.
// ponytail: heurística de texto; Jev decide la relevancia fina.
fun relevantTo(query: String?, all: List<Listing>): List<Listing> {
    val models = query.orEmpty().lowercase().split(Regex("[^a-z0-9]+")).filter { t -> t.any(Char::isDigit) || t in TIERS }
    return all.filter { l ->
        val title = l.title.lowercase()
        val words = title.split(Regex("[^a-z0-9]+")).toSet()
        models.all { if (it in TIERS) it in words else it in title } && JUNK.none { it in title }
    }
}

private val JUNK = listOf("box only", "empty box")
// Sufijos que cambian el modelo: "5700" no es "5700 xt".
private val TIERS = setOf("xt", "ti", "super")

fun comparables(l: Listing, all: List<Listing>): List<Listing> {
    val t = l.total ?: return emptyList()
    if (l.auctionOnly) return emptyList()
    val group = conditionGroupOf(l.conditionId)
    return (all.filter { it.itemId != l.itemId } + l).filter {
        !it.auctionOnly && it.total?.currency == t.currency && conditionGroupOf(it.conditionId) == group
    }
}

fun priceSpot(l: Listing, all: List<Listing>): PriceSpot? {
    val c = comparables(l, all)
    if (c.size < MIN_SPOT) return null
    val totals = c.map { it.total!!.amount }.sorted()
    val cur = l.total!!.currency
    return PriceSpot(Money(totals.first(), cur), Money(median(totals), cur), Money(totals.last(), cur), l.total!!, c.size)
}

fun unitPrices(l: Listing, all: List<Listing>): List<UnitPrice> {
    val c = comparables(l, all)
    val cur = l.total?.currency ?: return emptyList()
    return Spec.entries.mapNotNull { spec ->
        val gb = l.specs.gb(spec) ?: return@mapNotNull null
        val per = c.mapNotNull { o -> o.specs.gb(spec)?.let { g -> o.total!!.amount.divide(BigDecimal(g), 4, RoundingMode.HALF_UP) } }
        if (per.size < MIN_SPOT) return@mapNotNull null
        UnitPrice(spec, Money(l.total!!.amount.divide(BigDecimal(gb), 2, RoundingMode.HALF_UP), cur), Money(median(per.sorted()).setScale(2, RoundingMode.HALF_UP), cur), per.size)
    }
}

// Más baratos con specs iguales o mejores (las que este anuncio informa).
fun cheaperAlternatives(l: Listing, all: List<Listing>, max: Int = 3): List<Listing> {
    val t = l.total?.amount ?: return emptyList()
    return comparables(l, all).filter { o ->
        o.itemId != l.itemId && o.total!!.amount < t &&
            Spec.entries.all { s -> l.specs.gb(s)?.let { need -> (o.specs.gb(s) ?: 0) >= need } ?: true }
    }.sortedBy { it.total!!.amount }.take(max)
}

private fun Specs.gb(s: Spec): Int? = when (s) {
    Spec.RAM -> ramGb
    Spec.STORAGE -> storageGb
}?.takeIf { it > 0 }

private fun median(sorted: List<BigDecimal>): BigDecimal {
    val n = sorted.size
    return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]).divide(BigDecimal(2), 2, RoundingMode.HALF_UP)
}

const val MIN_SPOT = 5
