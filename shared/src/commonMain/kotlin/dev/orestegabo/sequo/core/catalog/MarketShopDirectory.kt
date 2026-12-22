package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.model.SequoShop
import dev.orestegabo.sequo.model.SequoShopType

internal enum class MarketShopDirectorySort { Name, TopRated, Nearest }

internal data class MarketShopDirectoryResult(
    val shops: List<SequoShop>,
    val categories: List<SequoShopType>,
)

internal fun CatalogSnapshot.marketShopDirectory(
    area: String? = null,
    categoryKey: String? = null,
    onlyOpen: Boolean = false,
    sort: MarketShopDirectorySort = MarketShopDirectorySort.Name,
): MarketShopDirectoryResult {
    val availableShops = shops.filter { it.products.isNotEmpty() }
    val productCategories = products.associate { it.product.id to it.category }
    val availableCategories = availableShops.asSequence()
        .flatMap { it.products.asSequence() }
        .mapNotNull { productCategories[it.id] }
        .toSet()
    val selectedArea = area?.trim()?.takeIf(String::isNotEmpty)
    val selectedCategory = categoryKey?.takeIf(String::isNotBlank)
    val byName = compareBy<SequoShop> { it.name.searchText().trim() }.thenBy { it.id.orEmpty() }
    val order = when (sort) {
        MarketShopDirectorySort.Name -> byName
        MarketShopDirectorySort.TopRated -> compareByDescending<SequoShop> {
            it.rating?.trim()?.replace(',', '.')?.toDoubleOrNull()?.takeIf { rating -> rating in 0.0..5.0 }
                ?: Double.NEGATIVE_INFINITY
        }.then(byName)
        MarketShopDirectorySort.Nearest -> compareBy<SequoShop> {
            it.distanceKm?.takeIf { distance -> distance.isFinite() && distance >= 0.0 }
                ?: Double.POSITIVE_INFINITY
        }.then(byName)
    }

    return MarketShopDirectoryResult(
        shops = availableShops.filter { shop ->
            (selectedArea == null || shop.area?.trim().equals(selectedArea, ignoreCase = true)) &&
                (selectedCategory == null || shop.products.any { productCategories[it.id] == selectedCategory }) &&
                (!onlyOpen || shop.marketShopIsOpen())
        }.sortedWith(order),
        categories = categories.filter { it.key in availableCategories },
    )
}

internal fun SequoShop.marketShopIsOpen(): Boolean {
    orderingStatus?.let { return it == "OPEN" }
    if (scheduledDeliveryOnly) return false
    canAcceptOrders?.let { return it }
    val status = openStatus?.searchText()?.trim()?.replace(Whitespace, " ") ?: return false
    return status in OpenStatuses || status.startsWith("open until ") ||
        status.startsWith("ouvert jusqu ") || status.startsWith("ouverte jusqu ")
}

private val Whitespace = Regex("\\s+")
private val OpenStatuses = setOf("open", "open now", "ouvert", "ouverte", "ouvert maintenant", "ouverte maintenant",
    "closing soon", "ferme bientot")
