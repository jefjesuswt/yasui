package com.yasui

import androidx.datastore.core.DataStoreFactory
import com.yasui.data.agent.hostOf
import com.yasui.data.agent.sitesFrom
import com.yasui.data.agent.tableFrom
import com.yasui.data.net.Endpoints
import com.yasui.data.research.TavilyClient
import com.yasui.data.research.parseExtract
import com.yasui.data.research.parseSearch
import com.yasui.data.secrets.SecretStore
import com.yasui.data.secrets.SecretsSerializer
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Test

class ResearchTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val server = MockWebServer()
    private val dir = createTempDirectory("research").toFile()

    @After fun stop() {
        server.close()
        dir.deleteRecursively()
    }

    private fun args(s: String) = json.parseToJsonElement(s).jsonObject

    @Test fun parsesSearchAndExtract() {
        val results = parseSearch(json, """{"query":"q","results":[
            {"title":"Best GPU","url":"https://reddit.com/r/a","content":"RX 6800","score":0.9,"published_date":"2026-05-01"},
            {"title":"no url"}]}""")
        assertEquals(1, results.size)
        assertEquals("2026-05-01", results[0].published)
        val pages = parseExtract(json, """{"results":[{"url":"https://x.com","raw_content":"text"}],"failed_results":[{"url":"https://y.com","error":"x"}]}""")
        assertEquals("text", pages.single().content)
    }

    @Test fun tableIsTrimmedToFitTheChat() {
        assertNull(tableFrom(args("""{"columns":["only"],"rows":[["a"]]}""")), "una columna no es tabla")
        assertNull(tableFrom(args("""{"columns":["a","b"],"rows":[]}""")))
        val t = tableFrom(args("""{"columns":["a","b","c","d","e","f"],"rows":[["1","2","3","4","5","6","7"]],"highlight_row":4}"""))!!
        assertEquals(5, t.columns.size)
        assertEquals(5, t.rows.single().size)
        assertNull(t.highlight, "fila inexistente")
    }

    @Test fun sitesBecomeBareDomains() {
        assertEquals(listOf("reddit.com", "techpowerup.com"), sitesFrom(args("""{"sites":["https://www.reddit.com/r/x","reddit.com","techpowerup.com","not a site"]}""")))
        assertEquals("old.reddit.com", hostOf("http://old.reddit.com/r/a?x=1"))
        assertNull(hostOf("javascript:alert(1)"))
    }

    @Test fun tavilySendsKeyAndDomainsAndMaps432() = runTest {
        server.start()
        val secrets = SecretStore(DataStoreFactory.create(SecretsSerializer, scope = backgroundScope) { File(dir, "s.json") })
        val tavily = TavilyClient(OkHttpClient(), json, Endpoints(tavily = server.url("/")), secrets)

        assertEquals(ApiResult.Err(ApiError.NotConfigured), tavily.search("q", emptyList(), recent = false))
        assertEquals(false, tavily.configured())

        secrets.saveTavily("tvly-test-key")
        server.enqueue(MockResponse.Builder().body("""{"results":[{"title":"t","url":"https://reddit.com/r/a","content":"c"}]}""").build())
        val ok = tavily.search("gpu vram", listOf("reddit.com"), recent = true, max = 50)
        assertIs<ApiResult.Ok<*>>(ok)
        val req = server.takeRequest()
        assertEquals("/search", req.url.encodedPath)
        assertEquals("Bearer tvly-test-key", req.headers["Authorization"])
        val body = args(req.body!!.utf8())
        assertEquals("reddit.com", body["include_domains"].toString().trim('[', ']', '"'))
        assertEquals("\"year\"", body["time_range"].toString())
        assertEquals("10", body["max_results"].toString(), "max acotado")

        server.enqueue(MockResponse.Builder().code(432).body("""{"detail":{"error":"limit"}}""").build())
        assertEquals(ApiResult.Err(ApiError.NoFunds), tavily.extract(listOf("https://x.com"), "drivers"))
        assertTrue(server.takeRequest().url.encodedPath.endsWith("/extract"))
    }
}
