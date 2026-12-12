package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CartApiClient
import dev.orestegabo.sequo.core.catalog.CustomerDeliveryPinUnavailable
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CustomerDeliveryPinClientTest {
    @Test
    fun authenticatesTheSpecificDeliveryAndKeepsCredentialFailuresOutOfTheCustomerMessage() = runBlocking<Unit> {
        val expiry = "2030-01-01T00:00:00Z"
        val fixturePin = ('1'..'6').joinToString("")
        val responses = ArrayDeque(listOf(
            HttpStatusCode.OK to """{"pin":"$fixturePin","expiresAt":"$expiry"}""",
            HttpStatusCode.Conflict to """{"code":"delivery_pin_attempts_exhausted"}""",
            HttpStatusCode.NotFound to "{}",
        ))
        val client = CartApiClient(HttpClient(MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/api/orders/order-1/deliveries/delivery-2/delivery-pin", request.url.encodedPath)
            assertTrue(request.headers[HttpHeaders.Authorization] == "Bearer customer-fixture")
            assertEquals("no-store", request.headers[HttpHeaders.CacheControl])
            assertTrue(request.body is OutgoingContent.NoContent)
            val (status, body) = responses.removeFirst()
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }) {
            expectSuccess = true
            install(ContentNegotiation) { json(defaultNetworkJson) }
        })
        try {
            val credential = client.deliveryPin("customer-fixture", "order-1", "delivery-2")
            assertTrue(credential.pin == fixturePin)
            assertEquals(expiry, credential.expiresAt)
            assertFalse(credential.toString().contains(fixturePin))
            assertTrue(assertFailsWith<CustomerDeliveryPinUnavailable> {
                client.deliveryPin("customer-fixture", "order-1", "delivery-2")
            }.supportRequired)
            assertFalse(assertFailsWith<CustomerDeliveryPinUnavailable> {
                client.deliveryPin("customer-fixture", "order-1", "delivery-2")
            }.supportRequired)
        } finally {
            client.close()
        }
        assertTrue(responses.isEmpty())
    }
}
