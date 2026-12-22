package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.account.ShopReportClient
import dev.orestegabo.sequo.core.account.ShopReportDetailsLimit
import dev.orestegabo.sequo.core.account.ShopReportReason
import dev.orestegabo.sequo.core.account.ShopReportReceipt
import dev.orestegabo.sequo.core.account.ShopReportRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ShopReportClientTest {
    @Test
    fun sendsAuthenticatedReportForTheSelectedShopAndReadsItsReceipt() = runBlocking {
        val requestId = "d1f6cf31-a549-4cec-802e-9fd15c966f42"
        val createdAt = "2026-12-22T13:00:00Z"
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/api/shop-reports", request.url.encodedPath)
            assertEquals("Bearer synthetic-session", request.headers[HttpHeaders.Authorization])
            val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            assertEquals(
                Json.parseToJsonElement(
                    """{"merchantId":"fixture-shop","reason":"OTHER","details":"Synthetic test report","requestId":"$requestId"}""",
                ).jsonObject,
                Json.parseToJsonElement(body).jsonObject,
            )
            respond(
                """{"id":"fixture-report","createdAt":"$createdAt"}""",
                HttpStatusCode.Created,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val http = HttpClient(engine) {
            expectSuccess = true
            install(ContentNegotiation) { json() }
        }
        val client = ShopReportClient(http)
        try {
            val report = ShopReportRequest("fixture-shop", ShopReportReason.OTHER, "Synthetic test report", requestId)
            assertEquals(ShopReportReceipt("fixture-report", createdAt), client.send("synthetic-session", report))
        } finally {
            client.close()
        }
    }

    @Test
    fun otherRequiresDetailsAndTextCannotExceedTheApiLimit() {
        assertFailsWith<IllegalArgumentException> {
            ShopReportRequest("fixture-shop", ShopReportReason.OTHER, "   ", "fixture-request")
        }
        assertFailsWith<IllegalArgumentException> {
            ShopReportRequest("fixture-shop", ShopReportReason.ORDER_ISSUE, "a".repeat(ShopReportDetailsLimit + 1), "fixture-request")
        }
        ShopReportRequest("fixture-shop", ShopReportReason.UNSAFE_PRODUCT, requestId = "fixture-request")
    }
}
