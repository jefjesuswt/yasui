package com.yasui.ui.chat

import android.os.Build
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yasui.data.AgentKeepAlive
import com.yasui.data.chat.ChatPhotos
import java.io.File
import android.net.Uri
import com.yasui.data.AgentPrefs
import com.yasui.data.agent.AgentSession
import com.yasui.data.agent.ShoppingAgent
import com.yasui.data.chat.ChatDraft
import com.yasui.data.chat.OpenResults
import com.yasui.data.chat.RecentListings
import com.yasui.data.chat.ResultsViewer
import com.yasui.data.ebay.EbayBrowse
import com.yasui.data.ebay.recheck
import com.yasui.data.history.ChatRequest
import com.yasui.data.history.ChatRequests
import com.yasui.data.history.ChatStore
import com.yasui.data.history.ChatTitles
import com.yasui.data.history.TITLE_MAX
import com.yasui.data.ebay.Clock
import com.yasui.data.opencode.ChatModel
import com.yasui.data.opencode.ModelCatalog
import com.yasui.domain.AgentEvent
import com.yasui.domain.ApiResult
import com.yasui.domain.ChatBlock
import com.yasui.domain.Listing
import com.yasui.domain.ToolActivity
import com.yasui.domain.Turn
import com.yasui.domain.AgentPart
import com.yasui.domain.ActivityState
import com.yasui.domain.AgentPhase
import com.yasui.domain.ChatMessage
import com.yasui.domain.ChatSummary
import com.yasui.domain.SavedChat
import com.yasui.domain.expireToolResults
import com.yasui.domain.isStale
import com.yasui.domain.listingsIn
import com.yasui.domain.refreshListings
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

// Para dibujar: pasos seguidos (herramientas y razonamiento) van en una sola línea.
sealed interface PartGroup {
    data class Single(val part: AgentPart) : PartGroup
    data class Steps(val items: List<AgentPart>) : PartGroup
}

fun groupParts(parts: List<AgentPart>): List<PartGroup> {
    val out = mutableListOf<PartGroup>()
    parts.forEach { p ->
        val last = out.lastOrNull()
        val step = p is AgentPart.Activity || p is AgentPart.Thinking
        when {
            step && last is PartGroup.Steps -> out[out.lastIndex] = PartGroup.Steps(last.items + p)
            step -> out += PartGroup.Steps(listOf(p))
            else -> out += PartGroup.Single(p)
        }
    }
    return out
}

// Sin modelo elegido o fuera del catálogo del plan: hay que elegir uno.
sealed interface ModelChoice {
    data object Loading : ModelChoice
    data object Missing : ModelChoice
    data class Ready(val model: ChatModel) : ModelChoice
}

// Antigüedad de los precios de un chat reabierto (licencia de eBay: 6 h).
sealed interface Freshness {
    data object Fresh : Freshness
    data class Refreshing(val hours: Long) : Freshness
    // No se pudieron actualizar: se muestran con su antigüedad.
    data class Stale(val hours: Long) : Freshness
    data class Updated(val removed: Int) : Freshness
}

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val attachments: List<Listing> = emptyList(),
    // Fotos del usuario para el próximo mensaje (nombres de ChatPhotos).
    val photos: List<String> = emptyList(),
    // Vistos hace poco en Buscar, para la hoja de adjuntar.
    val recent: List<Listing> = emptyList(),
    val running: Boolean = false,
    // Bienvenida "Para ti": los chats más recientes; null = aún leyendo el historial.
    val recentChats: List<ChatSummary>? = null,
    // Título redactado por un modelo gratis; null = aún el primer mensaje.
    val title: String? = null,
    // Pedir POST_NOTIFICATIONS en el primer turno (Android 13+, una sola vez).
    val askNotifications: Boolean = false,
    val freshness: Freshness = Freshness.Fresh,
    val model: ModelChoice = ModelChoice.Loading,
    val models: ModelsState = ModelsState.Closed,
)

