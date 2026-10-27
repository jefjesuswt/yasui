package com.yasui.data.opencode

import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.domain.map
import com.yasui.data.secrets.SecretStore
import com.yasui.domain.AiScore
import com.yasui.domain.Listing
import com.yasui.domain.ScoreWeights
import com.yasui.domain.Scorer
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// Jev por OpenCode Zen. Una petición por anuncio (Jev evalúa un state), con
// dos preguntas que se responden en paralelo dentro de la misma llamada.
@Singleton
class JevScorer @Inject constructor(
    private val client: SystemOneClient,
    private val secrets: SecretStore,
) : Scorer {
    override suspend fun score(query: String, listing: Listing): ApiResult<AiScore> {
        val key = secrets.secrets.first().openCodeKey
        if (key.isBlank()) return ApiResult.Err(ApiError.NotConfigured)
        return client.evaluate(key, jevRequest(query, listing)).map { parseJevScore(it) }
    }
}

// Pura. El state es la búsqueda + un resumen compacto del anuncio: Jev cobra
// por token de entrada, así que nada de descripciones largas.
fun jevRequest(query: String, l: Listing): JsonObject = buildJsonObject {
    put("model", SystemOneClient.MODEL)
    putJsonObject("state") {
        put("shopper_request", query)
        putJsonObject("listing") {
            put("title", l.title)
            put("price", "${l.price.amount} ${l.price.currency}")
            put("shipping", l.shipping?.let { "${it.amount} ${it.currency}" } ?: "unknown")
            l.condition?.let { put("condition", it) }
            l.seller.feedbackPercent?.let { put("seller_feedback_percent", it) }
            l.specs.ramGb?.let { put("ram_gb_parsed", it) }
            l.specs.storageGb?.let { put("storage_gb_parsed", it) }
            l.specs.cpu?.let { put("cpu_parsed", it) }
            listOfNotNull(
                "Multi-variation listing: the price shown is for one configuration only".takeIf { l.hasVariations },
                "Auction: the price is the current bid (${l.auction?.bids} bids), not the final price".takeIf { l.auctionOnly },
            ).takeIf { it.isNotEmpty() }?.let { put("note", it.joinToString(". ")) }
        }
    }
    putJsonObject("questions") {
        putJsonObject(Q_RELEVANT) {
            put("type", "noul")
            put(
                "instructions",
                "The listing is the kind of item the shopper is looking for and meets the stated requirements. " +
                    "A part or component counts when that part is what the shopper wants (e.g. a CPU for their build); " +
                    "an accessory, a spare part or a different kind of product does not count when they want the whole item",
            )
        }
        putJsonObject(Q_FIT) {
            put("type", "score")
            put("instructions", "How good a match and a deal is this listing for the shopper's request (specs, condition, price)")
            putJsonArray("criteria") { (1..10).forEach { add(it.toString()) } }
        }
    }
}

// answers.fit.score es la posición (0 = primer criterio) ponderada por
// probabilidad sobre "1".."10": crudo = score + 1, luego `ScoreWeights`.
fun parseJevScore(body: JsonObject, weights: ScoreWeights = ScoreWeights()): AiScore {
    val answers = body["answers"]?.jsonObject ?: error("jev: sin answers")
    val fit = answers[Q_FIT]?.jsonObject ?: error("jev: sin $Q_FIT")
    val relevant = answers[Q_RELEVANT]?.jsonObject ?: error("jev: sin $Q_RELEVANT")
    val score = fit["score"]?.jsonPrimitive?.doubleOrNull ?: error("jev: score no numérico")
    val confidence = fit["confidence"]?.jsonPrimitive?.doubleOrNull
    val noul = relevant["noul"]?.jsonPrimitive?.doubleOrNull ?: error("jev: noul no numérico")
    return AiScore(weights.adjust(score + 1, confidence, noul), confidence, noul)
}

private const val Q_RELEVANT = "relevant"
private const val Q_FIT = "fit"

