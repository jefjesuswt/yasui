package com.yasui.ui.search

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.data.AgentPrefs
import com.yasui.domain.BuildEdit
import com.yasui.data.builds.BuildStore
import kotlinx.coroutines.flow.map
import com.yasui.domain.Money
import com.yasui.domain.HuntRule
import com.yasui.domain.HuntQuery
import com.yasui.domain.BuildOp
import com.yasui.domain.BuildKind
import com.yasui.domain.Build
import com.yasui.data.hunts.HuntStore
import com.yasui.data.AppearanceRepository
import com.yasui.data.SearchHistory
import com.yasui.data.chat.ChatDraft
import com.yasui.data.chat.RecentListings
import com.yasui.data.chat.CatalogResults
import com.yasui.data.chat.PhotoInput
import android.net.Uri
import com.yasui.data.ebay.EbayBrowse
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.domain.BuyingOption
import com.yasui.domain.CatalogLayout
import com.yasui.domain.ConditionGroup
import com.yasui.domain.Listing
import com.yasui.domain.SearchPage
import com.yasui.domain.SearchQuery
import com.yasui.domain.SearchSort
import com.yasui.domain.dedupe
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchFilters(
    val conditions: Set<ConditionGroup> = emptySet(),
    val buyNowOnly: Boolean = false,
    val freeShipping: Boolean = false,
    val priceMin: BigDecimal? = null,
    val priceMax: BigDecimal? = null,
    val sort: SearchSort = SearchSort.BEST_MATCH,
) {
    val active: Int
        get() = conditions.size + listOf(buyNowOnly, freeShipping, priceMin != null || priceMax != null).count { it }
}

// Pura: texto + filtros → consulta a eBay.
fun SearchFilters.toQuery(q: String, offset: Int = 0, limit: Int = PAGE_SIZE) = SearchQuery(
    q = q.trim(),
    priceMin = priceMin,
    priceMax = priceMax,
    conditions = conditions,
    buyingOptions = if (buyNowOnly) setOf(BuyingOption.FIXED_PRICE) else emptySet(),
    freeShipping = freeShipping,
    sort = sort,
    limit = limit,
    offset = offset,
)

const val PAGE_SIZE = 50

// De dónde salen los resultados: una búsqueda de texto o "similares a".
sealed interface Source {
    data class Text(val q: String) : Source
    data class Similar(val to: Listing) : Source
    // Foto del usuario (cámara o galería), ya reducida; solo en memoria.
    class Photo(val image: ByteArray) : Source
}

sealed interface Results {
    data object Idle : Results
    data object Loading : Results
    data class Failed(val error: ApiError) : Results
    data class Loaded(
        val listings: List<Listing>,
        val total: Int,
        val loadingMore: Boolean = false,
        val moreError: ApiError? = null,
        // Similares no pagina (search_by_image devuelve un lote).
        val pageable: Boolean = true,
    ) : Results {
        val endReached: Boolean get() = !pageable || listings.size >= total
    }
}

data class SearchUiState(
    val filters: SearchFilters = SearchFilters(),
    val source: Source? = null,
    val results: Results = Results.Idle,
    val selection: Set<String> = emptySet(),
    val recent: List<String> = emptyList(),
    // Vitrina del inicio: ofertas de las búsquedas guardadas, lo visto y lo guardado.
    val showcase: Showcase = Showcase(),
    val now: Long = 0,
    val courierZip: String = "",
    val showAuctions: Boolean = false,
    val attached: Int = 0,
    val layout: CatalogLayout = CatalogLayout.GRID,
) {
    val selecting: Boolean get() = selection.isNotEmpty()
    val listings: List<Listing> get() = (results as? Results.Loaded)?.listings.orEmpty()
}

