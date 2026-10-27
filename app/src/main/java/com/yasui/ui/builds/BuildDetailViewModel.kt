package com.yasui.ui.builds

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.data.builds.BuildStore
import com.yasui.domain.Build
import com.yasui.domain.BuildEdit
import com.yasui.domain.BuildKind
import com.yasui.domain.BuildOp
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BuildDetailUiState(
    val loading: Boolean = true,
    // null tras cargar = ya no existe (borrado).
    val build: Build? = null,
    val refreshing: Boolean = false,
    val removed: Int = 0,
    val stale: Boolean = false,
    // Pack resaltado; null = la selección actual.
    val pack: String? = null,
    // Una edición rechazada (límites); el motivo en inglés es para el agente.
    val failed: Boolean = false,
)

@HiltViewModel
class BuildDetailViewModel @Inject constructor(
    private val store: BuildStore,
    saved: SavedStateHandle,
) : ViewModel() {
    // BuildDest trae "id"; SavedDest no trae nada y se abre Guardados.
    private val routeId: String? = saved.get<String>("id")
    private val resolved = MutableStateFlow(routeId)
    private val id: String get() = resolved.value.orEmpty()
    private val ui = MutableStateFlow(BuildDetailUiState())

    val state: StateFlow<BuildDetailUiState> = combine(ui, store.builds, resolved) { s, all, id ->
        s.copy(build = all?.firstOrNull { it.id == id }, loading = s.loading || all == null || id == null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BuildDetailUiState())

    init {
        viewModelScope.launch {
            val all = store.load()
            if (resolved.value == null) resolved.value = all.first { it.kind == BuildKind.SAVED }.id
            ui.update { it.copy(loading = false, refreshing = true) }
            val o = store.open(id)
            ui.update { it.copy(refreshing = false, removed = o?.removed ?: 0, stale = o?.stale ?: false) }
        }
    }

    fun selectPack(name: String?) = ui.update { it.copy(pack = name) }

    fun choose(slot: String, itemId: String) = edit(BuildOp.Choose(slot, itemId))
    fun remove(slot: String, itemId: String) = edit(BuildOp.RemoveItem(slot, itemId))

    // El pack pasa a ser la selección actual.
    fun applyPack(name: String) {
        val b = state.value.build ?: return
        val p = b.packs.firstOrNull { it.name == name } ?: return
        edit(*p.picks.map { (slot, item) -> BuildOp.Choose(slot, item) }.toTypedArray())
        ui.update { it.copy(pack = null) }
    }

    fun rename(name: String, budget: BigDecimal?) = edit(BuildOp.Rename(name), BuildOp.SetBudget(budget))

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            store.delete(id)
            onDone()
        }
    }

    fun failedShown() = ui.update { it.copy(failed = false) }

    private fun edit(vararg ops: BuildOp) {
        if (ops.isEmpty()) return
        viewModelScope.launch {
            val r = store.edit(id, ops.toList())
            if (r is BuildEdit.Rejected) ui.update { it.copy(failed = true) }
        }
    }
}
