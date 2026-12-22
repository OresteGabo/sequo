package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.data.productSubcategoryKey
import dev.orestegabo.sequo.data.productSubcategoriesFor
import dev.orestegabo.sequo.model.CatalogSubcategory
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoProductListing

internal data class CategoryBrowseFilters(
    val productType: String? = null,
    val shopId: String? = null,
    val area: String? = null,
    val size: String? = null,
    val color: String? = null,
    val minPriceCfa: Int? = null,
    val maxPriceCfa: Int? = null,
    val onlyDiscounted: Boolean = false,
    val onlyNegotiable: Boolean = false,
    val onlyOpenShops: Boolean = false,
) {
    val activeCount: Int
        get() = listOf(productType, shopId, area, size, color).count { !it.isNullOrBlank() } +
            listOf(minPriceCfa, maxPriceCfa).count { it != null } +
            listOf(onlyDiscounted, onlyNegotiable, onlyOpenShops).count { it }
}

internal enum class CategoryBrowseSort { Featured, PriceLowToHigh, PriceHighToLow, Name, Nearest, TopRated }

internal data class CategoryBrowseShop(val id: String, val name: String)

internal data class CategoryBrowseChoices(
    val productTypes: List<String>,
    val shops: List<CategoryBrowseShop>,
    val areas: List<String>,
    val sizes: List<String>,
    val colors: List<String>,
    val canFilterOpenShops: Boolean,
    val productTypeLabels: Map<String, CatalogSubcategory> = emptyMap(),
)

internal fun CatalogSnapshot.categoryListings(categoryKey: String): List<SequoProductListing> =
    shopsForCategory(categoryKey).flatMap { shop ->
        shop.products.filter { it.id.isNotBlank() }.map { SequoProductListing(shop, it) }
    }.distinctBy { it.product.id }

internal fun categoryBrowseChoices(listings: List<SequoProductListing>): CategoryBrowseChoices {
    val shops = listings.mapNotNull { listing ->
        listing.product.merchantId.filterValue()?.let { CategoryBrowseShop(it, listing.shop.name) }
    }.distinctBy { it.id }
        .sortedWith(compareBy<CategoryBrowseShop> { it.name.lowercase() }.thenBy { it.id })
    val subcategories = productSubcategoriesFor(listings.map { it.product })
    return CategoryBrowseChoices(
        productTypes = subcategories.map { it.key },
        shops = shops,
        areas = listings.asSequence().mapNotNull { it.shop.area }.browseLabels(),
        sizes = listings.asSequence().flatMap { it.product.activeOptionNames("SIZE") }.browseLabels(),
        colors = listings.asSequence().flatMap { it.product.activeOptionNames("COLOR") }.browseLabels(),
        canFilterOpenShops = listings.any { it.isOpenShop() },
        productTypeLabels = subcategories.associateBy { it.key },
    )
}

internal fun filterCategoryListings(
    listings: List<SequoProductListing>,
    filters: CategoryBrowseFilters,
    sort: CategoryBrowseSort,
): List<SequoProductListing> {
    val type = filters.productType.filterValue()
    val shopId = filters.shopId.filterValue()
    val area = filters.area.filterValue()
    val size = filters.size.filterValue()
    val color = filters.color.filterValue()
    val hasPriceBounds = filters.minPriceCfa != null || filters.maxPriceCfa != null
    val priceRange = (filters.minPriceCfa ?: Int.MIN_VALUE)..(filters.maxPriceCfa ?: Int.MAX_VALUE)
    val filtered = listings.filter { listing ->
        val product = listing.product
        (type == null || productSubcategoryKey(product).equals(type, ignoreCase = true)) &&
            (shopId == null || product.merchantId == shopId) &&
            (area == null || listing.shop.area?.trim().equals(area, ignoreCase = true)) &&
            (size == null || product.activeOptionNames("SIZE").any { it.trim().equals(size, ignoreCase = true) }) &&
            (color == null || product.activeOptionNames("COLOR").any { it.trim().equals(color, ignoreCase = true) }) &&
            (!hasPriceBounds || product.hasKnownPrice && product.priceCfa in priceRange) &&
            (!filters.onlyDiscounted || product.hasKnownPrice && product.hasDiscount) &&
            (!filters.onlyNegotiable || product.isNegotiable) &&
            (!filters.onlyOpenShops || listing.isOpenShop())
    }

    return when (sort) {
        CategoryBrowseSort.Featured -> filtered.sortedWith(
            compareByDescending<SequoProductListing> { it.product.hasKnownPrice && it.product.hasDiscount }
                .thenByDescending { it.product.isNegotiable }
                .thenBy { it.searchDistance() ?: Double.POSITIVE_INFINITY },
        )
        CategoryBrowseSort.PriceLowToHigh -> filtered.refineSearchResults("", SearchOfferFilter.All, SearchResultSort.PriceAscending)
        CategoryBrowseSort.PriceHighToLow -> filtered.refineSearchResults("", SearchOfferFilter.All, SearchResultSort.PriceDescending)
        CategoryBrowseSort.Name -> filtered.sortedBy { it.product.name.searchText() }
        CategoryBrowseSort.Nearest -> filtered.refineSearchResults("", SearchOfferFilter.All, SearchResultSort.Nearest)
        CategoryBrowseSort.TopRated -> filtered.sortedByDescending {
            it.shop.rating?.trim()?.toDoubleOrNull()?.takeIf { rating -> rating.isFinite() && rating >= 0.0 }
                ?: Double.NEGATIVE_INFINITY
        }
    }
}

private fun String?.filterValue(): String? = this?.trim()?.takeIf(String::isNotEmpty)

private fun Sequence<String>.browseLabels(): List<String> =
    mapNotNull { it.filterValue() }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }.toList()

private fun SequoProduct.activeOptionNames(type: String): Sequence<String> =
    customizations.asSequence()
        .filter { it.type.equals(type, ignoreCase = true) && it.maxChoices > 0 }
        .flatMap { it.options.asSequence() }
        .filter { it.active }
        .map { it.name }

private fun SequoProductListing.isOpenShop(): Boolean =
    when (shop.openStatus?.trim()?.lowercase()) {
        "open", "open now" -> true
        else -> false
    }
