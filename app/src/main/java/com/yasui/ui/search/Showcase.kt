package com.yasui.ui.search

import com.yasui.domain.BuildItem
import com.yasui.domain.Hunt
import com.yasui.domain.Listing
import com.yasui.domain.Money

// Una tarjeta de la vitrina del catálogo. `foundAt`: cuándo la encontró una
// búsqueda guardada (solo en ofertas).
data class ShowcaseItem(
    val itemId: String,
    val title: String,
    val imageUrl: String?,
    val url: String,
    val total: Money,
    val foundAt: Long? = null,
)

// Filas de la vitrina, cada una con foto: es lo que se ve.
data class Showcase(
    val deals: List<ShowcaseItem> = emptyList(),
    val seen: List<ShowcaseItem> = emptyList(),
    val saved: List<ShowcaseItem> = emptyList(),
) {
    val isEmpty: Boolean get() = deals.isEmpty() && seen.isEmpty() && saved.isEmpty()
}

// Ofertas de las búsquedas guardadas activas (la más reciente primero), lo
// visto en esta sesión (solo memoria) y lo guardado con precio fresco (regla
// de 6 h de eBay). Lo que ya sale como oferta no se repite abajo.
fun showcase(hunts: List<Hunt>, saved: List<BuildItem>, seen: List<Listing>, now: Long): Showcase {
    val deals = hunts.filter { !it.paused }.mapNotNull { it.lastMatch }.sortedByDescending { it.foundAt }
        .map { ShowcaseItem(it.itemId, it.title, it.imageUrl, it.url, it.total, it.foundAt) }
        .filter { it.imageUrl != null }.distinctBy { it.itemId }.take(MAX_ROW)
    val shown = deals.map { it.itemId }.toSet()
    val recent = seen.filter { it.imageUrl != null && it.itemId !in shown }
        .map { ShowcaseItem(it.itemId, it.title, it.imageUrl, it.url, it.total ?: it.price) }.take(MAX_ROW)
    val fresh = saved.filter { now - it.pricedAt < FRESH_MS && it.imageUrl != null && it.itemId !in shown }
        .sortedByDescending { it.pricedAt }
        .map { ShowcaseItem(it.itemId, it.title, it.imageUrl, it.url, it.total) }.take(MAX_ROW)
    return Showcase(deals, recent, fresh)
}

private const val MAX_ROW = 10
private const val FRESH_MS = 6 * 60 * 60 * 1000L
