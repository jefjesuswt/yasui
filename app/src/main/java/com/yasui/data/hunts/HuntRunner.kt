package com.yasui.data.hunts

import android.util.Log
import com.yasui.data.ebay.Clock
import com.yasui.data.ebay.EbayBrowse
import com.yasui.domain.ApiResult
import com.yasui.domain.Hunt
import com.yasui.domain.HuntMatch
import com.yasui.domain.Scorer
import com.yasui.domain.afterRun
import com.yasui.domain.candidates
import com.yasui.domain.pick
import com.yasui.domain.scoreAll
import javax.inject.Inject
import javax.inject.Singleton

// Una pasada: busca en vivo, filtra, puntúa con Jev los más baratos que
// pasan y, si alguno cumple la regla, avisa. No guarda los resultados.
@Singleton
class HuntRunner @Inject constructor(
    private val store: HuntStore,
    private val ebay: EbayBrowse,
    private val scorer: Scorer,
    private val notifier: DealAlerts,
    private val clock: Clock,
) {
    // Las que tocan (o una sola, con "Buscar ahora"). Devuelve cuántas avisaron.
    suspend fun runDue(onlyId: String? = null): Int {
        val now = clock.nowMs()
        val due = store.load().filter { if (onlyId != null) it.id == onlyId && !it.paused else it.isDue(now) }
        return due.count { run(it) != null }
    }

    private suspend fun run(h: Hunt): HuntMatch? {
        val page = when (val r = ebay.search(h.query.toSearch())) {
            is ApiResult.Ok -> r.value
            // Sin red o sin claves: se reintenta en la próxima pasada, sin marcarla como hecha.
            is ApiResult.Err -> {
                Log.w(TAG, "búsqueda ${h.name} falló: ${r.error}")
                return null
            }
        }
        val now = clock.nowMs()
        val candidates = h.candidates(page.listings)
        val scores = if (candidates.isEmpty()) emptyMap() else scorer.scoreAll(h.name, candidates)
        val match = h.pick(candidates.map { it to (scores[it.itemId] as? ApiResult.Ok)?.value }, now)
        val updated = store.update(h.id) { it.afterRun(now, match) } ?: return null
        if (match != null && updated.notify) notifier.notify(updated, match)
        return match
    }

    private companion object {
        const val TAG = "YasuiHunts"
    }
}
