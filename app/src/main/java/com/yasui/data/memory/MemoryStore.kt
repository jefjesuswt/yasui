package com.yasui.data.memory

import android.util.Log
import com.yasui.data.ebay.Clock
import com.yasui.domain.DEFAULT_SOUL
import com.yasui.domain.Memory
import com.yasui.domain.MemoryEdit
import com.yasui.domain.MemoryEntry
import com.yasui.domain.MemoryOp
import com.yasui.domain.MemoryTarget
import com.yasui.domain.apply
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

data class MemoryState(val memory: Memory, val soul: String)

// memory.json (perfil y notas, con fechas) y soul.md (texto libre). Solo en
// el teléfono (allowBackup=false); nunca sale en tests ni docs.
class MemoryStore(private val dir: File, private val json: Json, private val clock: Clock) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<MemoryState?>(null)
    // null = aún sin leer del disco.
    val state: StateFlow<MemoryState?> = _state.asStateFlow()

    suspend fun load(): MemoryState = mutex.withLock { loaded() }

    // Herramienta `memory`: el lote entero o nada.
    suspend fun edit(t: MemoryTarget, ops: List<MemoryOp>): MemoryEdit = mutex.withLock {
        val s = loaded()
        val r = s.memory.apply(t, ops, clock.nowMs())
        if (r is MemoryEdit.Ok && r.memory != s.memory) {
            write(MEMORY, json.encodeToString(Memory.serializer(), r.memory))
            _state.value = s.copy(memory = r.memory)
        }
        r
    }

    // Editor de Ajustes: el usuario puede pasarse del tope solo si la UI lo
    // deja; aquí se guarda lo que llega.
    suspend fun replace(t: MemoryTarget, entries: List<MemoryEntry>) = mutex.withLock {
        val s = loaded()
        val m = s.memory.with(t, entries)
        write(MEMORY, json.encodeToString(Memory.serializer(), m))
        _state.value = s.copy(memory = m)
    }

    suspend fun setSoul(text: String) = mutex.withLock {
        val s = loaded()
        write(SOUL, text.trim())
        _state.value = s.copy(soul = text.trim())
    }

    suspend fun clear() = mutex.withLock {
        withContext(Dispatchers.IO) { File(dir, MEMORY).delete(); File(dir, SOUL).delete() }
        _state.value = MemoryState(Memory(), DEFAULT_SOUL)
    }

    private suspend fun loaded(): MemoryState = _state.value ?: withContext(Dispatchers.IO) {
        val m = File(dir, MEMORY).takeIf { it.exists() }?.let {
            try {
                json.decodeFromString(Memory.serializer(), it.readText())
            } catch (e: SerializationException) {
                // Ilegible: se aparta (memory.json.bad) para no pisarlo y se empieza de cero.
                Log.w(TAG, "memoria ilegible, apartada: ${e.message}")
                it.copyTo(File(dir, "$MEMORY.bad"), overwrite = true)
                Memory()
            }
        } ?: Memory()
        val soul = File(dir, SOUL).takeIf { it.exists() }?.readText()?.ifBlank { null } ?: DEFAULT_SOUL
        MemoryState(m, soul)
    }.also { _state.value = it }

    private suspend fun write(name: String, text: String) = withContext(Dispatchers.IO) {
        if (!dir.exists() && !dir.mkdirs()) throw IOException("no se pudo crear ${dir.name}")
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(text)
        Files.move(tmp.toPath(), File(dir, name).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private companion object {
        const val MEMORY = "memory.json"
        const val SOUL = "soul.md"
        const val TAG = "YasuiMemory"
    }
}
