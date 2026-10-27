package com.yasui.ui.builds

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.data.builds.BuildStore
import com.yasui.domain.Build
import com.yasui.domain.BuildEdit
import com.yasui.domain.BuildKind
import com.yasui.domain.BuildOp
import com.yasui.domain.Money
import com.yasui.domain.choices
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

// Aviso tras elegir o usar un pack, con lo que había antes para deshacer.
sealed interface UndoNote {
    val previous: Map<String, String>
    data class Chose(val slot: String, val condition: String?, val total: Money?, override val previous: Map<String, String>) : UndoNote
    data class UsedPack(val pack: String, val total: Money?, override val previous: Map<String, String>) : UndoNote
}

data class BuildDetailUiState(
    val loading: Boolean = true,
    // null tras cargar = ya no existe (borrado).
    val build: Build? = null,
    val refreshing: Boolean = false,
    val removed: Int = 0,
    val stale: Boolean = false,
    val undo: UndoNote? = null,
    // Una edición rechazada (límites); el motivo en inglés es para el agente.
    val failed: Boolean = false,
)

@HiltViewModel
class BuildDetailViewModel @Inject constructor(
    private val store: BuildStore,
    saved: SavedStateHandle,
) : ViewModel() {
    // BuildDest trae "id"; SavedDest no trae nada y se abre Guardados.
    private val resolved = MutableStateFlow(saved.get<String>("id"))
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

    fun choose(slot: String, itemId: String) {
        val before = state.value.build?.choices() ?: return
        edit(listOf(BuildOp.Choose(slot, itemId))) { b ->
            val item = b.slots.firstOrNull { it.name == slot }?.pick
            UndoNote.Chose(slot, item?.condition, b.total, before)
        }
    }

    fun applyPack(name: String) {
        val b = state.value.build ?: return
        val p = b.packs.firstOrNull { it.name == name } ?: return
        val before = b.choices()
        edit(p.picks.map { (slot, item) -> BuildOp.Choose(slot, item) }) { UndoNote.UsedPack(name, it.total, before) }
    }

    fun undo() {
        val u = state.value.undo ?: return
        ui.update { it.copy(undo = null) }
        edit(u.previous.map { (slot, item) -> BuildOp.Choose(slot, item) })
    }

    fun undoShown() = ui.update { it.copy(undo = null) }

    fun remove(slot: String, itemId: String) = edit(listOf(BuildOp.RemoveItem(slot, itemId)))

    fun rename(name: String, budget: BigDecimal?) = edit(listOf(BuildOp.Rename(name), BuildOp.SetBudget(budget)))

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            store.delete(id)
            onDone()
        }
    }

    fun failedShown() = ui.update { it.copy(failed = false) }

    private fun edit(ops: List<BuildOp>, note: ((Build) -> UndoNote)? = null) {
        if (ops.isEmpty()) return
        viewModelScope.launch {
            when (val r = store.edit(id, ops)) {
                is BuildEdit.Rejected -> ui.update { it.copy(failed = true) }
                is BuildEdit.Ok -> note?.let { n -> ui.update { it.copy(undo = n(r.build)) } }
            }
        }
    }
}
