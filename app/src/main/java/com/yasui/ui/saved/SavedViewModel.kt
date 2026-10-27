package com.yasui.ui.saved

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.data.builds.BuildStore
import com.yasui.data.ebay.Clock
import com.yasui.data.hunts.HuntRunner
import com.yasui.data.hunts.HuntStore
import com.yasui.domain.BuildItem
import com.yasui.domain.BuildKind
import com.yasui.domain.BuildOp
import com.yasui.domain.Hunt
import com.yasui.domain.HuntQuery
import com.yasui.domain.HuntRule
import com.yasui.domain.SAVED_SLOT
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SavedUiState(
    // null = aún leyendo el disco.
    val hunts: List<Hunt>? = null,
    val items: List<BuildItem>? = null,
    val now: Long = 0,
    val running: Boolean = false,
    val runResult: RunResult? = null,
)

sealed interface RunResult {
    data class Found(val count: Int) : RunResult
    data class Nothing(val checked: Int) : RunResult
    data object Full : RunResult
}

@HiltViewModel
class SavedViewModel @Inject constructor(
    private val builds: BuildStore,
    private val hunts: HuntStore,
    private val runner: HuntRunner,
    private val clock: Clock,
) : ViewModel() {
    private val ui = MutableStateFlow(SavedUiState())

    val state: StateFlow<SavedUiState> = combine(ui, hunts.hunts, builds.builds) { s, h, b ->
        s.copy(
            hunts = h,
            items = b?.firstOrNull { it.kind == BuildKind.SAVED }?.items,
            now = clock.nowMs(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SavedUiState())

    init {
        viewModelScope.launch {
            hunts.load()
            builds.load()
        }
    }

    fun removeItem(itemId: String) {
        viewModelScope.launch {
            val saved = builds.load().first { it.kind == BuildKind.SAVED }
            builds.edit(saved.id, listOf(BuildOp.RemoveItem(SAVED_SLOT, itemId)))
        }
    }

    // "Vigilar esto": el título como búsqueda y el total de hoy como objetivo.
    fun huntFrom(item: BuildItem, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val h = hunts.create(item.title, HuntQuery(item.title), HuntRule.AtOrBelow(item.total))
            if (h == null) ui.update { it.copy(runResult = RunResult.Full) } else onCreated(h.id)
        }
    }

    fun togglePause(id: String) {
        viewModelScope.launch { hunts.update(id) { it.copy(paused = !it.paused) } }
    }

    // "Buscar ahora": todas las activas, aunque no les toque.
    fun runNow() {
        if (ui.value.running) return
        ui.update { it.copy(running = true) }
        viewModelScope.launch {
            val active = hunts.load().filterNot { it.paused }
            val found = active.sumOf { runner.runDue(onlyId = it.id) }
            ui.update { it.copy(running = false, runResult = if (found > 0) RunResult.Found(found) else RunResult.Nothing(active.size)) }
        }
    }

    fun resultShown() = ui.update { it.copy(runResult = null) }
}
