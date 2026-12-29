package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CatalogApiClient
import dev.orestegabo.sequo.core.catalog.catalogPhotoRequestUrl
import dev.orestegabo.sequo.core.catalog.catalogPhotoSources
import dev.orestegabo.sequo.core.catalog.searchProducts
import dev.orestegabo.sequo.core.catalog.sharedProductGroups
import dev.orestegabo.sequo.core.network.NetworkConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExactPackComparisonClientTest {
    private val itemId = "12345678-1234-1234-1234-123456789abc"
    private val nearId = "12345678-1234-1234-1234-123456789def"
    private val imageId = "12345678-1234-1234-1234-000000000001"
    private val photo = "/api/catalog/packaged-items/$itemId/images/$imageId"
    private val item = """{
      "id":"$itemId","name":"Spring water","nameFr":"Eau de source","brand":"Tambo","variant":"Still",
      "packType":"BOTTLE","netQuantity":500,"netUnit":"ML","packCount":1,"packSummary":"500 mL",
      "imageUrl":"$photo","imageUrls":["$photo"],"familyId":"ref-water","category":"grocery"
    }"""
    private val first = """{"productId":"offer-a","merchantId":"shop-a","merchantName":"A","area":"Bè",
      "priceCfa":300,"outOfStock":false,"canAcceptOrders":true,"orderingMode":"SCHEDULED_ONLY"}"""
    private val second = """{"productId":"offer-b","merchantId":"shop-b","merchantName":"B","priceCfa":350,
      "outOfStock":true,"estimatedRestockDate":"2027-01-23","canAcceptOrders":false}"""

    @Test
    fun pagesAndRefreshKeepServerPricesBoundToTheirOwnSellerOffer() = runBlocking {
        var firstOffer = first
        val requests = mutableListOf<Int>()
        val http = HttpClient(MockEngine { request ->
            assertEquals("/api/catalog/packaged-items/$itemId/offers", request.url.encodedPath)
            assertEquals("20", request.url.parameters["limit"])
            assertEquals("no-cache", request.headers[HttpHeaders.CacheControl])
            val page = requireNotNull(request.url.parameters["page"]).toInt()
            requests += page
            val offer = if (page == 0) firstOffer else second
            respond("""{"item":$item,"offers":[$offer],"page":$page,"limit":20,"hasMore":${page == 0}}""",
                HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } }
        try {
            val client = CatalogApiClient(http)
            val firstPage = client.exactPackOffers(itemId, 0)
            val a = firstPage.items.single()
            assertEquals("Eau de source", firstPage.item.nameFr)
            assertEquals(500.0, firstPage.item.netQuantity)
            assertEquals("offer-a", a.product.id)
            assertEquals("shop-a", a.product.merchantId)
            assertEquals("Bè", a.shop.area)
            assertEquals("SCHEDULED_ONLY", a.product.orderingMode)
            assertEquals(300, a.product.priceCfa)
            assertEquals(listOf("/api/catalog/products/offer-a/gallery/$imageId/image"), a.product.catalogPhotoSources())
            assertTrue(firstPage.hasMore)

            val secondPage = client.exactPackOffers(itemId, 1)
            val b = secondPage.items.single()
            assertEquals("offer-b", b.product.id)
            assertEquals(350, b.product.priceCfa)
            assertTrue(b.product.outOfStock)
            assertFalse(b.product.availableForPurchase)
            assertEquals("2027-01-23", b.product.estimatedRestockDate)
            assertFalse(secondPage.hasMore)

            firstOffer = firstOffer.replace("300", "275")
            assertEquals(275, client.exactPackOffers(itemId, 0).items.single().product.priceCfa)
            assertEquals(listOf(0, 1, 0), requests)
        } finally {
            http.close()
        }
    }

    @Test
    fun broadSearchStillGroupsFamiliesWhileComparisonKeepsAnExactPackWithNoOffers() = runBlocking {
        fun listing(offer: String, shop: String, pack: String, metadata: String) = """{
          "id":"$offer","merchantId":"$shop","name":"Water","priceCfa":300,
          "productReference":{"id":"ref-water","name":"Water","category":"grocery"},
          "productLibraryItemId":"$pack","productLibraryItem":$metadata
        }"""
        val a = listing("offer-a", "shop-a", itemId, item)
        val near = listing("offer-near", "shop-near", nearId, item.replace(itemId, nearId).replace("500", "1500"))
        val home = """{"merchants":[
            {"id":"shop-a","name":"A","status":"ACTIVE","products":[$a]},
            {"id":"shop-near","name":"Near","status":"ACTIVE","products":[$near]}
          ],"products":[$a,$near]}"""
        val http = HttpClient(MockEngine { request ->
            val body = when (request.url.encodedPath) {
                "/api/catalog/home" -> home
                "/api/catalog/packaged-items" -> {
                    assertEquals("Eau de source", request.url.parameters["q"])
                    """{"items":[$item],"page":0,"limit":6,"hasMore":false}"""
                }
                "/api/catalog/packaged-items/$itemId/offers" ->
                    """{"item":$item,"offers":[],"page":0,"limit":20,"hasMore":false}"""
                else -> error("Unexpected route ${request.url.encodedPath}")
            }
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } }
        try {
            val client = CatalogApiClient(http)
            val group = client.home().searchProducts("eau de source").sharedProductGroups().single()
            assertEquals(listOf(itemId, nearId), group.map { it.product.productLibraryItemId })
            assertEquals(listOf("offer-a", "offer-near"), group.map { it.product.id })

            val fromSearch = client.findPublishedPacks("Eau de source").single()
            val empty = client.exactPackOffers(fromSearch.id, 0)
            assertTrue(empty.items.isEmpty())
            assertEquals(itemId, empty.item.id)
            assertEquals("${NetworkConfig.BaseUrl.trimEnd('/')}$photo", catalogPhotoRequestUrl(itemId, photo))
            assertNull(catalogPhotoRequestUrl(nearId, photo))
            assertNull(catalogPhotoRequestUrl(itemId, "$photo?variant=thumbnail"))
        } finally {
            http.close()
        }
    }
}
