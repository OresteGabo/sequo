package dev.orestegabo.sequo

import com.sun.net.httpserver.HttpServer
import dev.orestegabo.sequo.core.catalog.CartSnapshot
import dev.orestegabo.sequo.core.catalog.CatalogApiClient
import dev.orestegabo.sequo.core.catalog.ProductPurchaseProblem
import dev.orestegabo.sequo.core.catalog.productPurchaseProblem
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.network.createSequoHttpClient
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.logic.availableSelectionsForNewCartLine
import dev.orestegabo.sequo.model.ProductOption
import dev.orestegabo.sequo.model.ProductOptionGroup
import dev.orestegabo.sequo.model.ProductOptionSelection
import dev.orestegabo.sequo.ui.catalog.formatRestockDate
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CatalogAvailabilityClientTest {
    @Test
    fun freshOfferReadSeparatesSoldOutMissingAndFailedResponses() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var responseStatus = 200
        var body = """{"id":"fixture-offer","name":"Fixture offer","priceCfa":2800}"""
        server.createContext("/api/catalog/products/fixture-offer") { exchange ->
            assertEquals("GET", exchange.requestMethod)
            assertEquals("no-cache", exchange.requestHeaders.getFirst("Cache-Control"))
            val bytes = body.encodeToByteArray()
            exchange.responseHeaders.set("Content-Type", "application/json")
            exchange.sendResponseHeaders(responseStatus, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val http = createSequoHttpClient("http://127.0.0.1:${server.address.port}")
        val client = CatalogApiClient(http)
        try {
            val stocked = checkNotNull(client.product("fixture-offer"))
            assertTrue(stocked.availableForPurchase)
            assertNull(stocked.estimatedRestockDate)
            body = """{"id":"fixture-offer","name":"Fixture offer","priceCfa":2800,
                "outOfStock":true,"estimatedRestockDate":"2027-01-23"}"""
            val soldOut = checkNotNull(client.product("fixture-offer"))
            assertTrue(soldOut.outOfStock)
            assertFalse(soldOut.availableForPurchase)
            assertEquals("2027-01-23", soldOut.estimatedRestockDate)
            body = body.replace("true", "false")
            assertNull(checkNotNull(client.product("fixture-offer")).estimatedRestockDate)

            body = """{"id":"fixture-offer","name":"Fixture offer","priceCfa":2800,
                "customizations":[{"id":"sizes","name":"Size","type":"SIZE","minChoices":1,"maxChoices":1,
                "options":[{"id":"small","name":"S","priceDeltaCfa":0,"active":false}]}]}"""
            val noChoices = checkNotNull(client.product("fixture-offer"))
            assertTrue(noChoices.requiredChoicesUnavailable)
            assertFalse(noChoices.outOfStock)
            assertFalse(noChoices.availableForPurchase)
            body = body.replace("false", "true")
            assertTrue(checkNotNull(client.product("fixture-offer")).availableForPurchase)

            responseStatus = 404
            body = """{"code":"not_found"}"""
            assertNull(client.product("fixture-offer"))
            responseStatus = 503
            assertEquals(503, assertFailsWith<SequoApiException> { client.product("fixture-offer") }.statusCode)
        } finally {
            http.close()
            server.stop(0)
        }
    }

    @Test
    fun restockDateUsesTheChosenLanguageAndHidesInvalidValues() {
        assertEquals("23/01/2027", formatRestockDate("2027-01-23", AppLanguage.French))
        assertEquals("01/23/2027", formatRestockDate("2027-01-23", AppLanguage.English))
        assertEquals("29/02/2028", formatRestockDate("2028-02-29", AppLanguage.French))
        assertNull(formatRestockDate("2027-02-29", AppLanguage.French))
        assertNull(formatRestockDate("2027-01-23T00:00:00Z", AppLanguage.English))
        assertNull(formatRestockDate(null, AppLanguage.English))
    }

    @Test
    fun staleCartKeepsSelectionIdsNotesAndReasonCodesForRecovery() {
        val cart = defaultNetworkJson.decodeFromString<CartSnapshot>("""{
            "totalItems":3,"subtotalCfa":0,"items":[
                {"id":"stale-options","product":{"id":"fixture-meal","name":"Assiette"},"quantity":2,
                 "lineTotalCfa":null,"selections":[{"groupId":"extras","optionIds":["egg","plantain"]}],"available":false,
                 "preparationNote":"Sans oignons","unavailabilityCode":"SELECTION_UNAVAILABLE","unavailableOptionIds":["egg"]},
                {"id":"stock-recovery","product":{"id":"fixture-shirt","name":"Chemise","estimatedRestockDate":"2027-01-23"},
                 "quantity":1,"lineTotalCfa":null,"selections":[],"available":false,"unavailabilityCode":"OUT_OF_STOCK"},
                {"id":"old-customer-line","product":{"id":"fixture-bottle","name":"Gourde"},"quantity":1,
                 "lineTotalCfa":null,"selections":[],"available":false}
            ]}""")
        val stale = cart.items.first()
        assertFalse(stale.available)
        assertEquals("SELECTION_UNAVAILABLE", stale.unavailabilityCode)
        assertEquals(listOf("egg"), stale.unavailableOptionIds)
        assertEquals("Sans oignons", stale.preparationNote)
        assertEquals(setOf("egg", "plantain"), stale.selections.single().optionIds)
        val soldOut = cart.items[1]
        assertFalse(soldOut.available)
        assertEquals("OUT_OF_STOCK", soldOut.unavailabilityCode)
        assertEquals("2027-01-23", soldOut.product.estimatedRestockDate)
        assertNull(cart.items.last().product.estimatedRestockDate)
        assertNull(cart.items.last().unavailabilityCode)
        assertTrue(cart.items.last().unavailableOptionIds.isEmpty())
    }

    @Test
    fun choosingAgainKeepsActiveOptionsWithoutSilentlyPickingFromAnOverLimitGroup() {
        val sauce = ProductOptionGroup("sauce", "Sauce", 1, 1, listOf(ProductOption("tomato", "Tomate", 0, true)))
        val extras = ProductOptionGroup("extras", "Suppléments", 0, 2, listOf(
            ProductOption("egg", "Œuf", 300, false),
            ProductOption("plantain", "Plantain", 200, true),
            ProductOption("beans", "Haricots", 100, true),
        ))
        val old = listOf(
            ProductOptionSelection("sauce", setOf("tomato")),
            ProductOptionSelection("extras", setOf("egg", "plantain", "beans")),
            ProductOptionSelection("removed-group", setOf("removed-choice")),
        )
        assertEquals(mapOf("sauce" to setOf("tomato"), "extras" to setOf("plantain", "beans")),
            availableSelectionsForNewCartLine(listOf(sauce, extras), old))
        assertEquals(mapOf("sauce" to setOf("tomato")),
            availableSelectionsForNewCartLine(listOf(sauce, extras.copy(maxChoices = 1)), old))
    }

    @Test
    fun serverPurchaseRejectionsStayDistinctFromOfflineAndLegacyErrors() {
        assertEquals(ProductPurchaseProblem.OutOfStock, failure("product_out_of_stock").productPurchaseProblem())
        assertEquals(ProductPurchaseProblem.OfferUnavailable, failure("product_unavailable").productPurchaseProblem())
        assertEquals(ProductPurchaseProblem.SelectionUnavailable, failure("product_selection_unavailable").productPurchaseProblem())
        assertNull(failure("invalid_request").productPurchaseProblem())
        assertNull(SequoApiException(503, """{"code":"product_out_of_stock"}""", "Fixture unavailable").productPurchaseProblem())
    }

    private fun failure(code: String) = SequoApiException(400, """{"code":"$code"}""", "Fixture rejected")
}
