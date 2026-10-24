package com.yasui.data.ebay

import com.yasui.data.net.ApiResult
import com.yasui.data.net.Endpoints
import com.yasui.data.net.call
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class AppToken(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresInSeconds: Long,
)

// Token de aplicación (client credentials): solo lectura de datos públicos,
// sin usuario de eBay de por medio. El caché y la renovación van en la etapa 2.
@Singleton
class EbayAuth @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val endpoints: Endpoints,
) {
    suspend fun requestToken(clientId: String, clientSecret: String): ApiResult<AppToken> {
        val req = Request.Builder()
            .url(endpoints.ebay.resolve("identity/v1/oauth2/token")!!)
            .header("Authorization", Credentials.basic(clientId.trim(), clientSecret.trim()))
            .post(
                FormBody.Builder()
                    .add("grant_type", "client_credentials")
                    .add("scope", SCOPE)
                    .build()
            )
            .build()
        return http.call(req) { json.decodeFromString(AppToken.serializer(), it) }
    }

    private companion object {
        const val SCOPE = "https://api.ebay.com/oauth/api_scope"
    }
}
