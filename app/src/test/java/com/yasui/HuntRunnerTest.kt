package com.yasui

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.yasui.data.AgentPrefs
import com.yasui.data.ebay.Clock
import com.yasui.data.ebay.EbayAuth
import com.yasui.data.ebay.EbayBrowse
import com.yasui.data.ebay.EbayTokens
import com.yasui.data.hunts.DealAlerts
import com.yasui.data.hunts.HuntRunner
import com.yasui.data.hunts.HuntStore
import com.yasui.data.net.Endpoints
import com.yasui.data.secrets.SecretStore
import com.yasui.data.secrets.SecretsSerializer
import com.yasui.domain.AiScore
import com.yasui.domain.ApiResult
import com.yasui.domain.HuntMatch
import com.yasui.domain.HuntQuery
import com.yasui.domain.HuntRule
import com.yasui.domain.Listing
import com.yasui.domain.Money
import com.yasui.domain.Scorer
import java.io.File
import java.math.BigDecimal
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Test

class HuntRunnerTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val dir = createTempDirectory().toFile()
    private val server = MockWebServer()

    @After fun stop() {
        server.close()
        dir.deleteRecursively()
    }

    private fun item(id: String, usd: String) =
        """{"itemId":"$id","title":"Fujifilm X100V $id","price":{"value":"$usd","currency":"USD"},
        "shippingOptions":[{"shippingCostType":"FIXED","shippingCost":{"value":"0.00","currency":"USD"}}],"itemWebUrl":"https://www.ebay.com/itm/$id"}"""

    // Una pasada busca, puntúa y avisa una vez; la siguiente no repite el aviso.
    @Test fun runAlertsOnceAndNeverStoresResults() = runTest {
        server.start()
        var searches = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.url.encodedPath.endsWith("/oauth2/token")) MockResponse.Builder().body("""{"access_token":"t","expires_in":7200}""").build()
                else {
                    searches++
                    MockResponse.Builder().body("""{"total":2,"offset":0,"itemSummaries":[${item("a", "1300.00")},${item("b", "1049.00")}]}""").build()
                }
        }
        val endpoints = Endpoints(ebay = server.url("/"))
        val http = OkHttpClient()
        val prefs = AgentPrefs(PreferenceDataStoreFactory.create(scope = backgroundScope) { File(dir, "p.preferences_pb") })
        val secrets = SecretStore(DataStoreFactory.create(SecretsSerializer, scope = backgroundScope) { File(dir, "s.json") })
        secrets.saveEbay("id", "secret")
        val ebay = EbayBrowse(http, json, endpoints, EbayTokens(EbayAuth(http, json, endpoints), secrets, Clock { 0 }), prefs)
        val scored = mutableListOf<String>()
        val scorer = object : Scorer {
            override suspend fun score(query: String, listing: Listing): ApiResult<AiScore> {
                scored += listing.itemId
                return ApiResult.Ok(AiScore(9.0, 0.6, 0.95))
            }
        }
        val alerts = mutableListOf<HuntMatch>()
        val store = HuntStore(File(dir, "hunts"), json) { 0L }
        val runner = HuntRunner(store, ebay, scorer, DealAlerts { _, m -> alerts += m }, { 0L })
        val h = assertNotNull(store.create("X100V", HuntQuery("fujifilm x100v"), HuntRule.AtOrBelow(Money(BigDecimal("1100"), "USD"))))

        assertEquals(1, runner.runDue())
        assertEquals(listOf("b"), scored, "Jev solo ve los que pasan el precio")
        assertEquals("b", alerts.single().itemId)
        assertEquals(0, runner.runDue(), "no le toca todavía")
        assertEquals(0, runner.runDue(onlyId = h.id), "\"Buscar ahora\" corre, pero no repite el aviso")
        assertEquals(2, searches)
        val saved = File(dir, "hunts/hunts.json").readText()
        assertEquals(false, "1300" in saved, "los resultados no se guardan, solo el hallazgo")
    }
}
