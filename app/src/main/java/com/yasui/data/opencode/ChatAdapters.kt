package com.yasui.data.opencode

import com.yasui.domain.ApiError
import com.yasui.domain.LlmEvent
import com.yasui.domain.compactListings
import com.yasui.domain.ToolCall
import com.yasui.domain.ToolSpec
import com.yasui.domain.Turn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// Traducción historial neutral ⇄ formato de cada proveedor. Todo puro: la
// red vive en ChatClient. Los parsers reciben el `data:` de cada evento SSE.

// Adjuntos del catálogo y "Mi elección": JSON compacto dentro del texto del usuario.
fun userText(u: Turn.User): String {
    var t = u.text
    if (u.attachments.isNotEmpty()) t += "\n\n<attached_listings>\n" + compactListings(u.attachments) + "\n</attached_listings>"
    if (u.pick != null) t += "\n\n<user_pick>\n" + compactListings(listOf(u.pick)) + "\n</user_pick>"
    if (u.photos.isNotEmpty()) t += "\n\n<attached_photos count=\"${u.photos.size}\">" +
        (if (u.photoData.isEmpty()) "You cannot see them. " else "") +
        "search_by_photo finds them on eBay (photos are numbered in order across this chat).</attached_photos>"
    return t
}

private fun dataUrl(base64: String) = "data:image/jpeg;base64,$base64"

// ---------- chat/completions (OpenAI compatible) ----------

fun completionsRequest(model: String, system: String, turns: List<Turn>, tools: List<ToolSpec>, maxTokens: Int): JsonObject =
    buildJsonObject {
        put("model", model)
        put("stream", true)
        put("max_tokens", maxTokens)
        putJsonArray("messages") {
            addJsonObject { put("role", "system"); put("content", system) }
            turns.forEach { t ->
                when (t) {
                    is Turn.User -> addJsonObject {
                        put("role", "user")
                        if (t.photoData.isEmpty()) put("content", userText(t))
                        else putJsonArray("content") {
                            addJsonObject { put("type", "text"); put("text", userText(t)) }
                            t.photoData.forEach { p -> addJsonObject { put("type", "image_url"); putJsonObject("image_url") { put("url", dataUrl(p)) } } }
                        }
                    }
                    is Turn.Assistant -> addJsonObject {
                        put("role", "assistant")
                        if (t.text.isNotEmpty() || t.toolCalls.isEmpty()) put("content", t.text) else put("content", JsonNull)
                        if (t.toolCalls.isNotEmpty()) putJsonArray("tool_calls") {
                            t.toolCalls.forEach { c ->
                                addJsonObject {
                                    put("id", c.id)
                                    put("type", "function")
                                    putJsonObject("function") { put("name", c.name); put("arguments", c.arguments) }
                                }
                            }
                        }
                    }
                    is Turn.ToolResult -> addJsonObject {
                        put("role", "tool"); put("tool_call_id", t.callId); put("content", t.content)
                    }
                }
            }
        }
        if (tools.isNotEmpty()) putJsonArray("tools") {
            tools.forEach { s ->
                addJsonObject {
                    put("type", "function")
                    putJsonObject("function") {
                        put("name", s.name); put("description", s.description); put("parameters", s.parameters)
                    }
                }
            }
        }
    }

// Acumula los trozos: texto en delta.content; tool_calls por `index` (el
// primer trozo trae id y nombre, los siguientes pedazos de arguments).
class CompletionsStream(private val json: Json) {
    private val text = StringBuilder()
    private val calls = sortedMapOf<Int, Triple<String, String, StringBuilder>>()

