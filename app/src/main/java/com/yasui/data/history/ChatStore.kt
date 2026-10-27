package com.yasui.data.history

import com.yasui.domain.ChatSummary
import com.yasui.domain.SavedChat
import com.yasui.domain.forDisk
import com.yasui.domain.summarize
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

// Índice con versión: si cambia cómo se resume un chat (color, vista previa),
// se sube y el índice se rehace a partir de los chats.
@Serializable
private data class Index(val version: Int, val chats: List<ChatSummary>)

// Historial en archivos: un JSON por chat y un índice con los resúmenes para
// listar sin abrir cada uno. Solo en el teléfono (allowBackup=false).
class ChatStore(private val dir: File, private val json: Json) {
    private val mutex = Mutex()
    private val _summaries = MutableStateFlow<List<ChatSummary>?>(null)

    // null = aún sin leer del disco.
    val summaries: StateFlow<List<ChatSummary>?> = _summaries.asStateFlow()

    suspend fun load() = io {
        if (_summaries.value != null) return@io
        // Rehecho: se guarda para no reescribir todos los chats en cada arranque.
        _summaries.value = readIndex() ?: rebuildIndex().also { publish(it) }
    }

    suspend fun get(id: String): SavedChat? = io { read(chatFile(id)) }

    suspend fun save(chat: SavedChat) = io {
        write(chatFile(chat.id), json.encodeToString(SavedChat.serializer(), chat.forDisk()))
        val list = (current().filterNot { it.id == chat.id } + summarize(chat)).sortedByDescending { it.updatedAt }
        publish(list)
    }

    suspend fun delete(id: String) = io {
        chatFile(id).delete()
        // Sus fotos (ChatPhotos) viven en photos/<id>/.
        File(dir, "photos/${id.filter { it.isLetterOrDigit() || it == '-' }}").deleteRecursively()
        publish(current().filterNot { it.id == id })
    }

    private fun current(): List<ChatSummary> = _summaries.value ?: readIndex() ?: rebuildIndex()

    private fun publish(list: List<ChatSummary>) {
        write(indexFile(), json.encodeToString(Index.serializer(), Index(INDEX_VERSION, list)))
        _summaries.value = list
    }

    private fun readIndex(): List<ChatSummary>? = try {
        indexFile().takeIf { it.exists() }?.readText()?.let { json.decodeFromString(Index.serializer(), it) }
            ?.takeIf { it.version == INDEX_VERSION }?.chats
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    // Índice perdido o de otra versión: se rehace con los chats que se puedan
    // leer, y cada chat se reescribe limpio (v3: sin datos del vendedor).
    private fun rebuildIndex(): List<ChatSummary> =
        dir.listFiles { f -> f.name.startsWith(PREFIX) && f.name.endsWith(".json") }.orEmpty()
            .mapNotNull { f ->
                read(f)?.forDisk()?.also { write(f, json.encodeToString(SavedChat.serializer(), it)) }?.let(::summarize)
            }.sortedByDescending { it.updatedAt }

    private fun read(f: File): SavedChat? = try {
        f.takeIf { it.exists() }?.readText()?.let { json.decodeFromString(SavedChat.serializer(), it) }
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    // Escribe a un temporal y renombra: un corte a mitad no deja un chat roto.
    private fun write(f: File, text: String) {
        dir.mkdirs()
        val tmp = File(dir, f.name + ".tmp")
        tmp.writeText(text)
        // Files.move reemplaza también en Windows (renameTo no pisa un archivo existente).
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun chatFile(id: String) = File(dir, "$PREFIX${id.filter { it.isLetterOrDigit() || it == '-' }}.json")
    private fun indexFile() = File(dir, "index.json")

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { mutex.withLock { block() } }

    private companion object {
        const val PREFIX = "chat-"
        const val INDEX_VERSION = 3
    }
}
