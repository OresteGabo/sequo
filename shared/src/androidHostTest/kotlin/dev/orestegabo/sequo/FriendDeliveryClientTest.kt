package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CartApiClient
import dev.orestegabo.sequo.core.catalog.FriendDeliveryClient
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FriendDeliveryClientTest {
    @Test
    fun quoteAndCheckoutUseOnlyTheApprovedRequestAsDestination() = runBlocking {
        val headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val client = CartApiClient(jsonClient(MockEngine { request ->
            assertEquals("Bearer customer-fixture", request.headers[HttpHeaders.Authorization])
            when (request.url.encodedPath) {
                "/api/cart/quote" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    assertEquals("delivery-request-1", request.url.parameters["deliveryRequestId"])
                    assertNull(request.url.parameters["addressId"])
                    assertNull(request.url.parameters["relayPointId"])
                    respond(
                        """{"revision":"friend-quote","deliveryRequestId":"delivery-request-1","productTotalCfa":2000,
                            "optionTotalCfa":0,"serviceFeeCfa":0,"deliveryFeeCfa":400,"totalCfa":2400,
                            "deliveryOption":{"id":"CLASSIC","missionMode":"CLASSIC","etaMinMinutes":60,"etaMaxMinutes":120,
                                "zoneId":"fixture-zone","deliveryFeeCfa":400}}""",
                        headers = headers,
                    )
                }
                "/api/orders/checkouts" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals(
                        Json.parseToJsonElement(
                            """{"quoteRevision":"friend-quote","paymentProvider":"kkiapay","deliveryRequestId":"delivery-request-1","deliveryMode":"CLASSIC"}""",
                        ),
                        Json.parseToJsonElement((request.body as TextContent).text),
                    )
                    respond(
                        """{"checkoutId":"checkout-1","status":"AWAITING_WEBHOOK","totalCfa":2400,
                            "createdAt":"2026-11-08T10:00:00Z","lines":[]}""",
                        headers = headers,
                    )
                }
                else -> error("Unexpected request")
            }
        }))
        try {
            val quote = client.quote("customer-fixture", addressId = null, deliveryRequestId = "delivery-request-1")
            assertEquals("delivery-request-1", quote.deliveryRequestId)
            assertEquals(2400, client.checkout("customer-fixture", quote, "kkiapay").totalCfa)
        } finally {
            client.close()
        }
    }

    @Test
    fun privateLinkCanBeCopiedAgainOnlyWhileItsRequestIsPending() = runBlocking {
        val headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val fixtureToken = "x".repeat(43)
        var status = "PENDING"
        val client = FriendDeliveryClient(jsonClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/delivery-requests" -> respond(
                    """{"id":"request-1","status":"PENDING","linkToken":"$fixtureToken"}""",
                    headers = headers,
                )
                "/api/delivery-requests/me" -> respond(
                    """{"outgoing":[{"id":"unrelated","status":"PENDING"},{"id":"request-1","status":"$status"}]}""",
                    headers = headers,
                )
                else -> error("Unexpected request")
            }
        }))
        try {
            val created = client.create("customer-fixture", null)
            assertTrue(created.link().orEmpty().endsWith("/delivery-request.html#$fixtureToken"))
            val outgoing = client.outgoing("customer-fixture")
            assertNull(outgoing.first().link())
            assertEquals(created.link(), outgoing.last().link())
            status = "READY"
            assertNull(client.outgoing("customer-fixture").last().link())
        } finally {
            client.close()
        }
    }

    private fun jsonClient(engine: MockEngine): HttpClient = HttpClient(engine) {
        defaultRequest { contentType(ContentType.Application.Json) }
        install(ContentNegotiation) { json(defaultNetworkJson) }
    }
}
