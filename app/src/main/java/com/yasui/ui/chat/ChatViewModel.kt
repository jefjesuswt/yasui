package com.yasui.ui.chat

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.data.AgentPrefs
import com.yasui.data.agent.AgentSession
import com.yasui.data.agent.ShoppingAgent
import com.yasui.data.chat.ChatDraft
import com.yasui.data.chat.RecentListings
import com.yasui.data.opencode.ChatModel
import com.yasui.data.opencode.ModelCatalog
import com.yasui.domain.AgentEvent
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.domain.ChatBlock
import com.yasui.domain.Listing
import com.yasui.domain.ToolActivity
import com.yasui.domain.Turn
import com.yasui.ui.common.ModelsState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Lo que el agente va produciendo, en orden de llegada.
sealed interface AgentPart {
    data class Text(val text: String) : AgentPart
    data class Activity(val activity: ToolActivity, val state: ActivityState) : AgentPart
    data class Block(val block: ChatBlock) : AgentPart
}

enum class ActivityState { RUNNING, OK, FAILED }

// Para dibujar: actividades seguidas van juntas en un solo panel.
sealed interface PartGroup {
    data class Single(val part: AgentPart) : PartGroup
    data class Activities(val items: List<AgentPart.Activity>) : PartGroup
}

fun groupParts(parts: List<AgentPart>): List<PartGroup> {
    val out = mutableListOf<PartGroup>()
    parts.forEach { p ->
        val last = out.lastOrNull()
        when {
            p is AgentPart.Activity && last is PartGroup.Activities -> out[out.lastIndex] = PartGroup.Activities(last.items + p)
            p is AgentPart.Activity -> out += PartGroup.Activities(listOf(p))
            else -> out += PartGroup.Single(p)
        }
    }
    return out
}

sealed interface ChatMessage {
    val id: Long

    data class User(override val id: Long, val text: String, val attachments: List<Listing>) : ChatMessage
    data class Agent(
        override val id: Long,
        val parts: List<AgentPart> = emptyList(),
        val running: Boolean = true,
        val error: ApiError? = null,
    ) : ChatMessage {
        // Preguntas para seguir: las del último bloque de productos.
        val followUps: List<String>
            get() = parts.lastOrNull { it is AgentPart.Block && it.block is ChatBlock.Products }
                ?.let { ((it as AgentPart.Block).block as ChatBlock.Products).followUps }.orEmpty()
    }
}

