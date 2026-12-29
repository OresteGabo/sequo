package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CartApiClient
import dev.orestegabo.sequo.core.catalog.CartItemBlock
import dev.orestegabo.sequo.core.catalog.CartItemsBlocked
import dev.orestegabo.sequo.core.catalog.DeliveryAddressOutsideZone
import dev.orestegabo.sequo.core.catalog.DeliveryModeRequired
import dev.orestegabo.sequo.core.catalog.DeliveryOptionUnavailable
import dev.orestegabo.sequo.core.catalog.MerchantNotAcceptingOrders
import dev.orestegabo.sequo.core.network.SequoApiException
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
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CartRelayCheckoutClientTest {
    @Test
    fun quoteRejectionReturnsTheProductsThatBlockDelivery() = runBlocking<Unit> {
        var responseBody = """{"code":"merchant_not_accepting_orders","details":{"cartItemIds":["cart-closed"]}}"""
        val client = CartApiClient(HttpClient(MockEngine {
            throw SequoApiException(400, responseBody, "Quote rejected.")
        }))
        try {
            val closed = assertFailsWith<MerchantNotAcceptingOrders> {
                client.quote("customer-fixture", addressId = "address-1")
            }
            assertEquals(listOf("cart-closed"), closed.cartItemIds)
            responseBody = """{"code":"merchant_not_accepting_orders","details":{"items":[
                {"cartItemId":"cart-closed","productName":"Grilled chicken","reason":"CLOSED_BY_EXCEPTION"}
            ]}}"""
            val specialClosure = assertFailsWith<MerchantNotAcceptingOrders> {
                client.quote("customer-fixture", addressId = "address-1")
            }
            assertEquals(listOf(CartItemBlock("cart-closed", "Grilled chicken", "CLOSED_BY_EXCEPTION")), specialClosure.items)
            responseBody = """{"code":"product_out_of_stock","details":{"items":[
                {"cartItemId":"cart-sold","productName":"Woven basket","reason":"product_out_of_stock"}
            ]}}"""
            val stock = assertFailsWith<CartItemsBlocked> {
                client.quote("customer-fixture", addressId = "address-1")
            }
            assertEquals(listOf(CartItemBlock("cart-sold", "Woven basket", "product_out_of_stock")), stock.items)
            responseBody = """{"code":"delivery_mode_required","details":{"unavailableDeliveryModes":[
                {"id":"EXPRESS","reason":"STORE_CLOSED","cartItemIds":["cart-closed"]},
                {"id":"DEFERRED","reason":"ITEMS_NOT_SUPPORTED","cartItemIds":["cart-fresh"]}
            ]}}"""
            val incompatible = assertFailsWith<DeliveryModeRequired> {
                client.quote("customer-fixture", addressId = "address-1")
            }
            assertEquals(
                mapOf("STORE_CLOSED" to listOf("cart-closed"), "ITEMS_NOT_SUPPORTED" to listOf("cart-fresh")),
                incompatible.unavailableModes.associate { it.reason to it.cartItemIds },
            )
            responseBody = """{"code":"delivery_option_unavailable","message":"Choose another delivery option."}"""
            assertFailsWith<DeliveryOptionUnavailable> {
                client.quote("customer-fixture", addressId = "address-1", deliveryMode = "DEFERRED")
            }
            responseBody = """{"code":"delivery_address_outside_zone","message":"This address is outside the delivery area."}"""
            assertFailsWith<DeliveryAddressOutsideZone> {
                client.quote("customer-fixture", addressId = "address-1")
            }
            responseBody = """{"code":"invalid_request","message":"Address unavailable."}"""
            val failure = assertFailsWith<SequoApiException> {
                client.quote("customer-fixture", addressId = "address-1")
            }
            assertEquals(400, failure.statusCode)
            assertEquals(responseBody, failure.responseBody)
        } finally {
            client.close()
        }
    }

    @Test
    fun relayCheckoutUsesTheReviewedDeliveryModeWithoutAnAddress() = runBlocking<Unit> {
        val responseHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val http = HttpClient(MockEngine { request ->
            assertEquals("Bearer customer-fixture", request.headers[HttpHeaders.Authorization])
            when (request.url.encodedPath) {
                "/api/cart/quote" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    assertNull(request.url.parameters["addressId"])
                    assertNull(request.url.parameters["deliveryMode"])
                    assertEquals("relay-1", request.url.parameters["relayPointId"])
                    respond(
                        """{"revision":"relay-revision","relayPointId":"relay-1","fulfillmentMode":"RELAY",
                            "productTotalCfa":2000,"optionTotalCfa":0,"serviceFeeCfa":0,"deliveryFeeCfa":400,"totalCfa":2400,
                            "deliveryOption":{"id":"EXPRESS","missionMode":"EXPRESS","etaMinMinutes":30,"etaMaxMinutes":60,
                                "zoneId":"fixture-zone","deliveryFeeCfa":400},
                            "unavailableDeliveryModes":[{"id":"DEFERRED","reason":"MISSING_ITEM_WEIGHT","cartItemIds":["line-1"]}]}""",
                        headers = responseHeaders,
                    )
                }
                "/api/orders/checkouts" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals(
                        Json.parseToJsonElement(
                            """{"quoteRevision":"relay-revision","paymentProvider":"kkiapay","relayPointId":"relay-1","deliveryMode":"EXPRESS"}""",
                        ),
                        Json.parseToJsonElement((request.body as TextContent).text),
                    )
                    respond(
                        """{"checkoutId":"checkout-1","status":"AWAITING_WEBHOOK","totalCfa":2400,
                                                       "createdAt":"2026-11-08T10:00:00Z","lines":[
                               {"productId":"product-1","productName":"T-shirt essentiel","quantity":1},
                               {"productName":"Older checkout line","quantity":1}]}""",
                        headers = responseHeaders,
                    )
                }
                else -> error("Unexpected request path: ${request.url.encodedPath}")
            }
        }) {
            defaultRequest { contentType(ContentType.Application.Json) }
            install(ContentNegotiation) { json(defaultNetworkJson) }
        }
        val client = CartApiClient(http)
        try {
            val quote = client.quote("customer-fixture", addressId = null, relayPointId = "relay-1")
            assertNull(quote.addressId)
            assertEquals("relay-1", quote.relayPointId)
            assertEquals("RELAY", quote.fulfillmentMode)
            assertEquals("relay-revision", quote.revision)
            assertEquals(400, quote.deliveryFeeCfa)
            assertEquals(2400, quote.totalCfa)
            assertEquals("EXPRESS", quote.deliveryOption?.id)
            assertEquals(400, quote.deliveryOption?.deliveryFeeCfa)
            val unavailableMode = quote.unavailableDeliveryModes.single()
            assertEquals("DEFERRED", unavailableMode.id)
            assertEquals("MISSING_ITEM_WEIGHT", unavailableMode.reason)
            assertEquals(listOf("line-1"), unavailableMode.cartItemIds)
            val checkout = client.checkout("customer-fixture", quote, "kkiapay")
            assertEquals(2400, checkout.totalCfa)
            assertEquals(listOf("product-1", null), checkout.lines.map { it.productId })
        } finally {
            client.close()
        }
    }
}
