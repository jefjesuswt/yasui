package com.yasui.data.ebay

import com.yasui.domain.Auction
import com.yasui.domain.BuyingOption
import com.yasui.domain.Listing
import com.yasui.domain.Money
import com.yasui.domain.SearchPage
import com.yasui.domain.SellerRating
import com.yasui.domain.SpecParser
import java.time.Instant
import kotlinx.serialization.Serializable

// Forma de la Browse API (solo lo que usamos). Todo opcional: eBay omite
// campos según el anuncio (sin shippingOptions, sin imagen, etc.).

@Serializable
internal data class SearchResponse(
    val total: Int = 0,
    val offset: Int = 0,
    val itemSummaries: List<ItemDto> = emptyList(),
)

// get_items_by_item_group: las variantes de un anuncio.
@Serializable
internal data class ItemGroupResponse(val items: List<ItemDto> = emptyList())

@Serializable
internal data class ItemDto(
    val itemId: String,
    val title: String = "",
    val price: MoneyDto? = null,
    val shippingOptions: List<ShippingDto> = emptyList(),
    val condition: String? = null,
    val conditionId: String? = null,
    val seller: SellerDto? = null,
    val itemLocation: LocationDto? = null,
    val image: ImageDto? = null,
    val itemWebUrl: String? = null,
    val buyingOptions: List<String> = emptyList(),
    val categories: List<CategoryDto> = emptyList(),
    val itemGroupType: String? = null,
    // Solo en subastas.
    val currentBidPrice: MoneyDto? = null,
    val bidCount: Int? = null,
    val itemEndDate: String? = null,
    // Solo en getItem.
    val localizedAspects: List<AspectDto> = emptyList(),
    val shortDescription: String? = null,
    val conditionDescription: String? = null,
    val additionalImages: List<ImageDto> = emptyList(),
    val returnTerms: ReturnTermsDto? = null,
    val topRatedBuyingExperience: Boolean? = null,
)

@Serializable internal data class MoneyDto(val value: String, val currency: String)
@Serializable internal data class ShippingDto(
    val shippingCostType: String? = null,
    val shippingCost: MoneyDto? = null,
    // Solo en getItem.
    val minEstimatedDeliveryDate: String? = null,
    val maxEstimatedDeliveryDate: String? = null,
    val importCharges: MoneyDto? = null,
)
@Serializable internal data class ReturnTermsDto(
    val returnsAccepted: Boolean? = null,
    val returnPeriod: TimeDurationDto? = null,
    val returnShippingCostPayer: String? = null,
)
@Serializable internal data class TimeDurationDto(val value: Int? = null, val unit: String? = null)
@Serializable internal data class SellerDto(val feedbackPercentage: String? = null, val feedbackScore: Int? = null)
@Serializable internal data class LocationDto(val country: String? = null)
@Serializable internal data class ImageDto(val imageUrl: String? = null)
@Serializable internal data class CategoryDto(val categoryId: String? = null, val categoryName: String? = null)
@Serializable internal data class AspectDto(val name: String, val value: String)

internal fun MoneyDto.toMoney(): Money? = value.toBigDecimalOrNull()?.let { Money(it, currency) }

// Un anuncio sin precio o sin URL no sirve para comparar ni para abrir: fuera.
internal fun ItemDto.toListing(): Listing? {
    val bid = currentBidPrice?.toMoney()
    // Una subasta sin "cómpralo ya" puede venir sin price: vale la puja actual.
    val price = price?.toMoney() ?: bid ?: return null
    val url = itemWebUrl ?: return null
    // Varias opciones de envío: la más barata con costo conocido.
    val cheapest = shippingOptions
        .mapNotNull { o -> o.shippingCost?.toMoney()?.let { it to o } }
        .filter { it.first.currency == price.currency }
        .minByOrNull { it.first.amount }
    val aspects = localizedAspects.associate { it.name to it.value }
    return Listing(
        itemId = itemId,
        title = title,
        price = price,
        shipping = cheapest?.first,
        calculatedShipping = cheapest?.second?.shippingCostType == "CALCULATED",
        condition = condition,
        conditionId = conditionId?.toIntOrNull(),
        seller = SellerRating(seller?.feedbackPercentage?.toDoubleOrNull(), seller?.feedbackScore),
        locationCountry = itemLocation?.country,
        imageUrl = image?.imageUrl,
        url = url,
        buyingOptions = buyingOptions.map {
            runCatching { BuyingOption.valueOf(it) }.getOrDefault(BuyingOption.OTHER)
        }.toSet(),
        categories = categories.mapNotNull { it.categoryName },
        categoryIds = categories.mapNotNull { it.categoryId },
        specs = SpecParser.parse(title, aspects),
        hasVariations = itemGroupType != null,
        auction = bid?.let { Auction(it, bidCount ?: 0, itemEndDate?.let(::epochMs)) },
    )
}

internal fun SearchResponse.toPage(): SearchPage =
    SearchPage(total, offset, itemSummaries.mapNotNull { it.toListing() })

// Detalle de getItem: el anuncio normalizado más lo que solo trae el detalle.
data class ItemDetail(
    val listing: Listing,
    val aspects: Map<String, String>,
    val description: String?,
    val conditionNote: String?,
    // Todas las fotos, la principal primero.
    val images: List<String> = listOfNotNull(listing.imageUrl),
    val returns: Returns? = null,
    // Entrega estimada de la opción de envío más barata (ms).
    val deliveryFrom: Long? = null,
    val deliveryTo: Long? = null,
    val importCharges: Money? = null,
    val topRated: Boolean = false,
)

// `days` null = eBay no dijo el plazo. `buyerPays` null = no se sabe.
data class Returns(val accepted: Boolean, val days: Int?, val buyerPays: Boolean?)

internal fun ItemDto.toDetail(): ItemDetail? = toListing()?.let {
    val cheapest = shippingOptions.filter { o -> o.shippingCost?.toMoney() != null }.minByOrNull { o -> o.shippingCost!!.toMoney()!!.amount }
    ItemDetail(
        listing = it,
        aspects = localizedAspects.associate { a -> a.name to a.value },
        description = shortDescription,
        conditionNote = conditionDescription,
        images = (listOfNotNull(image?.imageUrl) + additionalImages.mapNotNull { i -> i.imageUrl }).distinct(),
        returns = returnTerms?.returnsAccepted?.let { ok ->
            Returns(
                accepted = ok,
                days = returnTerms.returnPeriod?.takeIf { p -> p.unit == "DAY" }?.value,
                buyerPays = returnTerms.returnShippingCostPayer?.let { p -> p == "BUYER" },
            )
        },
        deliveryFrom = cheapest?.minEstimatedDeliveryDate?.let(::epochMs),
        deliveryTo = cheapest?.maxEstimatedDeliveryDate?.let(::epochMs),
        importCharges = cheapest?.importCharges?.toMoney()?.takeIf { m -> m.amount.signum() > 0 },
        topRated = topRatedBuyingExperience == true,
    )
}

private fun epochMs(iso: String): Long? = runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