// Sin modelo elegido o fuera del catálogo del plan: hay que elegir uno.
sealed interface ModelChoice {
    data object Loading : ModelChoice
    data object Missing : ModelChoice
    data class Ready(val model: ChatModel) : ModelChoice
}

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val attachments: List<Listing> = emptyList(),
    // Vistos hace poco en Buscar, para la hoja de adjuntar.
    val recent: List<Listing> = emptyList(),
    val running: Boolean = false,
    val model: ModelChoice = ModelChoice.Loading,
    val models: ModelsState = ModelsState.Closed,
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val agent: ShoppingAgent,
    private val draft: ChatDraft,
    private val recentListings: RecentListings,
    private val prefs: AgentPrefs,
    private val catalog: ModelCatalog,
) : ViewModel() {

    val input = TextFieldState()

    private val ui = MutableStateFlow(ChatUiState())
    private var session = AgentSession()
    private var job: Job? = null
    private var nextId = 0L

    val state: StateFlow<ChatUiState> = combine(ui, draft.attached, recentListings.items) { s, attached, recent ->
        s.copy(attachments = attached, recent = recent)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    init {
        viewModelScope.launch { resolveModel() }
    }

    fun send(text: String = input.text.toString()) {
        val q = text.trim()
        val model = (ui.value.model as? ModelChoice.Ready)?.model
        if (q.isEmpty() || ui.value.running) return
        if (model == null) {
            openModels()
            return
        }
        val attachments = draft.attached.value
        draft.clear()
        input.clearText()
        run(model, q, attachments)
    }

    fun stop() {
        job?.cancel()
        updateAgent { it.copy(running = false) }
        ui.update { it.copy(running = false) }
    }

    // Repite la última pregunta si falló (el intento fallido sale del historial).
    fun retry() {
        val lastUser = ui.value.messages.lastOrNull { it is ChatMessage.User } as? ChatMessage.User ?: return
        val model = (ui.value.model as? ModelChoice.Ready)?.model ?: return
        val cut = session.turns.indexOfLast { it is Turn.User }
        if (cut >= 0) repeat(session.turns.size - cut) { session.turns.removeAt(session.turns.lastIndex) }
        ui.update { s -> s.copy(messages = s.messages.dropLastWhile { it !is ChatMessage.User }.dropLast(1)) }
        run(model, lastUser.text, lastUser.attachments)
    }

    fun newChat() {
        job?.cancel()
        session = AgentSession()
        ui.update { it.copy(messages = emptyList(), running = false) }
    }

    fun suggest(text: String) {
        input.setTextAndPlaceCursorAtEnd(text)
        send(text)
    }

    fun removeAttachment(itemId: String) = draft.remove(itemId)

    // Hoja de adjuntar: los marcados entran, los desmarcados de la lista salen.
    fun applyRecent(selected: Set<String>) {
        val (keep, drop) = recentListings.items.value.partition { it.itemId in selected }
        drop.forEach { draft.remove(it.itemId) }
        draft.attach(keep)
    }

    fun openModels(refresh: Boolean = false) {
        ui.update { it.copy(models = ModelsState.Loading) }
        viewModelScope.launch {
            val plan = prefs.settings.first().plan
            val r = catalog.models(plan, refresh)
            ui.update {
                it.copy(models = when (r) {
                    is ApiResult.Ok -> ModelsState.Loaded(r.value)
                    is ApiResult.Err -> ModelsState.Failed(r.error)
                })
            }
        }
    }

    fun closeModels() = ui.update { it.copy(models = ModelsState.Closed) }

    fun pickModel(id: String) {
        val m = (ui.value.models as? ModelsState.Loaded)?.models?.firstOrNull { it.id == id } ?: return
        viewModelScope.launch { prefs.setModel(id) }
        ui.update { it.copy(model = ModelChoice.Ready(m), models = ModelsState.Closed) }
    }

    private suspend fun resolveModel() {
        val s = prefs.settings.first()
        val id = s.modelId ?: run { ui.update { it.copy(model = ModelChoice.Missing) }; return }
        val m = (catalog.models(s.plan) as? ApiResult.Ok)?.value?.firstOrNull { it.id == id && it.usable }
        ui.update { it.copy(model = if (m != null) ModelChoice.Ready(m) else ModelChoice.Missing) }
    }

    private fun run(model: ChatModel, text: String, attachments: List<Listing>) {
        ui.update {
            it.copy(
                running = true,
                messages = it.messages + ChatMessage.User(nextId++, text, attachments) + ChatMessage.Agent(nextId++),
            )
        }
        job = viewModelScope.launch {
            agent.run(session, model, text, attachments).collect { e ->
                when (e) {
                    is AgentEvent.TextDelta -> appendText(e.text)
                    is AgentEvent.ToolStarted -> addPart(AgentPart.Activity(e.activity, ActivityState.RUNNING))
                    is AgentEvent.ToolFinished -> finishActivity(e.activity, e.ok)
                    is AgentEvent.Block -> addPart(AgentPart.Block(e.block))
                    is AgentEvent.Failed -> updateAgent { it.copy(running = false, error = e.error) }
                    AgentEvent.Done -> updateAgent { it.copy(running = false) }
                }
            }
            ui.update { it.copy(running = false) }
        }
    }

    private fun appendText(t: String) = updateAgent { a ->
        val last = a.parts.lastOrNull()
        a.copy(parts = if (last is AgentPart.Text) a.parts.dropLast(1) + last.copy(text = last.text + t) else a.parts + AgentPart.Text(t))
    }

    private fun addPart(p: AgentPart) = updateAgent { it.copy(parts = it.parts + p) }

    private fun finishActivity(a: ToolActivity, ok: Boolean) = updateAgent { m ->
        val i = m.parts.indexOfLast { it is AgentPart.Activity && it.activity == a && it.state == ActivityState.RUNNING }
        if (i < 0) m else m.copy(parts = m.parts.toMutableList().also {
            it[i] = AgentPart.Activity(a, if (ok) ActivityState.OK else ActivityState.FAILED)
        })
    }

    private fun updateAgent(f: (ChatMessage.Agent) -> ChatMessage.Agent) = ui.update { s ->
        val i = s.messages.indexOfLast { it is ChatMessage.Agent }
        if (i < 0) s else s.copy(messages = s.messages.toMutableList().also { it[i] = f(it[i] as ChatMessage.Agent) })
    }
}
