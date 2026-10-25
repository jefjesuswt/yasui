package com.yasui.domain

data class WebResult(val title: String, val url: String, val content: String, val published: String?)

data class WebPage(val url: String, val content: String)

// Investigación web del agente. Tavily hoy; otro buscador se enchufa aquí.
interface WebResearch {
    // Sin key no se le ofrecen al modelo las herramientas de investigación.
    suspend fun configured(): Boolean
    suspend fun search(query: String, domains: List<String>, recent: Boolean, max: Int = 6): ApiResult<List<WebResult>>
    suspend fun extract(urls: List<String>, focus: String?): ApiResult<List<WebPage>>
}
