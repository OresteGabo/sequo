package dev.orestegabo.sequo

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import dev.orestegabo.sequo.core.catalog.*
import dev.orestegabo.sequo.core.network.createSequoHttpClient
import dev.orestegabo.sequo.core.network.defaultNetworkJson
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
import dev.orestegabo.sequo.logic.*
import dev.orestegabo.sequo.model.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import kotlin.test.*

class ProductSellingOptionsTest {
    private val size = ProductOptionGroup("size", "Shoe size (EU)", 1, 1,
        listOf(ProductOption("40", "40", 0, true), ProductOption("41", "41", 0, false)), type = "SIZE")
    @Test fun requiredSizesRejectMissingUnknownAndUnavailableChoices() {
        assertFalse(productSelectionsComplete(listOf(size), emptyMap()))
        assertFalse(productSelectionsComplete(listOf(size), mapOf("size" to setOf("41"))))
        assertFalse(productSelectionsComplete(listOf(size), mapOf("size" to setOf("40", "41"))))
        assertFalse(productSelectionsComplete(listOf(size), mapOf("size" to setOf("invented"))))
        assertTrue(productSelectionsComplete(listOf(size), mapOf("size" to setOf("40"))))
    }
    @Test fun legacyFoodAndTypedMeasurementMetadataDecodeWithoutLosingAmount() {
        val json = Json { ignoreUnknownKeys = true }
        val legacy = json.decodeFromString<ProductOptionGroup>("""{"id":"spice","name":"Spice","minChoices":0,"maxChoices":1,"options":[]}""")
        assertEquals("PREPARATION", legacy.type)
        val measured = json.decodeFromString<ProductOptionGroup>("""{"id":"weight","name":"Weight","type":"MEASURE","unit":"KG","minChoices":1,"maxChoices":1,"options":[{"id":"half","name":"Small bag","priceDeltaCfa":0,"active":true,"measureAmount":"0.5"}]}""")
        assertEquals("Small bag (0.5 kg)", measured.options.single().displayLabel(measured))
        assertEquals("0.5 kg", measured.options.single().copy(name = "0.5 kg").displayLabel(measured))
        val product = SequoProduct("beans", name = "Beans", detail = "", priceCfa = 1000, label = "", optionHint = "", customizations = listOf(measured))
        assertEquals(" / kg", product.priceUnitSuffix())
    }
    @Test fun cartLabelsDistinguishTheSelectedSizeColorAndPackAndKeepTheMeasuredAmount() {
        val color = ProductOptionGroup("color", "Couleur", 1, 1,
            listOf(ProductOption("b", "Bleu", 0, true)), type = "COLOR")
        val pack = ProductOptionGroup("pack", "Conditionnement", 1, 1,
            listOf(ProductOption("double", "Lot de deux", 75, true)), type = "SIZE")
        val amount = ProductOptionGroup("amount", "Quantité pesée", 1, 1,
            listOf(ProductOption("kg-half", "Demi-sac", 0, true, measureAmount = "0.5")), type = "MEASURE", unit = "KG")
        val selections = listOf(
            ProductOptionSelection("amount", setOf("kg-half")),
            ProductOptionSelection("pack", setOf("double")),
            ProductOptionSelection("size", setOf("40")),
            ProductOptionSelection("color", setOf("b")),
        )
        assertEquals(
            listOf("Shoe size (EU): 40", "Couleur: Bleu", "Conditionnement: Lot de deux", "Demi-sac (0.5 kg)"),
            selectedProductOptionLabels(listOf(size, color, pack, amount), selections),
        )
    }

