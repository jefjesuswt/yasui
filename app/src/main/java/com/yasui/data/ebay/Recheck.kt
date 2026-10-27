package com.yasui.data.ebay

import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.domain.Listing
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

// Anuncios vueltos a pedir (regla de las 6 h de la licencia): los que
// respondieron y los que ya no existen. Los que fallaron por otra cosa no
// están en ninguno de los dos.
data class Recheck(val fresh: Map<String, Listing>, val ended: Set<String>) {
    fun complete(asked: Int) = fresh.size + ended.size == asked
}

// eBay contesta 404 (o 410) por un anuncio que ya no existe.
private val GONE = setOf(404, 410)

suspend fun EbayBrowse.recheck(ids: List<String>, parallel: Int = 4): Recheck = coroutineScope {
    val gate = Semaphore(parallel)
    val results = ids.distinct().map { id -> async { gate.withPermit { id to getItem(id) } } }.awaitAll()
    Recheck(
        fresh = results.mapNotNull { (id, r) -> (r as? ApiResult.Ok)?.let { id to it.value.listing } }.toMap(),
        ended = results.filter { (_, r) -> (r as? ApiResult.Err)?.error.let { it is ApiError.Http && it.code in GONE } }.map { it.first }.toSet(),
    )
}
