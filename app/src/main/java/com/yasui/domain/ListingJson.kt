package com.yasui.domain

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Resumen de un anuncio para el modelo: lo justo para decidir, pocos tokens.
// Sin nada del vendedor salvo su nota (la app no maneja su usuario).
fun Listing.toAgentJson(now: Long = System.currentTimeMillis()): JsonObject = buildJsonObject {
    put("id", itemId)
    put("title", title)
    put("price_usd", price.amount.toPlainString())
    put("total_usd", total?.amount?.toPlainString() ?: "unknown")
    put(
        "shipping",
        when {
            shipping == null -> "unknown"
            shipping.amount.signum() == 0 -> "free"
            else -> shipping.amount.toPlainString()
        },
    )
    condition?.let { put("condition", it) }
    seller.feedbackPercent?.let { put("seller_positive_pct", it) }
    seller.feedbackScore?.let { put("seller_ratings", it) }
    specs.ramGb?.let { put("ram_gb", it) }
    specs.storageGb?.let { put("storage_gb", it) }
    specs.cpu?.let { put("cpu", it) }
    if (hasVariations) put("variations", "price shown is for one configuration only")
    auction?.let { a ->
        put("auction", buildJsonObject {
            put("current_bid_usd", a.currentBid.amount.toPlainString())
            put("bids", a.bids)
            a.endsAt?.let { put("ends_in_hours", ((it - now) / 360_000L).coerceAtLeast(0) / 10.0) }
            put("buy_it_now", !auctionOnly)
        })
    }
}

fun compactListings(listings: List<Listing>): String =
    buildJsonArray { listings.forEach { add(it.toAgentJson()) } }.toString()
