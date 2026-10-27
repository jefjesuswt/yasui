package com.yasui

import com.yasui.data.opencode.CompletionsStream
import com.yasui.data.opencode.MessagesStream
import com.yasui.data.opencode.ResponsesStream
import com.yasui.data.opencode.responsesRequest
import com.yasui.data.opencode.completionsRequest
import com.yasui.data.opencode.messagesRequest
import com.yasui.domain.LlmEvent
import com.yasui.domain.ToolCall
import com.yasui.domain.ToolSpec
import com.yasui.domain.Turn
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Test

class ChatAdaptersTest {
    private val json = Json { ignoreUnknownKeys = true }

    // `data:` de cada evento de una captura real (OpenCode Go, oct 2026).
    private fun events(fixture: String): List<String> =
        javaClass.getResource("/sse/$fixture")!!.readText().lines()
            .filter { it.startsWith("data:") }.map { it.removePrefix("data:").trim() }

    private val tool = ToolSpec("search_ebay", "Search eBay", buildJsonObject { put("type", "object") })

    private val history = listOf(
        Turn.User("find a m920q"),
        Turn.Assistant("Searching.", listOf(ToolCall("c1", "search_ebay", """{"query":"m920q"}"""), ToolCall("c2", "search_ebay", """{"query":"m720q"}"""))),
        Turn.ToolResult("c1", "search_ebay", """{"items":[]}"""),
        Turn.ToolResult("c2", "search_ebay", """{"items":[]}"""),
        Turn.User("thanks"),
    )

    @Test fun completionsStreamAssemblesToolCallAndText() {
        val s = CompletionsStream(json)
        val deltas = mutableListOf<String>()
        var done: LlmEvent.Completed? = null
        events("completions-tool-call.txt").forEach { d ->
            when (val e = s.onData(d)) {
                is LlmEvent.TextDelta -> deltas += e.text
                is LlmEvent.Completed -> done = e
                else -> Unit
            }
        }
        val c = done!!
        assertTrue(deltas.joinToString("").startsWith("I'll search eBay"))
        assertEquals(deltas.joinToString(""), c.text)
        assertEquals(1, c.toolCalls.size)
        assertEquals("search_ebay", c.toolCalls[0].name)
        assertTrue(c.toolCalls[0].id.startsWith("call_"))
        val args = json.parseToJsonElement(c.toolCalls[0].arguments).jsonObject
        assertTrue("m920q" in args["query"]!!.jsonPrimitive.content.lowercase())
    }

    // DeepSeek por Go: primero razona (reasoning_content), luego contesta.
    @Test fun completionsStreamSeparatesReasoningFromText() {
        val s = CompletionsStream(json)
        val reasoning = StringBuilder()
        val text = StringBuilder()
        var done: LlmEvent.Completed? = null
        events("completions-reasoning.txt").forEach { d ->
            when (val e = s.onData(d)) {
                is LlmEvent.ReasoningDelta -> reasoning.append(e.text)
                is LlmEvent.TextDelta -> text.append(e.text)
                is LlmEvent.Completed -> done = e
                else -> Unit
            }
        }
        assertTrue(reasoning.startsWith("We need answer"))
        assertTrue(text.startsWith("The RTX 30"))
        assertEquals(text.toString(), done!!.text, "el razonamiento no entra en la respuesta")
    }

    // GLM por Go: tool_calls, delta y choices pueden venir en null.
    @Test fun completionsStreamToleratesNulls() {
        val s = CompletionsStream(json)
        assertEquals(null, s.onData("""{"choices":null}"""))
        assertEquals(null, s.onData("""{"choices":[{"index":0,"delta":null}]}"""))
        assertEquals(LlmEvent.TextDelta("Hi"), s.onData("""{"choices":[{"index":0,"delta":{"content":"Hi","tool_calls":null,"reasoning_content":null}}]}"""))
        assertEquals("Hi", s.completed().text)
    }

    @Test fun messagesStreamEmitsThinking() {
        val e = MessagesStream(json).onData("""{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"Comparing VRAM"}}""")
        assertEquals(LlmEvent.ReasoningDelta("Comparing VRAM"), e)
    }

    // Muse por Go (Responses): texto, razonamiento resumido y function_call.
    @Test fun responsesStreamAssemblesToolCall() {
        val s = ResponsesStream(json)
        var done: LlmEvent.Completed? = null
        val text = StringBuilder()
        events("responses-tool-call.txt").forEach { d ->
            when (val e = s.onData(d)) {
                is LlmEvent.TextDelta -> text.append(e.text)
                is LlmEvent.Completed -> done = e
                else -> Unit
            }
        }
        val c = done!!
        assertEquals(text.toString(), c.text)
        assertEquals("search_ebay", c.toolCalls.single().name)
        assertTrue(c.toolCalls.single().id.startsWith("call_"))
        assertTrue("rx 6800" in c.toolCalls.single().arguments.lowercase())
    }

    @Test fun responsesStreamEmitsReasoningSummary() {
        val s = ResponsesStream(json)
        val reasoning = events("responses-reasoning.txt").mapNotNull { (s.onData(it) as? LlmEvent.ReasoningDelta)?.text }
        assertTrue(reasoning.first().startsWith("Evaluating used VRAM"))
        assertEquals(listOf("\n\n"), reasoning.filter { it.isBlank() }, "dos partes, un separador")
    }

