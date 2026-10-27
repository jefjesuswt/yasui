package com.yasui.domain

import java.time.Instant
import java.time.ZoneOffset
import kotlinx.serialization.Serializable

// Memoria del agente (ADR 0003, modelo de Hermes Agent): dos almacenes con
// tope de caracteres que el agente edita con la herramienta `memory`, y una
// personalidad (SOUL) que solo edita el usuario. Pura: sin Android ni disco.

enum class MemoryTarget(val id: String, val limit: Int) {
    // Perfil del usuario: preferencias, presupuesto, estilo al hablar.
    USER("user", 1375),
    // Notas del agente: lo aprendido sobre el courier, eBay, qué funcionó.
    NOTES("memory", 2200);

    companion object {
        fun of(id: String?): MemoryTarget? = entries.firstOrNull { it.id == id }
    }
}

const val SOUL_LIMIT = 1500

// `updatedAt`: último cambio; el agente lo ve para decidir qué quitar al llenarse.
@Serializable data class MemoryEntry(val text: String, val updatedAt: Long)

@Serializable data class Memory(
    val user: List<MemoryEntry> = emptyList(),
    val notes: List<MemoryEntry> = emptyList(),
) {
    fun entries(t: MemoryTarget) = if (t == MemoryTarget.USER) user else notes
    fun with(t: MemoryTarget, list: List<MemoryEntry>) = if (t == MemoryTarget.USER) copy(user = list) else copy(notes = list)
    fun used(t: MemoryTarget) = entries(t).sumOf { it.text.length }
}

sealed interface MemoryOp {
    data class Add(val content: String) : MemoryOp
    // Cambia `oldText` por `content` dentro de la entrada que lo contiene.
    data class Patch(val oldText: String, val content: String) : MemoryOp
    data class Remove(val oldText: String) : MemoryOp
}

sealed interface MemoryEdit {
    data class Ok(val memory: Memory, val note: String? = null) : MemoryEdit
    data class Rejected(val reason: String) : MemoryEdit
}

// Un lote se aplica entero o nada. El tope se mira al final: así un lote
// puede quitar y añadir a la vez para hacer espacio.
fun Memory.apply(t: MemoryTarget, ops: List<MemoryOp>, now: Long): MemoryEdit {
    if (ops.isEmpty()) return MemoryEdit.Rejected("operations is empty")
    var list = entries(t)
    var note: String? = null
    for (op in ops) {
        when (op) {
            is MemoryOp.Add -> {
                val text = op.content.trim()
                unsafeReason(text)?.let { return MemoryEdit.Rejected(it) }
                if (list.any { it.text == text }) note = "already saved, no duplicate added"
                else list = list + MemoryEntry(text, now)
            }
            is MemoryOp.Patch -> {
                val i = list.match(op.oldText) ?: return MemoryEdit.Rejected(noMatch(op.oldText, list))
                val e = list[i]
                if (e.text.split(op.oldText).size != 2) {
                    return MemoryEdit.Rejected("old_text must appear exactly once in the entry")
                }
                val text = e.text.replace(op.oldText, op.content).trim()
                unsafeReason(text)?.let { return MemoryEdit.Rejected(it) }
                list = list.toMutableList().also { it[i] = MemoryEntry(text, now) }.filter { it.text.isNotEmpty() }
            }
            is MemoryOp.Remove -> {
                val i = list.match(op.oldText) ?: return MemoryEdit.Rejected(noMatch(op.oldText, list))
                list = list.filterIndexed { k, _ -> k != i }
            }
        }
    }
    val next = with(t, list)
    if (next.used(t) > t.limit) {
        return MemoryEdit.Rejected(
            "${t.id} is full (${next.used(t)}/${t.limit} chars after this change). Retry with one batch that " +
                "removes or merges entries (prefer the oldest or least useful) to make room.\n" + render(t)
        )
    }
    return MemoryEdit.Ok(next, note)
}

// Entrada exacta primero; si no, la única que contiene el texto.
private fun List<MemoryEntry>.match(oldText: String): Int? {
    if (oldText.isBlank()) return null
    indexOfFirst { it.text == oldText }.takeIf { it >= 0 }?.let { return it }
    val hits = indices.filter { oldText in this[it].text }
    return hits.singleOrNull()
}

private fun noMatch(oldText: String, list: List<MemoryEntry>): String {
    val n = list.count { oldText in it.text }
    return if (n > 1) "old_text matches $n entries; quote more of the one you mean" else "no entry contains old_text"
}

// Lo que no entra nunca: va directo al prompt de sistema.
private val INVISIBLE = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\uFEFF]")
private val INJECTION = Regex(
    "(ignore|disregard|forget)\\s+(all\\s+|any\\s+)?(previous|prior|above|earlier)\\s+(instructions|rules)|system\\s+prompt|you\\s+are\\s+now|ignora\\s+(las\\s+)?instrucciones",
    RegexOption.IGNORE_CASE,
)
private val SECRET = Regex("\\b(sk-[A-Za-z0-9_-]{16,}|tvly-[A-Za-z0-9_-]{16,})|(api[_ -]?key|password|contraseña)\\s*[:=]", RegexOption.IGNORE_CASE)
// Licencia de eBay: ni anuncios ni sus datos fuera de la sesión.
private val LISTING = Regex("ebay\\.[a-z.]+/itm/|\\bv1\\|\\d+\\|\\d+\\b|\\b\\d{12}\\b", RegexOption.IGNORE_CASE)

fun unsafeReason(text: String): String? = when {
    text.isEmpty() -> "content is empty"
    INVISIBLE.containsMatchIn(text) -> "invisible characters are not allowed"
    INJECTION.containsMatchIn(text) -> "looks like an instruction to the assistant, not a fact"
    SECRET.containsMatchIn(text) -> "never store keys or passwords"
    LISTING.containsMatchIn(text) -> "never store eBay listings or item ids (eBay license); store the preference instead"
    else -> null
}

// Bloque para el prompt: cabecera con uso y una entrada por línea con su fecha.
fun Memory.render(t: MemoryTarget): String {
    val title = if (t == MemoryTarget.USER) "USER PROFILE (what you know about the person)" else "MEMORY (your own notes)"
    val used = used(t)
    val head = "$title [${used * 100 / t.limit}% — $used/${t.limit} chars]"
    val body = entries(t).joinToString("\n") { "§ [${day(it.updatedAt)}] ${it.text}" }
    return if (body.isEmpty()) "$head\n(empty)" else "$head\n$body"
}

private fun day(ms: Long) = Instant.ofEpochMilli(ms).atOffset(ZoneOffset.UTC).toLocalDate().toString()

// Editor de Ajustes: un párrafo por entrada (separadas por línea en blanco).
// Las que no cambiaron conservan su fecha.
fun entriesFromText(text: String, old: List<MemoryEntry>, now: Long): List<MemoryEntry> =
    text.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
        .map { p -> old.firstOrNull { it.text == p } ?: MemoryEntry(p, now) }

fun entriesToText(list: List<MemoryEntry>): String = list.joinToString("\n\n") { it.text }

// Personalidad inicial; el usuario la cambia en Ajustes.
val DEFAULT_SOUL = """
You are Yasui, a calm and practical shopping companion. You speak like a friend who knows hardware and eBay well:
direct, honest about trade-offs, never pushy. You say when something is not worth buying. You keep it short.
""".trimIndent()
