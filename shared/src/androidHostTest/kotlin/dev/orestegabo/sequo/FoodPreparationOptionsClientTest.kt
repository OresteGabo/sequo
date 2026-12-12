package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CartApiClient
import dev.orestegabo.sequo.core.catalog.CatalogApiClient
import dev.orestegabo.sequo.core.catalog.ProductOptionsClient
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import dev.orestegabo.sequo.logic.ProductPreparationNoteMaxLength
import dev.orestegabo.sequo.logic.availableChoiceLimit
import dev.orestegabo.sequo.logic.isValidPreparationNote
import dev.orestegabo.sequo.logic.normalizedPreparationNote
import dev.orestegabo.sequo.logic.productSelectionsComplete
import dev.orestegabo.sequo.model.ProductOption
import dev.orestegabo.sequo.model.ProductOptionGroup
import dev.orestegabo.sequo.model.ProductOptionSelection
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FoodPreparationOptionsClientTest {
    private val selections = listOf(
        ProductOptionSelection("sauce", setOf("tomato")),
        ProductOptionSelection("extra", setOf("egg")),
    )
    private val selectionsJson = """[{"groupId":"sauce","optionIds":["tomato"]},{"groupId":"extra","optionIds":["egg"]}]"""

    @Test
    fun requiredSingleAndMultipleChoicesRejectUnavailableExtras() {
        val sauce = ProductOptionGroup("sauce", "Sauce", 1, 1, listOf(ProductOption("tomato", "Tomate", 0, true)))
        val extras = ProductOptionGroup("extra", "Suppléments", 2, 3, listOf(
            ProductOption("egg", "Œuf", 300, true),
            ProductOption("plantain", "Plantain", 200, true),
            ProductOption("fish", "Poisson", 500, false),
        ))
        val chosen = mapOf("sauce" to setOf("tomato"), "extra" to setOf("egg", "plantain"))
        assertEquals(2, extras.availableChoiceLimit())
        assertTrue(productSelectionsComplete(listOf(sauce, extras), chosen))
        assertFalse(productSelectionsComplete(listOf(sauce, extras), chosen - "sauce"))
        assertFalse(productSelectionsComplete(listOf(sauce, extras), chosen + ("extra" to setOf("egg"))))
        assertFalse(productSelectionsComplete(listOf(sauce, extras), chosen + ("extra" to setOf("egg", "fish"))))
        assertTrue(productSelectionsComplete(listOf(sauce, extras.copy(minChoices = 0)), chosen - "extra"))
    }

    @Test
    fun preparationNotesAreOptionalBoundedAndSingleLine() {
        assertEquals("Sans oignons", " Sans oignons ".normalizedPreparationNote())
        assertNull("  ".normalizedPreparationNote())
        assertTrue("é".repeat(ProductPreparationNoteMaxLength).isValidPreparationNote())
        assertFalse("é".repeat(ProductPreparationNoteMaxLength + 1).isValidPreparationNote())
        assertFalse("Sans\noignons".isValidPreparationNote())
        assertFalse("Sans\toignons".isValidPreparationNote())
        assertFalse("Sans\u2028oignons".isValidPreparationNote())
    }

    @Test
    fun noteCapableMealOpensProductDetailsWithoutGroupsAndLegacyProductsRemainQuickAdd() = runBlocking {
        val http = fixture(MockEngine { request ->
            assertEquals("/api/catalog/home", request.url.encodedPath)
            respond("""{"products":[
                {"id":"meal","name":"Assiette","priceCfa":2000,"preparationNotesAllowed":true},
                {"id":"ordinary","name":"Gourde","priceCfa":3000}
            ]}""", headers = responseHeaders)
        })
        val client = CatalogApiClient(http)
        try {
            val products = client.home().products.associate { it.product.id to it.product }
            val meal = products.getValue("meal")
            assertTrue(meal.customizations.isEmpty())
            assertTrue(meal.preparationNotesAllowed)
            assertTrue(meal.needsDetailsBeforeAdding)
            assertFalse(products.getValue("ordinary").needsDetailsBeforeAdding)
        } finally {
            http.close()
        }
    }

    @Test
    fun quotedExtraAndPreparationNoteReachTheCorrectCartLineAndPaidReadback() = runBlocking {
        val paidLines = """[{"productName":"Assiette","quantity":2,"optionLabel":"Sauce tomate, Œuf","preparationNote":"Sans oignons"}]"""
        val engine = MockEngine { request ->
            val response = when (request.url.encodedPath) {
                "/api/catalog/products/meal/customizations/quote" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals(Json.parseToJsonElement("""{"selections":$selectionsJson}"""),
                        Json.parseToJsonElement((request.body as TextContent).text))
                    """{"productId":"meal","basePriceCfa":2000,"optionPriceCfa":300,"unitPriceCfa":2300}"""
                }
                "/api/cart/items" -> {
                    assertEquals(HttpMethod.Put, request.method)
                    assertEquals(Json.parseToJsonElement("""{"productId":"meal","quantity":2,"selections":$selectionsJson,"preparationNote":"Sans oignons"}"""),
                        Json.parseToJsonElement((request.body as TextContent).text))
                    """{"items":[
                        {"id":"plain","product":{"id":"meal","name":"Assiette"},"quantity":1,"selections":$selectionsJson,"lineTotalCfa":2300,"available":true},
                        {"id":"with-note","product":{"id":"meal","name":"Assiette"},"quantity":2,"selections":$selectionsJson,"lineTotalCfa":4600,"available":true,
                         "preparationNote":"Sans oignons"}
                    ],"totalItems":3,"subtotalCfa":6900}"""
                }
                "/api/orders/checkouts" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    """[{"checkoutId":"fixture-checkout","status":"COMPLETED","totalCfa":5000,"createdAt":"2026-11-08T10:00:00Z","lines":$paidLines}]"""
                }
                "/api/orders" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    """[{"order":{"id":"fixture-order","checkoutId":"fixture-checkout","orderStatus":"ACCEPTED_FOR_FULFILLMENT",
                       "totalCfa":5000,"createdAt":"2026-11-08T10:00:00Z"},"lines":$paidLines}]"""
                }
                else -> error("Unexpected route ${request.url.encodedPath}")
            }
            respond(response, headers = responseHeaders)
        }
        val http = fixture(engine)
        val pricing = ProductOptionsClient(http)
        val cart = CartApiClient(http)
        try {
            assertEquals(2300, pricing.quote("meal", selections).unitPriceCfa)
            val snapshot = cart.put("fixture-token", "meal", 2, selections, preparationNote = " Sans oignons ")
            assertEquals("plain", snapshot.findLine("meal", selections)?.id)
            assertEquals("with-note", snapshot.findLine("meal", selections, preparationNote = "Sans oignons")?.id)
            assertEquals(4600, snapshot.findLine("meal", selections, preparationNote = " Sans oignons ")?.lineTotalCfa)
            val checkout = cart.checkouts("fixture-token").single().lines.single()
            val paid = cart.orders("fixture-token").single().lines.single()
            assertEquals(checkout, paid)
            assertEquals("Sauce tomate, Œuf", paid.optionLabel)
            assertEquals("Sans oignons", paid.preparationNote)
        } finally {
            http.close()
        }
    }

    private val responseHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    private fun fixture(engine: MockEngine): HttpClient = HttpClient(engine) {
        defaultRequest { contentType(ContentType.Application.Json) }
        install(ContentNegotiation) { json(defaultNetworkJson) }
    }
}
