package com.yasui.data.agent

import com.yasui.domain.ChatBlock
import com.yasui.domain.ChartSeries
import com.yasui.domain.ChartPoint
import com.yasui.domain.ChartKind
import com.yasui.domain.ComparisonRow
import com.yasui.domain.ConditionGroup
import com.yasui.domain.WebSource
import com.yasui.domain.ResultItem
import com.yasui.domain.Metric
import com.yasui.domain.Listing
import com.yasui.domain.Candidate
import com.yasui.domain.AiScore
import com.yasui.domain.SearchQuery
import com.yasui.domain.SearchSort
import com.yasui.domain.ToolSpec
import com.yasui.domain.MemoryOp
import com.yasui.domain.BuildOp
import com.yasui.domain.Money
import com.yasui.domain.HUNT_EVERY
import com.yasui.domain.HuntRule
import com.yasui.domain.HuntQuery
import com.yasui.domain.MemoryTarget
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// Herramientas que ve el modelo. Las de datos (search_ebay, get_item) traen
// anuncios; las de presentación (show_*) dibujan bloques en el chat.
object AgentTools {
    const val SEARCH = "search_ebay"
    const val SEARCH_BY_PHOTO = "search_by_photo"
    const val GET_ITEM = "get_item"
    const val SHOW_PRODUCTS = "show_products"
    const val SHOW_COMPARISON = "show_comparison"
    const val SHOW_TABLE = "show_table"
    const val SHOW_CHART = "show_chart"
    const val SHOW_RESULTS = "show_results"
    const val WEB_SEARCH = "web_search"
    const val READ_PAGES = "read_pages"
    const val MEMORY = "memory"
    const val BUILDS = "builds"
    const val EDIT_BUILD = "edit_build"
    const val HUNTS = "hunts"

    const val MAX_SEARCH_LIMIT = 30
    const val MAX_SHOWN = 8

    const val MAX_TABLE_ROWS = 10
    const val MAX_TABLE_COLUMNS = 5
    const val MAX_PAGES = 3
    const val MAX_CHART_LABELS = 12
    const val MAX_CHART_SERIES = 3
    const val MAX_CHART_POINTS = 20

    // Solo mostrar: para los últimos pasos del turno.
    val presentation: List<ToolSpec> get() = all.filter { it.name in setOf(SHOW_PRODUCTS, SHOW_COMPARISON, SHOW_TABLE, SHOW_CHART, SHOW_RESULTS) }

    // Las de investigación solo si hay key de Tavily.
    // search_by_photo solo cuando el chat tiene fotos del usuario.
    fun forTurn(web: Boolean, photos: Boolean = false): List<ToolSpec> =
        (if (web) all + research else all) + buildTools + huntTools + (if (photos) listOf(searchByPhoto) else emptyList())

    val searchByPhoto = ToolSpec(
        SEARCH_BY_PHOTO,
        "Search eBay with a photo the user attached in this chat: finds the same or visually similar items. " +
            "Use it when the user asks what something is, where to buy it or for similar ones. No keywords; the " +
            "filters work as in search_ebay. Results count against the same search budget.",
        schema(required = listOf("photo")) {
            integer("photo", "1-based number of the photo in this chat, in the order they were attached")
            number("min_price", "Minimum item price in USD")
            number("max_price", "Maximum item price in USD")
            enumArray("conditions", listOf("new", "refurbished", "used"), "Allowed conditions; omit for any")
            string("category_id", "eBay category id, if known")
            integer("limit", "Results to return, 1-$MAX_SEARCH_LIMIT (default 20)")
        },
    )

    val research: List<ToolSpec> = listOf(
        ToolSpec(
            WEB_SEARCH,
            "Search the web for research before shopping: which models fit the user's criteria, real-world " +
                "opinions, known problems, typical used prices. Use sites=[\"reddit.com\"] for community opinions.",
            schema(required = listOf("query")) {
                string("query", "What to look up, in English for better results")
                putJsonObject("sites") {
                    put("type", "array")
                    put("description", "Only these domains, e.g. [\"reddit.com\"] or [\"techpowerup.com\"]; omit for the whole web")
                    putJsonObject("items") { put("type", "string") }
                }
                boolean("recent", "Only pages from the last year")
            },
        ),
        ToolSpec(
            READ_PAGES,
            "Read up to $MAX_PAGES pages from web_search results when the snippets are not enough.",
            schema(required = listOf("urls")) {
                putJsonObject("urls") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                string("focus", "What you are looking for in those pages")
            },
        ),
    )

