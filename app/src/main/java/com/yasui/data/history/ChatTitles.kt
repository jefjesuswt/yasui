package com.yasui.data.history

import com.yasui.data.AgentPrefs
import com.yasui.data.opencode.ChatApi
import com.yasui.data.opencode.ChatModel
import com.yasui.data.opencode.LlmClient
import com.yasui.data.opencode.ModelCatalog
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.domain.LlmEvent
import com.yasui.domain.Turn
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull

// Título corto del chat con un modelo gratis del plan (la lista de gratis
// rota: se elige del catálogo, nunca un id fijo).
@Singleton
class ChatTitles @Inject constructor(
    private val llm: LlmClient,
    private val catalog: ModelCatalog,
    private val prefs: AgentPrefs,
) {
    suspend fun title(firstMessage: String): ApiResult<String> {
        val models = when (val r = catalog.models(prefs.settings.first().plan)) {
            is ApiResult.Ok -> r.value
            is ApiResult.Err -> return r
        }
        val model = freeTitleModel(models) ?: return ApiResult.Err(ApiError.NotConfigured)
        val language = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH)
        val end = llm.stream(model, UUID.randomUUID().toString(), titlePrompt(language), listOf(Turn.User(firstMessage)), emptyList())
            .firstOrNull { it is LlmEvent.Completed || it is LlmEvent.Failed }
        return when (end) {
            is LlmEvent.Completed -> cleanTitle(end.text)?.let { ApiResult.Ok(it) } ?: ApiResult.Err(ApiError.Parse("título vacío"))
            is LlmEvent.Failed -> ApiResult.Err(end.error)
            else -> ApiResult.Err(ApiError.Parse("sin respuesta"))
        }
    }
}

// ponytail: "flash" como pista de modelo rápido; sin tamaños en models.dev.
fun freeTitleModel(models: List<ChatModel>): ChatModel? {
    val free = models.filter { it.free && it.api != ChatApi.GOOGLE }
    return free.firstOrNull { "flash" in it.id } ?: free.firstOrNull()
}

fun titlePrompt(language: String) =
    "Write a title of 2 to 5 words in $language for a shopping chat that starts with the user's message. " +
        "Reply with the title only: no quotes, no final period, no emojis."

// Primera línea, sin comillas ni punto final; null si no queda nada.
fun cleanTitle(raw: String): String? =
    raw.trim().lineSequence().firstOrNull { it.isNotBlank() }
        ?.trim()?.trim('"', '\'', '*', '“', '”')?.trimEnd('.')?.trim()
        ?.take(TITLE_MAX)?.ifBlank { null }

const val TITLE_MAX = 60
