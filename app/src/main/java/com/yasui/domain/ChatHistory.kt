package com.yasui.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// Tema del chat: decide el icono en el historial.
@Serializable enum class ChatTopic { GPU, MINI_PC, LAPTOP, MONITOR, PHONE, AUDIO, OTHER }

// Cómo salió: decide el color en el historial. Sale de los resultados, no del texto.
@Serializable enum class ChatMood { GREAT, GOOD, TOUGH, NONE, OPEN }

// Un chat guardado. `pricesAt` = cuándo se consultaron en eBay los anuncios
// que muestra (para la regla de las 6 h de la licencia).
@Serializable data class SavedChat(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pricesAt: Long?,
    val messages: List<ChatMessage>,
    val turns: List<Turn>,
)

// Lo que muestra el listado sin abrir el chat entero.
@Serializable data class ChatSummary(
    val id: String,
    val title: String,
    val preview: String,
    // La vista previa es el último mensaje del usuario (el agente no contestó).
    val previewIsUser: Boolean,
    val topic: ChatTopic,
    val mood: ChatMood,
    val updatedAt: Long,
    val pricesAt: Long?,
    val thumbs: List<String>,
    val bestTotal: Money?,
    val bestScore: Double?,
)

// Licencia de eBay §8.1(c): un anuncio mostrado no puede tener más de 6 h, o
// hay que decir su antigüedad.
const val STALE_AFTER_MS = 6 * 60 * 60 * 1000L

fun isStale(pricesAt: Long?, now: Long): Boolean = pricesAt != null && now - pricesAt > STALE_AFTER_MS

fun summarize(chat: SavedChat): ChatSummary {
    val lastAgent = chat.messages.lastOrNull { it is ChatMessage.Agent } as? ChatMessage.Agent
    val lastUser = chat.messages.lastOrNull { it is ChatMessage.User } as? ChatMessage.User
    // La conclusión: el último párrafo que escribió el agente, no el primero ("Voy a buscar...").
    val agentText = lastAgent?.parts?.filterIsInstance<AgentPart.Text>()?.lastOrNull { it.text.isNotBlank() }?.text?.let(::plainPreview).orEmpty()
    val unanswered = chat.messages.lastOrNull() is ChatMessage.User || agentText.isEmpty()
    val picks = lastPicks(chat.messages)
    val best = picks?.firstOrNull()
    return ChatSummary(
        id = chat.id,
        title = chat.title,
        preview = if (unanswered) lastUser?.text?.let(::plainPreview).orEmpty() else agentText,
        previewIsUser = unanswered,
        topic = topicOf(chat.title + " " + listingsIn(chat.messages).take(6).joinToString(" ") { it.title }),
        mood = moodOf(chat.messages),
        updatedAt = chat.updatedAt,
        pricesAt = chat.pricesAt,
        thumbs = (picks?.map { it.first } ?: lastUser?.attachments.orEmpty()).mapNotNull { it.imageUrl }.take(MAX_THUMBS),
        bestTotal = best?.first?.let { it.total ?: it.price },
        bestScore = best?.second?.rating,
    )
}

fun moodOf(messages: List<ChatMessage>): ChatMood {
    val last = messages.lastOrNull()
    if (last !is ChatMessage.Agent || last.running || last.error != null) return ChatMood.OPEN
    val picks = lastPicks(messages)
    if (picks != null) {
        val score = picks.firstOrNull()?.second?.rating ?: return ChatMood.GOOD
        return when {
            score >= GREAT_FROM -> ChatMood.GREAT
            score >= GOOD_FROM -> ChatMood.GOOD
            else -> ChatMood.TOUGH
        }
    }
    // Buscó en eBay y no mostró nada: no encontró lo que se pedía.
    val searched = messages.any { m -> m is ChatMessage.Agent && m.parts.any { it is AgentPart.Activity && it.activity is ToolActivity.Searching } }
    return if (searched) ChatMood.NONE else ChatMood.GOOD
}

// Palabras clave en el título y los anuncios; sin coincidencias, OTHER.
fun topicOf(text: String): ChatTopic {
    val t = text.lowercase()
    return TOPIC_WORDS.firstOrNull { (_, words) -> words.any { it.containsMatchIn(t) } }?.first ?: ChatTopic.OTHER
}

private val TOPIC_WORDS: List<Pair<ChatTopic, List<Regex>>> = listOf(
    ChatTopic.GPU to words("gpu", "rtx", "gtx", "radeon", "rx ?\\d{3,4}", "arc a\\d{3}", "vram", "tarjeta gr[aá]fica", "graphics card", "tesla [pkmv]\\d+"),
    ChatTopic.MINI_PC to words("mini ?pc", "nuc", "optiplex", "thinkcentre", "elitedesk", "prodesk", "m\\d{3}q", "tiny"),
    ChatTopic.LAPTOP to words("laptop", "notebook", "port[aá]til", "thinkpad", "macbook", "chromebook"),
    ChatTopic.MONITOR to words("monitor", "pantalla", "display"),
    ChatTopic.PHONE to words("phone", "tel[eé]fono", "celular", "iphone", "pixel \\d", "galaxy s"),
    ChatTopic.AUDIO to words("aud[ií]fonos", "headphones?", "earbuds", "auriculares", "speaker", "parlante", "altavoz"),
)

private fun words(vararg w: String): List<Regex> = w.map { Regex("\\b$it\\b") }

fun listingsIn(messages: List<ChatMessage>): List<Listing> = messages.flatMap { m ->
    when (m) {
        is ChatMessage.User -> m.attachments
        is ChatMessage.Agent -> m.parts.filterIsInstance<AgentPart.Block>().flatMap { p ->
            when (val b = p.block) {
                is ChatBlock.Products -> b.items.map { it.listing }
                is ChatBlock.Comparison -> b.listings
                is ChatBlock.Results -> b.items.map { it.listing }
                else -> emptyList()
            }
        }
    }
}.distinctBy { it.itemId }

