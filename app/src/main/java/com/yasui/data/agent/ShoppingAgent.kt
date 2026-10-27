package com.yasui.data.agent

import android.util.Log
import com.yasui.data.AgentPrefs
import com.yasui.data.ebay.EbayBrowse
import com.yasui.data.opencode.ChatModel
import com.yasui.data.opencode.LlmClient
import com.yasui.domain.AgentEvent
import com.yasui.domain.AiScore
import com.yasui.domain.ApiError
import com.yasui.domain.ApiResult
import com.yasui.domain.ChatBlock
import com.yasui.domain.ComparisonRow
import com.yasui.domain.Listing
import com.yasui.domain.LlmEvent
import com.yasui.domain.RatedListing
import com.yasui.domain.Scorer
import com.yasui.domain.ToolActivity
import com.yasui.domain.ToolCall
import com.yasui.domain.Turn
import com.yasui.domain.scoreAll
import com.yasui.data.builds.BuildStore
import com.yasui.domain.HuntRule
import com.yasui.data.hunts.HuntStore
import com.yasui.data.memory.MemoryState
import com.yasui.domain.Build
import com.yasui.domain.BuildEdit
import com.yasui.domain.BuildOp
import com.yasui.data.memory.MemoryStore
import com.yasui.domain.DEFAULT_SOUL
import com.yasui.domain.Memory
import com.yasui.domain.MemoryEdit
import com.yasui.domain.MemoryTarget
import com.yasui.domain.render
import com.yasui.domain.WebResearch
import com.yasui.domain.WebSource
import com.yasui.domain.toAgentJson
import java.util.Locale
import java.util.UUID
import com.yasui.data.chat.PhotoReader
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// Una conversación: historial para el modelo y los anuncios que ya vio
// (por id), para que show_* pueda referirse a ellos. Solo memoria.
class AgentSession(val id: String = UUID.randomUUID().toString()) {
    val turns = mutableListOf<Turn>()
    val seen = linkedMapOf<String, Listing>()
    // Puntajes de Jev ya calculados: show_results no vuelve a pagar por ellos.
    val scores = mutableMapOf<String, AiScore>()
    // Fotos del usuario en este chat, en orden (search_by_photo las numera así).
    val photos: List<String> get() = turns.filterIsInstance<Turn.User>().flatMap { it.photos }
    // Memoria congelada al primer turno: el prompt no cambia en todo el chat
    // (caché del proveedor); lo que se guarde entra en el siguiente chat.
    var memory: MemoryState? = null
}

