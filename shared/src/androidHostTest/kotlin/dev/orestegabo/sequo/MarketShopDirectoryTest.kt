package dev.orestegabo.sequo

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.ui.graphics.Color
import dev.orestegabo.sequo.core.catalog.CatalogSnapshot
import dev.orestegabo.sequo.core.catalog.MarketShopDirectorySort
import dev.orestegabo.sequo.core.catalog.SequoProductListingRecord
import dev.orestegabo.sequo.core.catalog.marketShopDirectory
import dev.orestegabo.sequo.core.catalog.marketShopIsOpen
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoShop
import dev.orestegabo.sequo.model.SequoShopType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MarketShopDirectoryTest {
    @Test
    fun directoryShowsEveryRetailShopEvenWithoutRatingOrCategory() {
        val shops = listOf(shop("a", "Zèbre"), shop("b", "Élan"), shop("c", "Alpha"), shop("d", "Bravo"))
        val catalogue = snapshot(shops + shop("empty", "Empty shop", products = emptyList()))

        val result = catalogue.marketShopDirectory()

        assertEquals(listOf("c", "d", "b", "a"), result.shops.map { it.id })
        assertTrue(result.categories.isEmpty())
    }

    @Test
    fun areaCategoryAndOpeningStatusCombineWithoutPruningTheShopCatalogue() {
        val mixedShop = shop("mixed", "Boutique mixte", area = " Tokoin ", status = " OUVERT jusqu’à 22:30 ",
            products = listOf(product("meal"), product("shoe")))
        val closed = shop("closed", "Boutique fermée", area = "Tokoin", status = "Opens at 18:00")
        val otherArea = shop("other", "Autre quartier", area = "Agoè", status = "Open until 22:30")
        val snapshot = snapshot(listOf(mixedShop, closed, otherArea), mapOf(
            "meal" to "food", "shoe" to "footwear", "closed-offer" to "footwear", "other-offer" to "footwear",
        ))

        val result = snapshot.marketShopDirectory(area = "toKOIN", categoryKey = "footwear", onlyOpen = true)

        assertEquals(listOf(mixedShop), result.shops)
        assertEquals(listOf("food", "footwear"), result.categories.map { it.key })
        assertTrue(mixedShop.marketShopIsOpen())
        assertTrue(otherArea.marketShopIsOpen())
        assertTrue(otherArea.copy(openStatus = "Closing soon").marketShopIsOpen())
        assertFalse(closed.marketShopIsOpen())
        assertFalse(closed.copy(openStatus = "Ships today").marketShopIsOpen())
        assertFalse(closed.copy(openStatus = null).marketShopIsOpen())
        assertTrue(snapshot.marketShopDirectory(categoryKey = "empty").shops.isEmpty())
    }

    @Test
    fun ratingAndDistanceSortKnownValuesBeforeMissingData() {
        val catalogue = snapshot(listOf(
            shop("a", "Alpha", rating = "NaN", distance = -1.0),
            shop("b", "Bravo", rating = "4,8", distance = 6.0),
            shop("c", "Charlie", rating = "5.1"),
            shop("d", "Delta", rating = "4.9", distance = 0.0),
        ))

        assertEquals(listOf("d", "b", "a", "c"), catalogue.marketShopDirectory(sort = MarketShopDirectorySort.TopRated).shops.map { it.id })
        assertEquals(listOf("d", "b", "a", "c"), catalogue.marketShopDirectory(sort = MarketShopDirectorySort.Nearest).shops.map { it.id })
    }

    private fun snapshot(shops: List<SequoShop>, categoriesByProductId: Map<String, String> = emptyMap()) = CatalogSnapshot(
        categories = listOf("food", "footwear", "empty").map { key ->
            SequoShopType(key, key, key, Icons.Filled.Storefront, Color.Black)
        },
        shops = shops,
        products = shops.flatMap { shop -> shop.products.map { SequoProductListingRecord(shop, it, categoriesByProductId[it.id], null) } },
        promotions = emptyList(),
    )

    private fun shop(
        id: String,
        name: String,
        area: String? = null,
        status: String? = null,
        rating: String? = null,
        distance: Double? = null,
        products: List<SequoProduct> = listOf(product("$id-offer")),
    ) = SequoShop(
        name = name, area = area, kind = null, distanceKm = distance, eta = null, photoStatus = null,
        openStatus = status, rating = rating, consolidation = null, products = products, id = id,
    )

    private fun product(id: String) = SequoProduct(id = id, name = id, detail = "", priceCfa = 500, label = "", optionHint = "")
}
