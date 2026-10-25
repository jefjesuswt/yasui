package com.yasui.data.chat

import com.yasui.domain.Listing
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// Productos adjuntos al próximo mensaje del chat. El catálogo los añade
// ("preguntar al agente", selección múltiple) y el chat los consume.
// Solo en memoria: no persiste datos de eBay.
@Singleton
class ChatDraft @Inject constructor() {
    private val _attached = MutableStateFlow<List<Listing>>(emptyList())
    val attached: StateFlow<List<Listing>> = _attached.asStateFlow()

    // Sin repetidos; devuelve cuántos eran nuevos.
    fun attach(listings: List<Listing>): Int {
        var added = 0
        _attached.update { cur ->
            val ids = cur.map { it.itemId }.toHashSet()
            val fresh = listings.filter { ids.add(it.itemId) }
            added = fresh.size
            cur + fresh
        }
        return added
    }

    fun remove(itemId: String) = _attached.update { l -> l.filterNot { it.itemId == itemId } }

    fun clear() = _attached.update { emptyList() }
}
