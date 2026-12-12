package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.auth.AuthApiClient
import dev.orestegabo.sequo.core.auth.AuthApiException
import dev.orestegabo.sequo.core.auth.AuthRepository
import dev.orestegabo.sequo.core.auth.AuthSession
import dev.orestegabo.sequo.core.auth.AuthSessionStore
import dev.orestegabo.sequo.core.auth.BiometricAuthResult
import dev.orestegabo.sequo.core.auth.BiometricAuthenticator
import dev.orestegabo.sequo.core.auth.BiometricAvailability
import dev.orestegabo.sequo.core.auth.BiometricPromptConfig
import dev.orestegabo.sequo.core.auth.CurrentUser
import dev.orestegabo.sequo.core.auth.SecureSessionCache
import dev.orestegabo.sequo.core.auth.SecureSessionUnlockResult
import dev.orestegabo.sequo.core.auth.SecureTokenStorage
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CustomerAccountSwitchTest {
    @Test
    fun conflictPreservesExistingAccountAndOnlyConfirmedRetrySendsProof() = runBlocking {
        var requests = 0
        val engine = MockEngine { request ->
            assertEquals("/api/auth/social/GOOGLE", request.url.encodedPath)
            val device = request.jsonBody().getValue("device").jsonObject
            assertEquals("previous-device", device.getValue("deviceId").jsonPrimitive.content)
            assertEquals("SEQUO_APP", device.getValue("appSource").jsonPrimitive.content)
            if (++requests == 1) {
                assertNull(device["previousRefreshToken"])
                throw SequoApiException(409, """{"code":"device_session_conflict"}""", "Mock conflict")
            }
            assertEquals("previous-refresh", device.getValue("previousRefreshToken").jsonPrimitive.content)
            respond(sessionResponse, headers = jsonHeaders)
        }

        Fixture(engine).use { fixture ->
            val initial = fixture.repository.prepareSignIn()
            assertFalse(initial.usesPreviousSessionProof)
            val conflict = assertFailsWith<AuthApiException> {
                fixture.repository.loginWithGoogle("fixture-google-token", attempt = initial)
            }
            assertTrue(conflict.isDeviceSessionConflict)
            assertEquals("previous-access", fixture.store.session?.accessToken)
            assertEquals("previous-account", fixture.store.remembered?.id)
            assertEquals("previous-refresh", fixture.cachedToken)

            val confirmed = fixture.repository.prepareSignIn(confirmedAccountSwitch = true)
            assertTrue(confirmed.usesPreviousSessionProof)
            fixture.repository.loginWithGoogle("fixture-google-token", attempt = confirmed)
            assertEquals("previous-device", fixture.store.registration)
            assertEquals("new-access", fixture.store.session?.accessToken)
            assertEquals("new-refresh", fixture.cachedToken)
            assertNull(fixture.store.remembered)
            assertEquals(2, requests)
        }
    }

    @Test
    fun freshAppleRegistrationIsSharedByItsChallengeAndLoginAndSurvivesSignOut() = runBlocking {
        var appleDevice: String? = null
        val engine = MockEngine { request ->
            val body = request.jsonBody()
            when (request.url.encodedPath) {
                "/api/auth/apple/challenge" -> {
                    appleDevice = body.getValue("deviceId").jsonPrimitive.content
                    assertNotEquals("previous-device", appleDevice)
                    assertNull(body["previousRefreshToken"])
                    respond("""{"challengeId":"fixture-challenge","nonce":"fixture-nonce"}""", headers = jsonHeaders)
                }
                "/api/auth/social/APPLE" -> {
                    assertEquals("fixture-challenge", body.getValue("challengeId").jsonPrimitive.content)
                    val device = body.getValue("device").jsonObject
                    assertEquals(appleDevice, device.getValue("deviceId").jsonPrimitive.content)
                    assertNull(device["previousRefreshToken"])
                    respond(sessionResponse, headers = jsonHeaders)
                }
                "/api/auth/logout" -> respond("{}", headers = jsonHeaders)
                else -> error("Unexpected auth route")
            }
        }

        Fixture(engine).use { fixture ->
            fixture.store.session = null
            val confirmed = fixture.repository.prepareSignIn(confirmedAccountSwitch = true)
            assertFalse(confirmed.usesPreviousSessionProof)
            assertEquals("previous-refresh", fixture.cachedToken)
            val challenge = fixture.repository.appleSignInChallenge(confirmed)
            assertEquals("previous-device", fixture.store.registration)
            fixture.repository.loginWithApple("fixture-apple-token", challenge.challengeId, attempt = confirmed)
            assertEquals(appleDevice, fixture.store.session?.registeredDeviceId)
            assertEquals(appleDevice, fixture.store.registration)
            fixture.repository.logout()
            assertEquals(appleDevice, fixture.repository.prepareSignIn().deviceId)
            assertNull(fixture.store.session)
            assertNull(fixture.cachedToken)
        }
    }

    @Test
    fun biometricUnlockRefreshesAnOrphanedCacheWithItsPersistedRegistration() = runBlocking {
        val requests = mutableListOf<String>()
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            requests += path
            when (path) {
                "/api/auth/refresh" -> {
                    val body = request.jsonBody()
                    assertEquals("previous-device", body.getValue("deviceId").jsonPrimitive.content)
                    assertEquals("previous-refresh", body.getValue("refreshToken").jsonPrimitive.content)
                    respond(sessionResponse, headers = jsonHeaders)
                }
                "/api/auth/me" -> respond(
                    """{"id":"restored-account","provider":"GOOGLE","status":"ACTIVE"}""",
                    headers = jsonHeaders,
                )
                else -> error("Unexpected auth route")
            }
        }

        Fixture(engine).use { fixture ->
            fixture.store.session = null
            val error = assertFailsWith<AuthApiException> { fixture.repository.restoreUnlockedSession("stale-token") }
            assertFalse(error.isDeviceSessionConflict)
            assertTrue(requests.isEmpty())
            val unlocked = fixture.repository.unlockCachedSession() as SecureSessionUnlockResult.Unlocked
            val user = fixture.repository.restoreUnlockedSession(unlocked.refreshToken)
            assertEquals("restored-account", user.id)
            assertEquals(user, fixture.store.remembered)
            assertEquals("new-refresh", fixture.cachedToken)
            assertEquals(listOf("/api/auth/refresh", "/api/auth/me"), requests)
        }
    }

    @Test
    fun scopedTestLoginReadsOnlyStructuredConflict() = runBlocking {
        var requests = 0
        val engine = MockEngine { request ->
            assertEquals("/api/auth/test-accounts/session", request.url.encodedPath)
            val device = request.jsonBody().getValue("device").jsonObject
            if (++requests == 1) {
                assertNull(device["previousRefreshToken"])
                respond("""{"code":"device_session_conflict"}""", HttpStatusCode.Conflict, jsonHeaders)
            } else {
                assertEquals("previous-refresh", device.getValue("previousRefreshToken").jsonPrimitive.content)
                throw SequoApiException(500, """{"code":"device_session_conflict"}""", "Legacy API failure")
            }
        }

        Fixture(engine).use { fixture ->
            assertTrue(assertFailsWith<AuthApiException> {
                fixture.repository.loginWithTestAccount("fixture-customer", "fixture-password")
            }.isDeviceSessionConflict)
            val confirmed = fixture.repository.prepareSignIn(confirmedAccountSwitch = true)
            assertEquals(500, assertFailsWith<SequoApiException> {
                fixture.repository.loginWithTestAccount("fixture-customer", "fixture-password", attempt = confirmed)
            }.statusCode)
            assertEquals("previous-access", fixture.store.session?.accessToken)
            assertEquals("previous-account", fixture.store.remembered?.id)
        }
    }

    private class Fixture(engine: MockEngine) : AutoCloseable {
        val store = MemoryStore()
        var cachedToken: String? = "previous-refresh"
        private val secure = object : SecureTokenStorage {
            override suspend fun saveRefreshToken(token: String) { cachedToken = token }
            override suspend fun getRefreshToken() = cachedToken
            override suspend fun clearSession() { cachedToken = null }
        }
        private val biometric = object : BiometricAuthenticator {
            override val availability = BiometricAvailability.Available
            override suspend fun authenticate(config: BiometricPromptConfig) = BiometricAuthResult.Success
        }
        private val httpClient = HttpClient(engine) {
            defaultRequest { contentType(ContentType.Application.Json) }
            install(ContentNegotiation) { json(defaultNetworkJson) }
        }
        val repository = AuthRepository(
            AuthApiClient("http://127.0.0.1", httpClient, { "bootstrap-device" }, "LOCAL_FIXTURE"),
            store,
            SecureSessionCache(secure, biometric),
        )

        override fun close() = repository.close()
    }

    private class MemoryStore : AuthSessionStore {
        var session: AuthSession? = AuthSession("previous-access", "previous-refresh", 3600, "previous-device")
        var registration: String? = "previous-device"
        var remembered: CurrentUser? = CurrentUser(id = "previous-account", provider = "GOOGLE", status = "ACTIVE")

        override suspend fun save(session: AuthSession) {
            this.session = session
            session.registeredDeviceId?.let { registration = it }
        }
        override suspend fun saveSignIn(session: AuthSession) {
            save(session)
            remembered = null
        }
        override suspend fun get() = session
        override suspend fun getRegisteredDeviceId() = registration
        override suspend fun saveRememberedUser(user: CurrentUser) { remembered = user }
        override suspend fun getRememberedUser() = remembered
        override suspend fun clear() { session = null; remembered = null }
    }

    private fun HttpRequestData.jsonBody() = defaultNetworkJson.parseToJsonElement((body as TextContent).text).jsonObject

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val sessionResponse = """{"accessToken":"new-access","refreshToken":"new-refresh","expiresIn":3600}"""
}
