package com.yasui.ui.search

import com.yasui.domain.BuildItem
import com.yasui.domain.Hunt
import com.yasui.domain.Listing
import com.yasui.domain.Money

// Lo que la vitrina del catálogo muestra en "Para ti".
data class ShowcaseItem(
    val itemId: String,
    val title: String,
    val imageUrl: String?,
    val url: String,
    val total: Money,
    val tag: ShowcaseTag,
)

sealed interface ShowcaseTag {
    data class Deal(val foundAt: Long) : ShowcaseTag
    data object Seen : ShowcaseTag
    data object Saved : ShowcaseTag
}

// Primero lo que encontraron las búsquedas guardadas (lo más reciente
// arriba), luego lo visto en esta sesión y lo guardado con precio fresco
// (regla de 6 h de eBay). Sin repetidos y solo con foto: es una vitrina.
fun showcase(hunts: List<Hunt>, saved: List<BuildItem>, seen: List<Listing>, now: Long): List<ShowcaseItem> {
    val deals = hunts.filter { !it.paused }.mapNotNull { it.lastMatch }
        .sortedByDescending { it.foundAt }.take(MAX_DEALS)
        .map { m -> ShowcaseItem(m.itemId, m.title, m.imageUrl, m.url, m.total, ShowcaseTag.Deal(m.foundAt)) }
    val recent = seen.mapNotNull { l ->
        (l.total ?: l.price).let { ShowcaseItem(l.itemId, l.title, l.imageUrl, l.url, it, ShowcaseTag.Seen) }
    }
    val fresh = saved.filter { now - it.pricedAt < FRESH_MS }.sortedByDescending { it.pricedAt }
        .map { ShowcaseItem(it.itemId, it.title, it.imageUrl, it.url, it.total, ShowcaseTag.Saved) }
    return (deals + recent + fresh).filter { it.imageUrl != null }.distinctBy { it.itemId }.take(MAX_ITEMS)
}

private const val MAX_DEALS = 4
private const val MAX_ITEMS = 10
private const val FRESH_MS = 6 * 60 * 60 * 1000L
