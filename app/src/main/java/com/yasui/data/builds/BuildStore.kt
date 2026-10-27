package com.yasui.data.builds

import android.util.Log
import com.yasui.data.ebay.Clock
import com.yasui.data.ebay.EbayBrowse
import com.yasui.data.ebay.recheck
import com.yasui.domain.Build
import com.yasui.domain.BuildEdit
import com.yasui.domain.BuildKind
import com.yasui.domain.BuildOp
import com.yasui.domain.Listing
import com.yasui.domain.STALE_AFTER_MS
import com.yasui.domain.edit
import com.yasui.domain.isStale
import com.yasui.domain.refreshed
import com.yasui.domain.savedBuild
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// Resultado de abrir un presupuesto: cuántos anuncios terminados se quitaron
// y si quedaron precios viejos porque eBay no respondió.
data class Opened(val build: Build, val removed: Int, val stale: Boolean)

// builds.json: todos los presupuestos (pocos y chicos). Solo en el teléfono.
class BuildStore(
    private val dir: File,
    private val json: Json,
    private val clock: Clock,
    private val ebay: EbayBrowse,
) {
    private val mutex = Mutex()
    private val _builds = MutableStateFlow<List<Build>?>(null)
    // null = aún sin leer del disco. Guardados siempre existe.
    val builds: StateFlow<List<Build>?> = _builds.asStateFlow()

    suspend fun load(): List<Build> = mutex.withLock { loaded() }

    suspend fun edit(buildId: String?, ops: List<BuildOp>): BuildEdit = mutex.withLock {
        val r = loaded().edit(buildId, ops, clock.nowMs()) { UUID.randomUUID().toString() }
        if (r is BuildEdit.Ok) publish(r.builds)
        r
    }

    // "Guardar" del menú de las tarjetas.
    suspend fun save(l: Listing): BuildEdit {
        val saved = load().first { it.kind == BuildKind.SAVED }
        return edit(saved.id, listOf(BuildOp.AddItem("", l)))
    }

    suspend fun delete(id: String) = mutex.withLock {
        val list = loaded()
        if (list.any { it.id == id && it.kind == BuildKind.SAVED }) return@withLock
        publish(list.filterNot { it.id == id })
    }

    // Al abrir (pestaña o agente): precios de más de 6 h se vuelven a pedir y
    // los terminados salen. Fuera del candado mientras se consulta a eBay.
    suspend fun open(id: String): Opened? {
        val b = load().firstOrNull { it.id == id } ?: return null
        val now = clock.nowMs()
        if (!b.isStale(now)) return Opened(b, removed = 0, stale = false)
        val stale = b.items.filter { now - it.pricedAt > STALE_AFTER_MS }.map { it.itemId }
        val r = ebay.recheck(stale)
        if (r.fresh.isEmpty() && r.ended.isEmpty()) return Opened(b, removed = 0, stale = true)
        return mutex.withLock {
            val current = loaded().firstOrNull { it.id == id } ?: return@withLock null
            val next = current.refreshed(r.fresh, r.ended, clock.nowMs())
            publish(loaded().map { if (it.id == id) next else it })
            Opened(next, removed = current.items.size - next.items.size, stale = !r.complete(stale.size))
        }
    }

    private suspend fun loaded(): List<Build> = _builds.value ?: withContext(Dispatchers.IO) {
        val f = File(dir, FILE)
        val list = f.takeIf { it.exists() }?.let {
            try {
                json.decodeFromString(ListSerializer(Build.serializer()), it.readText())
            } catch (e: SerializationException) {
                // Ilegible: se aparta (builds.json.bad) para no pisarlo y se empieza de cero.
                Log.w(TAG, "presupuestos ilegibles, apartados: ${e.message}")
                it.copyTo(File(dir, "$FILE.bad"), overwrite = true)
                null
            }
        }.orEmpty()
        if (list.any { it.kind == BuildKind.SAVED }) list else list + savedBuild(UUID.randomUUID().toString(), clock.nowMs())
    }.also { _builds.value = it }

    private suspend fun publish(list: List<Build>) {
        withContext(Dispatchers.IO) {
            if (!dir.exists() && !dir.mkdirs()) throw IOException("no se pudo crear ${dir.name}")
            val tmp = File(dir, "$FILE.tmp")
            tmp.writeText(json.encodeToString(ListSerializer(Build.serializer()), list))
            Files.move(tmp.toPath(), File(dir, FILE).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
        _builds.value = list
    }

    private companion object {
        const val FILE = "builds.json"
        const val TAG = "YasuiBuilds"
    }
}
