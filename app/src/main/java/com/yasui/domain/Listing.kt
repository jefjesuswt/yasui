package com.yasui.domain

import kotlinx.serialization.Serializable
import java.math.BigDecimal

@Serializable data class Money(@Serializable(with = BigDecimalSerializer::class) val amount: BigDecimal, val currency: String) {
    operator fun plus(o: Money): Money {
        require(currency == o.currency) { "monedas distintas: $currency / ${o.currency}" }
        return Money(amount + o.amount, currency)
    }
}

// Lo que importa del vendedor para puntuar. El nombre de usuario NO se
// guarda aquí: es dato personal de eBay y la app declaró no persistirlo.
@Serializable data class SellerRating(val feedbackPercent: Double?, val feedbackScore: Int?)

@Serializable data class Specs(
    val ramGb: Int? = null,
    val storageGb: Int? = null,
    val cpu: String? = null,
    val formFactor: String? = null,
)

@Serializable enum class BuyingOption { FIXED_PRICE, AUCTION, BEST_OFFER, OTHER }

// Subasta: la puja actual no es el precio final (puede subir). `endsAt` en ms.
@Serializable data class Auction(val currentBid: Money, val bids: Int, val endsAt: Long?)

// Un anuncio normalizado. `shipping` null = eBay no informa el envío a la
// dirección del courier (no se puede calcular el total).
@Serializable data class Listing(
    val itemId: String,
    val title: String,
    val price: Money,
    val shipping: Money?,
    val calculatedShipping: Boolean,
    val condition: String?,
    val conditionId: Int?,
    val seller: SellerRating,
    val locationCountry: String?,
    val imageUrl: String?,
    val url: String,
    val buyingOptions: Set<BuyingOption>,
    val categories: List<String>,
    // Ids de categoría de eBay (para "buscar similares" en la misma).
    val categoryIds: List<String> = emptyList(),
    val specs: Specs,
    // Anuncio con variantes ("PICK YOUR RAM"): el precio es el de una
    // configuración, no necesariamente la que se busca.
    val hasVariations: Boolean = false,
    val auction: Auction? = null,
) {
    val total: Money? get() = shipping?.let { price + it }
    // Sin "cómpralo ya": el precio es una puja, no se compara con los demás.
    val auctionOnly: Boolean get() = auction != null && BuyingOption.FIXED_PRICE !in buyingOptions
}

// Grupos de condición sobre los conditionId de eBay (los nombres cambian por
// categoría; los ids no). "Para piezas" queda fuera salvo que se pida.
enum class ConditionGroup(val ids: List<Int>) {
    NEW(listOf(1000, 1500)),
    REFURBISHED(listOf(2000, 2010, 2020, 2030, 2500)),
    USED(listOf(3000, 4000, 5000, 6000)),
    FOR_PARTS(listOf(7000)),
}

fun conditionGroupOf(conditionId: Int?): ConditionGroup? = ConditionGroup.entries.firstOrNull { conditionId in it.ids }

enum class SearchSort(val param: String?) {
    BEST_MATCH(null),
    // eBay ordena por precio + envío a la dirección de contextualLocation.
    TOTAL_ASC("price"),
    TOTAL_DESC("-price"),
    NEWLY_LISTED("newlyListed"),
    ENDING_SOONEST("endingSoonest"),
}

data class SearchQuery(
    val q: String,
    val categoryIds: List<String> = emptyList(),
    val priceMin: BigDecimal? = null,
    val priceMax: BigDecimal? = null,
    val conditions: Set<ConditionGroup> = emptySet(),
    val buyingOptions: Set<BuyingOption> = emptySet(),
    val freeShipping: Boolean = false,
    // Aspects de eBay (p. ej. "RAM Size" -> ["16 GB"]). Exigen una categoría.
    val aspects: Map<String, List<String>> = emptyMap(),
    val sort: SearchSort = SearchSort.BEST_MATCH,
    val limit: Int = 50,
    val offset: Int = 0,
)

data class SearchPage(
    val total: Int,
    val offset: Int,
    val listings: List<Listing>,
) {
    val hasMore: Boolean get() = offset + listings.size < total
}

// Varias búsquedas del agente → una lista: sin repetidos (por itemId), el
// primero que llega manda.
fun dedupe(pages: List<List<Listing>>): List<Listing> {
    val seen = HashSet<String>()
    return pages.flatten().filter { seen.add(it.itemId) }
}
