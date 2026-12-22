package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CatalogApiClient
import dev.orestegabo.sequo.core.catalog.ProductPurchaseProblem
import dev.orestegabo.sequo.core.catalog.marketShopDirectory
import dev.orestegabo.sequo.core.catalog.marketShopIsOpen
import dev.orestegabo.sequo.core.catalog.productPurchaseProblem
import dev.orestegabo.sequo.core.catalog.searchProducts
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.appCatalogText
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.reference.HumanReference
import dev.orestegabo.sequo.reference.PublicReferenceKind
import dev.orestegabo.sequo.ui.markets.marketKey
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import sequo.shared.generated.resources.Res
import sequo.shared.generated.resources.catalog_shop_not_accepting_orders
import sequo.shared.generated.resources.catalog_verified_photo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PublishedStorefrontClientTest {
    private val merchantId = "new-shop"
    private val productId = "first-offer"
    private val merchantReference = HumanReference.encode(PublicReferenceKind.MERCHANT, "100ABC")
    private val offerReference = HumanReference.encode(PublicReferenceKind.PRODUCT, "200DEF")
    private val headers = headersOf(HttpHeaders.ContentType, "application/json")

    private fun offer(acceptingOrders: Boolean) = """{
        "id":"$productId","merchantId":"$merchantId","name":"Chemise artisanale","priceCfa":2800,
        "category":"fashion","cameraVerified":true,"imageUrl":"/api/catalog/products/$productId/image",
        "publicReference":"$offerReference","canAcceptOrders":$acceptingOrders
    }"""

    private fun storefront(acceptingOrders: Boolean) = """{
        "id":"$merchantId","name":"Atelier Émeraude","area":"Tokoin","status":"ACTIVE","openStatus":"Open",
        "publicReference":"$merchantReference","canAcceptOrders":$acceptingOrders,"products":[${offer(acceptingOrders)}]
    }"""

    @Test
    fun newlyPublishedOfferRetainsShopIdentityCategoryAndLocalizedStatusInDiscovery() = runBlocking {
        var acceptingOrders = false
        val http = fixture(MockEngine { request ->
            assertEquals("/api/catalog/home", request.url.encodedPath)
            respond("""{
                "categories":[{"key":"fashion","title":"Fashion","supportLabel":"","accentHex":"#246350"}],
                "merchants":[${storefront(acceptingOrders)}],"products":[${offer(acceptingOrders)}]
            }""", headers = headers)
        })
        val client = CatalogApiClient(http)
        try {
            val paused = client.home()
            val shop = paused.marketShopDirectory(categoryKey = "fashion").shops.single()
            assertEquals(merchantId, shop.marketKey)
            assertEquals(merchantReference, shop.publicReference)
            assertEquals("Tokoin", shop.area)
            assertTrue(paused.marketShopDirectory(onlyOpen = true).shops.isEmpty())
            val listing = paused.searchProducts("atelier emeraude chemise").single()
            assertEquals(offerReference, listing.product.publicReference)
            assertEquals("fashion", listing.product.categoryKey)
            assertEquals(2800, listing.product.priceCfa)
            assertTrue(listing.product.isCameraVerified)
            assertFalse(listing.product.availableForPurchase)
            assertEquals(listOf(listing), paused.searchProducts(merchantReference.lowercase()))
            assertEquals(listOf(listing), paused.searchProducts(offerReference.replace("-", " ")))

            acceptingOrders = true
            val reopened = client.home()
            assertEquals(merchantId, reopened.marketShopDirectory(onlyOpen = true).shops.single().marketKey)
            assertTrue(reopened.searchProducts("chemise").single().product.availableForPurchase)
            assertEquals("Mode", appCatalogText(reopened.categories.single().title, AppLanguage.French))
            assertEquals("Fashion", appCatalogText(reopened.categories.single().title, AppLanguage.English))
            assertEquals("Photo vérifiée par Sequo", appText(Res.string.catalog_verified_photo, AppLanguage.French))
            assertEquals("This shop is not accepting orders", appText(Res.string.catalog_shop_not_accepting_orders, AppLanguage.English))
        } finally {
            http.close()
        }
    }

    @Test
    fun copiedPublicReferencesReadTheCurrentCanonicalEntityAndKeepHiddenOffersOut() = runBlocking<Unit> {
        var visible = true
        var mismatched = false
        val http = fixture(MockEngine { request ->
            assertEquals("no-cache", request.headers[HttpHeaders.CacheControl])
            val body = when (request.url.encodedPath) {
                "/api/catalog/products/$offerReference" -> {
                    if (!visible) throw SequoApiException(404, null, "Hidden fixture offer")
                    if (mismatched) offer(true).replace(offerReference, merchantReference) else offer(true)
                }
                "/api/catalog/merchants/$merchantReference", "/api/catalog/merchants/$merchantId" -> storefront(true)
                else -> error("Unexpected route ${request.url.encodedPath}")
            }
            respond(body, headers = headers)
        })
        val client = CatalogApiClient(http)
        try {
            val byOffer = client.offersByPublicReference(offerReference.lowercase()).single()
            val byShop = client.offersByPublicReference(merchantReference).single()
            assertEquals(productId, byOffer.product.id)
            assertEquals(byOffer, byShop)
            visible = false
            assertTrue(client.offersByPublicReference(offerReference).isEmpty())
            visible = true
            mismatched = true
            assertFailsWith<IllegalStateException> { client.offersByPublicReference(offerReference) }
        } finally {
            http.close()
        }
    }

    @Test
    fun actualShopHoursAreSeparateFromScheduledOrderAvailability() = runBlocking {
        var state = "OUTSIDE_HOURS"
        val http = fixture(MockEngine {
            respond(storefront(true).trimEnd().dropLast(1) + ",\"orderingStatus\":\"$state\"}", headers = headers)
        })
        val client = CatalogApiClient(http)
        try {
            val closed = requireNotNull(client.shop(merchantId))
            assertEquals("OUTSIDE_HOURS", closed.orderingStatus)
            assertFalse(closed.marketShopIsOpen())
            assertEquals(true, closed.canAcceptOrders)
            state = "OPEN"
            assertTrue(requireNotNull(client.shop(merchantId)).marketShopIsOpen())
        } finally {
            http.close()
        }
    }

    @Test
    fun aStorePauseBetweenReadingAndAddingHasItsOwnRecoverableError() {
        assertEquals(ProductPurchaseProblem.OrdersPaused,
            SequoApiException(400, """{"code":"merchant_not_accepting_orders"}""", "Closed fixture shop").productPurchaseProblem())
    }

    private fun fixture(engine: MockEngine): HttpClient = HttpClient(engine) {
        install(ContentNegotiation) { json(defaultNetworkJson) }
    }
}
