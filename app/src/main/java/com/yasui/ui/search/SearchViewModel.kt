package com.yasui.ui.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.data.AgentPrefs
import com.yasui.data.chat.ChatDraft
import com.yasui.data.ebay.EbayBrowse
import com.yasui.domain.AiScore
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.domain.BuyingOption
import com.yasui.domain.ConditionGroup
import com.yasui.domain.Listing
import com.yasui.domain.Scorer
import com.yasui.domain.SearchPage
import com.yasui.domain.SearchQuery
import com.yasui.domain.SearchSort
import com.yasui.domain.dedupe
import com.yasui.domain.scoreAll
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

data class Scoring(
    val scores: Map<String, AiScore> = emptyMap(),
    val running: Boolean = false,
    val error: ApiError? = null,
    val sortByScore: Boolean = false,
    val hideIrrelevant: Boolean = false,
)

data class SearchUiState(
    val filters: SearchFilters = SearchFilters(),
    val source: Source? = null,
    val results: Results = Results.Idle,
    val selection: Set<String> = emptySet(),
    val scoring: Scoring = Scoring(),
    val courierZip: String = "",
    val attached: Int = 0,
) {
    val selecting: Boolean get() = selection.isNotEmpty()

    // Lo que se dibuja: orden por puntaje IA y ocultar irrelevantes son locales.
    val visible: List<Listing>
        get() {
            val l = (results as? Results.Loaded)?.listings ?: return emptyList()
            val s = scoring.scores
            val shown = if (scoring.hideIrrelevant) l.filterNot { s[it.itemId]?.irrelevant == true } else l
            return if (scoring.sortByScore) shown.sortedByDescending { s[it.itemId]?.rating ?: -1.0 } else shown
        }

    val unscored: Int
        get() = (results as? Results.Loaded)?.listings?.count { it.itemId !in scoring.scores } ?: 0
}

sealed interface SearchEvent {
    data class Attached(val added: Int, val total: Int) : SearchEvent
    data class ScoreFailed(val error: ApiError) : SearchEvent
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val ebay: EbayBrowse,
    private val scorer: Scorer,
    private val draft: ChatDraft,
    agent: AgentPrefs,
    private val saved: SavedStateHandle,
) : ViewModel() {

    // El texto del buscador va en estado de Compose (síncrono): pasarlo por un
    // StateFlow combinado pierde letras al escribir rápido.
    var text by mutableStateOf(saved.get<String>(KEY_TEXT).orEmpty())
        private set

    private val ui = MutableStateFlow(SearchUiState())
    private val events = Channel<SearchEvent>(Channel.BUFFERED)
    val oneShot = events.receiveAsFlow()
    private var searchJob: Job? = null

    val state: StateFlow<SearchUiState> =
        combine(ui, agent.settings, draft.attached) { s, a, attached ->
            s.copy(courierZip = a.courierZip, attached = attached.size)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ui.value)

    fun onText(v: String) {
        text = v
        saved[KEY_TEXT] = v
    }

    fun submit() {
        val q = text.trim()
        if (q.isEmpty()) return
        load(Source.Text(q))
    }

    fun similar(to: Listing) = load(Source.Similar(to))

    // Volver de "similares" a la última búsqueda de texto.
    fun backToText() {
        val q = text.trim()
        if (q.isEmpty()) ui.update { it.copy(source = null, results = Results.Idle) } else load(Source.Text(q))
    }

    fun retry() = ui.value.source?.let { load(it) }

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
        val picked = s.visible.filter { it.itemId in s.selection }
        attach(picked)
        clearSelection()
    }

    fun askAgent(l: Listing) = attach(listOf(l))

    // Puntúa con IA lo cargado que aún no tiene puntaje.
    fun scoreLoaded() {
        val s = ui.value
        val listings = (s.results as? Results.Loaded)?.listings?.filter { it.itemId !in s.scoring.scores } ?: return
        if (listings.isEmpty() || s.scoring.running) return
        val query = when (val src = s.source) {
            is Source.Text -> src.q
            is Source.Similar -> "Something similar to: ${src.to.title}"
            null -> return
        }
        ui.update { it.copy(scoring = it.scoring.copy(running = true, error = null)) }
        viewModelScope.launch {
            val results = scorer.scoreAll(query, listings)
            val ok = results.mapNotNull { (id, r) -> (r as? ApiResult.Ok)?.let { id to it.value } }.toMap()
            val firstError = results.values.filterIsInstance<ApiResult.Err>().firstOrNull()?.error
            ui.update {
                it.copy(
                    scoring = it.scoring.copy(
                        scores = it.scoring.scores + ok,
                        running = false,
                        error = firstError,
                        sortByScore = it.scoring.sortByScore || ok.isNotEmpty(),
                    )
                )
            }
            firstError?.let { events.send(SearchEvent.ScoreFailed(it)) }
        }
    }

    fun toggleSortByScore() = ui.update { it.copy(scoring = it.scoring.copy(sortByScore = !it.scoring.sortByScore)) }
    fun toggleHideIrrelevant() = ui.update { it.copy(scoring = it.scoring.copy(hideIrrelevant = !it.scoring.hideIrrelevant)) }

    private fun attach(listings: List<Listing>) {
        if (listings.isEmpty()) return
        val added = draft.attach(listings)
        events.trySend(SearchEvent.Attached(added, draft.attached.value.size))
    }

    private fun updateFilters(f: (SearchFilters) -> SearchFilters) {
        ui.update { it.copy(filters = f(it.filters)) }
        (ui.value.source as? Source.Text)?.let { load(it) }
    }

    // Nueva fuente: resultados, selección y puntajes empiezan de cero.
    private fun load(source: Source) {
        searchJob?.cancel()
        ui.update { it.copy(source = source, results = Results.Loading, selection = emptySet(), scoring = Scoring()) }
        searchJob = viewModelScope.launch {
            val r: ApiResult<SearchPage> = when (source) {
                is Source.Text -> ebay.search(ui.value.filters.toQuery(source.q))
                is Source.Similar -> ebay.searchSimilar(source.to, ui.value.filters.toQuery(""))
            }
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
