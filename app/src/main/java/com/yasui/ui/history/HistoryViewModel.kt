package com.yasui.ui.history

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.data.ebay.Clock
import com.yasui.data.history.ChatRequest
import com.yasui.data.history.ChatRequests
import com.yasui.data.history.ChatStore
import com.yasui.domain.ChatMood
import com.yasui.domain.ChatSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DayGroup { TODAY, YESTERDAY, WEEK, OLDER }

data class HistoryUiState(
    // null = cargando del disco.
    val groups: List<Pair<DayGroup, List<ChatSummary>>>? = null,
    val counts: Map<ChatMood, Int> = emptyMap(),
    val total: Int = 0,
    val mood: ChatMood? = null,
    val searching: Boolean = false,
    val now: Long = 0,
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val store: ChatStore,
    private val requests: ChatRequests,
    private val clock: Clock,
) : ViewModel() {

    val query = TextFieldState()
    private val mood = MutableStateFlow<ChatMood?>(null)

    val state: StateFlow<HistoryUiState> = combine(store.summaries, mood, snapshotFlow { query.text.toString() }) { all, m, q ->
        if (all == null) return@combine HistoryUiState(mood = m)
        val now = clock.nowMs()
        val shown = filterChats(all, m, q)
        HistoryUiState(
            groups = groupByDay(shown, now),
            counts = all.groupingBy { it.mood }.eachCount(),
            total = all.size,
            mood = m,
            searching = q.isNotBlank(),
            now = now,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    init {
        viewModelScope.launch { store.load() }
    }

    fun setMood(m: ChatMood?) {
        mood.value = if (mood.value == m) null else m
    }

    fun open(id: String) = requests.send(ChatRequest.Open(id))

    fun newChat() = requests.send(ChatRequest.New)

    fun delete(id: String) {
        requests.send(ChatRequest.Deleted(id))
        viewModelScope.launch { store.delete(id) }
    }
}

// Texto en título o vista previa, sin mayúsculas; el color filtra por cómo salió.
fun filterChats(all: List<ChatSummary>, mood: ChatMood?, q: String): List<ChatSummary> {
    val needle = q.trim().lowercase()
    return all.filter { c ->
        (mood == null || c.mood == mood) &&
            (needle.isEmpty() || needle in c.title.lowercase() || needle in c.preview.lowercase())
    }
}

fun groupByDay(chats: List<ChatSummary>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<DayGroup, List<ChatSummary>>> {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    fun group(t: Long): DayGroup {
        val d: LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
        return when {
            !d.isBefore(today) -> DayGroup.TODAY
            d == today.minusDays(1) -> DayGroup.YESTERDAY
            d.isAfter(today.minusDays(7)) -> DayGroup.WEEK
            else -> DayGroup.OLDER
        }
    }
    return chats.sortedByDescending { it.updatedAt }.groupBy { group(it.updatedAt) }.toList().sortedBy { it.first.ordinal }
}
