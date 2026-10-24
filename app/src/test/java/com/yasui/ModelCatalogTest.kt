package com.yasui

import com.yasui.data.opencode.ChatApi
import com.yasui.data.opencode.apiFor
import com.yasui.data.opencode.buildCatalog
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class ModelCatalogTest {
    // Recorte con la forma real de models.dev (sección "opencode").
    private val modelsDev = Json.parseToJsonElement(
        """
        {"models":{
          "chat-a":{"name":"Chat A","tool_call":true,"modalities":{"input":["text","image"]},
                    "cost":{"input":0.15,"output":0.47},
                    "provider":{"npm":"@ai-sdk/anthropic"}},
          "chat-b":{"name":"Chat B","tool_call":true,"modalities":{"input":["text"]},
                    "cost":{"input":0,"output":0}},
          "gpt-x":{"name":"GPT X","tool_call":true,"provider":{"npm":"@ai-sdk/openai"}},
          "no-tools":{"name":"No Tools","tool_call":false},
          "old":{"name":"Old","tool_call":true,"status":"deprecated"},
          "not-offered":{"name":"Not Offered","tool_call":true}
        }}
        """
    ).jsonObject

    private val available = setOf("chat-a", "chat-b", "gpt-x", "no-tools", "old", "jev-1.13")

    @Test fun keepsOnlyOfferedAndDescribedChatModels() {
        val ids = buildCatalog(available, modelsDev).map { it.id }.toSet()
        assertEquals(setOf("chat-a", "chat-b", "gpt-x", "no-tools"), ids)
    }

    @Test fun capabilitiesAndOrder() {
        val list = buildCatalog(available, modelsDev)
        val a = list.first { it.id == "chat-a" }
        assertEquals(ChatApi.MESSAGES, a.api)
        assertTrue(a.vision)
        assertTrue(a.usable)
        assertEquals(0.15, a.costIn)

        val b = list.first { it.id == "chat-b" }
        assertEquals(ChatApi.COMPLETIONS, b.api)
        assertTrue(b.free)

        assertFalse(list.first { it.id == "gpt-x" }.usable, "/responses aún sin adaptador")
        assertFalse(list.first { it.id == "no-tools" }.usable, "el agente necesita tools")
        // Usables primero.
        assertEquals(listOf("chat-a", "chat-b"), list.take(2).map { it.id })
    }

    @Test fun endpointFromAiSdkPackage() {
        assertEquals(ChatApi.COMPLETIONS, apiFor(null))
        assertEquals(ChatApi.COMPLETIONS, apiFor("@ai-sdk/openai-compatible"))
        assertEquals(ChatApi.COMPLETIONS, apiFor("@ai-sdk/mistral"))
        assertEquals(ChatApi.MESSAGES, apiFor("@ai-sdk/anthropic"))
        assertEquals(ChatApi.RESPONSES, apiFor("@ai-sdk/openai"))
        assertEquals(ChatApi.GOOGLE, apiFor("@ai-sdk/google"))
    }
}
