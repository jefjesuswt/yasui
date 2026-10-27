package com.yasui.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonObject

// Historial neutral (sin formato de proveedor): cada adaptador lo traduce a
// chat/completions o a messages.
@Serializable sealed interface Turn {
    // `pick`: anuncio que el usuario marcó como "Mi elección" antes de escribir.
    // `photos`: fotos suyas (ChatPhotos); `photoData` (base64 JPEG) solo en
    // memoria y solo para modelos con visión: un chat reabierto no las reenvía.
    @Serializable data class User(
        val text: String,
        val attachments: List<Listing> = emptyList(),
        val pick: Listing? = null,
        val photos: List<String> = emptyList(),
        @Transient val photoData: List<String> = emptyList(),
    ) : Turn
    @Serializable data class Assistant(val text: String, val toolCalls: List<ToolCall> = emptyList()) : Turn
    @Serializable data class ToolResult(val callId: String, val name: String, val content: String) : Turn
}

// `arguments` es el JSON tal cual lo escribió el modelo.
@Serializable data class ToolCall(val id: String, val name: String, val arguments: String)

data class ToolSpec(val name: String, val description: String, val parameters: JsonObject)

// Lo que sale de un modelo mientras responde (streaming).
sealed interface LlmEvent {
    data class TextDelta(val text: String) : LlmEvent
    // Razonamiento del modelo antes de contestar (DeepSeek, Kimi, Claude con thinking).
    data class ReasoningDelta(val text: String) : LlmEvent
    data class Completed(val text: String, val toolCalls: List<ToolCall>) : LlmEvent
    data class Failed(val error: ApiError) : LlmEvent
}

// Bloques ricos que el agente pide mostrar con sus herramientas.
@Serializable sealed interface ChatBlock {
    // `followUps`: preguntas cortas que el agente propone para seguir.
    // `userPick`: itemId que el usuario marcó como "Mi elección" (uno por carrusel).
    @Serializable data class Products(val title: String?, val items: List<RatedListing>, val followUps: List<String> = emptyList(), val userPick: String? = null) : ChatBlock
    // Presupuesto tras una edición del agente (copia del momento).
    @Serializable data class BuildCard(val build: Build) : ChatBlock
    @Serializable data class Comparison(val title: String?, val listings: List<Listing>, val rows: List<ComparisonRow>) : ChatBlock
    // Tabla resumen libre (modelos, métricas): vive en el chat, sin otra pantalla.
    @Serializable data class Table(
        val title: String?,
        val columns: List<String>,
        val rows: List<List<String>>,
        val highlight: Int?,
        val note: String?,
    ) : ChatBlock
    // Gráfico nativo. bar/line/radar usan `labels` + `series` (un valor por
    // etiqueta); scatter usa `points`.
    @Serializable data class Chart(
        val kind: ChartKind,
        val title: String?,
        val labels: List<String> = emptyList(),
        val series: List<ChartSeries> = emptyList(),
        val points: List<ChartPoint> = emptyList(),
        val xLabel: String? = null,
        val yLabel: String? = null,
        val note: String? = null,
    ) : ChatBlock
    // Páginas que el agente consultó en este turno.
    @Serializable data class Sources(val items: List<WebSource>) : ChatBlock
    // Vista completa para decidir (pantalla Resultados). En el chat solo es una entrada.
    @Serializable data class Results(
        val title: String,
        val verdict: String,
        val criteria: List<String>,
        val metric: Metric?,
        val candidates: List<Candidate>,
        val whyNotBest: String?,
        // Mejor primero; el primero es la recomendada.
        val items: List<ResultItem>,
        val compareIds: List<String>,
        val rows: List<ComparisonRow>,
        val sources: List<WebSource>,
        val followUps: List<String>,
    ) : ChatBlock
}

// La métrica con la que se ordena el pedido (p. ej. "$ por GB de VRAM").
@Serializable data class Metric(val name: String, val unit: String, val lowerIsBetter: Boolean)

// Modelo candidato de la investigación; `rejected` = descartado (con su motivo en `note`).
@Serializable data class Candidate(
    val model: String,
    val detail: String,
    val typicalTotal: String?,
    val metric: Double?,
    val note: String?,
    val rejected: Boolean,
)

@Serializable data class ResultItem(
    val listing: Listing,
    val score: AiScore?,
    val metric: Double?,
    val pros: List<String>,
    val cons: List<String>,
)

@Serializable enum class ChartKind { BAR, LINE, SCATTER, RADAR }
@Serializable data class ChartSeries(val name: String, val values: List<Double>)
@Serializable data class ChartPoint(val label: String, val x: Double, val y: Double)

@Serializable data class WebSource(val title: String, val url: String)

// `score` null = Jev no disponible (sin key, sin saldo); se muestra sin puntaje.
@Serializable data class RatedListing(val listing: Listing, val score: AiScore?, val reason: String)

// `best`: columna ganadora en esta fila (índice), si el agente la marcó.
@Serializable data class ComparisonRow(val label: String, val values: List<String>, val best: Int? = null)

// Lo que la UI ve del agente mientras trabaja.
sealed interface AgentEvent {
    // Nueva petición al modelo: hasta que llegue algo, la UI muestra que piensa.
    data object StepStarted : AgentEvent
    data class Reasoning(val text: String) : AgentEvent
    data class TextDelta(val text: String) : AgentEvent
    data class ToolStarted(val activity: ToolActivity) : AgentEvent
    data class ToolFinished(val activity: ToolActivity, val ok: Boolean) : AgentEvent
    data class Block(val block: ChatBlock) : AgentEvent
    data class Failed(val error: ApiError) : AgentEvent
    data object Done : AgentEvent
}

// Qué está haciendo el agente, para el feedback visual.
@Serializable sealed interface ToolActivity {
    @Serializable data class Searching(val query: String) : ToolActivity
    // Buscando en eBay con la foto número `photo` del chat.
    @Serializable data class SearchingPhoto(val photo: Int) : ToolActivity
    @Serializable data class ReadingItem(val title: String) : ToolActivity
    @Serializable data class Scoring(val count: Int) : ToolActivity
    @Serializable data object Comparing : ToolActivity
    // `site`: dominio al que se limitó la búsqueda (p. ej. reddit.com).
    @Serializable data class ResearchingWeb(val query: String, val site: String?) : ToolActivity
    @Serializable data class ReadingPage(val host: String) : ToolActivity
    // Guardó o cambió algo en la memoria (`user` o `memory`).
    @Serializable data class Remembering(val target: String) : ToolActivity
    @Serializable data object ReadingBuilds : ToolActivity
    @Serializable data class EditingBuild(val name: String) : ToolActivity
    @Serializable data class Hunting(val name: String) : ToolActivity
}
