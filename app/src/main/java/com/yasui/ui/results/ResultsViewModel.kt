package com.yasui.ui.results

import androidx.lifecycle.ViewModel
import com.yasui.data.chat.ChatDraft
import com.yasui.data.chat.OpenResults
import com.yasui.data.chat.ResultsViewer
import com.yasui.data.ebay.Clock
import com.yasui.domain.ResultItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ItemSort { SCORE, METRIC, TOTAL }

@HiltViewModel
class ResultsViewModel @Inject constructor(
    viewer: ResultsViewer,
    private val draft: ChatDraft,
    private val clock: Clock,
) : ViewModel() {
    val results: StateFlow<OpenResults?> = viewer.current

    private val _sort = MutableStateFlow(ItemSort.SCORE)
    val sort: StateFlow<ItemSort> = _sort.asStateFlow()

    fun now(): Long = clock.nowMs()

    fun setSort(s: ItemSort) = _sort.update { s }

    // "Pregunta sobre estos resultados": vuelve al chat con las elegidas adjuntas.
    fun askAbout() {
        val items = results.value?.block?.items.orEmpty()
        draft.attach(items.take(ASK_ATTACH).map { it.listing })
    }

    private companion object {
        const val ASK_ATTACH = 3
    }
}

// Orden de "Anuncios": el puntaje de Jev, la métrica del pedido o el total.
fun sortItems(items: List<ResultItem>, sort: ItemSort, lowerIsBetter: Boolean): List<ResultItem> = when (sort) {
    ItemSort.SCORE -> items.sortedByDescending { it.score?.rating ?: Double.MIN_VALUE }
    ItemSort.METRIC -> items.sortedWith(
        compareBy<ResultItem> { it.metric == null }.thenBy { m -> m.metric?.let { if (lowerIsBetter) it else -it } }
    )
    ItemSort.TOTAL -> items.sortedBy { (it.listing.total ?: it.listing.price).amount }
}
