package com.yasui.domain

// Lo que comparte la app de eBay: texto con un enlace (corto, ebay.us/...,
// o largo, ebay.com/itm/<id>). Puro: la redirección la sigue EbayBrowse.

private val URL = Regex("""https?://[^\s"'<>]+""")
private val ITM = Regex("""/itm/(?:[^/?#]+/)?(\d{9,15})(?:[/?#]|$)""")
private val ITEM_PARAM = Regex("""[?&]item=(\d{9,15})""")

// El primer enlace de eBay del texto (cualquier dominio ebay.* o ebay.us).
fun ebayLinkIn(text: String): String? = URL.findAll(text).map { it.value.trimEnd('.', ',', ')') }.firstOrNull { url ->
    val host = url.substringAfter("://").substringBefore('/').substringBefore('?').lowercase()
    host == "ebay.us" || host.endsWith(".ebay.us") || host.split('.').contains("ebay")
}

// Id "legacy" del anuncio (el número de la URL), si el enlace ya lo trae.
fun legacyIdIn(url: String): String? =
    ITM.find(url)?.groupValues?.get(1) ?: ITEM_PARAM.find(url)?.groupValues?.get(1)
