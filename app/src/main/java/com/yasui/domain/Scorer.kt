package com.yasui.domain

import kotlinx.serialization.Serializable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

// Lo que un modelo de decisión opina de un anuncio frente a lo que se busca.
// `rating` 1..10; `relevant` = probabilidad de que sea el producto pedido
// (no una pieza, accesorio u otra cosa).
@Serializable data class AiScore(
    val rating: Double,
    val confidence: Double?,
    val relevant: Double,
) {
    // Descarte con alta confianza: casi seguro que no es lo que se busca.
    val irrelevant: Boolean get() = relevant < IRRELEVANT_BELOW

    companion object {
        const val IRRELEVANT_BELOW = 0.15
    }
}

// Ajuste del rating crudo del modelo (docs/adr/0002-scoring.md). Por encima
// de los umbrales no se toca; por debajo, poca confianza acerca el rating a
// `neutral` y poca relevancia lo acerca a 1.
// ponytail: umbrales sacados de una sola captura real de Jev (conf 0.56 en una
// respuesta clara); recalibrar con más respuestas antes de exponerlos en Ajustes.
data class ScoreWeights(
    val neutral: Double = 5.5,
    val fullTrustConfidence: Double = 0.5,
    val fullTrustRelevant: Double = 0.5,
) {
    fun adjust(raw: Double, confidence: Double?, relevant: Double): Double {
        val sure = ((confidence ?: 1.0) / fullTrustConfidence).coerceIn(0.0, 1.0)
        val trusted = neutral + (raw - neutral) * sure
        val fits = (relevant / fullTrustRelevant).coerceIn(0.0, 1.0)
        return (1 + (trusted - 1) * fits).coerceIn(1.0, 10.0)
    }
}

// Jev hoy (por OpenCode); Laya (ONNX en el teléfono) mañana.
interface Scorer {
    suspend fun score(query: String, listing: Listing): ApiResult<AiScore>
}

// Varios anuncios en paralelo, con tope de peticiones simultáneas.
suspend fun Scorer.scoreAll(
    query: String,
    listings: List<Listing>,
    parallel: Int = 6,
): Map<String, ApiResult<AiScore>> = coroutineScope {
    val gate = Semaphore(parallel)
    listings.map { l -> async { l.itemId to gate.withPermit { score(query, l) } } }
        .awaitAll()
        .toMap()
}