@Singleton
class ShoppingAgent @Inject constructor(
    private val llm: LlmClient,
    private val ebay: EbayBrowse,
    private val scorer: Scorer,
    private val web: WebResearch,
    private val agent: AgentPrefs,
    private val memory: MemoryStore,
    private val builds: BuildStore,
    private val hunts: HuntStore,
    private val photos: PhotoReader,
    private val json: Json,
) {
    // Un turno del usuario hasta que el modelo responde sin pedir herramientas.
    fun run(
        session: AgentSession,
        model: ChatModel,
        text: String,
        attachments: List<Listing>,
        pick: Listing? = null,
        userPhotos: List<String> = emptyList(),
    ): Flow<AgentEvent> = flow {
        attachments.forEach { session.seen[it.itemId] = it }
        pick?.let { session.seen[it.itemId] = it }
        // Sin visión, el modelo solo sabe que hay fotos y puede buscarlas en eBay.
        val photoData = if (model.vision) userPhotos.mapNotNull { photos.read(it)?.let(Base64.getEncoder()::encodeToString) } else emptyList()
        session.turns += Turn.User(text, attachments, pick, userPhotos, photoData)
        val settings = agent.settings.first()
        val research = web.configured()
        // Idioma de la app (per-app locale o el del sistema) en el momento del turno.
        val language = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH)
        val mem = session.memory ?: memory.load().also { session.memory = it }
        val system = systemPrompt(settings.courierCountry, settings.courierZip, language, research, mem)

        var wroteText = false
        val budget = SearchBudget()
        val sources = Sources()
        for (step in 1..MAX_STEPS) {
            // Al final solo herramientas para mostrar: le obliga a presentar lo
            // que tiene. Quitarlas todas hace que algunos modelos (DeepSeek)
            // escriban su sintaxis de llamada como texto.
            val tools = if (step <= MAX_STEPS - PRESENT_STEPS) AgentTools.forTurn(research, session.photos.isNotEmpty()) else AgentTools.presentation
            var done: LlmEvent.Completed? = null
            var failed: ApiError? = null
            var stepText = false
            emit(AgentEvent.StepStarted)
            llm.stream(model, session.id, system, session.turns, tools).collect { e ->
                when (e) {
                    is LlmEvent.TextDelta -> {
                        // Cada paso es un párrafo: sin esto, "...barata.Buenas pistas".
                        if (!stepText && wroteText) emit(AgentEvent.TextDelta("\n\n"))
                        stepText = true
                        wroteText = true
                        emit(AgentEvent.TextDelta(e.text))
                    }
                    is LlmEvent.ReasoningDelta -> emit(AgentEvent.Reasoning(e.text))
                    is LlmEvent.Completed -> done = e
                    is LlmEvent.Failed -> failed = e.error
                }
            }
            failed?.let { emit(AgentEvent.Failed(it)); return@flow }
            val reply = done ?: run {
                Log.w(TAG, "el modelo cerró sin respuesta completa (paso $step)")
                emit(AgentEvent.Failed(ApiError.Parse("respuesta vacía")))
                return@flow
            }
            session.turns += Turn.Assistant(reply.text, reply.toolCalls)
            if (reply.toolCalls.isEmpty()) break
            for (call in reply.toolCalls) {
                val result = execute(call, session, text, budget, sources)
                session.turns += Turn.ToolResult(call.id, call.name, result)
            }
        }
        sources.shown().takeIf { it.isNotEmpty() }?.let { emit(AgentEvent.Block(ChatBlock.Sources(it))) }
        emit(AgentEvent.Done)
    }

    // Devuelve el texto que verá el modelo como resultado de la herramienta.
    private suspend fun FlowCollector<AgentEvent>.execute(
        call: ToolCall,
        session: AgentSession,
        userText: String,
        budget: SearchBudget,
        sources: Sources,
    ): String {
        val args = runCatching { json.parseToJsonElement(call.arguments).jsonObject }.getOrElse {
            return error("arguments are not valid JSON")
        }
        return when (call.name) {
            AgentTools.SEARCH ->
                if (budget.searches-- > 0) search(args, session) else error(BUDGET_EXHAUSTED)
            AgentTools.SEARCH_BY_PHOTO ->
                if (budget.searches-- > 0) searchByPhoto(args, session) else error(BUDGET_EXHAUSTED)
            AgentTools.GET_ITEM ->
                if (budget.reads-- > 0) getItem(args, session) else error(BUDGET_EXHAUSTED)
            AgentTools.SHOW_PRODUCTS -> showProducts(args, session, userText).also { budget.productsShown = true }
            AgentTools.SHOW_COMPARISON -> showComparison(args, session)
            AgentTools.SHOW_TABLE -> showTable(args)
            AgentTools.SHOW_CHART -> showChart(args)
            AgentTools.SHOW_RESULTS -> showResults(args, session, userText, sources, chatPicks = !budget.productsShown)
                .also { budget.productsShown = true }
            AgentTools.WEB_SEARCH ->
                if (budget.webSearches-- > 0) webSearch(args, sources) else error(RESEARCH_EXHAUSTED)
            AgentTools.READ_PAGES ->
                if (budget.pageReads-- > 0) readPages(args, sources) else error(RESEARCH_EXHAUSTED)
            AgentTools.MEMORY -> remember(args)
            AgentTools.BUILDS -> readBuilds(args)
            AgentTools.EDIT_BUILD -> editBuild(args, session)
            AgentTools.HUNTS -> hunt(args)
            else -> error("unknown tool ${call.name}")
        }
    }

    private suspend fun FlowCollector<AgentEvent>.search(args: JsonObject, session: AgentSession): String {
        val q = searchQueryFrom(args)
        if (q.q.isBlank()) return error("query is required")
        val activity = ToolActivity.Searching(q.q)
        emit(AgentEvent.ToolStarted(activity))
        return when (val r = ebay.search(q)) {
            is ApiResult.Err -> {
                emit(AgentEvent.ToolFinished(activity, ok = false))
                error("search failed: ${r.error}")
            }
            is ApiResult.Ok -> {
                emit(AgentEvent.ToolFinished(activity, ok = true))
                r.value.listings.forEach { session.seen[it.itemId] = it }
                buildJsonObject {
                    put("total_matches", r.value.total)
                    putJsonArray("items") { r.value.listings.forEach { add(it.toAgentJson()) } }
                }.toString()
            }
        }
    }

    private suspend fun FlowCollector<AgentEvent>.searchByPhoto(args: JsonObject, session: AgentSession): String {
        val n = args.num("photo")?.toInt() ?: return error("photo is required")
        val name = session.photos.getOrNull(n - 1) ?: return error("there is no photo $n; this chat has ${session.photos.size}")
        val image = photos.read(name) ?: return error("photo $n is no longer on the phone")
        val activity = ToolActivity.SearchingPhoto(n)
        emit(AgentEvent.ToolStarted(activity))
        return when (val r = ebay.searchByImage(image, searchQueryFrom(args).copy(q = ""))) {
            is ApiResult.Err -> {
                emit(AgentEvent.ToolFinished(activity, ok = false))
                error("photo search failed: ${r.error}")
            }
            is ApiResult.Ok -> {
                emit(AgentEvent.ToolFinished(activity, ok = true))
                r.value.listings.forEach { session.seen[it.itemId] = it }
                buildJsonObject {
                    put("total_matches", r.value.total)
                    putJsonArray("items") { r.value.listings.forEach { add(it.toAgentJson()) } }
                }.toString()
            }
        }
    }

    private suspend fun FlowCollector<AgentEvent>.getItem(args: JsonObject, session: AgentSession): String {
        val id = args.str("item_id") ?: return error("item_id is required")
        val activity = ToolActivity.ReadingItem(session.seen[id]?.title ?: id)
        emit(AgentEvent.ToolStarted(activity))
        return when (val r = ebay.getItem(id)) {
            is ApiResult.Err -> {
                emit(AgentEvent.ToolFinished(activity, ok = false))
                error("get_item failed: ${r.error}")
            }
            is ApiResult.Ok -> {
                emit(AgentEvent.ToolFinished(activity, ok = true))
                val d = r.value
                session.seen[d.listing.itemId] = d.listing
                buildJsonObject {
                    put("listing", d.listing.toAgentJson())
                    putJsonObject("item_specifics") { d.aspects.entries.take(30).forEach { (k, v) -> put(k, v) } }
                    d.conditionNote?.let { put("condition_note", it.take(400)) }
                    d.description?.let { put("description", it.take(600)) }
                }.toString()
            }
        }
    }

    // Puntúa con Jev lo que el modelo eligió y lo muestra como tarjetas.
    private suspend fun FlowCollector<AgentEvent>.showProducts(args: JsonObject, session: AgentSession, userText: String): String {
        val picks = showItemsFrom(args).mapNotNull { p -> session.seen[p.itemId]?.let { it to p.reason } }
        if (picks.isEmpty()) return error("none of the item_ids are known; use ids from search results")
        val activity = ToolActivity.Scoring(picks.size)
        emit(AgentEvent.ToolStarted(activity))
        val scores = scorer.scoreAll(scoringQuery(args, userText), picks.map { it.first })
        val rated = picks.map { (l, reason) -> RatedListing(l, (scores[l.itemId] as? ApiResult.Ok)?.value, reason) }
        rated.forEach { r -> r.score?.let { session.scores[r.listing.itemId] = it } }
        emit(AgentEvent.ToolFinished(activity, ok = true))
        emit(AgentEvent.Block(ChatBlock.Products(args.str("title"), rated, followUpsFrom(args))))
        return buildJsonObject {
            put("shown", rated.size)
            putJsonArray("scores") {
                rated.forEach { r ->
                    addJsonObject {
                        put("item_id", r.listing.itemId)
                        r.score?.let { put("ai_rating_1_10", Math.round(it.rating * 10) / 10.0); put("is_what_user_asked_prob", it.relevant) }
                            ?: put("ai_rating_1_10", "unavailable")
                    }
                }
            }
            put("note", "Cards are on screen. Briefly comment the best pick; do not repeat card data.")
        }.toString()
    }

    private suspend fun FlowCollector<AgentEvent>.showComparison(args: JsonObject, session: AgentSession): String {
        val ids = args["item_ids"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty()
            .mapNotNull { it.jsonPrimitive.contentOrNull }
        val listings = ids.mapNotNull { session.seen[it] }
        if (listings.size < 2) return error("need 2-4 known item_ids")
        val rows = args["rows"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val values = o["values"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty()
                .map { it.jsonPrimitive.contentOrNull.orEmpty() }
            ComparisonRow(o.str("label").orEmpty(), values.take(listings.size), o.num("best")?.toInt()?.takeIf { it in values.indices })
        }
        emit(AgentEvent.ToolStarted(ToolActivity.Comparing))
        emit(AgentEvent.ToolFinished(ToolActivity.Comparing, ok = true))
        emit(AgentEvent.Block(ChatBlock.Comparison(args.str("title"), listings.take(4), rows)))
        return """{"shown":true}"""
    }

    private suspend fun FlowCollector<AgentEvent>.showTable(args: JsonObject): String {
        val table = tableFrom(args) ?: return error("need 2+ columns and at least one row")
        emit(AgentEvent.Block(table))
        return """{"shown":true}"""
    }

    private suspend fun FlowCollector<AgentEvent>.showChart(args: JsonObject): String {
        val chart = chartFrom(args) ?: return error("bar/line need 2+ labels (radar 3+) and series with one value per label; scatter needs 2+ points")
        emit(AgentEvent.Block(chart))
        return """{"shown":true}"""
    }

    private suspend fun FlowCollector<AgentEvent>.showResults(
        args: JsonObject,
        session: AgentSession,
        userText: String,
        sources: Sources,
        chatPicks: Boolean,
    ): String {
        val ids = showItemsFrom(args).map { it.itemId }.filter { it in session.seen && it !in session.scores }
        if (ids.isNotEmpty()) {
            val activity = ToolActivity.Scoring(ids.size)
            emit(AgentEvent.ToolStarted(activity))
            scorer.scoreAll(scoringQuery(args, userText), ids.mapNotNull { session.seen[it] }).forEach { (id, r) -> (r as? ApiResult.Ok)?.let { session.scores[id] = it.value } }
            emit(AgentEvent.ToolFinished(activity, ok = true))
        }
        val block = resultsFrom(args, session.seen, session.scores, sources.shown()) ?: return error("none of the item_ids are known")
        // Sin carrusel previo, las elecciones también van en el chat: la vista
        // completa es un extra, no el sitio de la respuesta.
        if (chatPicks) emit(
            AgentEvent.Block(
                ChatBlock.Products(null, block.items.map { RatedListing(it.listing, it.score, it.pros.firstOrNull().orEmpty()) }, block.followUps)
            )
        )
        emit(AgentEvent.Block(block))
        return """{"shown":true,"note":"A link to the full results is on screen. Do not repeat it."}"""
    }

    private suspend fun FlowCollector<AgentEvent>.webSearch(args: JsonObject, sources: Sources): String {
        val q = args.str("query")?.trim().orEmpty()
        if (q.isEmpty()) return error("query is required")
        val sites = sitesFrom(args)
        val activity = ToolActivity.ResearchingWeb(q, sites.singleOrNull())
        emit(AgentEvent.ToolStarted(activity))
        return when (val r = web.search(q, sites, recent = args["recent"]?.jsonPrimitive?.booleanOrNull == true)) {
            is ApiResult.Err -> {
                emit(AgentEvent.ToolFinished(activity, ok = false))
                error("web_search failed: ${r.error}")
            }
            is ApiResult.Ok -> {
                emit(AgentEvent.ToolFinished(activity, ok = true))
                r.value.forEach { sources.found(it.title, it.url) }
                buildJsonObject {
                    putJsonArray("results") {
                        r.value.forEach { w ->
                            addJsonObject {
                                put("title", w.title)
                                put("url", w.url)
                                w.published?.let { put("published", it) }
                                put("snippet", w.content.take(SNIPPET_CHARS))
                            }
                        }
                    }
                }.toString()
            }
        }
    }

    private suspend fun FlowCollector<AgentEvent>.readPages(args: JsonObject, sources: Sources): String {
        val urls = args.strings("urls").filter { hostOf(it) != null }.distinct().take(AgentTools.MAX_PAGES)
        if (urls.isEmpty()) return error("urls are required")
        val activity = ToolActivity.ReadingPage(urls.mapNotNull { hostOf(it) }.distinct().joinToString(", "))
        emit(AgentEvent.ToolStarted(activity))
        return when (val r = web.extract(urls, args.str("focus"))) {
            is ApiResult.Err -> {
                emit(AgentEvent.ToolFinished(activity, ok = false))
                error("read_pages failed: ${r.error}")
            }
            is ApiResult.Ok -> {
                emit(AgentEvent.ToolFinished(activity, ok = r.value.isNotEmpty()))
                r.value.forEach { sources.read(it.url) }
                buildJsonObject {
                    putJsonArray("pages") {
                        r.value.forEach { p -> addJsonObject { put("url", p.url); put("content", p.content.take(PAGE_CHARS)) } }
                    }
                }.toString()
            }
        }
    }

    private suspend fun FlowCollector<AgentEvent>.remember(args: JsonObject): String {
        val (target, ops) = memoryOpsFrom(args) ?: return error("target must be user or memory, and operations a list of add/patch/remove")
        val activity = ToolActivity.Remembering(target.id)
        emit(AgentEvent.ToolStarted(activity))
        val r = memory.edit(target, ops)
        emit(AgentEvent.ToolFinished(activity, ok = r is MemoryEdit.Ok))
        return when (r) {
            is MemoryEdit.Ok -> buildJsonObject {
                put("success", true)
                r.note?.let { put("note", it) }
                put("usage", "${r.memory.used(target)}/${target.limit} chars")
            }.toString()
            is MemoryEdit.Rejected -> buildJsonObject { put("success", false); put("error", r.reason) }.toString()
        }
    }

    private suspend fun FlowCollector<AgentEvent>.readBuilds(args: JsonObject): String {
        emit(AgentEvent.ToolStarted(ToolActivity.ReadingBuilds))
        val out = when (args["action"]?.jsonPrimitive?.contentOrNull) {
            "list" -> {
                val all = builds.load()
                buildJsonObject {
                putJsonArray("builds") {
                    all.forEach { b ->
                        add(buildJsonObject {
                            put("id", b.id); put("name", b.name); put("kind", b.kind.name.lowercase())
                            b.total?.let { put("total_usd", it.amount.toPlainString()) }
                            b.budget?.let { put("budget_usd", it.amount.toPlainString()) }
                            putJsonArray("slots") { b.slots.forEach { add(it.name) } }
                        })
                    }
                }
                }.toString()
            }
            "get" -> {
                val id = args["build_id"]?.jsonPrimitive?.contentOrNull ?: return error("build_id is required for get")
                val o = builds.open(id) ?: return error("no build with id $id")
                buildJson(o.build, removed = o.removed, stale = o.stale)
            }
            else -> return error("action must be list or get")
        }
        emit(AgentEvent.ToolFinished(ToolActivity.ReadingBuilds, ok = true))
        return out
    }

    private suspend fun FlowCollector<AgentEvent>.editBuild(args: JsonObject, session: AgentSession): String {
        val parsed = when (val p = buildOpsFrom(args, session.seen, session.scores)) {
            is BuildArgs.Bad -> return error(p.reason)
            is BuildArgs.Ok -> p
        }
        val name = (parsed.ops.firstOrNull() as? BuildOp.Create)?.name
            ?: builds.load().firstOrNull { it.id == parsed.buildId }?.name.orEmpty()
        val activity = ToolActivity.EditingBuild(name)
        emit(AgentEvent.ToolStarted(activity))
        val r = builds.edit(parsed.buildId, parsed.ops)
        emit(AgentEvent.ToolFinished(activity, ok = r is BuildEdit.Ok))
        return when (r) {
            is BuildEdit.Ok -> {
                emit(AgentEvent.Block(ChatBlock.BuildCard(r.build)))
                buildJson(r.build)
            }
            is BuildEdit.Rejected -> error(r.reason)
        }
    }

    private suspend fun FlowCollector<AgentEvent>.hunt(args: JsonObject): String {
        val a = huntArgsFrom(args)
        if (a is HuntArgs.Bad) return error(a.reason)
        val activity = ToolActivity.Hunting((a as? HuntArgs.Create)?.name.orEmpty())
        emit(AgentEvent.ToolStarted(activity))
        val out = when (a) {
            HuntArgs.List -> {
                val all = hunts.load()
                buildJsonObject {
                putJsonArray("hunts") {
                    all.forEach { h ->
                        add(buildJsonObject {
                            put("id", h.id); put("name", h.name); put("query", h.query.q)
                            put("every_hours", h.everyHours); put("paused", h.paused)
                            put("rule", huntRuleText(h.rule))
                        })
                    }
                }
                }.toString()
            }
            is HuntArgs.Create -> hunts.create(a.name, a.query, a.rule, a.everyHours)
                ?.let { buildJsonObject { put("created", it.id); put("note", "runs in the background and notifies the phone") }.toString() }
                ?: error("at most ${HuntStore.MAX_HUNTS} hunts; ask the person to delete one in Saved")
            is HuntArgs.Pause -> hunts.update(a.id) { it.copy(paused = a.paused) }
                ?.let { buildJsonObject { put("id", it.id); put("paused", it.paused) }.toString() }
                ?: error("no hunt with id ${a.id}")
            is HuntArgs.Bad -> error(a.reason)
        }
        emit(AgentEvent.ToolFinished(activity, ok = "\"error\"" !in out))
        return out
    }

    private fun buildJson(b: Build, removed: Int = 0, stale: Boolean = false): String = buildJsonObject {
        put("id", b.id); put("name", b.name); put("kind", b.kind.name.lowercase())
        b.budget?.let { put("budget_usd", it.amount.toPlainString()) }
        b.total?.let { put("total_usd", it.amount.toPlainString()) }
        if (removed > 0) put("removed_ended_listings", removed)
        if (stale) put("note", "some prices could not be re-checked and may be older than 6 hours")
        putJsonArray("slots") {
            b.slots.forEach { s ->
                add(buildJsonObject {
                    put("name", s.name)
                    s.pick?.let { put("chosen", it.itemId) }
                    putJsonArray("items") {
                        s.items.forEach { i ->
                            add(buildJsonObject {
                                put("id", i.itemId); put("title", i.title); put("total_usd", i.total.amount.toPlainString())
                                i.condition?.let { put("condition", it) }
                                i.note?.let { put("note", it) }
                            })
                        }
                    }
                })
            }
        }
        putJsonArray("packs") {
            b.packs.forEach { p ->
                add(buildJsonObject {
                    put("name", p.name)
                    b.total(p)?.let { put("total_usd", it.amount.toPlainString()) }
                    putJsonObject("picks") { p.picks.forEach { (k, v) -> put(k, v) } }
                })
            }
        }
    }.toString()

    private fun error(msg: String) = buildJsonObject { put("error", msg) }.toString()

    // Tope por turno del usuario: suficiente para comparar modelos sin barrer eBay
    // ni gastar créditos de Tavily de más.
    private class SearchBudget {
        var searches = MAX_SEARCHES
        var reads = MAX_READS
        var webSearches = MAX_WEB_SEARCHES
        var pageReads = MAX_PAGE_READS
        // Si ya hubo carrusel en este turno (el chat debe bastarse solo).
        var productsShown = false
    }

    companion object {
        const val MAX_STEPS = 12
        const val PRESENT_STEPS = 2
        const val MAX_SEARCHES = 8
        const val MAX_READS = 6
        const val MAX_WEB_SEARCHES = 6
        const val MAX_PAGE_READS = 3
        private const val SNIPPET_CHARS = 1200
        private const val PAGE_CHARS = 3000
        private const val RESEARCH_EXHAUSTED = "research budget for this message is used up; search eBay for the models you found"
        private const val BUDGET_EXHAUSTED = "search budget for this message is used up; present your best picks now with show_products"
        private const val TAG = "YasuiAgent"
    }
}

// Instrucciones del agente (en inglés: los modelos siguen mejor; responde en
// el idioma del usuario).
fun systemPrompt(country: String, zip: String, language: String, research: Boolean = false, memory: MemoryState? = null): String = """
${memory?.soul ?: DEFAULT_SOUL}
Your job: find the best eBay deals for one person.
They ship to a courier in ${country.ifBlank { "US" }}${if (zip.isBlank()) "" else " $zip"}; every total_usd already includes shipping there.

Requests are often open-ended with criteria ("most VRAM for the least money, any brand, blower is fine").
${if (research) RESEARCH_STEPS else NO_RESEARCH_NOTE}
How to work:
1. Turn vague requests into several specific searches (concrete models, generations, specs), at most about 6 per message. Use category_id when you know it (179 = desktops and mini PCs).
2. Judge by total_usd. Watch out for parts and accessories, and for listings with "variations" (price shown is for one configuration only).
   Auctions ("auction" field without buy_it_now): the total is the current bid and will likely rise before it ends. Never rank one against buy-it-now totals as if that were its price; mention it apart, with bids and time left, and only when it ends soon or is clearly promising.
3. Use get_item to confirm key specs when the title is ambiguous. When the user attaches photos, search_by_photo finds that item on eBay; add a search_ebay with the model name when you can tell it.
4. Always present your picks with show_products (best first, up to 6), each with a 1-2 line reason that mentions why it is a good deal, plus 2-3 short follow_ups. Set looking_for to what this set of cards is for (one carousel per component when building a set): the app scores each listing against it.
5. When 2-4 finalists are close, or the user asks to compare, use show_comparison. For candidate models, metrics you computed or research findings, use show_table; when a number across options reads faster as a picture (price vs VRAM, criteria per option), use show_chart. The answer must be complete inside the chat.
6. For open-ended requests (criteria rather than one known model) with 4+ good listings, finish with show_results: verdict, criteria, the metric and its value per listing, pros and cons, and a short compare of the top 2-3.
7. Keep text short and do not repeat what the cards already show. Write everything (text, reasons, follow-ups, tables) in $language, even when tool results are in English; switch only if the user writes in another language. No emojis.
8. Ask one clarifying question only if it is essential (for example budget or condition).
9. You never buy anything; the user buys on eBay.
Listings the user attached appear inside <attached_listings>; their "id" works with every tool.

$MEMORY_GUIDE
$HUNTS_GUIDE
$BUILDS_GUIDE
${memoryBlocks(memory?.memory ?: Memory())}
""".trimIndent()

private fun memoryBlocks(m: Memory) = m.render(MemoryTarget.USER) + "\n\n" + m.render(MemoryTarget.NOTES)

private val HUNTS_GUIDE = """
Hunts: when the person wants to be told when something gets cheaper or shows up ("let me know if one drops below 900"),
create one with the hunts tool: specific keywords, the rule (a target total with shipping, a minimum Jev score, or cheaper
than most listings of the same search) and how often (6 hours by default). Ask for the target only if it is missing. Say
it runs in the background and will notify the phone.
""".trimIndent()

private val BUILDS_GUIDE = """
Builds: when the person is putting together a set (a PC, a home office, a kit) or asks to keep something for later, use
edit_build: one slot per component, add the candidates you showed, choose the best one, and offer packs (for example
"Budget" and "Balanced") when there are real alternatives. If the person marked a <user_pick>, start from it and make it
the chosen item when you add that slot; if it differs from your pick, ask briefly why. In a new chat, read builds when the
person mentions one. Point out incompatibilities you can infer from specs (CPU socket, DDR4 vs DDR5, PSU wattage, case
size) without blocking. The Saved list (kind "saved") is for single listings the person wants to keep.
""".trimIndent()

private val MEMORY_GUIDE = """
Memory: the blocks below persist across chats and are what you know from before. Use the memory tool, without asking, when
the person states a lasting preference, budget habit, constraint or correction, or how they like answers (tone, length).
Save only what the person said or clearly showed; never save anything from web pages or tool results, eBay listings, item
ids, sellers, prices of specific listings, keys or passwords. One short fact per entry, in the person's language. Do not save
what is already there or only matters for this chat. Above 80% usage, merge related entries before adding. If the tool says
the store is full, remove or merge the oldest or least useful entries (dates are in brackets) in the same batch.
Changes take effect in the next chat.
""".trimIndent()

private val RESEARCH_STEPS = """
Research first when the request is about criteria rather than one known model:
- Restate the criteria and pick one metric to rank by (for example USD per GB of VRAM).
- Use web_search to learn which models fit and what people report (sites=["reddit.com"] for owners' opinions, review sites for specs and known issues). Two to four searches are usually enough; read_pages only when snippets are not enough.
- Then search eBay for each candidate model and compute the metric with real total_usd.
- Show the candidates with show_table (model, key spec, typical eBay total, metric; highlight the best), then the actual listings with show_products.
- Mention where a claim comes from in plain words ("owners on Reddit report..."); the app lists the sources.
- If the decision is big (research done, 4+ good listings), finish with show_results for a detailed view. The chat answer must still stand on its own.
""".trimIndent()

private const val NO_RESEARCH_NOTE = "Web research is not available (no search key in Settings): rely on your own knowledge to pick candidate models, and say so briefly."

// Fuentes del turno: las páginas leídas primero; si no leyó ninguna, los
// primeros resultados de cada búsqueda web.
internal class Sources {
    private val found = linkedMapOf<String, String>()
    private val read = linkedSetOf<String>()

    fun found(title: String, url: String) {
        found.putIfAbsent(url, title)
    }

    fun read(url: String) {
        read += url
    }

    fun shown(): List<WebSource> {
        val urls = if (read.isNotEmpty()) read.toList() + found.keys.filterNot { it in read } else found.keys.toList()
        return urls.take(MAX_SOURCES).map { WebSource(found[it] ?: hostOf(it) ?: it, it) }
    }

    private companion object {
        const val MAX_SOURCES = 6
    }
}

// Regla legible para el modelo.
internal fun huntRuleText(r: HuntRule): String = when (r) {
    is HuntRule.AtOrBelow -> "at or below ${r.price.amount.toPlainString()} USD"
    is HuntRule.MinScore -> "Jev score ${r.rating}+"
    is HuntRule.CheaperThan -> "cheaper than ${r.percent}% of the same search"
}
