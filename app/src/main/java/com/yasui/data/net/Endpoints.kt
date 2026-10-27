package com.yasui.data.net

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

// Bases de cada servicio. En tests se sustituyen por MockWebServer.
data class Endpoints(
    val ebay: HttpUrl = "https://api.ebay.com/".toHttpUrl(),
    val openCode: HttpUrl = "https://opencode.ai/inference/".toHttpUrl(),
    // Catálogo de capacidades (endpoint, tool calling, imagen, precio) que
    // usa el propio OpenCode; /inference/v1/models solo da los ids.
    val modelsDev: HttpUrl = "https://models.dev/".toHttpUrl(),
    val tavily: HttpUrl = "https://api.tavily.com/".toHttpUrl(),
    val telegram: HttpUrl = "https://api.telegram.org/".toHttpUrl(),
)
