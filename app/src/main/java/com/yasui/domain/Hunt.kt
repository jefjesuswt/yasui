package com.yasui.domain

import kotlinx.serialization.Serializable

// Búsquedas en marcha (ADR 0005): solo datos de la persona. Nada de
// historial de precios; el último hallazgo sigue la regla de las 6 h.

// Lo que se busca: lo mismo que el catálogo, guardable.
@Serializable data class HuntQuery(
    val q: String,
    val categoryIds: List<String> = emptyList(),
    val conditions: Set<ConditionGroup> = emptySet(),
    val buyingOptions: Set<BuyingOption> = emptySet(),
    val freeShipping: Boolean = false,
) {
    // Más baratos primero (precio + envío al courier): los que importan.
    fun toSearch() = SearchQuery(
        q = q, categoryIds = categoryIds, conditions = conditions, buyingOptions = buyingOptions,
        freeShipping = freeShipping, sort = SearchSort.TOTAL_ASC, limit = HUNT_RESULTS,
    )
}

@Serializable sealed interface HuntRule {
    @Serializable data class AtOrBelow(val price: Money) : HuntRule
    @Serializable data class MinScore(val rating: Double) : HuntRule
    // Más barato que este % de los anuncios de la misma pasada (en vivo).
    @Serializable data class CheaperThan(val percent: Int) : HuntRule
}

@Serializable data class HuntMatch(
    val itemId: String,
    val title: String,
    val imageUrl: String?,
    val url: String,
    val total: Money,
    val condition: String?,
    val score: Double?,
    val foundAt: Long,
)

@Serializable data class Hunt(
    val id: String,
    val name: String,
    val query: HuntQuery,
    val rule: HuntRule,
    val everyHours: Int = 6,
    val notify: Boolean = true,
    // Entre 23:00 y 08:00 el aviso sale sin sonido.
    val quiet: Boolean = true,
    // También por Telegram, si está vinculado (mensaje mínimo, sin datos del anuncio).
    val telegram: Boolean = true,
    val paused: Boolean = false,
    val createdAt: Long,
    val lastRunAt: Long? = null,
    // Ids ya avisados → cuándo; se olvidan a los 30 días.
    val alerted: Map<String, Long> = emptyMap(),
    val lastMatch: HuntMatch? = null,
) {
    val nextRunAt: Long? get() = if (paused) null else (lastRunAt ?: createdAt) + everyHours * HOUR_MS

    // Un poco antes cuenta: el trabajo periódico corre "más o menos cada hora".
    fun isDue(now: Long): Boolean = !paused && (lastRunAt == null || now >= lastRunAt + everyHours * HOUR_MS - DUE_SLACK_MS)
}

val HUNT_EVERY = listOf(1, 3, 6, 12, 24)
const val HUNT_RESULTS = 50
// Tope de anuncios que Jev puntúa por pasada (gasta saldo de Zen).
const val HUNT_SCORED = 5
private const val HOUR_MS = 60 * 60 * 1000L
private const val DUE_SLACK_MS = 10 * 60 * 1000L
private const val FORGET_ALERTED_MS = 30 * 24 * HOUR_MS

// % de los otros anuncios con total mayor que el de `l` (0..100); null sin total.
fun cheaperThanShare(l: Listing, all: List<Listing>): Int? {
    val t = l.total?.amount ?: return null
    val others = all.filter { it.itemId != l.itemId }.mapNotNull { it.total?.amount }
    if (others.isEmpty()) return null
    return others.count { it > t } * 100 / others.size
}

// Antes de Jev: fuera los ya avisados y los que no pasan la regla de precio.
// Ordenados del más barato; se puntúan los primeros HUNT_SCORED.
fun Hunt.candidates(listings: List<Listing>): List<Listing> {
    val fresh = listings.filter { it.itemId !in alerted && it.total != null }
    val passing = when (val r = rule) {
        is HuntRule.AtOrBelow -> fresh.filter { it.total!!.amount <= r.price.amount }
        is HuntRule.CheaperThan -> fresh.filter { (cheaperThanShare(it, listings) ?: 0) >= r.percent }
        is HuntRule.MinScore -> fresh
    }
    return passing.sortedBy { it.total!!.amount }.take(HUNT_SCORED)
}

// Después de Jev: fuera lo que no es lo buscado y, con MinScore, lo que no
// llega; gana el más barato. Sin puntaje (Jev no respondió) solo cuenta la
// regla de precio.
fun Hunt.pick(scored: List<Pair<Listing, AiScore?>>, now: Long): HuntMatch? {
    val ok = scored.filter { (_, s) ->
        s?.irrelevant != true && when (val r = rule) {
            is HuntRule.MinScore -> s != null && s.rating >= r.rating
            else -> true
        }
    }
    val (l, s) = ok.minByOrNull { it.first.total!!.amount } ?: return null
    return HuntMatch(l.itemId, l.title, l.imageUrl, l.url, l.total!!, l.condition, s?.rating, now)
}

fun Hunt.afterRun(now: Long, match: HuntMatch?): Hunt = copy(
    lastRunAt = now,
    alerted = (alerted + listOfNotNull(match?.let { it.itemId to now })).filterValues { now - it < FORGET_ALERTED_MS },
    lastMatch = match ?: lastMatch,
)

// El hallazgo se muestra con su antigüedad pasadas 6 h (licencia de eBay).
fun HuntMatch.isStale(now: Long) = now - foundAt > STALE_AFTER_MS
