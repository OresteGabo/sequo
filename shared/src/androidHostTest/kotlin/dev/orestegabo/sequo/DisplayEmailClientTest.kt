package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.auth.AuthApiClient
import dev.orestegabo.sequo.core.auth.AuthRepository
import dev.orestegabo.sequo.core.auth.AuthSession
import dev.orestegabo.sequo.core.auth.AuthSessionStore
import dev.orestegabo.sequo.core.auth.BiometricAuthResult
import dev.orestegabo.sequo.core.auth.BiometricAuthenticator
import dev.orestegabo.sequo.core.auth.BiometricAvailability
import dev.orestegabo.sequo.core.auth.BiometricPromptConfig
import dev.orestegabo.sequo.core.auth.CurrentUser
import dev.orestegabo.sequo.core.auth.DisplayEmailUpdateException
import dev.orestegabo.sequo.core.auth.DisplayEmailUpdateFailure
import dev.orestegabo.sequo.core.auth.SecureSessionCache
import dev.orestegabo.sequo.core.auth.SecureTokenStorage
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

class DisplayEmailClientTest {
    @Test
    fun usesTheExistingEmailWhenAnOlderServerOmitsThePreference() {
        val account = defaultNetworkJson.decodeFromString<CurrentUser>(ProfileJson)
        assertEquals(IdentityEmail, account.emailForDisplay)
        assertFalse(account.canEditDisplayEmail)
    }

    @Test
    fun savesThePreferredSpellingWithoutChangingTheSignedInIdentity() = runBlocking {
        Fixture(MockEngine { request ->
            assertEquals(HttpMethod.Put, request.method)
            assertEquals("/api/auth/me/display-email", request.url.encodedPath)
            assertTrue(request.headers[HttpHeaders.Authorization] == "Bearer fixture-access")
            val payload = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            assertEquals("""{"displayEmail":"$PreferredEmail"}""", payload)
            respond(UpdatedProfileJson, headers = JsonHeaders)
        }).use { fixture ->
            val updated = fixture.repository.updateDisplayEmail(fixture.account, PreferredEmail)
            assertEquals(PreferredEmail, updated.emailForDisplay)
            assertEquals(IdentityEmail, updated.email)
            assertEquals(fixture.account.id, updated.id)
            assertTrue(updated.canEditDisplayEmail)
            assertEquals(updated, fixture.repository.getRememberedUser())
            assertTrue(fixture.repository.adminApprovalAccessToken(fixture.account, rejectedToken = null) != null)
        }
    }

    @Test
    fun anAddressForAnotherMailboxLeavesTheRememberedProfileAlone() = runBlocking {
        Fixture(MockEngine {
            respond("""{"code":"display_email_not_equivalent"}""", HttpStatusCode.BadRequest, JsonHeaders)
        }).use { fixture ->
            val error = assertFailsWith<DisplayEmailUpdateException> {
                fixture.repository.updateDisplayEmail(fixture.account, "different@gmail.com")
            }
            assertEquals(DisplayEmailUpdateFailure.DifferentMailbox, error.reason)
            assertEquals(fixture.account, fixture.repository.getRememberedUser())
        }
    }

    @Test
    fun anOldProfileCannotUpdateTheNewlySignedInAccount() = runBlocking {
        Fixture(MockEngine { error("A changed account must not send a profile update.") }).use { fixture ->
            fixture.repository.rememberUser(fixture.account.copy(id = "new-account"))
            val error = assertFailsWith<DisplayEmailUpdateException> {
                fixture.repository.updateDisplayEmail(fixture.account, PreferredEmail)
            }
            assertEquals(DisplayEmailUpdateFailure.SessionUnavailable, error.reason)
            assertEquals("new-account", fixture.repository.getRememberedUser()?.id)
        }
    }

    @Test
    fun anExpiredAccessTokenRefreshesOnceAndRetriesTheProfileUpdate() = runBlocking {
        val requests = mutableListOf<String>()
        Fixture(MockEngine { request ->
            val path = request.url.encodedPath
            requests.add(path)
            when {
                path == "/api/auth/refresh" -> respond(
                    """{"accessToken":"fixture-new-access","refreshToken":"fixture-new-refresh","expiresIn":3600}""",
                    headers = JsonHeaders,
                )
                requests.size == 1 -> respond("{}", HttpStatusCode.Unauthorized, JsonHeaders)
                else -> {
                    assertTrue(request.headers[HttpHeaders.Authorization] == "Bearer fixture-new-access")
                    respond(UpdatedProfileJson, headers = JsonHeaders)
                }
            }
        }).use { fixture ->
            val updated = fixture.repository.updateDisplayEmail(fixture.account, PreferredEmail)
            assertEquals(PreferredEmail, updated.emailForDisplay)
            assertEquals(
                listOf("/api/auth/me/display-email", "/api/auth/refresh", "/api/auth/me/display-email"),
                requests,
            )
        }
    }

    private class Fixture(engine: MockEngine) : AutoCloseable {
        val account = defaultNetworkJson.decodeFromString<CurrentUser>(ProfileJson)
        private val store = object : AuthSessionStore {
            var session: AuthSession? = AuthSession("fixture-access", "fixture-refresh", 3600)
            var remembered: CurrentUser? = account
            override suspend fun save(session: AuthSession) { this.session = session }
            override suspend fun get() = session
            override suspend fun saveRememberedUser(user: CurrentUser) { remembered = user }
            override suspend fun getRememberedUser() = remembered
            override suspend fun clear() { session = null; remembered = null }
        }
        private val secure = object : SecureTokenStorage {
            override suspend fun saveRefreshToken(token: String) = Unit
            override suspend fun getRefreshToken(): String? = null
            override suspend fun clearSession() = Unit
        }
        private val biometric = object : BiometricAuthenticator {
            override val availability = BiometricAvailability.NotSupported
            override suspend fun authenticate(config: BiometricPromptConfig) = BiometricAuthResult.Cancelled
        }
        private val http = HttpClient(engine) {
            expectSuccess = true
            install(ContentNegotiation) { json(defaultNetworkJson) }
        }
        val repository = AuthRepository(
            AuthApiClient("http://127.0.0.1", http, { "device" }, "LOCAL_FIXTURE"),
            store,
            SecureSessionCache(secure, biometric),
        )

        override fun close() = repository.close()
    }

    private companion object {
        const val IdentityEmail = "sampleowner@gmail.com"
        const val PreferredEmail = "sample.owner@gmail.com"
        const val ProfileFields = """"id":"profile-1","provider":"GOOGLE","status":"ACTIVE","email":"$IdentityEmail""""
        const val ProfileJson = """{$ProfileFields}"""
        const val UpdatedProfileJson = """{$ProfileFields,"displayEmail":"$PreferredEmail","canEditDisplayEmail":true}"""
        val JsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