// Fotos por mensaje.
const val MAX_PHOTOS = 4

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val agent: ShoppingAgent,
    private val draft: ChatDraft,
    private val recentListings: RecentListings,
    private val prefs: AgentPrefs,
    private val catalog: ModelCatalog,
    private val clock: Clock,
    private val store: ChatStore,
    private val requests: ChatRequests,
    private val ebay: EbayBrowse,
    private val viewer: ResultsViewer,
    private val titles: ChatTitles,
    private val keepAlive: AgentKeepAlive,
    private val chatPhotos: ChatPhotos,
) : ViewModel() {

    val input = TextFieldState()

    private val ui = MutableStateFlow(ChatUiState())
    private var session = AgentSession()
    private var job: Job? = null
    private var nextId = 0L
    private var createdAt: Long? = null
    private var titling = false
    // "Mi elección" marcada desde el último mensaje: viaja en el próximo turno.
    private var pendingPick: Listing? = null
    // Cuándo se consultaron los anuncios más viejos que muestra el chat.
    private var pricesAt: Long? = null

    val state: StateFlow<ChatUiState> = combine(ui, draft.attached, recentListings.items, store.summaries) { s, attached, recent, chats ->
        s.copy(attachments = attached, recent = recent, recentChats = chats?.take(RECENT_CHATS))
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    init {
        viewModelScope.launch { resolveModel() }
        viewModelScope.launch { store.load() }
        viewModelScope.launch {
            val asked = prefs.settings.first().notificationsAsked
            ui.update { it.copy(askNotifications = Build.VERSION.SDK_INT >= 33 && !asked) }
        }
        viewModelScope.launch {
            requests.requests.collect { r ->
                when (r) {
                    is ChatRequest.Open -> open(r.id)
                    ChatRequest.New -> newChat()
                    is ChatRequest.Deleted -> if (r.id == session.id) reset()
                }
            }
        }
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
        val photos = ui.value.photos
        draft.clear()
        input.clearText()
        ui.update { it.copy(photos = emptyList()) }
        run(model, q, attachments, photos)
    }

    fun stop() {
        job?.cancel()
        updateAgent { it.endThinking().copy(running = false, phase = AgentPhase.DONE) }
        ui.update { it.copy(running = false) }
        persist()
    }

    // Repite la última pregunta si falló (el intento fallido sale del historial).
    fun retry() {
        val lastUser = ui.value.messages.lastOrNull { it is ChatMessage.User } as? ChatMessage.User ?: return
        val model = (ui.value.model as? ModelChoice.Ready)?.model ?: return
        val cut = session.turns.indexOfLast { it is Turn.User }
        if (cut >= 0) repeat(session.turns.size - cut) { session.turns.removeAt(session.turns.lastIndex) }
        ui.update { s -> s.copy(messages = s.messages.dropLastWhile { it !is ChatMessage.User }.dropLast(1)) }
        run(model, lastUser.text, lastUser.attachments, lastUser.photos)
    }

    // El chat actual ya quedó guardado al terminar cada respuesta.
    fun newChat() {
        if (ui.value.running) stop()
        reset()
    }

    private fun reset() {
        job?.cancel()
        session = AgentSession()
        createdAt = null
        pricesAt = null
        ui.update { it.copy(messages = emptyList(), title = null, running = false, freshness = Freshness.Fresh) }
    }

    fun openChat(id: String) = open(id)

    // Uno por carrusel: tocar el mismo lo desmarca.
    fun togglePick(messageId: Long, itemId: String) {
        var picked: Listing? = null
        ui.update { s ->
            s.copy(messages = s.messages.map { m ->
                if (m !is ChatMessage.Agent || m.id != messageId) m
                else m.copy(parts = m.parts.map { p ->
                    val b = (p as? AgentPart.Block)?.block as? ChatBlock.Products
                    if (b == null || b.items.none { it.listing.itemId == itemId }) p
                    else {
                        val next = if (b.userPick == itemId) null else itemId
                        picked = b.items.firstOrNull { it.listing.itemId == next }?.listing
                        AgentPart.Block(b.copy(userPick = next))
                    }
                })
            })
        }
        pendingPick = picked
        if (!ui.value.running) persist()
    }

    private fun open(id: String) {
        if (id == session.id) return
        if (ui.value.running) stop()
        viewModelScope.launch {
            val chat = store.get(id) ?: return@launch
            val stale = isStale(chat.pricesAt, clock.nowMs())
            job?.cancel()
            session = AgentSession(chat.id).apply {
                turns += if (stale) expireToolResults(chat.turns) else chat.turns
                listingsIn(chat.messages).forEach { seen[it.itemId] = it }
            }
            createdAt = chat.createdAt
            pricesAt = chat.pricesAt
            nextId = (chat.messages.maxOfOrNull { it.id } ?: -1) + 1
            ui.update { it.copy(messages = chat.messages, title = chat.title, running = false, freshness = Freshness.Fresh) }
            if (stale) refreshPrices()
        }
    }

    // Vuelve a pedir a eBay los anuncios del chat: precios nuevos y fuera los
    // terminados. Si eBay no responde, quedan con su antigüedad a la vista.
    fun refreshPrices() {
        val since = pricesAt ?: return
        val hours = (clock.nowMs() - since) / HOUR_MS
        val listings = listingsIn(ui.value.messages)
        ui.update { it.copy(freshness = Freshness.Refreshing(hours)) }
        viewModelScope.launch {
            val r = ebay.recheck(listings.take(MAX_REFRESH).map { it.itemId })
            val fresh = r.fresh
            val ended = r.ended
            val complete = r.complete(listings.size)
            if (fresh.isEmpty() && ended.isEmpty()) {
                ui.update { it.copy(freshness = Freshness.Stale(hours)) }
                return@launch
            }
            fresh.values.forEach { session.seen[it.itemId] = it }
            ended.forEach { session.seen.remove(it) }
            if (complete) pricesAt = clock.nowMs()
            ui.update {
                it.copy(
                    messages = refreshListings(it.messages, fresh, ended),
                    freshness = if (complete) Freshness.Updated(ended.size) else Freshness.Stale(hours),
                )
            }
            persist()
        }
    }

    fun openResults(block: ChatBlock.Results) = viewer.show(OpenResults(block, pricesAt))

    fun freshnessShown() = ui.update { if (it.freshness is Freshness.Updated) it.copy(freshness = Freshness.Fresh) else it }

    // Guarda el chat tal como está (al terminar cada respuesta, al detener, al actualizar).
    private fun persist() {
        val s = ui.value
        val first = s.messages.firstOrNull { it is ChatMessage.User } as? ChatMessage.User ?: return
        val now = clock.nowMs()
        val created = createdAt ?: now.also { createdAt = it }
        val chat = SavedChat(
            id = session.id,
            title = s.title ?: first.text.trim().take(TITLE_MAX),
            createdAt = created,
            updatedAt = now,
            pricesAt = pricesAt,
            messages = s.messages.map { m -> if (m is ChatMessage.Agent && m.running) m.endThinking().copy(running = false, phase = AgentPhase.DONE) else m },
            turns = session.turns.toList(),
        )
        viewModelScope.launch { store.save(chat) }
    }

    fun suggest(text: String) {
        input.setTextAndPlaceCursorAtEnd(text)
        send(text)
    }

    fun removeAttachment(itemId: String) = draft.remove(itemId)

    // Galería o cámara → JPEG reducido en la carpeta de este chat.
    fun addPhoto(uri: Uri) {
        if (ui.value.photos.size >= MAX_PHOTOS) return
        val chat = session.id
        viewModelScope.launch {
            val name = chatPhotos.save(chat, uri) ?: return@launch
            if (chat == session.id) ui.update { it.copy(photos = (it.photos + name).take(MAX_PHOTOS)) }
        }
    }

    fun addCameraPhoto() = addPhoto(chatPhotos.cameraUri())

    fun cameraUri(): Uri = chatPhotos.cameraUri()

    fun removePhoto(name: String) = ui.update { it.copy(photos = it.photos - name) }

    fun photoFile(name: String): File = chatPhotos.file(name)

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

    fun notificationsAsked() {
        ui.update { it.copy(askNotifications = false) }
        viewModelScope.launch { prefs.markNotificationsAsked() }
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

    private fun run(model: ChatModel, text: String, attachments: List<Listing>, photos: List<String> = emptyList()) {
        if (attachments.isNotEmpty()) pricesAt = pricesAt ?: clock.nowMs()
        ui.update {
            it.copy(
                running = true,
                messages = it.messages + ChatMessage.User(nextId++, text, attachments, photos) + ChatMessage.Agent(nextId++),
            )
        }
        if (ui.value.title == null) nameChat((ui.value.messages.first { it is ChatMessage.User } as ChatMessage.User).text)
        keepAlive.hold()
        job = viewModelScope.launch {
            val pick = pendingPick.also { pendingPick = null }
            agent.run(session, model, text, attachments, pick, photos).collect { e ->
                when (e) {
                    AgentEvent.StepStarted -> updateAgent { it.endThinking().copy(phase = AgentPhase.WAITING) }
                    is AgentEvent.Reasoning -> appendReasoning(e.text)
                    is AgentEvent.TextDelta -> appendText(e.text)
                    is AgentEvent.ToolStarted -> {
                        updateAgent { it.endThinking().copy(phase = AgentPhase.TOOLS) }
                        addPart(AgentPart.Activity(e.activity, ActivityState.RUNNING))
                    }
                    is AgentEvent.ToolFinished -> finishActivity(e.activity, e.ok)
                    is AgentEvent.Block -> {
                        updateAgent { it.endThinking() }
                        addPart(AgentPart.Block(e.block))
                        // Se queda la hora más vieja: lo que diga el aviso de antigüedad.
                        if (e.block is ChatBlock.Products || e.block is ChatBlock.Comparison || e.block is ChatBlock.Results) {
                            pricesAt = pricesAt ?: clock.nowMs()
                        }
                    }
                    is AgentEvent.Failed -> updateAgent { it.endThinking().copy(running = false, error = e.error, phase = AgentPhase.DONE) }
                    AgentEvent.Done -> updateAgent { it.endThinking().copy(running = false, phase = AgentPhase.DONE) }
                }
            }
            ui.update { it.copy(running = false) }
            persist()
        }.also { it.invokeOnCompletion { keepAlive.release() } }
    }

    // En paralelo al primer turno; si falla, queda el primer mensaje y se
    // reintenta en el siguiente.
    private fun nameChat(firstMessage: String) {
        if (titling) return
        titling = true
        val id = session.id
        viewModelScope.launch {
            val r = titles.title(firstMessage)
            titling = false
            if (r is ApiResult.Ok && id == session.id) {
                ui.update { it.copy(title = r.value) }
                if (!ui.value.running) persist()
            }
        }
    }

    private fun appendText(t: String) = updateAgent { m ->
        val a = m.endThinking().copy(phase = AgentPhase.WRITING)
        val last = a.parts.lastOrNull()
        a.copy(parts = if (last is AgentPart.Text) a.parts.dropLast(1) + last.copy(text = last.text + t) else a.parts + AgentPart.Text(t))
    }

    private fun appendReasoning(t: String) = updateAgent { a ->
        val last = a.parts.lastOrNull()
        a.copy(
            phase = AgentPhase.THINKING,
            parts = if (last is AgentPart.Thinking && last.endedAt == null) a.parts.dropLast(1) + last.copy(text = last.text + t)
            else a.parts + AgentPart.Thinking(t, clock.nowMs()),
        )
    }

    private fun ChatMessage.Agent.endThinking(): ChatMessage.Agent {
        val i = parts.indexOfLast { it is AgentPart.Thinking && it.endedAt == null }
        if (i < 0) return this
        return copy(parts = parts.toMutableList().also { it[i] = (it[i] as AgentPart.Thinking).copy(endedAt = clock.nowMs()) })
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

    private companion object {
        const val HOUR_MS = 60 * 60 * 1000L
        const val RECENT_CHATS = 2
        const val MAX_REFRESH = 20
    }
}
