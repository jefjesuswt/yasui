package com.yasui.ui.memory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.data.ebay.Clock
import com.yasui.data.memory.MemoryStore
import com.yasui.domain.MemoryTarget
import com.yasui.domain.SOUL_LIMIT
import com.yasui.domain.entriesFromText
import com.yasui.domain.entriesToText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// `used` cuenta solo el texto de las entradas, como el tope del agente.
data class MemoryField(val text: String = "", val used: Int = 0, val limit: Int = 0) {
    val over: Boolean get() = used > limit
}

data class MemoryUiState(
    val loading: Boolean = true,
    val user: MemoryField = MemoryField(limit = MemoryTarget.USER.limit),
    val notes: MemoryField = MemoryField(limit = MemoryTarget.NOTES.limit),
    val soul: MemoryField = MemoryField(limit = SOUL_LIMIT),
    val dirty: Boolean = false,
    val saved: Boolean = false,
) {
    val canSave: Boolean get() = dirty && !user.over && !notes.over && !soul.over
}

@HiltViewModel
class MemoryViewModel @Inject constructor(
    private val store: MemoryStore,
    private val clock: Clock,
) : ViewModel() {
    private val ui = MutableStateFlow(MemoryUiState())
    val state: StateFlow<MemoryUiState> = ui.asStateFlow()

    init {
        viewModelScope.launch { reload() }
    }

    fun onUser(v: String) = ui.update { it.copy(user = entriesField(v, MemoryTarget.USER.limit), dirty = true) }
    fun onNotes(v: String) = ui.update { it.copy(notes = entriesField(v, MemoryTarget.NOTES.limit), dirty = true) }
    fun onSoul(v: String) = ui.update { it.copy(soul = MemoryField(v, v.trim().length, SOUL_LIMIT), dirty = true) }

    fun save() {
        val s = ui.value
        if (!s.canSave) return
        viewModelScope.launch {
            val old = store.load().memory
            val now = clock.nowMs()
            store.replace(MemoryTarget.USER, entriesFromText(s.user.text, old.user, now))
            store.replace(MemoryTarget.NOTES, entriesFromText(s.notes.text, old.notes, now))
            store.setSoul(s.soul.text)
            reload(saved = true)
        }
    }

    fun clear() {
        viewModelScope.launch {
            store.clear()
            reload(saved = true)
        }
    }

    fun savedShown() = ui.update { it.copy(saved = false) }

    private suspend fun reload(saved: Boolean = false) {
        val s = store.load()
        ui.value = MemoryUiState(
            loading = false,
            user = entriesField(entriesToText(s.memory.user), MemoryTarget.USER.limit),
            notes = entriesField(entriesToText(s.memory.notes), MemoryTarget.NOTES.limit),
            soul = MemoryField(s.soul, s.soul.length, SOUL_LIMIT),
            saved = saved,
        )
    }

    private fun entriesField(text: String, limit: Int) =
        MemoryField(text, entriesFromText(text, emptyList(), 0).sumOf { it.text.length }, limit)
}
