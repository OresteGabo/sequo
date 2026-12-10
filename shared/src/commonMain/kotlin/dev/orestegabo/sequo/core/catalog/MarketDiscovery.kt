package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.model.SequoShop
import kotlinx.serialization.Serializable

@Serializable
internal data class WeeklyMarketRanking(
    val windowStart: String,
    val windowEndExclusive: String,
    val merchants: List<WeeklyRankedMerchant>,
    val products: List<WeeklyRankedProduct>,
)

@Serializable
internal data class WeeklyRankedMerchant(val merchantId: String, val unitsSold: Long, val completedOrders: Long)

@Serializable
internal data class WeeklyRankedProduct(val productId: String, val unitsSold: Long, val completedOrders: Long)

internal data class RankedMarketShop(val shop: SequoShop, val unitsSold: Long, val completedOrders: Long)

internal data class RankedMarketProduct(val listing: SequoProductListing, val unitsSold: Long, val completedOrders: Long)

internal data class MarketDiscovery(
    val topRatedShops: List<SequoShop>,
    val weeklyShops: List<RankedMarketShop>,
    val weeklyProducts: List<RankedMarketProduct>,
    val featuredShops: List<SequoShop>,
    val discoverableProducts: List<SequoProductListing>,
)

internal fun CatalogSnapshot.marketDiscovery(ranking: WeeklyMarketRanking? = null): MarketDiscovery {
    val availableShops = shops.filter { it.products.isNotEmpty() }
    val shopsById = availableShops.mapNotNull { shop -> shop.id?.let { it to shop } }.toMap()
    val offers = products.mapNotNull { record ->
        val shop = record.shop ?: return@mapNotNull null
        if (record.product.id.isBlank()) return@mapNotNull null
        MarketOffer(record.category, SequoProductListing(shop, record.product))
    }.distinctBy { it.listing.product.id }
    val listingsById = offers.associate { it.listing.product.id to it.listing }
    val weeklyShops = ranking?.merchants.orEmpty().mapNotNull { entry ->
        if (entry.unitsSold <= 0 || entry.completedOrders <= 0) return@mapNotNull null
        shopsById[entry.merchantId]?.let { RankedMarketShop(it, entry.unitsSold, entry.completedOrders) }
    }.distinctBy { it.shop.id }
    val weeklyProducts = ranking?.products.orEmpty().mapNotNull { entry ->
        if (entry.unitsSold <= 0 || entry.completedOrders <= 0) return@mapNotNull null
        listingsById[entry.productId]?.let { RankedMarketProduct(it, entry.unitsSold, entry.completedOrders) }
    }.distinctBy { it.listing.product.id }

    val topRatedShops = availableShops.mapNotNull { shop -> shop.reportedRating()?.let { shop to it } }
        .sortedWith(compareByDescending<Pair<SequoShop, Double>> { it.second }
            .thenBy { it.first.name.lowercase() }
            .thenBy { it.first.id.orEmpty() })
        .map { it.first }
    val featuredWeeklyShops = weeklyShops.sortedWith(compareByDescending<RankedMarketShop> { it.completedOrders }
        .thenByDescending { it.unitsSold }
        .thenByDescending { it.shop.reportedRating() })
        .map { it.shop }

    return MarketDiscovery(
        topRatedShops = topRatedShops,
        weeklyShops = weeklyShops,
        weeklyProducts = weeklyProducts,
        featuredShops = (featuredWeeklyShops + topRatedShops + availableShops)
            .distinctBy { it.id ?: it.name }
            .take(3),
        discoverableProducts = if (weeklyProducts.isEmpty()) offers.discoverableListings() else emptyList(),
    )
}

private fun SequoShop.reportedRating(): Double? = rating?.trim()?.replace(',', '.')?.toDoubleOrNull()
    ?.takeIf { it in 0.0..5.0 }

private data class MarketOffer(val category: String?, val listing: SequoProductListing) {
    val merchantKey = listing.shop.id ?: listing.product.merchantId ?: listing.shop.name
}

private fun List<MarketOffer>.discoverableListings(): List<SequoProductListing> {
    val remaining = filter { offer ->
        val product = offer.listing.product
        product.hasKnownPrice && catalogPhotoRequestUrl(product.id, product.imageUrl) != null
    }.sortedWith(compareByDescending<MarketOffer> { it.listing.product.hasDiscount }
        .thenByDescending { it.listing.product.isCameraVerified }
        .thenByDescending { it.listing.product.isNegotiable })
        .toMutableList()
    val categories = mutableSetOf<String?>()
    val shops = mutableSetOf<String>()
    return buildList {
        repeat(minOf(6, remaining.size)) {
            val diverse = remaining.indexOfFirst { it.category !in categories && it.merchantKey !in shops }
            val newToList = remaining.indexOfFirst { it.category !in categories || it.merchantKey !in shops }
            val offer = remaining.removeAt(if (diverse >= 0) diverse else newToList.coerceAtLeast(0))
            add(offer.listing)
            categories.add(offer.category)
            shops.add(offer.merchantKey)
        }
    }
}
