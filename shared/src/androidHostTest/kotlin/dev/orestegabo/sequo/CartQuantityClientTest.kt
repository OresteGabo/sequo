package dev.orestegabo.sequo

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import dev.orestegabo.sequo.core.catalog.*
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.network.createSequoHttpClient
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import dev.orestegabo.sequo.model.ProductOptionSelection
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import kotlin.test.*

class CartQuantityClientTest {
    private fun line(id: String, quantity: Int, option: String) = CartLine(id, CartProduct("same-product", "Shirt"), quantity,
        listOf(ProductOptionSelection("size", setOf(option))), 1000 * quantity, true)

    @Test fun quantitiesResolveByLineIdFromLatestSnapshotWithoutChangingOtherVariants() {
        val first = line("line-small", 1, "S"); val second = line("line-large", 4, "L")
        val before = CartSnapshot(listOf(first, second), 5, 5000)
        assertEquals(2, before.quantityAfter(first.id, 1))
        assertEquals(3, before.quantityAfter(second.id, -1))
        assertEquals(1, before.quantityAfter(first.id, -1))
        val refreshed = before.copy(items = listOf(second, first.copy(quantity = 2)))
        assertEquals(3, refreshed.quantityAfter(first.id, 1)) // queued tap sees current quantity, even if response order changes
        assertNull(refreshed.quantityAfter("removed-line", 1))
        assertEquals(99, before.copy(items = listOf(first.copy(quantity = 99))).quantityAfter(first.id, 1))
        assertFailsWith<IllegalArgumentException> { before.quantityAfter(first.id, 10) }
        assertEquals(4, second.quantity)
    }

    @Test fun updateRequestTargetsExactLineAndSendsOnlyQuantity() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var path: String? = null; var body: JsonObject? = null; var authorization: String? = null
        server.createContext("/api/cart/items/") { exchange ->
            path = exchange.requestURI.path
            authorization = exchange.requestHeaders.getFirst("Authorization")
            body = Json.parseToJsonElement(exchange.requestBody.readBytes().decodeToString()).jsonObject
            val bytes = """{"items":[],"totalItems":0,"subtotalCfa":0}""".toByteArray()
            exchange.responseHeaders.set("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong()); exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val client = CartApiClient(createSequoHttpClient("http://127.0.0.1:${server.address.port}"))
        try {
            client.setQuantity("fixture-token", "line-large", 5)
            assertEquals("/api/cart/items/line-large/quantity", path)
            assertEquals("Bearer fixture-token", authorization)
            assertEquals(setOf("quantity"), body!!.keys)
            assertEquals(5, body!!["quantity"]!!.jsonPrimitive.int)
        } finally { client.close(); server.stop(0) }
    }

    @Test fun saveForLaterKeepsTheConfiguredLineSeparateFromTheActiveSubtotal() = runBlocking {
        val active = line("line-small", 1, "S")
        val saved = line("line-large", 4, "L")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val updates = mutableListOf<Pair<String, JsonObject>>()
        server.createContext("/api/cart/items/line-large/saved-for-later") { exchange ->
            val body = Json.parseToJsonElement(exchange.requestBody.readBytes().decodeToString()).jsonObject
            updates += exchange.requestMethod to body
            val snapshot = if (body.getValue("savedForLater").jsonPrimitive.boolean) {
                CartSnapshot(listOf(active), 1, 1000, listOf(saved))
            } else {
                CartSnapshot(listOf(active, saved), 5, 5000)
            }
            val bytes = Json.encodeToString(CartSnapshot.serializer(), snapshot).encodeToByteArray()
            exchange.responseHeaders.set("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val client = CartApiClient(createSequoHttpClient("http://127.0.0.1:${server.address.port}"))
        try {
            val setAside = client.setSavedForLater("fixture-token", listOf(saved.id), true)
            assertEquals(listOf(active), setAside.items)
            assertEquals(listOf(saved), setAside.savedItems)
            assertEquals(1000, setAside.subtotalCfa)
            assertNull(setAside.findLine(saved.product.id, saved.selections))
            assertEquals(saved, setAside.findLine(saved.product.id, saved.selections, includeSaved = true))

            val restored = client.setSavedForLater("fixture-token", saved.id, false)
            assertEquals(listOf(active, saved), restored.items)
            assertTrue(restored.savedItems.isEmpty())
            assertEquals(listOf(true, false).map { "PUT" to buildJsonObject { put("savedForLater", it) } }, updates)
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test fun relayBlockReasonUsesServerRestrictionsAndSupportsOlderCartResponses() {
        val line = defaultNetworkJson.decodeFromString<CartLine>(
            """{"id":"line-1","product":{"id":"grocery-1","name":"Rice","category":"GROCERY"},
                "quantity":1,"selections":[],"lineTotalCfa":1000,"available":true}""",
        )
        assertEquals("FOOD_OR_GROCERY", line.relayBlockReason)
        assertEquals("SERVER_RULE", line.copy(relayRestriction = "SERVER_RULE").relayBlockReason)

        val categories = mapOf(
            "food" to "FOOD_OR_GROCERY",
            "perishable" to "PERISHABLE",
            "sensitive" to "SENSITIVE",
            "pharmacy" to "SENSITIVE",
            "electronics" to null,
            null to null,
        )
        for ((category, reason) in categories) {
            assertEquals(reason, line.copy(product = line.product.copy(category = category)).relayBlockReason)
        }
    }

    @Test fun missingBatchSaveEndpointIsReportedWithoutAttemptingIndividualWrites() = runBlocking {
        val paths = mutableListOf<String>()
        val batches = mutableListOf<JsonObject>()
        var responseStatus = 404
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/cart/items/") { exchange ->
            paths += exchange.requestURI.path
            batches += Json.parseToJsonElement(exchange.requestBody.readBytes().decodeToString()).jsonObject
            exchange.sendResponseHeaders(responseStatus, -1)
            exchange.close()
        }
        server.start()
        val client = CartApiClient(createSequoHttpClient("http://127.0.0.1:${server.address.port}"))
        try {
            val ids = listOf("line-small", "line-large")
            for (status in listOf(404, 405)) {
                responseStatus = status
                val failure = assertFailsWith<CartBatchSaveUnavailable> {
                    client.setSavedForLater("fixture-token", ids, true)
                }
                assertEquals(status, (failure.cause as SequoApiException).statusCode)
            }
            responseStatus = 403
            val denied = assertFailsWith<SequoApiException> {
                client.setSavedForLater("fixture-token", ids, true)
            }
            assertEquals(403, denied.statusCode)
            assertEquals(List(3) { "/api/cart/items/saved-for-later" }, paths)
            assertEquals(List(3) {
                buildJsonObject {
                    put("itemIds", buildJsonArray { ids.forEach { add(it) } })
                    put("savedForLater", true)
                }
            }, batches)
        } finally {
            client.close()
            server.stop(0)
        }
    }
}
