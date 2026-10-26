package com.yasui.data.opencode

import com.yasui.data.AgentPrefs
import com.yasui.data.net.Endpoints
import com.yasui.data.net.errorFor
import com.yasui.data.secrets.SecretStore
import com.yasui.domain.ApiError
import com.yasui.domain.LlmEvent
import com.yasui.domain.ToolSpec
import com.yasui.domain.Turn
import android.util.Log
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

// Un modelo de chat con herramientas, en streaming. Interfaz para poder
// probar el agente con un modelo falso.
interface LlmClient {
    fun stream(model: ChatModel, sessionId: String, system: String, turns: List<Turn>, tools: List<ToolSpec>): Flow<LlmEvent>
}

@Singleton
class OpenCodeChatClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val endpoints: Endpoints,
    private val secrets: SecretStore,
    private val agent: AgentPrefs,
) : LlmClient {

    override fun stream(
        model: ChatModel,
        sessionId: String,
        system: String,
        turns: List<Turn>,
        tools: List<ToolSpec>,
    ): Flow<LlmEvent> = flow {
        val key = secrets.secrets.first().openCodeKey
        if (key.isBlank()) {
            emit(LlmEvent.Failed(ApiError.NotConfigured))
            return@flow
        }
        val plan = agent.settings.first().plan
        val messages = model.api == ChatApi.MESSAGES
        val body = when (model.api) {
            ChatApi.MESSAGES -> messagesRequest(model.id, system, turns, tools, MAX_TOKENS, json)
            ChatApi.RESPONSES -> responsesRequest(model.id, system, turns, tools, MAX_TOKENS)
            else -> completionsRequest(model.id, system, turns, tools, MAX_TOKENS)
        }
        val path = when (model.api) {
            ChatApi.MESSAGES -> "anthropic/v1/messages"
            ChatApi.RESPONSES -> "openai/v1/responses"
            else -> "openai/v1/chat/completions"
        }
        val req = Request.Builder()
            .url(endpoints.openCode.resolve(plan.pathPrefix + path)!!)
            .header("Authorization", "Bearer ${key.trim()}")
            .apply {
                if (messages) {
                    header("x-api-key", key.trim())
                    header("anthropic-version", "2023-06-01")
                }
                // Go la exige; una por conversación para que enrute y cachee bien.
                if (plan == OpenCodePlan.GO) header(ChatProbe.SESSION_HEADER, sessionId)
            }
            .post(body.toString().toRequestBody(JSON))
            .build()

        val call = http.newCall(req)
        currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
        val response = try {
            call.execute()
        } catch (e: IOException) {
            emit(LlmEvent.Failed(ApiError.Network(e.message)))
            return@flow
        }
        response.use { r ->
            if (!r.isSuccessful) {
                emit(LlmEvent.Failed(errorFor(r.code, r.body.string().take(300), r.header("Retry-After"))))
                return@flow
            }
            val completions = CompletionsStream(json)
            val anthropic = MessagesStream(json)
            val responses = ResponsesStream(json)
            val source = r.body.source()
            try {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty()) continue
                    streamError(data, json)?.let {
                        emit(LlmEvent.Failed(ApiError.Http(r.code, it)))
                        return@flow
                    }
                    val ev = try {
                        when (model.api) {
                            ChatApi.MESSAGES -> anthropic.onData(data)
                            ChatApi.RESPONSES -> responses.onData(data)
                            else -> completions.onData(data)
                        }
                    } catch (e: RuntimeException) {
                        Log.w(TAG, "evento SSE ilegible: ${e.message}")
                        emit(LlmEvent.Failed(ApiError.Parse(e.message)))
                        return@flow
                    }
                    if (ev != null) {
                        emit(ev)
                        if (ev is LlmEvent.Completed || ev is LlmEvent.Failed) return@flow
                    }
                }
            } catch (e: IOException) {
                emit(LlmEvent.Failed(ApiError.Network(e.message)))
                return@flow
            }
            // Cerró sin [DONE] / message_stop: se entrega lo acumulado.
            emit(
                when (model.api) {
                    ChatApi.MESSAGES -> anthropic.completed()
                    ChatApi.RESPONSES -> responses.completed()
                    else -> completions.completed()
                }
            )
        }
    }.flowOn(Dispatchers.IO)

    private companion object {
        const val TAG = "YasuiChat"
        const val MAX_TOKENS = 4096
        val JSON = "application/json".toMediaType()
    }
}