    @Test fun responsesRequestShape() {
        val body = responsesRequest("muse", "sys", history, listOf(tool), 4096)
        assertEquals("sys", body["instructions"]!!.jsonPrimitive.content)
        val input = body["input"]!!.jsonArray.map { it.jsonObject }
        val types = input.map { it["type"]?.jsonPrimitive?.content ?: it["role"]!!.jsonPrimitive.content }
        assertEquals(listOf("user", "assistant", "function_call", "function_call", "function_call_output", "function_call_output", "user"), types)
        assertEquals("c2", input[3]["call_id"]!!.jsonPrimitive.content)
        assertEquals("search_ebay", body["tools"]!!.jsonArray[0].jsonObject["name"]!!.jsonPrimitive.content)
    }

    @Test fun messagesStreamAssemblesToolUse() {
        val s = MessagesStream(json)
        var done: LlmEvent.Completed? = null
        events("messages-tool-call.txt").forEach { d -> (s.onData(d) as? LlmEvent.Completed)?.let { done = it } }
        val c = done!!
        assertEquals(1, c.toolCalls.size)
        assertTrue(c.toolCalls[0].id.startsWith("toolu_"))
        assertEquals("search_ebay", c.toolCalls[0].name)
        val args = json.parseToJsonElement(c.toolCalls[0].arguments).jsonObject
        assertTrue("m92" in args["query"]!!.jsonPrimitive.content.lowercase())
    }

    @Test fun completionsRequestShape() {
        val r = completionsRequest("m", "sys", history, listOf(tool), 1000)
        val msgs = r["messages"]!!.jsonArray
        assertEquals("system", msgs[0].jsonObject["role"]!!.jsonPrimitive.content)
        val asst = msgs[2].jsonObject
        assertEquals(2, asst["tool_calls"]!!.jsonArray.size)
        assertEquals("""{"query":"m920q"}""", asst["tool_calls"]!!.jsonArray[0].jsonObject["function"]!!.jsonObject["arguments"]!!.jsonPrimitive.content)
        assertEquals("tool", msgs[3].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("c2", msgs[4].jsonObject["tool_call_id"]!!.jsonPrimitive.content)
        assertEquals("function", r["tools"]!!.jsonArray[0].jsonObject["type"]!!.jsonPrimitive.content)
        // Solo tool_calls, sin texto: content null.
        val onlyCalls = completionsRequest("m", "s", listOf(Turn.Assistant("", listOf(ToolCall("x", "t", "{}")))), emptyList(), 10)
        assertEquals(JsonNull, onlyCalls["messages"]!!.jsonArray[1].jsonObject["content"])
    }

    @Test fun messagesRequestGroupsToolResultsAndAlternates() {
        val r = messagesRequest("m", "sys", history, listOf(tool), 1000, json)
        assertEquals("sys", r["system"]!!.jsonPrimitive.content)
        val msgs = r["messages"]!!.jsonArray
        assertEquals(listOf("user", "assistant", "user", "user"), msgs.map { it.jsonObject["role"]!!.jsonPrimitive.content })
        val asst = msgs[1].jsonObject["content"]!!.jsonArray
        assertEquals("text", asst[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("m920q", asst[1].jsonObject["input"]!!.jsonObject["query"]!!.jsonPrimitive.content)
        val results = msgs[2].jsonObject["content"]!!.jsonArray
        assertEquals(2, results.size, "dos tool_result en un solo mensaje")
        assertEquals("c2", results[1].jsonObject["tool_use_id"]!!.jsonPrimitive.content)
        assertIs<kotlinx.serialization.json.JsonObject>(r["tools"]!!.jsonArray[0].jsonObject["input_schema"])
    }

    @Test fun photosGoAsImagesOnlyWithDataAndAlwaysAsANote() {
        val seen = Turn.User("what is this?", photos = listOf("c/1.jpg"), photoData = listOf("QUJD"))
        val blind = Turn.User("what is this?", photos = listOf("c/1.jpg"))
        val c = completionsRequest("m", "sys", listOf(seen), emptyList(), 100)["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertEquals("data:image/jpeg;base64,QUJD", c[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        assertTrue("search_by_photo" in c[0].jsonObject["text"]!!.jsonPrimitive.content)
        val m = messagesRequest("m", "sys", listOf(seen), emptyList(), 100, json)["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        assertEquals("image", m[0].jsonObject["type"]!!.jsonPrimitive.content, "la imagen antes del texto")
        assertEquals("QUJD", m[0].jsonObject["source"]!!.jsonObject["data"]!!.jsonPrimitive.content)
        val r = responsesRequest("m", "sys", listOf(seen), emptyList(), 100)["input"]!!.jsonArray.last().jsonObject["content"]!!.jsonArray
        assertEquals("input_image", r[1].jsonObject["type"]!!.jsonPrimitive.content)
        val text = completionsRequest("m", "sys", listOf(blind), emptyList(), 100)["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonPrimitive.content
        assertTrue("You cannot see them" in text, "sin visión: solo la nota")
        assertEquals(emptyList(), json.decodeFromString(Turn.serializer(), json.encodeToString(Turn.serializer(), seen)).let { (it as Turn.User).photoData }, "los bytes no van al disco")
    }
}