    val all: List<ToolSpec> = listOf(
        ToolSpec(
            SEARCH,
            "Search eBay US listings. Prices include shipping to the user's courier. Run several specific " +
                "searches (concrete models and specs) rather than one generic query.",
            schema(required = listOf("query")) {
                string("query", "Keywords, e.g. \"lenovo m920q 16gb\"")
                number("min_price", "Minimum item price in USD")
                number("max_price", "Maximum item price in USD")
                enumArray("conditions", listOf("new", "refurbished", "used"), "Allowed conditions; omit for any (parts excluded)")
                string("category_id", "eBay category id, e.g. 179 for desktops and mini PCs")
                boolean("free_shipping", "Only listings with free shipping")
                enumString("sort", listOf("best_match", "total_low", "total_high", "newest"), "Order; total includes shipping")
                integer("limit", "How many listings (1-$MAX_SEARCH_LIMIT, default 20)")
            },
        ),
        ToolSpec(
            GET_ITEM,
            "Get full details of one listing (item specifics, condition notes, description) to verify specs.",
            schema(required = listOf("item_id")) { string("item_id", "The listing id from search results") },
        ),
        ToolSpec(
            SHOW_PRODUCTS,
            "Show listings to the user as cards, best first (up to $MAX_SHOWN). The app scores each one 1-10 " +
                "and returns the scores. Give each a 1-2 line reason in the user's language.",
            schema(required = listOf("looking_for", "items")) {
                string("title", "Short heading for the cards")
                string(
                    "looking_for",
                    "What these listings are for, as one specific request for the scorer, e.g. \"CPU for a Lenovo P720 " +
                        "workstation (LGA3647, dual socket)\" or \"mini PC with 16 GB RAM under 200 USD\". Include the constraints from the chat.",
                )
                putJsonObject("follow_ups") {
                    put("type", "array")
                    put("description", "2-3 very short follow-up questions the user may tap next, in their language")
                    putJsonObject("items") { put("type", "string") }
                }
                putJsonObject("items") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("item_id") { put("type", "string") }
                            putJsonObject("reason") { put("type", "string") }
                        }
                        putJsonArray("required") { add("item_id"); add("reason") }
                    }
                }
            },
        ),
        ToolSpec(
            SHOW_TABLE,
            "Show a compact summary table inside the chat: candidate models, specs, a metric you computed " +
                "(e.g. USD per GB of VRAM), research findings. 2-$MAX_TABLE_COLUMNS short columns, up to $MAX_TABLE_ROWS rows.",
            schema(required = listOf("columns", "rows")) {
                string("title", "Short heading")
                putJsonObject("columns") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                putJsonObject("rows") {
                    put("type", "array")
                    put("description", "Each row is an array of cell strings, same order as columns")
                    putJsonObject("items") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                }
                integer("highlight_row", "0-based index of the recommended row")
                string("note", "One short line under the table (caveat or how the metric was computed)")
            },
        ),
        ToolSpec(
            SHOW_CHART,
            "Show a native chart inside the chat when a picture says it faster than a table: bar (compare a number " +
                "across models or listings), line (a number along an ordered axis, e.g. price per capacity), scatter " +
                "(two numbers per item, e.g. price vs VRAM), radar (3-8 criteria per option on the same 0-10 scale). " +
                "Not for price history: the app has none.",
            schema(required = listOf("kind")) {
                enumString("kind", listOf("bar", "line", "scatter", "radar"), "Chart type")
                string("title", "Short heading")
                putJsonObject("labels") {
                    put("type", "array"); put("description", "bar/line/radar: categories, x positions or radar axes (up to $MAX_CHART_LABELS)")
                    putJsonObject("items") { put("type", "string") }
                }
                putJsonObject("series") {
                    put("type", "array"); put("description", "bar/line/radar: 1-$MAX_CHART_SERIES series, one value per label, same order")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("name") { put("type", "string") }
                            putJsonObject("values") { put("type", "array"); putJsonObject("items") { put("type", "number") } }
                        }
                        putJsonArray("required") { add("name"); add("values") }
                    }
                }
                putJsonObject("points") {
                    put("type", "array"); put("description", "scatter only: up to $MAX_CHART_POINTS points")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("label") { put("type", "string") }
                            putJsonObject("x") { put("type", "number") }
                            putJsonObject("y") { put("type", "number") }
                        }
                        putJsonArray("required") { add("label"); add("x"); add("y") }
                    }
                }
                string("x_label", "Axis name with unit, e.g. VRAM (GB)")
                string("y_label", "Axis name with unit, e.g. Total (USD)")
                string("note", "One short line under the chart")
            },
        ),
        ToolSpec(
            SHOW_RESULTS,
            "Optional full results screen for a bigger decision (after research, with 4+ listings). The chat answer " +
                "must still be complete on its own; this only adds a link to a detailed view. Call it last, once per answer.",
            schema(required = listOf("title", "verdict", "items")) {
                string("title", "Short title, e.g. \"GPU with most VRAM per dollar\"")
                string(
                    "looking_for",
                    "What these listings are for, as one specific request for the scorer, e.g. \"CPU for a Lenovo P720 " +
                        "workstation (LGA3647, dual socket)\" or \"mini PC with 16 GB RAM under 200 USD\". Include the constraints from the chat.",
                )
                string("verdict", "2-3 sentences: what to buy and why, in the user's language")
                putJsonObject("criteria") { put("type", "array"); put("description", "The user's criteria as short chips"); putJsonObject("items") { put("type", "string") } }
                putJsonObject("metric") {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("name") { put("type", "string") }
                        putJsonObject("unit") { put("type", "string"); put("description", "e.g. \"$/GB\"") }
                        putJsonObject("lower_is_better") { put("type", "boolean") }
                    }
                }
                putJsonObject("candidates") {
                    put("type", "array")
                    put("description", "Models considered in research, with the metric from real eBay totals")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("model") { put("type", "string") }
                            putJsonObject("detail") { put("type", "string"); put("description", "Key spec, e.g. \"16 GB · $289\"") }
                            putJsonObject("typical_total") { put("type", "string") }
                            putJsonObject("metric") { put("type", "number") }
                            putJsonObject("note") { put("type", "string") }
                            putJsonObject("rejected") { put("type", "boolean"); put("description", "Discarded; say why in note") }
                        }
                        putJsonArray("required") { add("model") }
                    }
                }
                string("why_not_best", "Why the best raw metric is not the recommendation, if that is the case")
                putJsonObject("items") {
                    put("type", "array")
                    put("description", "Listings, best first (up to ${MAX_SHOWN})")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("item_id") { put("type", "string") }
                            putJsonObject("metric") { put("type", "number") }
                            putJsonObject("pros") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                            putJsonObject("cons") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                        }
                        putJsonArray("required") { add("item_id") }
                    }
                }
                putJsonObject("compare") {
                    put("type", "object")
                    put("description", "Side-by-side of the top 2-3 listings")
                    putJsonObject("properties") {
                        putJsonObject("item_ids") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                        putJsonObject("rows") {
                            put("type", "array")
                            putJsonObject("items") {
                                put("type", "object")
                                putJsonObject("properties") {
                                    putJsonObject("label") { put("type", "string") }
                                    putJsonObject("values") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                                    putJsonObject("best") { put("type", "integer") }
                                }
                            }
                        }
                    }
                }
                putJsonObject("follow_ups") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
            },
        ),
        ToolSpec(
            SHOW_COMPARISON,
            "Show a comparison table of 2-4 listings: one row per attribute, one value per listing (same order as item_ids).",
            schema(required = listOf("item_ids", "rows")) {
                string("title", "Short heading for the table")
                putJsonObject("item_ids") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                putJsonObject("rows") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("label") { put("type", "string") }
                            putJsonObject("values") { put("type", "array"); putJsonObject("items") { put("type", "string") } }
                            putJsonObject("best") {
                                put("type", "integer")
                                put("description", "0-based index of the clearly better value in this row; omit if tied or subjective")
                            }
                        }
                        putJsonArray("required") { add("label"); add("values") }
                    }
                }
            },
        ),
        ToolSpec(
            MEMORY,
            "Save, change or delete durable memory. target \"user\" = profile of the person (preferences, budget habits, " +
                "how they like answers); target \"memory\" = your own notes (courier facts, what worked). One short fact per " +
                "entry. All operations apply together or not at all; the size limit is checked on the final result.",
            schema(required = listOf("target", "operations")) {
                enumString("target", listOf("user", "memory"), "Which store to edit")
                putJsonObject("operations") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("action") { put("type", "string"); putJsonArray("enum") { add("add"); add("patch"); add("remove") } }
                            putJsonObject("content") { put("type", "string"); put("description", "New text (add) or replacement for old_text (patch)") }
                            putJsonObject("old_text") { put("type", "string"); put("description", "Unique substring of the entry to patch or remove") }
                        }
                        putJsonArray("required") { add("action") }
                    }
                }
            },
        ),
    )
}