sealed interface SearchEvent {
    data class Attached(val added: Int, val total: Int) : SearchEvent
    // Guardado en la lista Guardados; `full` = no cupo (6 por parte).
    data class Saved(val full: Boolean) : SearchEvent
    data class AddedToBudget(val buildId: String, val name: String) : SearchEvent
    data object BudgetFull : SearchEvent
    data class HuntCreated(val id: String) : SearchEvent
    data object HuntsFull : SearchEvent
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val ebay: EbayBrowse,
    private val draft: ChatDraft,
    private val recentListings: RecentListings,
    private val catalog: CatalogResults,
    private val photos: PhotoInput,
    private val history: SearchHistory,
    private val appearance: AppearanceRepository,
    private val builds: BuildStore,
    private val hunts: HuntStore,
    agent: AgentPrefs,
    private val saved: SavedStateHandle,
) : ViewModel() {

    // Campo del buscador: estado de Compose (síncrono). Pasarlo por un
    // StateFlow combinado perdía letras al escribir rápido.
    val query = TextFieldState(saved.get<String>(KEY_TEXT).orEmpty())

    private val ui = MutableStateFlow(SearchUiState())
    private val events = Channel<SearchEvent>(Channel.BUFFERED)
    val oneShot = events.receiveAsFlow()
    private var searchJob: Job? = null

    val state: StateFlow<SearchUiState> =
        combine(
            combine(ui, recentListings.items, hunts.hunts, builds.builds) { s, seen, h, b ->
                val now = System.currentTimeMillis()
                val saved = b?.firstOrNull { it.kind == BuildKind.SAVED }?.items.orEmpty()
                s.copy(showcase = showcase(h.orEmpty(), saved, seen, now), now = now)
            },
            agent.settings, draft.attached, history.recent, appearance.appearance,
        ) { s, a, attached, recent, look ->
            s.copy(courierZip = a.courierZip, showAuctions = a.showAuctions, attached = attached.size, recent = recent, layout = look.catalogLayout)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ui.value)

    init {
        viewModelScope.launch {
            hunts.load()
            builds.load()
        }
        // El detalle compara con lo que hay en pantalla y puede pedir "similares".
        viewModelScope.launch { ui.collect { s -> catalog.publish((s.source as? Source.Text)?.q, s.listings) } }
        viewModelScope.launch { catalog.similar.collect { l -> if (l != null) { catalog.similarHandled(); similar(l) } } }
    }

    // Desde el teclado, el historial o una sugerencia.
    fun search(text: String = query.text.toString()) {
        val q = text.trim()
        if (q.isEmpty()) return
        query.setTextAndPlaceCursorAtEnd(q)
        saved[KEY_TEXT] = q
        viewModelScope.launch { history.add(q) }
        load(Source.Text(q))
    }

    fun similar(to: Listing) = load(Source.Similar(to))

    fun searchPhoto(uri: Uri) {
        viewModelScope.launch { photos.jpeg(uri)?.let { load(Source.Photo(it)) } }
    }

    fun cameraUri(): Uri = photos.cameraUri()

    fun searchCameraPhoto() = searchPhoto(photos.cameraUri())

    // Volver de "similares" a la última búsqueda de texto.
    fun backToText() {
        val q = query.text.trim().toString()
        if (q.isEmpty()) ui.update { it.copy(source = null, results = Results.Idle) } else load(Source.Text(q))
    }

    fun retry() = ui.value.source?.let { load(it) }

    fun toggleLayout() = viewModelScope.launch {
        appearance.setCatalogLayout(
            if (state.value.layout == CatalogLayout.GRID) CatalogLayout.LIST else CatalogLayout.GRID
        )
    }

    fun forgetRecent(q: String) = viewModelScope.launch { history.remove(q) }
    fun clearRecent() = viewModelScope.launch { history.clear() }

    // Filtros: cada cambio relanza la búsqueda de texto actual.
    fun toggleCondition(c: ConditionGroup) = updateFilters {
        it.copy(conditions = if (c in it.conditions) it.conditions - c else it.conditions + c)
    }

    fun toggleBuyNow() = updateFilters { it.copy(buyNowOnly = !it.buyNowOnly) }
    fun toggleFreeShipping() = updateFilters { it.copy(freeShipping = !it.freeShipping) }
    fun setSort(s: SearchSort) = updateFilters { it.copy(sort = s) }
    fun setPrice(min: BigDecimal?, max: BigDecimal?) = updateFilters { it.copy(priceMin = min, priceMax = max) }
    fun clearFilters() = updateFilters { SearchFilters() }

    fun loadMore() {
        val s = ui.value
        val r = s.results as? Results.Loaded ?: return
        val src = s.source as? Source.Text ?: return
        if (r.loadingMore || r.endReached) return
        ui.update { it.copy(results = r.copy(loadingMore = true, moreError = null)) }
        searchJob = viewModelScope.launch {
            val page = ebay.search(s.filters.toQuery(src.q, offset = r.listings.size))
            ui.update { cur ->
                val now = cur.results as? Results.Loaded ?: return@update cur
                when (page) {
                    is ApiResult.Ok -> cur.copy(
                        results = now.copy(
                            listings = dedupe(listOf(now.listings, page.value.listings)),
                            total = page.value.total,
                            loadingMore = false,
                            // Página vacía: eBay no tiene más aunque `total` diga otra cosa.
                            pageable = page.value.listings.isNotEmpty(),
                        )
                    )
                    is ApiResult.Err -> cur.copy(results = now.copy(loadingMore = false, moreError = page.error))
                }
            }
        }
    }

    // Selección múltiple (mantener pulsado).
    fun toggleSelect(itemId: String) = ui.update {
        it.copy(selection = if (itemId in it.selection) it.selection - itemId else it.selection + itemId)
    }

    fun clearSelection() = ui.update { it.copy(selection = emptySet()) }

    fun sendSelectionToChat() {
        val s = ui.value
        attach(s.listings.filter { it.itemId in s.selection })
        clearSelection()
    }

    fun askAgent(l: Listing) = attach(listOf(l))

    // Presupuestos para la hoja "Agregar a presupuesto".
    val budgets: StateFlow<List<Build>> = builds.builds.map { all -> all.orEmpty().filter { it.kind == BuildKind.PROJECT }.sortedByDescending { it.updatedAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun loadBudgets() {
        viewModelScope.launch { builds.load() }
    }

    fun addToBudget(l: Listing, buildId: String, slot: String) {
        viewModelScope.launch {
            when (val r = builds.edit(buildId, listOf(BuildOp.AddItem(slot, l)))) {
                is BuildEdit.Ok -> events.trySend(SearchEvent.AddedToBudget(r.build.id, r.build.name))
                is BuildEdit.Rejected -> events.trySend(SearchEvent.BudgetFull)
            }
        }
    }

    // "Vigilar": el título como búsqueda y el total de hoy como objetivo.
    fun hunt(l: Listing) = createHunt(l.title, HuntQuery(l.title), HuntRule.AtOrBelow(l.total ?: l.price))

    // "Vigilar esta búsqueda": el texto y los filtros; el precio máximo, si hay, es el objetivo.
    fun huntSearch() {
        val q = (ui.value.source as? Source.Text)?.q ?: return
        val f = ui.value.filters
        val query = HuntQuery(
            q, conditions = f.conditions, freeShipping = f.freeShipping,
            buyingOptions = if (f.buyNowOnly) setOf(BuyingOption.FIXED_PRICE) else emptySet(),
        )
        createHunt(q, query, f.priceMax?.let { HuntRule.AtOrBelow(Money(it, "USD")) } ?: HuntRule.CheaperThan(80))
    }

    private fun createHunt(name: String, query: HuntQuery, rule: HuntRule) {
        viewModelScope.launch {
            val h = hunts.create(name, query, rule)
            events.trySend(if (h == null) SearchEvent.HuntsFull else SearchEvent.HuntCreated(h.id))
        }
    }

    fun save(l: Listing) {
        viewModelScope.launch { events.trySend(SearchEvent.Saved(full = builds.save(l) is BuildEdit.Rejected)) }
    }

    private fun attach(listings: List<Listing>) {
        if (listings.isEmpty()) return
        val added = draft.attach(listings)
        events.trySend(SearchEvent.Attached(added, draft.attached.value.size))
    }

    private fun updateFilters(f: (SearchFilters) -> SearchFilters) {
        ui.update { it.copy(filters = f(it.filters)) }
        ui.value.source?.let { load(it) }
    }

    // Nueva fuente: resultados y selección empiezan de cero.
    private fun load(source: Source) {
        searchJob?.cancel()
        ui.update { it.copy(source = source, results = Results.Loading, selection = emptySet()) }
        searchJob = viewModelScope.launch {
            val r: ApiResult<SearchPage> = when (source) {
                is Source.Text -> ebay.search(ui.value.filters.toQuery(source.q))
                is Source.Similar -> ebay.searchSimilar(source.to, ui.value.filters.toQuery(""))
                is Source.Photo -> ebay.searchByImage(source.image, ui.value.filters.toQuery(""))
            }
            if (r is ApiResult.Ok) recentListings.seen(r.value.listings.take(6))
            ui.update {
                it.copy(
                    results = when (r) {
                        // Por foto, eBay da un total sin sentido (cientos de miles): cuenta lo traído.
                        is ApiResult.Ok -> Results.Loaded(
                            r.value.listings,
                            if (source is Source.Text) r.value.total else r.value.listings.size,
                            pageable = source is Source.Text,
                        )
                        is ApiResult.Err -> Results.Failed(r.error)
                    }
                )
            }
        }
    }

    private companion object {
        const val KEY_TEXT = "text"
    }
}
