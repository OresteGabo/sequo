package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.auth.AuthApiClient
import dev.orestegabo.sequo.core.auth.AuthApiException
import dev.orestegabo.sequo.core.auth.AuthUserMessage
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppleSignInClientTest {
    @Test fun sendsChallengeAndIdentityTokenToAppleEndpointWithDeviceBinding() = runBlocking {
        val calls = mutableListOf<Pair<String, String>>()
        val client = HttpClient(MockEngine { request ->
            calls += request.url.encodedPath to (request.body as TextContent).text
            val body = if (request.url.encodedPath.endsWith("/challenge")) {
                """{"challengeId":"challenge-test","nonce":"server-nonce"}"""
            } else {
                """{"accessToken":"access","refreshToken":"refresh","expiresIn":3600}"""
            }
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }) { install(ContentNegotiation) { json() } }
        try {
            val api = AuthApiClient(baseUrl = "https://example.test", httpClient = client, deviceIdProvider = { "device-test" })
            val challenge = api.appleSignInChallenge()
            assertEquals("server-nonce", challenge.nonce)
            assertEquals("access", api.loginWithApple("apple-id-token", challenge.challengeId).session.accessToken)
            assertEquals(listOf("/api/auth/apple/challenge", "/api/auth/social/APPLE"), calls.map { it.first })
            val payload = Json.parseToJsonElement(calls.last().second).jsonObject
            assertEquals("apple-id-token", payload.getValue("token").jsonPrimitive.content)
            assertEquals("challenge-test", payload.getValue("challengeId").jsonPrimitive.content)
            assertEquals("device-test", payload.getValue("device").jsonObject.getValue("deviceId").jsonPrimitive.content)
            assertEquals("SEQUO_APP", payload.getValue("device").jsonObject.getValue("appSource").jsonPrimitive.content)
        } finally { client.close() }
    }

    @Test
    fun sendsOwnerLinkProofAndAppleChallengeForTheSameCustomerInstallation() = runBlocking {
        val headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val client = HttpClient(MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/api/auth/apple/link", request.url.encodedPath)
            assertNull(request.url.parameters["linkToken"])
            assertNull(request.headers[HttpHeaders.Authorization])
            val payload = Json.parseToJsonElement((request.body as TextContent).text).jsonObject
            assertTrue(payload.getValue("token").jsonPrimitive.content == "fixture-apple-credential")
            assertTrue(payload.getValue("linkToken").jsonPrimitive.content == "a".repeat(43))
            assertEquals("fixture-challenge", payload.getValue("challengeId").jsonPrimitive.content)
            val device = payload.getValue("device").jsonObject
            assertEquals("fixture-device", device.getValue("deviceId").jsonPrimitive.content)
            assertEquals("SEQUO_APP", device.getValue("appSource").jsonPrimitive.content)
            assertTrue(device.getValue("previousRefreshToken").jsonPrimitive.content == "fixture-previous-proof")
            respond("""{"accessToken":"fixture-access","refreshToken":"fixture-refresh","expiresIn":900}""", headers = headers)
        }) {
            expectSuccess = true
            install(ContentNegotiation) { json() }
        }
        try {
            val api = AuthApiClient(baseUrl = "https://example.test", httpClient = client, deviceIdProvider = { "initial-device" })
            val session = api.linkAppleToOwner(
                "a".repeat(43), "fixture-apple-credential", "fixture-challenge", "fixture-device", "fixture-previous-proof",
            )
            assertTrue(session.accessToken == "fixture-access")
        } finally {
            client.close()
        }
    }

    @Test
    fun reportsSafeOwnerLinkErrorsAndPreservesTheExistingDeviceSwitchConfirmation() = runBlocking {
        val cases = listOf(
            Triple(HttpStatusCode.Unauthorized, "apple_link_invalid", AuthUserMessage.OwnerAppleLinkExpired),
            Triple(HttpStatusCode.Unauthorized, "apple_link_denied", AuthUserMessage.OwnerAppleLinkDenied),
            Triple(HttpStatusCode.Conflict, "apple_link_email_mismatch", AuthUserMessage.OwnerAppleLinkEmailMismatch),
            Triple(HttpStatusCode.Conflict, "apple_link_already_linked", AuthUserMessage.OwnerAppleLinkAlreadyLinked),
            Triple(HttpStatusCode.Conflict, "device_session_conflict", AuthUserMessage.AuthenticationUnavailable),
        )
        val responses = ArrayDeque(cases)
        val headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        val client = HttpClient(MockEngine {
            val (status, code, _) = responses.removeFirst()
            respond("""{"code":"$code","message":"fixture server detail"}""", status, headers)
        }) {
            expectSuccess = true
            install(ContentNegotiation) { json() }
        }
        try {
            val api = AuthApiClient(baseUrl = "https://example.test", httpClient = client, deviceIdProvider = { "fixture-device" })
            cases.forEach { (_, code, expectedMessage) ->
                val error = assertFailsWith<AuthApiException> {
                    api.linkAppleToOwner("a".repeat(43), "fixture-apple-credential", "fixture-challenge", "fixture-device", null)
                }
                assertEquals(expectedMessage, error.userMessage)
                assertEquals(code == "device_session_conflict", error.isDeviceSessionConflict)
                assertNull(error.cause)
            }
        } finally {
            client.close()
        }
    }
}