// Precios nuevos tras actualizar; los anuncios terminados se quitan (licencia §8.1(b)).
fun refreshListings(messages: List<ChatMessage>, fresh: Map<String, Listing>, ended: Set<String>): List<ChatMessage> {
    fun up(l: Listing) = fresh[l.itemId] ?: l
    return messages.map { m ->
        when (m) {
            is ChatMessage.User -> m.copy(attachments = m.attachments.filterNot { it.itemId in ended }.map(::up))
            is ChatMessage.Agent -> m.copy(parts = m.parts.mapNotNull { p ->
                if (p !is AgentPart.Block) return@mapNotNull p
                when (val b = p.block) {
                    is ChatBlock.Products -> b.items.filterNot { it.listing.itemId in ended }.takeIf { it.isNotEmpty() }
                        ?.let { AgentPart.Block(b.copy(items = it.map { r -> r.copy(listing = up(r.listing)) }, userPick = b.userPick?.takeIf { id -> id !in ended })) }
                    is ChatBlock.Comparison -> {
                        val keep = b.listings.indices.filter { b.listings[it].itemId !in ended }
                        if (keep.size < 2) null
                        else AgentPart.Block(
                            b.copy(
                                listings = keep.map { up(b.listings[it]) },
                                rows = b.rows.map { r ->
                                    r.copy(values = keep.map { r.values.getOrElse(it) { "" } }, best = r.best?.let { keep.indexOf(it) }?.takeIf { it >= 0 })
                                },
                            )
                        )
                    }
                    is ChatBlock.Results -> b.items.filterNot { it.listing.itemId in ended }.takeIf { it.isNotEmpty() }?.let { items ->
                        val keep = b.compareIds.indices.filter { b.compareIds[it] !in ended }
                        AgentPart.Block(
                            b.copy(
                                items = items.map { it.copy(listing = up(it.listing)) },
                                compareIds = if (keep.size < 2) emptyList() else keep.map { b.compareIds[it] },
                                rows = if (keep.size < 2) emptyList() else b.rows.map { r ->
                                    r.copy(values = keep.map { r.values.getOrElse(it) { "" } }, best = r.best?.let { keep.indexOf(it) }?.takeIf { it >= 0 })
                                },
                            )
                        )
                    }
                    else -> p
                }
            })
        }
    }
}

// Al retomar un chat viejo, los resultados de herramientas (datos de eBay y de
// la web) ya no valen: el modelo debe volver a buscar.
fun expireToolResults(turns: List<Turn>): List<Turn> = turns.map {
    if (it is Turn.ToolResult) it.copy(content = """{"note":"old result removed; search again for current data"}""") else it
}

// Las últimas elecciones (anuncio y puntaje), de un carrusel o de unos resultados.
private fun lastPicks(messages: List<ChatMessage>): List<Pair<Listing, AiScore?>>? =
    messages.asReversed().firstNotNullOfOrNull { m ->
        (m as? ChatMessage.Agent)?.parts?.asReversed()?.firstNotNullOfOrNull { p ->
            when (val b = (p as? AgentPart.Block)?.block) {
                is ChatBlock.Products -> b.items.map { it.listing to it.score }
                is ChatBlock.Results -> b.items.map { it.listing to it.score }
                else -> null
            }
        }
    }

private fun plainPreview(s: String): String =
    s.replace("**", "").replace(Regex("\\s+"), " ").trim().take(PREVIEW_CHARS)

private const val GREAT_FROM = 8.0
private const val GOOD_FROM = 6.5
private const val MAX_THUMBS = 3
private const val PREVIEW_CHARS = 160

// Lo que va a disco: nada del vendedor (PLAN y la exención de Marketplace
// Account Deletion). Fuera la valoración de cada anuncio guardado y las
// claves seller_* de los resultados de herramientas que vio el modelo.
fun SavedChat.forDisk(): SavedChat {
    fun clean(l: Listing) = if (l.seller == NO_SELLER) l else l.copy(seller = NO_SELLER)
    return copy(
        messages = messages.map { m ->
            when (m) {
                is ChatMessage.User -> m.copy(attachments = m.attachments.map(::clean))
                is ChatMessage.Agent -> m.copy(parts = m.parts.map { p ->
                    if (p !is AgentPart.Block) p
                    else AgentPart.Block(
                        when (val b = p.block) {
                            is ChatBlock.Products -> b.copy(items = b.items.map { it.copy(listing = clean(it.listing)) })
                            is ChatBlock.Comparison -> b.copy(listings = b.listings.map(::clean))
                            is ChatBlock.Results -> b.copy(items = b.items.map { it.copy(listing = clean(it.listing)) })
                            else -> b
                        }
                    )
                })
            }
        },
        turns = turns.map { t ->
            when (t) {
                is Turn.User -> t.copy(attachments = t.attachments.map(::clean), pick = t.pick?.let(::clean))
                is Turn.ToolResult -> t.copy(content = withoutSellerKeys(t.content))
                is Turn.Assistant -> t
            }
        },
    )
}

private val NO_SELLER = SellerRating(null, null)

// Los resultados son JSON nuestro; si no lo fuera, no trae claves seller_*.
fun withoutSellerKeys(content: String): String {
    if ("\"seller_" !in content) return content
    fun strip(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.filterKeys { !it.startsWith("seller_") }.mapValues { strip(it.value) })
        is JsonArray -> JsonArray(e.map(::strip))
        else -> e
    }
    return try {
        strip(Json.parseToJsonElement(content)).toString()
    } catch (e: SerializationException) {
        content
    }
}
