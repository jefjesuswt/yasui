package com.yasui.domain

import kotlinx.serialization.json.JsonObject

// Historial neutral (sin formato de proveedor): cada adaptador lo traduce a
// chat/completions o a messages.
sealed interface Turn {
    data class User(val text: String, val attachments: List<Listing> = emptyList()) : Turn
    data class Assistant(val text: String, val toolCalls: List<ToolCall> = emptyList()) : Turn
    data class ToolResult(val callId: String, val name: String, val content: String) : Turn
}

// `arguments` es el JSON tal cual lo escribió el modelo.
data class ToolCall(val id: String, val name: String, val arguments: String)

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
sealed interface ChatBlock {
    // `followUps`: preguntas cortas que el agente propone para seguir.
    data class Products(val title: String?, val items: List<RatedListing>, val followUps: List<String> = emptyList()) : ChatBlock
    data class Comparison(val title: String?, val listings: List<Listing>, val rows: List<ComparisonRow>) : ChatBlock
    // Tabla resumen libre (modelos, métricas): vive en el chat, sin otra pantalla.
    data class Table(
        val title: String?,
        val columns: List<String>,
        val rows: List<List<String>>,
        val highlight: Int?,
        val note: String?,
    ) : ChatBlock
    // Páginas que el agente consultó en este turno.
    data class Sources(val items: List<WebSource>) : ChatBlock
}

data class WebSource(val title: String, val url: String)

// `score` null = Jev no disponible (sin key, sin saldo); se muestra sin puntaje.
data class RatedListing(val listing: Listing, val score: AiScore?, val reason: String)

// `best`: columna ganadora en esta fila (índice), si el agente la marcó.
data class ComparisonRow(val label: String, val values: List<String>, val best: Int? = null)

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
sealed interface ToolActivity {
    data class Searching(val query: String) : ToolActivity
    data class ReadingItem(val title: String) : ToolActivity
    data class Scoring(val count: Int) : ToolActivity
    data object Comparing : ToolActivity
    // `site`: dominio al que se limitó la búsqueda (p. ej. reddit.com).
    data class ResearchingWeb(val query: String, val site: String?) : ToolActivity
    data class ReadingPage(val host: String) : ToolActivity
}
