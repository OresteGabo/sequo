package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CartApiClient
import dev.orestegabo.sequo.core.catalog.CustomerMerchantSubOrder
import dev.orestegabo.sequo.core.catalog.CustomerOrder
import dev.orestegabo.sequo.core.catalog.CustomerOrderDetails
import dev.orestegabo.sequo.core.catalog.CustomerOrderTimelineEvent
import dev.orestegabo.sequo.core.catalog.CustomerPickupOutcome
import dev.orestegabo.sequo.ui.orders.canConfirmCustomerPickup
import dev.orestegabo.sequo.ui.orders.trackingProgress
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.http.encodedPath
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CustomerPickupConfirmationClientTest {
    private val orderId = "fixture-pickup"
    private val key = "fixture-operation-key"
    private val date = "2026-12-11T12:15:00Z"
    private val contentType = headersOf(HttpHeaders.ContentType, "application/json")
    private val receipt = """{"orderId":"$orderId","confirmedAt":"$date","orderStatus":"DELIVERED"}"""

    @Test
    fun requiresPersistedPaidPickupReadyPackagesAndNoReview() {
        val paid = CustomerOrder(orderId, "fixture-checkout", "ACCEPTED_FOR_FULFILLMENT", 2400, date, route = "Pickup", paymentStatus = "Validated")
        val packed = CustomerMerchantSubOrder("PACKED_READY", preparingAt = date, packedReadyAt = date, packageCount = 1)
        val details = CustomerOrderDetails(paid, lines = emptyList(), merchantSubOrders = listOf(packed, packed))
        assertTrue(details.canConfirmCustomerPickup(details.trackingProgress()))
        for (ineligible in listOf(
            details.copy(order = paid.copy(route = "PointDeRelai")),
            details.copy(order = paid.copy(paymentStatus = null)),
            details.copy(order = paid.copy(orderStatus = "CANCELLED")),
            details.copy(merchantSubOrders = listOf(packed, packed.copy(packageCount = null))),
            details.copy(merchantSubOrders = listOf(packed, packed.copy(status = "PREPARING"))),
            details.copy(timeline = listOf(CustomerOrderTimelineEvent("MERCHANT_CANCELLATION_REVIEW_REQUESTED", date))),
            details.copy(timeline = listOf(CustomerOrderTimelineEvent("MERCHANT_RESPONSE_REJECTED", date))),
        )) assertFalse(ineligible.canConfirmCustomerPickup(ineligible.trackingProgress()))
    }

    @Test
    fun ambiguousWriteChecksScopedReceiptAndNeverPostsDuringCheck() = runBlocking {
        val calls = mutableListOf<HttpMethod>()
        val client = http(MockEngine { request ->
            assertRequest(request)
            calls += request.method
            if (request.method == HttpMethod.Post) {
                val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                assertEquals("""{"idempotencyKey":"$key"}""", body)
                respond("{}", HttpStatusCode.ServiceUnavailable, contentType)
            } else respond("[$receipt]", HttpStatusCode.OK, contentType)
        })
        try {
            val cart = CartApiClient(client)
            assertEquals(CustomerPickupOutcome.Confirmed, cart.confirmCustomerPickup("synthetic-bearer", orderId, key))
            assertEquals(listOf(HttpMethod.Post, HttpMethod.Get), calls)
            assertEquals(CustomerPickupOutcome.Confirmed, cart.checkCustomerPickup("synthetic-bearer", orderId))
            assertEquals(listOf(HttpMethod.Post, HttpMethod.Get, HttpMethod.Get), calls)
        } finally { client.close() }
    }

    @Test
    fun changedOrderDoesNotWriteAgainAndOnlyMatchingReceiptsCount() = runBlocking {
        val calls = mutableListOf<HttpMethod>()
        val client = http(MockEngine { request ->
            assertRequest(request)
            calls += request.method
            if (request.method == HttpMethod.Post) {
                respond("""{"code":"merchant_cancellation_review_required"}""", HttpStatusCode.Conflict, contentType)
            } else respond("[${receipt.replace(orderId, "other-order")}]", HttpStatusCode.OK, contentType)
        })
        try {
            val cart = CartApiClient(client)
            assertEquals(CustomerPickupOutcome.Changed, cart.confirmCustomerPickup("synthetic-bearer", orderId, key))
            assertEquals(listOf(HttpMethod.Post), calls)
            assertEquals(CustomerPickupOutcome.Unconfirmed, cart.checkCustomerPickup("synthetic-bearer", orderId))
            assertEquals(listOf(HttpMethod.Post, HttpMethod.Get), calls)
        } finally { client.close() }
    }

    private fun assertRequest(request: HttpRequestData) {
        assertEquals("/api/orders/$orderId/pickup-confirmations", request.url.encodedPath)
        assertEquals("Bearer synthetic-bearer", request.headers[HttpHeaders.Authorization])
    }

    private fun http(engine: MockEngine) = HttpClient(engine) {
        expectSuccess = true
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }
}