    // Devuelve el evento para la UI, si lo hay. `[DONE]` cierra.
    fun onData(data: String): LlmEvent? {
        if (data == "[DONE]") return completed()
        // Algunos proveedores (GLM) mandan campos en null: se tratan como ausentes.
        val choice = (json.parseToJsonElement(data).jsonObject["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        val delta = choice["delta"] as? JsonObject ?: return null
        (delta["tool_calls"] as? JsonArray)?.forEach { el ->
            val c = el as? JsonObject ?: return@forEach
            val i = c["index"]?.jsonPrimitive?.intOrNull ?: 0
            val fn = c["function"] as? JsonObject
            val cur = calls.getOrPut(i) { Triple("", "", StringBuilder()) }
            calls[i] = Triple(
                c["id"]?.jsonPrimitive?.contentOrNull ?: cur.first,
                fn?.get("name")?.jsonPrimitive?.contentOrNull ?: cur.second,
                cur.third.apply { fn?.get("arguments")?.jsonPrimitive?.contentOrNull?.let { append(it) } },
            )
        }
        val piece = delta["content"]?.jsonPrimitive?.contentOrNull
        if (!piece.isNullOrEmpty()) {
            text.append(piece)
            return LlmEvent.TextDelta(piece)
        }
        // DeepSeek y compatibles: reasoning_content; otros proveedores: reasoning.
        val thought = (delta["reasoning_content"] ?: delta["reasoning"])?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
        if (!thought.isNullOrEmpty()) return LlmEvent.ReasoningDelta(thought)
        return null
    }

    fun completed(): LlmEvent.Completed = LlmEvent.Completed(
        text.toString(),
        calls.values.filter { it.second.isNotEmpty() }.mapIndexed { n, (id, name, args) ->
            ToolCall(id.ifEmpty { "call_$n" }, name, args.toString().ifBlank { "{}" })
        },
    )
}

// ---------- messages (Anthropic) ----------

fun messagesRequest(model: String, system: String, turns: List<Turn>, tools: List<ToolSpec>, maxTokens: Int, json: Json): JsonObject =
    buildJsonObject {
        put("model", model)
        put("stream", true)
        put("max_tokens", maxTokens)
        put("system", system)
        put("messages", messagesHistory(turns, json))
        if (tools.isNotEmpty()) putJsonArray("tools") {
            tools.forEach { s ->
                addJsonObject { put("name", s.name); put("description", s.description); put("input_schema", s.parameters) }
            }
        }
    }

// Los resultados de herramientas van en un mensaje de usuario; varios
// seguidos se juntan en uno (la API exige alternar user/assistant).
private fun messagesHistory(turns: List<Turn>, json: Json): JsonArray = buildJsonArray {
    var pendingResults = mutableListOf<JsonObject>()
    fun flushResults() {
        if (pendingResults.isEmpty()) return
        val blocks = pendingResults
        addJsonObject { put("role", "user"); put("content", JsonArray(blocks)) }
        pendingResults = mutableListOf()
    }
    turns.forEach { t ->
        when (t) {
            is Turn.ToolResult -> pendingResults += buildJsonObject {
                put("type", "tool_result"); put("tool_use_id", t.callId); put("content", t.content)
            }
            is Turn.User -> {
                flushResults()
                addJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        t.photoData.forEach { p ->
                            addJsonObject {
                                put("type", "image")
                                putJsonObject("source") { put("type", "base64"); put("media_type", "image/jpeg"); put("data", p) }
                            }
                        }
                        addJsonObject { put("type", "text"); put("text", userText(t)) }
                    }
                }
            }
            is Turn.Assistant -> {
                flushResults()
                addJsonObject {
                    put("role", "assistant")
                    putJsonArray("content") {
                        if (t.text.isNotEmpty()) addJsonObject { put("type", "text"); put("text", t.text) }
                        t.toolCalls.forEach { c ->
                            addJsonObject {
                                put("type", "tool_use"); put("id", c.id); put("name", c.name)
                                put("input", parseArgs(c.arguments, json))
                            }
                        }
                    }
                }
            }
        }
    }
    flushResults()
}

private fun parseArgs(args: String, json: Json): JsonElement =
    runCatching { json.parseToJsonElement(args) }.getOrNull()?.takeIf { it is JsonObject } ?: JsonObject(emptyMap())

class MessagesStream(private val json: Json) {
    private val text = StringBuilder()
    private val blocks = sortedMapOf<Int, Triple<String, String, StringBuilder>>()