    @Test fun colorPhotosSelectTheOrderVariantAndRetainTheSizeAndOtherColorGroup() {
        val coral = ProductOption("coral", "Corail", 0, true, imageUrl = "https://fixtures.invalid/coral.jpg")
        val indigo = ProductOption("indigo", "Indigo", 200, true, imageUrl = "https://fixtures.invalid/indigo.jpg")
        val black = ProductOption("black", "Noir", 0, false)
        val fabric = ProductOptionGroup("fabric", "Tissu", 1, 1, listOf(coral, indigo, black), type = "COLOR")
        val trim = ProductOptionGroup("trim", "Bordure", 1, 1, listOf(
            ProductOption("sand", "Sable", 0, true),
        ), type = "COLOR")
        val product = SequoProduct("shirt", name = "T-shirt essentiel", detail = "", priceCfa = 4500,
            label = "", optionHint = "", customizations = listOf(size, fabric, trim))
        assertEquals(listOf(fabric), product.imageColorGroups())
        assertNull(product.colorPhotoSource(black))

        val initial = mapOf(size.id to setOf("40"), trim.id to setOf("sand"))
        val coralSelected = fabric.selectColor(coral.id, initial)
        val indigoSelected = fabric.selectColor(indigo.id, coralSelected)
        assertEquals(initial + (fabric.id to setOf(indigo.id)), indigoSelected)
        assertTrue(productSelectionsComplete(product.customizations, indigoSelected))
        assertEquals(indigo.imageUrl, product.selectedColor(indigoSelected)?.imageSource)
        assertEquals(indigoSelected, fabric.selectColor(indigo.id, indigoSelected))
        assertEquals(indigoSelected, fabric.selectColor(black.id, indigoSelected))
        assertEquals(indigoSelected, fabric.selectColor("sand", indigoSelected))
    }

    @Test fun cartThumbnailUsesTheSavedColorPhotoAndRetainsTheCoverForOlderOrUnavailableOptions() {
        val cover = "https://fixtures.invalid/dress-front.jpg"
        val coral = "https://fixtures.invalid/dress-coral.jpg"
        val lilac = "https://fixtures.invalid/dress-lilac.jpg"
        val line = Json.decodeFromString<CartLine>(
            """{"id":"line","product":{"id":"dress","name":"Robe enfant","imageUrl":"$cover","customizations":[
                {"id":"color","name":"Couleur","type":"COLOR","minChoices":1,"maxChoices":1,"options":[
                    {"id":"coral","name":"Rose corail","active":true,"priceDeltaCfa":0,"imageUrl":"$coral"},
                    {"id":"lilac","name":"Lilas","active":true,"priceDeltaCfa":0,"imageUrl":"$lilac"},
                    {"id":"white","name":"Blanc","active":false,"priceDeltaCfa":0,"imageUrl":"$coral"}
                ]}
            ]},"quantity":1,"selections":[{"groupId":"color","optionIds":["lilac"]}],"lineTotalCfa":3150,"available":true}""",
        )
        assertEquals(lilac, line.thumbnailPhotoSource(null))
        assertEquals(coral, line.copy(selections = listOf(ProductOptionSelection("color", setOf("coral")))).thumbnailPhotoSource(null))
        assertEquals(cover, line.copy(selections = listOf(ProductOptionSelection("color", setOf("white")))).thumbnailPhotoSource(null))
        assertEquals(cover, line.copy(product = line.product.copy(customizations = emptyList())).thumbnailPhotoSource(null))
    }