// Presupuestos (ADR 0004): leer y editar, en cualquier chat.
val buildTools: List<ToolSpec> = listOf(
    ToolSpec(
        AgentTools.BUILDS,
        "Read the person's saved builds (sets they are pricing: a PC, a setup) and the Saved list. action \"list\" gives " +
            "ids, names, totals and slot names; action \"get\" gives one build with its items, chosen item per slot and packs. " +
            "Prices older than 6 hours are re-checked on get.",
        schema(required = listOf("action")) {
            putJsonObject("action") { put("type", "string"); putJsonArray("enum") { add("list"); add("get") } }
            putJsonObject("build_id") { put("type", "string"); put("description", "Required for get") }
        },
    ),
    ToolSpec(
        AgentTools.EDIT_BUILD,
        "Create or change a build in one batch (all or nothing). One slot per component (\"CPU\", \"RAM\", \"GPU\"). " +
            "item_id must be a listing seen in this chat. choose = the item counted in the total; packs are alternative " +
            "selections (e.g. \"Budget\", \"Balanced\") with their own totals. You cannot delete a build. The chat shows the build after the edit.",
        schema(required = listOf("operations")) {
            putJsonObject("build_id") { put("type", "string"); put("description", "Omit only when the first operation is create") }
            putJsonObject("operations") {
                put("type", "array")
                putJsonObject("items") {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("action") {
                            put("type", "string")
                            putJsonArray("enum") { listOf("create", "rename", "set_budget", "add_item", "remove_item", "choose", "set_pack", "remove_pack").forEach { add(it) } }
                        }
                        putJsonObject("name") { put("type", "string"); put("description", "Build name (create, rename) or pack name") }
                        putJsonObject("budget_usd") { put("type", "number"); put("description", "create, set_budget; omit to clear") }
                        putJsonObject("slot") { put("type", "string") }
                        putJsonObject("item_id") { put("type", "string") }
                        putJsonObject("note") { put("type", "string"); put("description", "add_item: why this item, one short line") }
                        putJsonObject("picks") { put("type", "object"); put("description", "set_pack: slot name → item_id") }
                    }
                    putJsonArray("required") { add("action") }
                }
            }
        },
    ),
)

