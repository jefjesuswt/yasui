package com.yasui.domain

import kotlinx.serialization.Serializable

// La conversación tal como se ve y se guarda en el historial (sin Compose).

// Lo que el agente va produciendo, en orden de llegada.
@Serializable sealed interface AgentPart {
    @Serializable data class Text(val text: String) : AgentPart
    @Serializable data class Activity(val activity: ToolActivity, val state: ActivityState) : AgentPart
    @Serializable data class Block(val block: ChatBlock) : AgentPart
    // Razonamiento del modelo; `endedAt` null = sigue pensando.
    @Serializable data class Thinking(val text: String, val startedAt: Long, val endedAt: Long? = null) : AgentPart {
        val seconds: Long get() = ((endedAt ?: startedAt) - startedAt + 999) / 1000
    }
}

// Qué hace el agente ahora, para el indicador del final del mensaje.
@Serializable enum class AgentPhase { WAITING, THINKING, WRITING, TOOLS, DONE }

@Serializable enum class ActivityState { RUNNING, OK, FAILED }

@Serializable sealed interface ChatMessage {
    val id: Long

    @Serializable data class User(override val id: Long, val text: String, val attachments: List<Listing>, val photos: List<String> = emptyList()) : ChatMessage
    @Serializable data class Agent(
        override val id: Long,
        val parts: List<AgentPart> = emptyList(),
        val running: Boolean = true,
        val error: ApiError? = null,
        val phase: AgentPhase = AgentPhase.WAITING,
    ) : ChatMessage {
        // Preguntas para seguir: las del último bloque de productos.
        val followUps: List<String>
            get() = parts.lastOrNull { it is AgentPart.Block && it.block is ChatBlock.Products }
                ?.let { ((it as AgentPart.Block).block as ChatBlock.Products).followUps }.orEmpty()
    }
}