    fun onData(data: String): LlmEvent? {
        val ev = json.parseToJsonElement(data).jsonObject
        val index = ev["index"]?.jsonPrimitive?.intOrNull ?: 0
        when (ev["type"]?.jsonPrimitive?.contentOrNull) {
            "content_block_start" -> {
                val b = ev["content_block"]?.jsonObject ?: return null
                if (b["type"]?.jsonPrimitive?.contentOrNull == "tool_use") {
                    blocks[index] = Triple(
                        b["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        b["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        StringBuilder(),
                    )
                }
            }
            "content_block_delta" -> {
                val d = ev["delta"]?.jsonObject ?: return null
                when (d["type"]?.jsonPrimitive?.contentOrNull) {
                    "text_delta" -> {
                        val piece = d["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (piece.isNotEmpty()) {
                            text.append(piece)
                            return LlmEvent.TextDelta(piece)
                        }
                    }
                    "input_json_delta" -> blocks[index]?.third?.append(d["partial_json"]?.jsonPrimitive?.contentOrNull.orEmpty())
                    "thinking_delta" -> d["thinking"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { return LlmEvent.ReasoningDelta(it) }
                }
            }
            "message_stop" -> return completed()
        }
        return null
    }

    fun completed(): LlmEvent.Completed = LlmEvent.Completed(
        text.toString(),
        blocks.values.map { (id, name, args) -> ToolCall(id, name, args.toString().ifBlank { "{}" }) },
    )
}

// ---------- responses (OpenAI Responses: Muse y modelos de OpenAI) ----------

fun responsesRequest(model: String, system: String, turns: List<Turn>, tools: List<ToolSpec>, maxTokens: Int): JsonObject =
    buildJsonObject {
        put("model", model)
        put("stream", true)
        put("max_output_tokens", maxTokens)
        put("instructions", system)
        // Sin estado en el servidor: cada petición lleva el historial entero.
        put("store", false)
        putJsonObject("reasoning") { put("summary", "auto") }
        putJsonArray("input") {
            turns.forEach { t ->
                when (t) {
                    is Turn.User -> addJsonObject {
                        put("role", "user")
                        if (t.photoData.isEmpty()) put("content", userText(t))
                        else putJsonArray("content") {
                            addJsonObject { put("type", "input_text"); put("text", userText(t)) }
                            t.photoData.forEach { p -> addJsonObject { put("type", "input_image"); put("image_url", dataUrl(p)) } }
                        }
                    }
                    is Turn.Assistant -> {
                        if (t.text.isNotEmpty()) addJsonObject { put("role", "assistant"); put("content", t.text) }
                        t.toolCalls.forEach { c ->
                            addJsonObject {
                                put("type", "function_call"); put("call_id", c.id); put("name", c.name); put("arguments", c.arguments)
                            }
                        }
                    }
                    is Turn.ToolResult -> addJsonObject {
                        put("type", "function_call_output"); put("call_id", t.callId); put("output", t.content)
                    }
                }
            }
        }
        if (tools.isNotEmpty()) putJsonArray("tools") {
            tools.forEach { s ->
                addJsonObject {
                    put("type", "function"); put("name", s.name); put("description", s.description); put("parameters", s.parameters)
                }
            }
        }
    }

// Eventos con nombre (response.*): texto y resumen del razonamiento llegan en
// deltas; cada llamada a herramienta, completa en output_item.done.
class ResponsesStream(private val json: Json) {
    private val text = StringBuilder()
    private val calls = mutableListOf<ToolCall>()
    private var summaryParts = 0

    fun onData(data: String): LlmEvent? {
        val ev = json.parseToJsonElement(data).jsonObject
        return when (ev["type"]?.jsonPrimitive?.contentOrNull) {
            // Cada parte del resumen es una idea: sin esto quedan pegadas ("cards.Compiling").
            "response.reasoning_summary_part.added" -> if (summaryParts++ > 0) LlmEvent.ReasoningDelta("\n\n") else null
            "response.output_text.delta" -> ev.delta()?.let { text.append(it); LlmEvent.TextDelta(it) }
            "response.reasoning_summary_text.delta", "response.reasoning_text.delta" -> ev.delta()?.let { LlmEvent.ReasoningDelta(it) }
            "response.output_item.done" -> {
                val item = ev["item"]?.jsonObject
                if (item?.get("type")?.jsonPrimitive?.contentOrNull == "function_call") {
                    val name = item["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (name.isNotEmpty()) calls += ToolCall(
                        item["call_id"]?.jsonPrimitive?.contentOrNull ?: "call_${calls.size}",
                        name,
                        item["arguments"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "{}",
                    )
                }
                null
            }
            // incomplete = se acabaron los tokens: se entrega lo que haya.
            "response.completed", "response.incomplete" -> completed()
            "response.failed" -> LlmEvent.Failed(
                ApiError.Http(0, ev["response"]?.jsonObject?.get("error")?.let { (it as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull } ?: "failed")
            )
            else -> null
        }
    }

    fun completed(): LlmEvent.Completed = LlmEvent.Completed(text.toString(), calls.toList())

    private fun JsonObject.delta(): String? = this["delta"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }
}

// Para errores que llegan dentro del stream ({"type":"error",...}).
fun streamError(data: String, json: Json): String? = runCatching {
    val o = json.parseToJsonElement(data).jsonObject
    if (o["type"]?.jsonPrimitive?.contentOrNull == "error" || "error" in o) {
        (o["error"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: "error"
    } else null
}.getOrNull()