sealed interface BuildArgs {
    data class Ok(val buildId: String?, val ops: List<BuildOp>) : BuildArgs
    data class Bad(val reason: String) : BuildArgs
}

// Búsquedas en marcha (ADR 0005): vigilan eBay en segundo plano y avisan al teléfono.
val huntTools: List<ToolSpec> = listOf(
    ToolSpec(
        AgentTools.HUNTS,
        "Background deal alerts. action \"create\" watches eBay for a query every few hours and notifies the phone " +
            "when a listing matches the rule; \"list\" shows the person's hunts; \"pause\" and \"resume\" take hunt_id. " +
            "Rules: at_or_below (price_usd, total with shipping), min_score (Jev score 1-10), cheaper_than (percent of the " +
            "other listings in the same run). Each run spends a little Jev balance.",
        schema(required = listOf("action")) {
            putJsonObject("action") { put("type", "string"); putJsonArray("enum") { listOf("list", "create", "pause", "resume").forEach { add(it) } } }
            putJsonObject("hunt_id") { put("type", "string") }
            putJsonObject("name") { put("type", "string"); put("description", "Short name, e.g. \"Fujifilm X100V\"") }
            putJsonObject("query") { put("type", "string"); put("description", "eBay search keywords, specific (model, key spec)") }
            putJsonObject("conditions") {
                put("type", "array")
                putJsonObject("items") { put("type", "string"); putJsonArray("enum") { listOf("new", "refurbished", "used").forEach { add(it) } } }
            }
            putJsonObject("rule") { put("type", "string"); putJsonArray("enum") { listOf("at_or_below", "min_score", "cheaper_than").forEach { add(it) } } }
            putJsonObject("price_usd") { put("type", "number") }
            putJsonObject("score") { put("type", "number") }
            putJsonObject("percent") { put("type", "integer") }
            putJsonObject("every_hours") { put("type", "integer"); putJsonArray("enum") { HUNT_EVERY.forEach { add(it) } } }
        },
    ),
)

