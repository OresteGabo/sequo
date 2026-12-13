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
import dev.orestegabo.sequo.core.auth.SecureTokenStorage
import dev.orestegabo.sequo.core.auth.endsLocalSession
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CustomerSessionInvalidationTest {
    @Test
    fun acceptedDeletionClearsLocalCredentialsWithoutCallingRevokedServerSession() = runBlocking {
        CachedSession { error("Local sign-out must not make an HTTP request") }.use { fixture ->
            fixture.repository.clearLocalSession()
            assertNull(fixture.repository.getSavedSession())
            assertNull(fixture.repository.getRememberedUser())
            assertFalse(fixture.repository.hasCachedRefreshToken())
        }
    }

    @Test
    fun revokedSessionClearsAccessRefreshAndRememberedAccount() = runBlocking {
        val requests = mutableListOf<String>()
        CachedSession { path ->
            requests += path
            when (path) {
                "/api/auth/me" -> 401
                "/api/auth/refresh" -> 403
                else -> error("Unexpected session request: $path")
            }
        }.use { fixture ->
            val error = assertFailsWith<AuthApiException> { fixture.repository.restoreSavedSession() }
            assertTrue(error.endsLocalSession)
            assertEquals(listOf("/api/auth/me", "/api/auth/refresh"), requests)
            assertNull(fixture.repository.getSavedSession())
            assertNull(fixture.repository.getRememberedUser())
            assertFalse(fixture.repository.hasCachedRefreshToken())
        }
    }

    @Test
    fun temporaryFailureDoesNotDiscardSavedCredentials() = runBlocking {
        CachedSession { 503 }.use { fixture ->
            val error = assertFailsWith<AuthApiException> { fixture.repository.restoreSavedSession() }
            assertFalse(error.endsLocalSession)
            assertEquals("access", fixture.repository.getSavedSession()?.accessToken)
            assertEquals("test-customer", fixture.repository.getRememberedUser()?.id)
            assertTrue(fixture.repository.hasCachedRefreshToken())
        }
    }

    @Test
    fun adminApprovalNeverUsesCredentialsForADifferentProfileOrEmail() = runBlocking {
        CachedSession { error("Matching the stored account must not make an HTTP request") }.use { fixture ->
            val account = checkNotNull(fixture.repository.getRememberedUser()).copy(email = "staff@example.test")
            fixture.repository.rememberUser(account)
            assertTrue(fixture.repository.adminApprovalAccessToken(account, rejectedToken = null) != null)
            assertNull(fixture.repository.adminApprovalAccessToken(account.copy(email = "other@example.test"), rejectedToken = null))
            fixture.repository.rememberUser(account.copy(id = "different-account"))
            assertNull(fixture.repository.adminApprovalAccessToken(account, rejectedToken = "access"))
        }
    }

    private class CachedSession(responseStatus: (String) -> Int) : AutoCloseable {
        private val store = object : AuthSessionStore {
            var session: AuthSession? = AuthSession("access", "refresh", 3600)
            var user: CurrentUser? = CurrentUser(id = "test-customer", provider = "GOOGLE", status = "ACTIVE")
            override suspend fun save(session: AuthSession) { this.session = session }
            override suspend fun get() = session
            override suspend fun saveRememberedUser(user: CurrentUser) { this.user = user }
            override suspend fun getRememberedUser() = user
            override suspend fun clear() { session = null; user = null }
        }
        private val secure = object : SecureTokenStorage {
            var token: String? = "refresh"
            override suspend fun saveRefreshToken(token: String) { this.token = token }
            override suspend fun getRefreshToken() = token
            override suspend fun clearSession() { token = null }
        }
        private val biometric = object : BiometricAuthenticator {
            override val availability = BiometricAvailability.NotSupported
            override suspend fun authenticate(config: BiometricPromptConfig) = BiometricAuthResult.Cancelled
        }
        private val http = HttpClient(MockEngine { request ->
            val status = responseStatus(request.url.encodedPath)
            throw SequoApiException(status, null, "Mock auth rejection")
        }) {
            install(ContentNegotiation) { json(defaultNetworkJson) }
        }
        val repository = AuthRepository(
            AuthApiClient("http://127.0.0.1", http, { "device" }, "LOCAL_FIXTURE"),
            store,
            SecureSessionCache(secure, biometric),
        )

        override fun close() = repository.close()
    }
}
