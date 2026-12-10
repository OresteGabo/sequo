package dev.orestegabo.sequo

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.ui.graphics.Color
import dev.orestegabo.sequo.core.catalog.CatalogSnapshot
import dev.orestegabo.sequo.core.catalog.SequoProductListingRecord
import dev.orestegabo.sequo.core.catalog.homeCategoryPreviews
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoShop
import dev.orestegabo.sequo.model.SequoShopType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeCategoryPreviewsTest {
    @Test
    fun previewsFollowRequestedCategoryOrderAndSkipUnavailableOffers() {
        val categories = listOf("food", "empty", "fashion", "fashion", "home", "grocery").map(::category)
        val snapshot = CatalogSnapshot(
            categories = categories,
            shops = listOf(shop.copy(products = listOf(offer("shop-only", "empty").product))),
            products = listOf(
                offer("grocery-1", "grocery"),
                offer("fashion-no-photo", "fashion", imageUrl = null),
                offer("fashion-unsupported-photo", "fashion", imageUrl = "http://example.test/not-loadable.jpg"),
                offer("fashion-no-shop", "fashion").copy(shop = null),
                offer("fashion-no-price", "fashion").let { it.copy(product = it.product.copy(hasKnownPrice = false)) },
                offer("home-1", "home"),
                offer("food-1", "food"),
                offer("other-1", "other"),
                offer("fashion-1", "fashion", imageUrl = null, gallery = listOf("https://example.test/gallery.jpg")),
                offer("fashion-2", "fashion"),
            ),
            promotions = emptyList(),
        )

        val previews = snapshot.homeCategoryPreviews(categories, excludingCategoryKey = "food", limit = 2)
        assertEquals(listOf("fashion", "home"), previews.map { it.category.key })
        assertEquals(listOf("fashion-1", "home-1"), previews.map { it.product.id })
        assertEquals(
            listOf("fashion", "home", "grocery"),
            snapshot.homeCategoryPreviews(categories, excludingCategoryKey = "food", limit = 10).map { it.category.key },
        )
        assertTrue(snapshot.homeCategoryPreviews(categories, excludingCategoryKey = "food", limit = 0).isEmpty())
    }

    private val shop = SequoShop(
        name = "Mixed shop", area = null, kind = null, distanceKm = null, eta = null, photoStatus = null,
        openStatus = null, rating = null, consolidation = null, products = emptyList(),
    )

    private fun category(key: String) = SequoShopType(key, key, "", Icons.Filled.Storefront, Color.Black)

    private fun offer(
        id: String,
        category: String,
        imageUrl: String? = "https://example.test/cover.jpg",
        gallery: List<String> = emptyList(),
    ) = SequoProductListingRecord(
        shop = shop,
        product = SequoProduct(
            id = id, name = id, detail = "", priceCfa = 500, label = "", optionHint = "",
            imageUrl = imageUrl, imageUrls = gallery,
        ),
        category = category,
        subcategory = null,
    )
}