sealed interface HuntArgs {
    data object List : HuntArgs
    data class Create(val name: String, val query: HuntQuery, val rule: HuntRule, val everyHours: Int) : HuntArgs
    data class Pause(val id: String, val paused: Boolean) : HuntArgs
    data class Bad(val reason: String) : HuntArgs
}

// Pura: argumentos de hunts → acción; valores fuera de rango se rechazan.
fun huntArgsFrom(args: JsonObject): HuntArgs {
    fun str(k: String) = args[k]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
    fun num(k: String) = args[k]?.jsonPrimitive?.doubleOrNull
    return when (str("action")) {
        "list" -> HuntArgs.List
        "pause", "resume" -> str("hunt_id").ifEmpty { null }?.let { HuntArgs.Pause(it, str("action") == "pause") }
            ?: HuntArgs.Bad("hunt_id is required")
        "create" -> {
            val q = str("query").ifEmpty { return HuntArgs.Bad("query is required") }
            val rule = when (str("rule")) {
                "at_or_below" -> num("price_usd")?.takeIf { it > 0 }?.let { HuntRule.AtOrBelow(Money(it.toBigDecimal(), "USD")) }
                    ?: return HuntArgs.Bad("price_usd above 0 is required for at_or_below")
                "min_score" -> num("score")?.takeIf { it in 1.0..10.0 }?.let { HuntRule.MinScore(it) }
                    ?: return HuntArgs.Bad("score between 1 and 10 is required for min_score")
                "cheaper_than" -> num("percent")?.toInt()?.takeIf { it in 1..99 }?.let { HuntRule.CheaperThan(it) }
                    ?: return HuntArgs.Bad("percent between 1 and 99 is required for cheaper_than")
                else -> return HuntArgs.Bad("rule must be at_or_below, min_score or cheaper_than")
            }
            val every = num("every_hours")?.toInt()?.takeIf { it in HUNT_EVERY } ?: 6
            val conditions = (args["conditions"] as? JsonArray)?.mapNotNull { e ->
                when (e.jsonPrimitive.contentOrNull) {
                    "new" -> ConditionGroup.NEW
                    "refurbished" -> ConditionGroup.REFURBISHED
                    "used" -> ConditionGroup.USED
                    else -> null
                }
            }?.toSet().orEmpty()
            HuntArgs.Create(str("name").ifEmpty { q }, HuntQuery(q, conditions = conditions), rule, every)
        }
        else -> HuntArgs.Bad("action must be list, create, pause or resume")
    }
}

