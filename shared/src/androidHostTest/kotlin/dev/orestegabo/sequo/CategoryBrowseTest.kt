package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CatalogSnapshot
import dev.orestegabo.sequo.core.catalog.CategoryBrowseFilters
import dev.orestegabo.sequo.core.catalog.CategoryBrowseShop
import dev.orestegabo.sequo.core.catalog.CategoryBrowseSort
import dev.orestegabo.sequo.core.catalog.SequoProductListingRecord
import dev.orestegabo.sequo.core.catalog.categoryBrowseChoices
import dev.orestegabo.sequo.core.catalog.categoryListings
import dev.orestegabo.sequo.core.catalog.filterCategoryListings
import dev.orestegabo.sequo.model.ProductOption
import dev.orestegabo.sequo.model.ProductOptionGroup
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.model.SequoShop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CategoryBrowseTest {
    @Test
    fun categoryListingsUseOfferIdsInMixedShops() {
        val fashion = offer("top-a")
        val grocery = offer("basket-a")
        val sameName = offer("top-b", shopId = "other-shop")
        val mixedShop = fashion.shop.copy(products = listOf(fashion.product, grocery.product))
        val otherShop = sameName.shop.copy(products = listOf(sameName.product))
        val snapshot = CatalogSnapshot(
            categories = emptyList(),
            shops = listOf(mixedShop, otherShop),
            products = listOf(
                SequoProductListingRecord(mixedShop, fashion.product, "fashion", "Shirts"),
                SequoProductListingRecord(mixedShop, grocery.product, "grocery", "Produce"),
                SequoProductListingRecord(otherShop, sameName.product, "fashion", "Shirts"),
            ),
            promotions = emptyList(),
        )

        assertEquals(listOf("top-a", "top-b"), snapshot.categoryListings("fashion").ids())
        assertEquals(listOf("basket-a"), snapshot.categoryListings("grocery").ids())
        assertEquals(listOf("top-a", "basket-a", "top-b"), snapshot.categoryListings("").ids())
        assertTrue(snapshot.categoryListings("unknown").isEmpty())
    }

    @Test
    fun choicesComeFromActiveVariantsAndIdentifiableShops() {
        val first = offer("first", shopId = "shop-a", area = "Tokoin", open = "Open now",
            options = listOf(group("SIZE", "M" to true, "XL" to false), group("COLOR", " Bleu " to true)))
        val second = offer("second", shopId = "shop-b", area = " tokoin ", open = "Closed",
            options = listOf(group("size", "m" to true, "L" to true), group("COLOR", "bleu" to true)))
        val incomplete = offer("incomplete", shopId = null, area = " ", open = "Not open")

        val choices = categoryBrowseChoices(listOf(first, second, incomplete))
        assertEquals(listOf("Shirts"), choices.productTypes)
        assertEquals(listOf(CategoryBrowseShop("shop-a", "Same shop name"), CategoryBrowseShop("shop-b", "Same shop name")), choices.shops)
        assertEquals(listOf("Tokoin"), choices.areas)
        assertEquals(listOf("L", "M"), choices.sizes)
        assertEquals(listOf("Bleu"), choices.colors)
        assertTrue(choices.canFilterOpenShops)
        assertFalse(categoryBrowseChoices(listOf(second, incomplete)).canFilterOpenShops)
    }

    @Test
    fun filtersCombineWithInclusivePriceBoundsAndOnlyKnownOpenShops() {
        val matching = offer("matching", price = 1_000, area = "Tokoin", open = " Open ",
            options = listOf(group("SIZE", "M" to true), group("COLOR", "Bleu" to true)), discount = true, negotiable = true)
        val closed = matching.copy(shop = matching.shop.copy(openStatus = "Closed"), product = matching.product.copy(id = "closed"))
        val unknownHours = matching.copy(shop = matching.shop.copy(openStatus = null), product = matching.product.copy(id = "unknown-hours"))
        val unknownPrice = matching.copy(product = matching.product.copy(id = "unknown-price", hasKnownPrice = false))
        val wrongShop = matching.copy(product = matching.product.copy(id = "wrong-shop", merchantId = "other-shop"))
        val disabledSize = matching.copy(product = matching.product.copy(id = "inactive-size",
            customizations = listOf(group("SIZE", "M" to false), group("COLOR", "Bleu" to true))))
        val filters = CategoryBrowseFilters(
            productType = "shirts", shopId = "shop-a", area = "tokoin", size = "m", color = "bleu",
            minPriceCfa = 1_000, maxPriceCfa = 1_000, onlyDiscounted = true, onlyNegotiable = true, onlyOpenShops = true,
        )
        val listings = listOf(closed, unknownHours, unknownPrice, wrongShop, disabledSize, matching)

        assertEquals(10, filters.activeCount)
        assertEquals(0, CategoryBrowseFilters(area = " ").activeCount)
        assertEquals(listOf("matching"), filterCategoryListings(listings, filters, CategoryBrowseSort.Featured).ids())
    }

    @Test
    fun sortingKeepsUnknownValuesLastAndZeroPriceVisible() {
        val listings = listOf(
            offer("unknown", knownPrice = false, rating = "NaN", distance = -1.0, name = "Zèbre"),
            offer("high", price = 2_000, rating = "4.5", distance = 1.0, name = "Autre"),
            offer("free", price = 0, rating = "4.8", distance = 0.0, name = "Écharpe"),
        )
        val all = CategoryBrowseFilters()

        assertEquals(listOf("free", "high", "unknown"), filterCategoryListings(listings, all, CategoryBrowseSort.PriceLowToHigh).ids())
        assertEquals(listOf("high", "free", "unknown"), filterCategoryListings(listings, all, CategoryBrowseSort.PriceHighToLow).ids())
        assertEquals(listOf("high", "free", "unknown"), filterCategoryListings(listings, all, CategoryBrowseSort.Name).ids())
        assertEquals(listOf("free", "high", "unknown"), filterCategoryListings(listings, all, CategoryBrowseSort.Nearest).ids())
        assertEquals(listOf("free", "high", "unknown"), filterCategoryListings(listings, all, CategoryBrowseSort.TopRated).ids())
        assertEquals(listOf("free"), filterCategoryListings(listings, all.copy(maxPriceCfa = 0), CategoryBrowseSort.Featured).ids())
    }

    private fun offer(
        id: String,
        shopId: String? = "shop-a",
        area: String? = null,
        open: String? = null,
        price: Int = 500,
        knownPrice: Boolean = true,
        rating: String? = null,
        distance: Double? = null,
        name: String = "Same offer name",
        discount: Boolean = false,
        negotiable: Boolean = false,
        options: List<ProductOptionGroup> = emptyList(),
    ) = SequoProductListing(
        shop = SequoShop("Same shop name", area, null, distance, null, null, open, rating, null, emptyList()),
        product = SequoProduct(
            id = id, merchantId = shopId, name = name, detail = "", priceCfa = price, label = "",
            optionHint = "", subcategory = "Shirts", originalPriceCfa = if (discount) price + 100 else null,
            isNegotiable = negotiable, customizations = options, hasKnownPrice = knownPrice,
        ),
    )

    private fun group(type: String, vararg names: Pair<String, Boolean>) = ProductOptionGroup(
        type, type, 0, 1, names.mapIndexed { index, (name, active) -> ProductOption("$type-$index", name, 0, active) }, type,
    )

    private fun List<SequoProductListing>.ids() = map { it.product.id }
}
