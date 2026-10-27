package com.yasui

import com.yasui.data.net.Endpoints
import com.yasui.data.telegram.TelegramClient
import com.yasui.data.telegram.lastStartChat
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Test

class TelegramTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val server = MockWebServer()

    @After fun stop() = server.close()

    @Test fun startChatIsTheLastPrivateStart() {
        val updates = json.parseToJsonElement(
            """[{"update_id":1,"message":{"chat":{"id":11,"type":"private"},"text":"/start"}},
               {"update_id":2,"message":{"chat":{"id":-5,"type":"group"},"text":"/start"}},
               {"update_id":3,"message":{"chat":{"id":22,"type":"private"},"text":"hola"}},
               {"update_id":4,"message":{"chat":{"id":9152075224123,"type":"private"},"text":"/start abc"}},
               {"update_id":5,"edited_message":{"chat":{"id":33,"type":"private"},"text":"/start"}}]"""
        ) as JsonArray
        assertEquals(9152075224123, lastStartChat(updates), "el más reciente, privado, con /start; id de 64 bits")
        assertNull(lastStartChat(JsonArray(emptyList())))
    }

    @Test fun sendPostsJsonAndMapsErrors() = runTest {
        val seen = mutableListOf<String>()
        server.start()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += request.url.encodedPath + " " + request.body?.utf8()
                return if ("/botbad/" in request.url.encodedPath) MockResponse.Builder().code(401).body("""{"ok":false,"error_code":401,"description":"Unauthorized"}""").build()
                else MockResponse.Builder().body("""{"ok":true,"result":{"message_id":1}}""").build()
            }
        }
        val tg = TelegramClient(OkHttpClient(), json, Endpoints(telegram = server.url("/")))
        assertIs<ApiResult.Ok<Unit>>(tg.send("123:abc", 42, "Oferta para \"X100V\""))
        assertTrue(seen.single().startsWith("/bot123:abc/sendMessage "))
        assertTrue("\"chat_id\":42" in seen.single() && "X100V" in seen.single())
        val bad = tg.send("bad", 42, "x")
        assertIs<ApiResult.Err>(bad)
        assertEquals(ApiError.InvalidCredentials, bad.error)
    }
}