// Pura: argumentos de edit_build → presupuesto y operaciones. `seen` resuelve
// item_id a anuncios vistos en el chat.
fun buildOpsFrom(args: JsonObject, seen: Map<String, Listing>, scores: Map<String, AiScore> = emptyMap()): BuildArgs {
    val bad = BuildArgs.Bad("operations must be a list of objects with a valid action")
    val ops = (args["operations"] as? JsonArray)?.map { el ->
        val o = el as? JsonObject ?: return bad
        fun str(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
        val budget = o["budget_usd"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0 }?.toBigDecimal()
        when (str("action")) {
            "create" -> BuildOp.Create(str("name"), budget)
            "rename" -> BuildOp.Rename(str("name"))
            "set_budget" -> BuildOp.SetBudget(budget)
            "add_item" -> BuildOp.AddItem(
                str("slot"),
                seen[str("item_id")] ?: return BuildArgs.Bad("item_id ${str("item_id")} was not seen in this chat; search or get_item first"),
                o["note"]?.jsonPrimitive?.contentOrNull,
                scores[str("item_id")]?.rating,
            )
            "remove_item" -> BuildOp.RemoveItem(str("slot"), str("item_id"))
            "choose" -> BuildOp.Choose(str("slot"), str("item_id"))
            "set_pack" -> BuildOp.SetPack(str("name"), (o["picks"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() }.orEmpty())
            "remove_pack" -> BuildOp.RemovePack(str("name"))
            else -> return bad
        }
    } ?: return bad
    return BuildArgs.Ok(args["build_id"]?.jsonPrimitive?.contentOrNull, ops)
}

// Pura: lo que Jev compara con cada anuncio. `looking_for` del agente si lo
// dio (por carrusel: "CPU para una P720"); si no, el mensaje del usuario.
fun scoringQuery(args: JsonObject, userText: String): String =
    args["looking_for"]?.jsonPrimitive?.contentOrNull?.trim()?.ifEmpty { null } ?: userText

// Pura: argumentos de memory → almacén y operaciones; null si no se entienden.
fun memoryOpsFrom(args: JsonObject): Pair<MemoryTarget, List<MemoryOp>>? {
    val target = MemoryTarget.of(args["target"]?.jsonPrimitive?.contentOrNull) ?: return null
    val ops = (args["operations"] as? JsonArray)?.map { el ->
        val o = el as? JsonObject ?: return null
        val content = o["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val old = o["old_text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        when (o["action"]?.jsonPrimitive?.contentOrNull) {
            "add" -> MemoryOp.Add(content)
            "patch" -> MemoryOp.Patch(old, content)
            "remove" -> MemoryOp.Remove(old)
            else -> return null
        }
    } ?: return null
    return target to ops
}

// Pura: argumentos de search_ebay → consulta. Valores raros se ignoran.
fun searchQueryFrom(args: JsonObject): SearchQuery = SearchQuery(
    q = args.str("query").orEmpty(),
    priceMin = args.num("min_price")?.toBigDecimal(),
    priceMax = args.num("max_price")?.toBigDecimal(),
    conditions = args["conditions"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty().mapNotNull {
        when (it.jsonPrimitive.contentOrNull?.lowercase()) {
            "new" -> ConditionGroup.NEW
            "refurbished" -> ConditionGroup.REFURBISHED
            "used" -> ConditionGroup.USED
            else -> null
        }
    }.toSet(),
    categoryIds = listOfNotNull(args.str("category_id")?.takeIf { it.all(Char::isDigit) }),
    freeShipping = args["free_shipping"]?.jsonPrimitive?.booleanOrNull == true,
    sort = when (args.str("sort")) {
        "total_low" -> SearchSort.TOTAL_ASC
        "total_high" -> SearchSort.TOTAL_DESC
        "newest" -> SearchSort.NEWLY_LISTED
        else -> SearchSort.BEST_MATCH
    },
    limit = (args["limit"]?.jsonPrimitive?.intOrNull ?: 20).coerceIn(1, AgentTools.MAX_SEARCH_LIMIT),
)

data class ShowItem(val itemId: String, val reason: String)

// Pura: argumentos de show_table → bloque, recortado a lo que cabe en el chat.
fun tableFrom(args: JsonObject): ChatBlock.Table? {
    val columns = args.strings("columns").take(AgentTools.MAX_TABLE_COLUMNS).map { it.take(24) }
    if (columns.size < 2) return null
    val rows = args["rows"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty().mapNotNull { row ->
        val cells = runCatching { row.jsonArray }.getOrNull() ?: return@mapNotNull null
        List(columns.size) { i -> cells.getOrNull(i)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }.orEmpty().take(40) }
    }.take(AgentTools.MAX_TABLE_ROWS)
    if (rows.isEmpty()) return null
    return ChatBlock.Table(
        title = args.str("title"),
        columns = columns,
        rows = rows,
        highlight = args.num("highlight_row")?.toInt()?.takeIf { it in rows.indices },
        note = args.str("note")?.take(240),
    )
}

// Pura: argumentos de show_chart → bloque. Series con un valor por etiqueta
// (las que no cuadran, fuera); radar pide 3+ ejes.
fun chartFrom(args: JsonObject): ChatBlock.Chart? {
    val kind = when (args.str("kind")) {
        "bar" -> ChartKind.BAR
        "line" -> ChartKind.LINE
        "scatter" -> ChartKind.SCATTER
        "radar" -> ChartKind.RADAR
        else -> return null
    }
    val base = ChatBlock.Chart(
        kind = kind,
        title = args.str("title")?.take(60),
        xLabel = args.str("x_label")?.take(30),
        yLabel = args.str("y_label")?.take(30),
        note = args.str("note")?.take(240),
    )
    if (kind == ChartKind.SCATTER) {
        val points = args.objects("points").mapNotNull { o ->
            val x = o.num("x")?.takeIf { it.isFinite() } ?: return@mapNotNull null
            val y = o.num("y")?.takeIf { it.isFinite() } ?: return@mapNotNull null
            ChartPoint(o.str("label").orEmpty().take(24), x, y)
        }.take(AgentTools.MAX_CHART_POINTS)
        return if (points.size < 2) null else base.copy(points = points)
    }
    val labels = args.strings("labels").take(AgentTools.MAX_CHART_LABELS).map { it.take(24) }
    val series = args.objects("series").mapNotNull { o ->
        val values = o["values"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty()
            .mapNotNull { runCatching { it.jsonPrimitive.doubleOrNull }.getOrNull()?.takeIf { v -> v.isFinite() } }
        if (values.size < labels.size) null else ChartSeries(o.str("name").orEmpty().take(24), values.take(labels.size))
    }.take(AgentTools.MAX_CHART_SERIES)
    val minLabels = if (kind == ChartKind.RADAR) 3 else 2
    return if (labels.size < minLabels || series.isEmpty()) null else base.copy(labels = labels, series = series)
}

// Pura: argumentos de show_results → bloque. `seen` resuelve los ids; los
// puntajes y las fuentes los pone la app (no el modelo).
fun resultsFrom(
    args: JsonObject,
    seen: Map<String, Listing>,
    scores: Map<String, AiScore>,
    sources: List<WebSource>,
): ChatBlock.Results? {
    val items = args.objects("items").mapNotNull { o ->
        val l = o.str("item_id")?.let { seen[it] } ?: return@mapNotNull null
        ResultItem(l, scores[l.itemId], o.num("metric"), o.strings("pros").take(4), o.strings("cons").take(4))
    }.distinctBy { it.listing.itemId }.take(AgentTools.MAX_SHOWN)
    if (items.isEmpty()) return null
    val metric = (args["metric"] as? JsonObject)?.let { m ->
        m.str("name")?.let { Metric(it.take(40), m.str("unit").orEmpty().take(12), m["lower_is_better"]?.jsonPrimitive?.booleanOrNull ?: true) }
    }
    val compare = args["compare"] as? JsonObject
    val compareIds = compare?.strings("item_ids").orEmpty().filter { it in seen }.distinct().take(3)
    val rows = if (compareIds.size < 2) emptyList() else compare?.objects("rows").orEmpty().map { o ->
        val values = o.strings("values")
        ComparisonRow(o.str("label").orEmpty().take(24), List(compareIds.size) { values.getOrElse(it) { "" } }, o.num("best")?.toInt()?.takeIf { it in compareIds.indices })
    }.take(12)
    return ChatBlock.Results(
        title = args.str("title").orEmpty().take(60),
        verdict = args.str("verdict").orEmpty().take(600),
        criteria = args.strings("criteria").take(6).map { it.take(30) },
        metric = metric,
        candidates = args.objects("candidates").mapNotNull { o ->
            Candidate(
                model = o.str("model")?.take(30) ?: return@mapNotNull null,
                detail = o.str("detail").orEmpty().take(40),
                typicalTotal = o.str("typical_total")?.take(16),
                metric = o.num("metric"),
                note = o.str("note")?.take(140),
                rejected = o["rejected"]?.jsonPrimitive?.booleanOrNull == true,
            )
        }.take(10),
        whyNotBest = args.str("why_not_best")?.take(400),
        items = items,
        compareIds = if (rows.isEmpty()) emptyList() else compareIds,
        rows = rows,
        sources = sources,
        followUps = followUpsFrom(args),
    )
}

private fun JsonObject.objects(k: String): List<JsonObject> =
    this[k]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty().mapNotNull { it as? JsonObject }

// Dominios de web_search: solo el host ("https://www.reddit.com/r/x" → "reddit.com").
fun sitesFrom(args: JsonObject): List<String> = args.strings("sites").mapNotNull { hostOf(it) }.distinct().take(5)

fun hostOf(url: String): String? =
    url.trim().substringAfter("://").substringBefore('/').substringBefore('?').removePrefix("www.").lowercase()
        .takeIf { it.contains('.') && it.all { c -> c.isLetterOrDigit() || c == '.' || c == '-' } }

internal fun JsonObject.strings(k: String): List<String> =
    this[k]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty()
        .mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull()?.trim()?.takeIf { s -> s.isNotEmpty() } }

fun followUpsFrom(args: JsonObject): List<String> =
    args["follow_ups"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty()
        .mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull()?.trim()?.takeIf { s -> s.isNotEmpty() && s.length <= 60 } }
        .take(3)

fun showItemsFrom(args: JsonObject): List<ShowItem> =
    args["items"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty().mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val id = o.str("item_id") ?: return@mapNotNull null
        ShowItem(id, o.str("reason").orEmpty())
    }.take(AgentTools.MAX_SHOWN)

internal fun JsonObject.str(k: String): String? = this[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
internal fun JsonObject.num(k: String): Double? = this[k]?.let { runCatching { it.jsonPrimitive.doubleOrNull }.getOrNull() }

private fun schema(required: List<String>, props: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject {
    put("type", "object")
    putJsonObject("properties", props)
    putJsonArray("required") { required.forEach { add(it) } }
}

private fun JsonObjectBuilder.string(name: String, desc: String) = putJsonObject(name) { put("type", "string"); put("description", desc) }
private fun JsonObjectBuilder.number(name: String, desc: String) = putJsonObject(name) { put("type", "number"); put("description", desc) }
private fun JsonObjectBuilder.integer(name: String, desc: String) = putJsonObject(name) { put("type", "integer"); put("description", desc) }
private fun JsonObjectBuilder.boolean(name: String, desc: String) = putJsonObject(name) { put("type", "boolean"); put("description", desc) }
private fun JsonObjectBuilder.enumString(name: String, values: List<String>, desc: String) = putJsonObject(name) {
    put("type", "string"); put("description", desc); putJsonArray("enum") { values.forEach { add(it) } }
}
private fun JsonObjectBuilder.enumArray(name: String, values: List<String>, desc: String) = putJsonObject(name) {
    put("type", "array"); put("description", desc)
    putJsonObject("items") { put("type", "string"); putJsonArray("enum") { values.forEach { add(it) } } }
}
