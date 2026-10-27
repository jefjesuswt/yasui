package com.yasui.data.hunts

import com.yasui.data.JsonFile
import com.yasui.data.ebay.Clock
import com.yasui.domain.Hunt
import com.yasui.domain.HuntQuery
import com.yasui.domain.HuntRule
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// hunts.json: las búsquedas en marcha (ADR 0005). Solo datos de la persona,
// más los ids ya avisados y el último hallazgo. Solo en el teléfono.
class HuntStore(dir: File, json: Json, private val clock: Clock) {
    private val file = JsonFile(File(dir, "hunts.json"), ListSerializer(Hunt.serializer()), json)
    private val mutex = Mutex()
    private val _hunts = MutableStateFlow<List<Hunt>?>(null)
    // null = aún sin leer del disco.
    val hunts: StateFlow<List<Hunt>?> = _hunts.asStateFlow()

    suspend fun load(): List<Hunt> = mutex.withLock { loaded() }

    // null si ya hay MAX_HUNTS.
    suspend fun create(name: String, query: HuntQuery, rule: HuntRule, everyHours: Int = 6): Hunt? = mutex.withLock {
        if (loaded().size >= MAX_HUNTS) return@withLock null
        val h = Hunt(UUID.randomUUID().toString(), name.trim().take(MAX_NAME), query, rule, everyHours = everyHours, createdAt = clock.nowMs())
        publish(loaded() + h)
        h
    }

    // null si ya no existe.
    suspend fun update(id: String, f: (Hunt) -> Hunt): Hunt? = mutex.withLock {
        val list = loaded()
        val h = list.firstOrNull { it.id == id } ?: return@withLock null
        val next = f(h)
        publish(list.map { if (it.id == id) next else it })
        next
    }

    suspend fun delete(id: String) = mutex.withLock { publish(loaded().filterNot { it.id == id }) }

    private suspend fun loaded(): List<Hunt> = _hunts.value ?: file.read().orEmpty().also { _hunts.value = it }

    private suspend fun publish(list: List<Hunt>) {
        file.write(list)
        _hunts.value = list
    }

    companion object {
        const val MAX_HUNTS = 20
        const val MAX_NAME = 40
    }
}