    @Test fun configuredCartAndCheckoutUseStableIdsAndKeepThePaidSelectionSnapshot() = runBlocking {
        val selectionsJson = """[{"groupId":"pack","optionIds":["sack"]},{"groupId":"mass","optionIds":["half"]}]"""
        val selections = listOf(ProductOptionSelection("pack", setOf("sack")), ProductOptionSelection("mass", setOf("half")))
        val paidLines = """[{"productName":"Haricots","quantity":2,"optionLabel":"Conditionnement: Sac kraft, 0.5 kg"}]"""
        val responseHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val http = HttpClient(MockEngine { request ->
            val response = when (request.url.encodedPath) {
                "/api/cart/items" -> {
                    assertEquals(HttpMethod.Put, request.method)
                    assertEquals(
                        Json.parseToJsonElement("""{"productId":"beans","quantity":2,"selections":$selectionsJson}"""),
                        Json.parseToJsonElement((request.body as TextContent).text),
                    )
                    """{"items":[{"id":"fixture-line","product":{"id":"beans","name":"Haricots"},"quantity":2,
                        "selections":$selectionsJson,"lineTotalCfa":1150,"available":true,"relayRestriction":"FOOD_OR_GROCERY"}],
                        "totalItems":2,"subtotalCfa":1150}"""
                }
                "/api/cart/quote" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    assertEquals("fixture-address", request.url.parameters["addressId"])
                    assertNull(request.url.parameters["relayPointId"])
                    """{"addressId":"fixture-address","revision":"reviewed-fixture","productTotalCfa":1000,"optionTotalCfa":150,
                        "serviceFeeCfa":0,"deliveryFeeCfa":400,"totalCfa":1550,"testOrderAvailable":true}"""
                }
                "/api/orders/checkouts" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals(
                        Json.parseToJsonElement("""{"quoteRevision":"reviewed-fixture","paymentProvider":"fixture-payment",
                            "addressId":"fixture-address","testOrder":true}"""),
                        Json.parseToJsonElement((request.body as TextContent).text),
                    )
                    """{"checkoutId":"fixture-checkout","status":"AWAITING_WEBHOOK","totalCfa":1550,
                        "createdAt":"2026-11-08T10:00:00Z","lines":$paidLines}"""
                }
                "/api/orders" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    """[{"order":{"id":"fixture-order","checkoutId":"fixture-checkout","orderStatus":"ACCEPTED_FOR_FULFILLMENT",
                        "totalCfa":1550,"createdAt":"2026-11-08T10:00:00Z"},"lines":$paidLines}]"""
                }
                else -> error("Unexpected route ${request.url.encodedPath}")
            }
            respond(response, headers = responseHeaders)
        }) {
            defaultRequest { contentType(ContentType.Application.Json) }
            install(ContentNegotiation) { json(defaultNetworkJson) }
        }
        val client = CartApiClient(http)
        try {
            val cart = client.put("fixture-token", "beans", 2, selections)
            val line = cart.findLine("beans", selections)
            assertEquals(1150, line?.lineTotalCfa)
            assertEquals("FOOD_OR_GROCERY", line?.relayRestriction)
            val quote = client.quote("fixture-token", addressId = "fixture-address")
            val checkout = client.checkout("fixture-token", quote, "fixture-payment")
            assertEquals(1550, checkout.totalCfa)
            val paid = client.orders("fixture-token").single()
            assertEquals(checkout.lines, paid.lines)
            assertEquals("Conditionnement: Sac kraft, 0.5 kg", paid.lines.single().optionLabel)
            assertEquals(2, paid.lines.single().quantity)
        } finally {
            client.close()
        }
    }

    @Test fun customerUsesTheBackendPriceAndSendsOnlyOptionIds() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var submitted: JsonObject? = null
        server.createContext("/api/catalog/products/beans/customizations/quote") { exchange ->
            submitted = Json.parseToJsonElement(exchange.requestBody.readBytes().decodeToString()).jsonObject
            val bytes = """{"productId":"beans","basePriceCfa":500,"optionPriceCfa":0,"unitPriceCfa":500,"measurementAmount":"0.5","measurementUnit":"KG"}""".toByteArray()
            exchange.responseHeaders.set("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val client = ProductOptionsClient(createSequoHttpClient("http://127.0.0.1:${server.address.port}"))
        try {
            val actual = client.quote("beans", listOf(ProductOptionSelection("weight", setOf("half"))))
            assertEquals(500, actual.unitPriceCfa)
            assertEquals("0.5", actual.measurementAmount)
            assertEquals(setOf("selections"), submitted!!.keys)
            assertEquals("half", submitted!!["selections"]!!.jsonArray.single().jsonObject["optionIds"]!!.jsonArray.single().jsonPrimitive.content)
        } finally { client.close(); server.stop(0) }
    }
}
