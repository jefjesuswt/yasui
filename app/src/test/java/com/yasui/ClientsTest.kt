package com.yasui

import com.yasui.data.ebay.EbayAuth
import com.yasui.data.net.ApiError
import com.yasui.data.net.ApiResult
import com.yasui.data.net.Endpoints
import com.yasui.data.net.call
import com.yasui.data.net.errorFor
import com.yasui.data.opencode.SystemOneClient
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Before
import org.junit.Test

class ClientsTest {
    private val server = MockWebServer()
    private val http = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var endpoints: Endpoints

    @Before fun start() {
        server.start()
        endpoints = Endpoints(ebay = server.url("/"), openCode = server.url("/inference/"), modelsDev = server.url("/"))
    }

    @After fun stop() = server.close()

    private fun reply(code: Int, body: String, vararg headers: Pair<String, String>) {
        server.enqueue(
            MockResponse.Builder().code(code).body(body)
                .apply { headers.forEach { (k, v) -> addHeader(k, v) } }
                .build()
        )
    }

    @Test fun statusCodesBecomeTypedErrors() {
        assertEquals(ApiError.InvalidCredentials, errorFor(401, null))
        assertEquals(ApiError.InvalidCredentials, errorFor(403, null))
        assertEquals(ApiError.RateLimited(30), errorFor(429, null, "30"))
        assertEquals(ApiError.RateLimited(null), errorFor(429, null, "soon"))
        assertEquals(ApiError.Http(500, "boom"), errorFor(500, "boom"))
    }

    @Test fun badJsonIsParseErrorNotCrash() = runTest {
        reply(200, "not json")
        val r = http.call(Request.Builder().url(server.url("/x")).build()) {
            json.parseToJsonElement(it)
        }
        assertIs<ApiError.Parse>((r as ApiResult.Err).error)
    }

    @Test fun unreachableHostIsNetworkError() = runTest {
        val url = server.url("/x")
        server.close()
        val r = http.call(Request.Builder().url(url).build()) { it }
        assertIs<ApiError.Network>((r as ApiResult.Err).error)
    }

    @Test fun ebayTokenUsesBasicAuthAndClientCredentials() = runTest {
        reply(200, """{"access_token":"v^1.1#abc","expires_in":7200,"token_type":"Application Access Token"}""")
        val r = EbayAuth(http, json, endpoints).requestToken(" id ", "secret")

        val token = (r as ApiResult.Ok).value
        assertEquals("v^1.1#abc", token.accessToken)
        assertEquals(7200, token.expiresInSeconds)
        val req = server.takeRequest()
        assertEquals("/identity/v1/oauth2/token", req.url.encodedPath)
        // Basic base64("id:secret"): los espacios pegados se recortan.
        assertEquals("Basic aWQ6c2VjcmV0", req.headers["Authorization"])
        val form = req.body!!.utf8()
        assertTrue("grant_type=client_credentials" in form)
        assertTrue("scope=https%3A%2F%2Fapi.ebay.com%2Foauth%2Fapi_scope" in form)
    }

    @Test fun ebayRejectsBadCredentials() = runTest {
        reply(401, """{"error":"invalid_client","error_description":"client authentication failed"}""")
        val r = EbayAuth(http, json, endpoints).requestToken("x", "y")
        assertEquals(ApiError.InvalidCredentials, (r as ApiResult.Err).error)
    }

    @Test fun jevProbeHitsSystemOneWithBearer() = runTest {
        reply(200, """{"is_test":{"noul":0.98}}""")
        val r = SystemOneClient(http, json, endpoints).probe("sk-test")

        assertIs<ApiResult.Ok<*>>(r)
        val req = server.takeRequest()
        assertEquals("/inference/systemone/v1/systemone", req.url.encodedPath)
        assertEquals("Bearer sk-test", req.headers["Authorization"])
        val body = json.parseToJsonElement(req.body!!.utf8()).toString()
        assertTrue("\"model\":\"jev-1.13\"" in body)
        assertTrue("\"type\":\"noul\"" in body)
    }

    @Test fun jevRateLimitKeepsRetryAfter() = runTest {
        reply(429, """{"type":"error"}""", "Retry-After" to "12")
        val r = SystemOneClient(http, json, endpoints).probe("sk-test")
        assertEquals(ApiError.RateLimited(12), (r as ApiResult.Err).error)
    }
}
