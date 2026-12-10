package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CatalogApiClient
import dev.orestegabo.sequo.core.catalog.CatalogSnapshot
import dev.orestegabo.sequo.core.catalog.SequoProductListingRecord
import dev.orestegabo.sequo.core.catalog.WeeklyMarketRanking
import dev.orestegabo.sequo.core.catalog.WeeklyRankedMerchant
import dev.orestegabo.sequo.core.catalog.WeeklyRankedProduct
import dev.orestegabo.sequo.core.catalog.marketDiscovery
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoShop
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MarketDiscoveryTest {
    @Test
    fun weeklyMetricsJoinExactIdsAndKeepServerOrder() {
        val firstShop = shop("shop-a", "4,8", product("offer-a", "shop-a"))
        val secondShop = shop("shop-b", "4.2", product("offer-b", "shop-b"))
        val highVolume = shop("shop-c", null, product("offer-c", "shop-c"))
        val published = snapshot(listOf(firstShop, secondShop, highVolume))
        val metrics = ranking(
            merchants = listOf(
                WeeklyRankedMerchant("removed-shop", 40, 20),
                WeeklyRankedMerchant("shop-c", 6, 5),
                WeeklyRankedMerchant("shop-b", 8, 4),
                WeeklyRankedMerchant("shop-a", 8, 4),
                WeeklyRankedMerchant("shop-b", 8, 4),
            ),
            products = listOf(
                WeeklyRankedProduct("removed-offer", 10, 5),
                WeeklyRankedProduct("offer-b", 3, 2),
                WeeklyRankedProduct("offer-a", 2, 1),
                WeeklyRankedProduct("offer-c", 0, 0),
            ),
        )

        val discovery = published.marketDiscovery(metrics)

        assertEquals(listOf("shop-c", "shop-b", "shop-a"), discovery.weeklyShops.map { it.shop.id })
        assertEquals(listOf("offer-b", "offer-a"), discovery.weeklyProducts.map { it.listing.product.id })
        assertEquals(listOf("shop-b", "shop-a"), discovery.weeklyProducts.map { it.listing.shop.id })
        assertEquals(listOf(3L, 2L), discovery.weeklyProducts.map { it.unitsSold })
        assertEquals(listOf("shop-c", "shop-a", "shop-b"), discovery.featuredShops.map { it.id })
        assertTrue(discovery.discoverableProducts.isEmpty())
    }

    @Test
    fun removedMetricsFallBackToReportedRatingsAndVariedPublishedCovers() {
        val first = shop(
            "shop-a", "4.4",
            product("discount", "shop-a", originalPrice = 800),
            product("repeat", "shop-a", originalPrice = 700),
            product("no-cover", "shop-a", imageUrl = null, originalPrice = 700),
        )
        val second = shop("shop-b", "4.9", product("another-category", "shop-b"))
        val unrated = shop("shop-c", "6.0", product("unknown-price", "shop-c", knownPrice = false))
        val catalogue = snapshot(listOf(first, second, unrated), mapOf("another-category" to "electronics"))
        val stale = ranking(
            merchants = listOf(WeeklyRankedMerchant("removed-shop", 50, 20)),
            products = listOf(WeeklyRankedProduct("removed-offer", 50, 20)),
        )

        val discovery = catalogue.marketDiscovery(stale)

        assertTrue(discovery.weeklyShops.isEmpty())
        assertTrue(discovery.weeklyProducts.isEmpty())
        assertEquals(listOf("shop-b", "shop-a"), discovery.topRatedShops.map { it.id })
        assertEquals(listOf("shop-b", "shop-a", "shop-c"), discovery.featuredShops.map { it.id })
        assertEquals(listOf("discount", "another-category", "repeat"), discovery.discoverableProducts.map { it.product.id })
        assertEquals(discovery, catalogue.marketDiscovery())
    }

    @Test
    fun weeklyRequestDecodesWireMetricsAndHomeRetainsMerchantIdentity() = runBlocking {
        val requests = mutableListOf<String>()
        val http = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            requests.add(path)
            val response = when (path) {
                "/api/catalog/home" -> """{"merchants":[{"id":"merchant-a","name":"Shared name","status":"ACTIVE"}]}"""
                "/api/catalog/weekly-ranking" -> """{
                  "windowStart":"2026-12-01T10:00:00Z","windowEndExclusive":"2026-12-08T10:00:00Z",
                  "merchants":[{"merchantId":"merchant-a","unitsSold":3000000000,"completedOrders":2}],"products":[]
                }"""
                else -> error("Unexpected route $path")
            }
            respond(response, HttpStatusCode.OK, headersOf("Content-Type", "application/json"))
        }) { install(ContentNegotiation) { json() } }
        try {
            val client = CatalogApiClient(http)
            assertEquals("merchant-a", client.home().shops.single().id)
            assertEquals(listOf("/api/catalog/home"), requests)
            val ranking = client.weeklyRanking()
            assertEquals("2026-12-08T10:00:00Z", ranking.windowEndExclusive)
            assertEquals(WeeklyRankedMerchant("merchant-a", 3_000_000_000L, 2L), ranking.merchants.single())
            assertTrue(ranking.products.isEmpty())
        } finally {
            http.close()
        }
    }

    private fun ranking(merchants: List<WeeklyRankedMerchant>, products: List<WeeklyRankedProduct>) =
        WeeklyMarketRanking("2026-12-01T10:00:00Z", "2026-12-08T10:00:00Z", merchants, products)

    private fun snapshot(shops: List<SequoShop>, categories: Map<String, String> = emptyMap()) = CatalogSnapshot(
        categories = emptyList(),
        shops = shops,
        products = shops.flatMap { shop -> shop.products.map { SequoProductListingRecord(shop, it, categories[it.id] ?: "food", null) } },
        promotions = emptyList(),
    )

    private fun shop(id: String, rating: String?, vararg products: SequoProduct) = SequoShop(
        name = "Shared shop name", area = null, kind = null, distanceKm = null, eta = null, photoStatus = null,
        openStatus = null, rating = rating, consolidation = null, products = products.toList(), id = id,
    )

    private fun product(
        id: String,
        merchantId: String,
        originalPrice: Int? = null,
        imageUrl: String? = "https://fixtures.invalid/$id.jpg",
        knownPrice: Boolean = true,
    ) = SequoProduct(
        id = id, merchantId = merchantId, name = "Shared product name", detail = "", priceCfa = 500,
        label = "", optionHint = "", originalPriceCfa = originalPrice, imageUrl = imageUrl, hasKnownPrice = knownPrice,
    )
}
