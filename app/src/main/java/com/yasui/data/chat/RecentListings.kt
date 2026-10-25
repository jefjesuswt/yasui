package com.yasui.data.chat

import com.yasui.domain.Listing
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// Últimos anuncios vistos en el catálogo, para adjuntarlos desde el chat sin
// volver a buscar. Solo memoria (no se persisten datos de eBay).
@Singleton
class RecentListings @Inject constructor() {
    private val _items = MutableStateFlow<List<Listing>>(emptyList())
    val items: StateFlow<List<Listing>> = _items.asStateFlow()

    fun seen(listings: List<Listing>) = _items.update { cur ->
        val ids = listings.map { it.itemId }.toHashSet()
        (listings + cur.filterNot { it.itemId in ids }).take(MAX)
    }

    private companion object {
        const val MAX = 12
    }
}
