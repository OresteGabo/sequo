package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CartApiClient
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
    fun pausedQuoteHasADistinctFailureAndOtherQuoteErrorsKeepTheirExistingContract() = runBlocking<Unit> {
        var responseBody = """{"code":"merchant_not_accepting_orders","message":"Temporarily paused."}"""
        val client = CartApiClient(HttpClient(MockEngine {
            throw SequoApiException(400, responseBody, "Quote rejected.")
        }))
        try {
            assertFailsWith<MerchantNotAcceptingOrders> {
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
    fun relayQuoteAndCheckoutOmitAnUnneededAddress() = runBlocking<Unit> {
        val responseHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val http = HttpClient(MockEngine { request ->
            assertEquals("Bearer customer-fixture", request.headers[HttpHeaders.Authorization])
            when (request.url.encodedPath) {
                "/api/cart/quote" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    assertNull(request.url.parameters["addressId"])
                    assertEquals("relay-1", request.url.parameters["relayPointId"])
                    respond(
                        """{"revision":"relay-revision","relayPointId":"relay-1","fulfillmentMode":"RELAY",
                            "productTotalCfa":2000,"optionTotalCfa":0,"serviceFeeCfa":0,"deliveryFeeCfa":400,"totalCfa":2400}""",
                        headers = responseHeaders,
                    )
                }
                "/api/orders/checkouts" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals(
                        Json.parseToJsonElement(
                            """{"quoteRevision":"relay-revision","paymentProvider":"kkiapay","relayPointId":"relay-1"}""",
                        ),
                        Json.parseToJsonElement((request.body as TextContent).text),
                    )
                    respond(
                        """{"checkoutId":"checkout-1","status":"AWAITING_WEBHOOK","totalCfa":2400,
                            "createdAt":"2026-11-08T10:00:00Z","lines":[]}""",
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
            assertEquals(2400, client.checkout("customer-fixture", quote, "kkiapay").totalCfa)
        } finally {
            client.close()
        }
    }
}
