package com.yasui.data.agent

import com.yasui.domain.ConditionGroup
import com.yasui.domain.SearchQuery
import com.yasui.domain.SearchSort
import com.yasui.domain.ToolSpec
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
    const val GET_ITEM = "get_item"
    const val SHOW_PRODUCTS = "show_products"
    const val SHOW_COMPARISON = "show_comparison"

    const val MAX_SEARCH_LIMIT = 30
    const val MAX_SHOWN = 8

    // Solo mostrar: para los últimos pasos del turno.
    val presentation: List<ToolSpec> get() = all.filter { it.name == SHOW_PRODUCTS || it.name == SHOW_COMPARISON }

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
            schema(required = listOf("items")) {
                string("title", "Short heading for the cards")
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
    )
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
