package com.yasui.ui.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.data.builds.BuildStore
import com.yasui.data.chat.CatalogResults
import com.yasui.data.chat.ChatDraft
import com.yasui.data.ebay.EbayBrowse
import com.yasui.data.ebay.ItemDetail
import com.yasui.data.hunts.HuntStore
import com.yasui.domain.AiScore
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.domain.Build
import com.yasui.domain.BuildEdit
import com.yasui.domain.BuildKind
import com.yasui.domain.BuildOp
import com.yasui.domain.HuntQuery
import com.yasui.domain.HuntRule
import com.yasui.domain.Listing
import com.yasui.domain.PriceSpot
import com.yasui.domain.Scorer
import com.yasui.domain.ebayLinkIn
import com.yasui.domain.SearchQuery
import com.yasui.domain.UnitPrice
import com.yasui.domain.cheaperAlternatives
import com.yasui.domain.goodPrices
import com.yasui.domain.priceSpot
import com.yasui.domain.relevantTo
import com.yasui.domain.unitPrices
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface DetailState {
    data object Loading : DetailState
    data class Ready(val detail: ItemDetail) : DetailState
    data class Failed(val error: ApiError) : DetailState
    // Se compartió algo que no es un enlace de eBay.
    data object NotEbay : DetailState
}

sealed interface ScoreState {
    data object Idle : ScoreState
    data object Loading : ScoreState
    data class Ready(val score: AiScore) : ScoreState
    data class Failed(val error: ApiError) : ScoreState
}

// `listing`: el del detalle si ya llegó (precio fresco), si no el del catálogo.
// Las estadísticas son contra la búsqueda actual y solo viven en memoria.
data class ListingUiState(
    val listing: Listing? = null,
    val detail: DetailState = DetailState.Loading,
    val query: String? = null,
    val spot: PriceSpot? = null,
    val units: List<UnitPrice> = emptyList(),
    val cheaper: List<Listing> = emptyList(),
    val cheaperThan: Int? = null,
    val score: ScoreState = ScoreState.Idle,
)

@HiltViewModel
class ListingViewModel @Inject constructor(
    private val ebay: EbayBrowse,
    private val catalog: CatalogResults,
    private val scorer: Scorer,
    private val builds: BuildStore,
    private val hunts: HuntStore,
    private val draft: ChatDraft,
    saved: SavedStateHandle,
) : ViewModel() {
    // Desde el catálogo llega el id; desde "Compartir" de la app de eBay, el texto con el enlace.
    private var itemId: String = saved.get<String>("id").orEmpty()
    private val shared: String? = saved.get<String>("link")
    // Con qué comparar: lo del catálogo si el anuncio está ahí; si no, una
    // búsqueda corta por su título (solo memoria, como el catálogo).
    private var pool: List<Listing> = emptyList()
    private val ui = MutableStateFlow(ListingUiState())
    val state: StateFlow<ListingUiState> = ui.asStateFlow()

    private val events = Channel<SearchEvent>(Channel.BUFFERED)
    val oneShot = events.receiveAsFlow()

    val budgets: StateFlow<List<Build>> = builds.builds.map { all -> all.orEmpty().filter { it.kind == BuildKind.PROJECT }.sortedByDescending { it.updatedAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        val snap = catalog.current.value
        if (snap.listings.any { it.itemId == itemId }) {
            pool = snap.listings
            ui.update { it.copy(query = snap.query) }
            show(snap.listings.first { it.itemId == itemId })
        }
        load()
    }

    fun load() {
        val link = shared?.let(::ebayLinkIn)
        if (itemId.isEmpty() && link == null) {
            ui.update { it.copy(detail = DetailState.NotEbay) }
            return
        }
        ui.update { it.copy(detail = DetailState.Loading) }
        viewModelScope.launch {
            when (val r = if (itemId.isEmpty()) ebay.sharedItem(link!!) else ebay.getItem(itemId)) {
                is ApiResult.Ok -> {
                    itemId = r.value.listing.itemId
                    ui.update { it.copy(detail = DetailState.Ready(r.value)) }
                    show(r.value.listing)
                    if (pool.isEmpty()) compareByTitle(r.value.listing)
                }
                is ApiResult.Err -> ui.update { it.copy(detail = DetailState.Failed(r.error)) }
            }
        }
    }

    // ponytail: las primeras palabras del título como búsqueda; un título raro da pocos comparables.
    private suspend fun compareByTitle(l: Listing) {
        val q = l.title.substringBefore('(').trim().split(Regex("\\s+")).take(TITLE_WORDS).joinToString(" ")
        val r = ebay.search(SearchQuery(q, limit = COMPARE_LIMIT)) as? ApiResult.Ok ?: return
        pool = r.value.listings
        ui.update { it.copy(query = q) }
        ui.value.listing?.let(::show)
    }

    private fun show(l: Listing) {
        val all = relevantTo(ui.value.query, pool)
        ui.update {
            it.copy(
                listing = l,
                spot = priceSpot(l, all),
                units = unitPrices(l, all),
                cheaper = cheaperAlternatives(l, all),
                cheaperThan = goodPriceShare(l, all),
            )
        }
    }

    // Jev cuesta saldo: solo si el usuario lo pide. Sin búsqueda, el título.
    fun score() {
        val l = ui.value.listing ?: return
        if (ui.value.score is ScoreState.Loading) return
        ui.update { it.copy(score = ScoreState.Loading) }
        viewModelScope.launch {
            val r = scorer.score(ui.value.query ?: l.title, l)
            ui.update { it.copy(score = if (r is ApiResult.Ok) ScoreState.Ready(r.value) else ScoreState.Failed((r as ApiResult.Err).error)) }
        }
    }

    fun save() {
        val l = ui.value.listing ?: return
        viewModelScope.launch { events.trySend(SearchEvent.Saved(full = builds.save(l) is BuildEdit.Rejected)) }
    }

    fun loadBudgets() {
        viewModelScope.launch { builds.load() }
    }

    fun addToBudget(buildId: String, slot: String) {
        val l = ui.value.listing ?: return
        viewModelScope.launch {
            when (val r = builds.edit(buildId, listOf(BuildOp.AddItem(slot, l)))) {
                is BuildEdit.Ok -> events.trySend(SearchEvent.AddedToBudget(r.build.id, r.build.name))
                is BuildEdit.Rejected -> events.trySend(SearchEvent.BudgetFull)
            }
        }
    }

    fun hunt() {
        val l = ui.value.listing ?: return
        viewModelScope.launch {
            val h = hunts.create(l.title, HuntQuery(l.title), HuntRule.AtOrBelow(l.total ?: l.price))
            events.trySend(if (h == null) SearchEvent.HuntsFull else SearchEvent.HuntCreated(h.id))
        }
    }

    fun similar() {
        ui.value.listing?.let(catalog::requestSimilar)
    }

    fun askAgent() {
        val l = ui.value.listing ?: return
        val added = draft.attach(listOf(l))
        events.trySend(SearchEvent.Attached(added, draft.attached.value.size))
    }
}

private const val TITLE_WORDS = 8
private const val COMPARE_LIMIT = 50

// La insignia del catálogo, con los mismos umbrales y el precio fresco del detalle.
private fun goodPriceShare(l: Listing, all: List<Listing>): Int? =
    goodPrices(all.filterNot { it.itemId == l.itemId } + l)[l.itemId]
