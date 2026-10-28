package com.yasui.data.chat

import com.yasui.domain.Listing
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Lo que el catálogo tiene en pantalla, para que el detalle de un anuncio lo
// compare con su búsqueda. Solo memoria (no se persisten datos de eBay).
@Singleton
class CatalogResults @Inject constructor() {
    data class Snapshot(val query: String? = null, val listings: List<Listing> = emptyList())

    private val _current = MutableStateFlow(Snapshot())
    val current: StateFlow<Snapshot> = _current.asStateFlow()

    fun publish(query: String?, listings: List<Listing>) {
        _current.value = Snapshot(query, listings)
    }

    // "Ver similares" desde el detalle: el catálogo lo recoge al volver.
    private val _similar = MutableStateFlow<Listing?>(null)
    val similar: StateFlow<Listing?> = _similar.asStateFlow()

    fun requestSimilar(l: Listing) {
        _similar.value = l
    }

    fun similarHandled() {
        _similar.value = null
    }
}
