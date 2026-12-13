package dev.orestegabo.sequo.core.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class AuthSignInAttempt internal constructor(
    internal val deviceId: String,
    internal val previousRefreshToken: String? = null,
) {
    val usesPreviousSessionProof: Boolean get() = previousRefreshToken != null
}

class AuthRepository(
    private val authApiClient: AuthApiClient,
    private val sessionStore: AuthSessionStore,
    private val secureSessionCache: SecureSessionCache,
    private val logger: AuthDebugLogger = AuthDebugLogger,
) {
    private val sessionMutation = Mutex()

    suspend fun prepareSignIn(
        confirmedAccountSwitch: Boolean = false,
        forceFreshRegistration: Boolean = false,
    ): AuthSignInAttempt = sessionMutation.withLock {
        require(confirmedAccountSwitch || !forceFreshRegistration)
        val saved = sessionStore.get()
        if (!confirmedAccountSwitch) return@withLock AuthSignInAttempt(registeredDeviceId(saved))

        val proof = saved?.refreshToken?.takeIf { it.isNotBlank() }
        if (forceFreshRegistration || proof == null) AuthSignInAttempt(freshDeviceId())
        else AuthSignInAttempt(registeredDeviceId(saved), proof)
    }

    suspend fun testAccountsAvailable() = authApiClient.testAccountsAvailable()
    suspend fun loginWithTestAccount(
        username: String,
        password: String,
        attempt: AuthSignInAttempt? = null,
    ): AuthSession = sessionMutation.withLock {
        val signIn = attempt ?: AuthSignInAttempt(registeredDeviceId())
        val session = authApiClient.loginWithTestAccount(username, password, signIn.deviceId, proofFor(signIn))
        saveSignIn(session, signIn.deviceId)
    }

    suspend fun loginWithDemo(accessCode: String): AuthSession = sessionMutation.withLock {
        val deviceId = registeredDeviceId()
        saveSignIn(authApiClient.loginWithDemo(accessCode, deviceId), deviceId)
    }

    suspend fun localFixtureAccounts(): List<LocalFixtureAccount> = authApiClient.localFixtureAccounts()

    suspend fun loginWithLocalFixture(accountKey: String): AuthSession = sessionMutation.withLock {
        val deviceId = registeredDeviceId()
        saveSignIn(authApiClient.loginWithLocalFixture(accountKey, deviceId), deviceId)
    }

    suspend fun loginWithGoogle(idToken: String, attempt: AuthSignInAttempt? = null): AuthSession = sessionMutation.withLock {
        if (idToken.isBlank()) {
            throw GoogleIdTokenMissingException()
        }

        val signIn = attempt ?: AuthSignInAttempt(registeredDeviceId())
        val response = authApiClient.loginWithGoogle(idToken, signIn.deviceId, proofFor(signIn))
        logger.logBackendStatus(response.statusCode)
        saveSignIn(response.session, signIn.deviceId)
    }

    suspend fun appleSignInChallenge(attempt: AuthSignInAttempt? = null): AppleSignInChallenge =
        authApiClient.appleSignInChallenge((attempt ?: prepareSignIn()).deviceId)

    suspend fun loginWithApple(
        idToken: String,
        challengeId: String,
        attempt: AuthSignInAttempt? = null,
    ): AuthSession = sessionMutation.withLock {
        require(idToken.isNotBlank() && challengeId.isNotBlank())
        val signIn = attempt ?: AuthSignInAttempt(registeredDeviceId())
        val session = authApiClient.loginWithApple(idToken, challengeId, signIn.deviceId, proofFor(signIn)).session
        saveSignIn(session, signIn.deviceId)
    }

    internal suspend fun linkAppleToOwner(
        linkToken: String,
        idToken: String,
        challengeId: String,
        attempt: AuthSignInAttempt,
    ): AuthSession = sessionMutation.withLock {
        val session = authApiClient.linkAppleToOwner(linkToken, idToken, challengeId, attempt.deviceId, proofFor(attempt))
        saveSignIn(session, attempt.deviceId)
    }

    suspend fun loginWithFacebook(accessToken: String): AuthSession = sessionMutation.withLock {
        if (accessToken.isBlank()) {
            throw FacebookAccessTokenMissingException()
        }

        val deviceId = registeredDeviceId()
        val response = authApiClient.loginWithFacebook(accessToken, deviceId)
        logger.logBackendStatus(response.statusCode, "Facebook")
        saveSignIn(response.session, deviceId)
    }

    suspend fun signUpWithEmail(email: String, password: String, name: String?): AuthSession = sessionMutation.withLock {
        val response = authApiClient.signUpWithEmail(email = email, password = password, name = name)
        saveSignIn(response.session)
    }

    suspend fun loginWithEmail(email: String, password: String): AuthSession = sessionMutation.withLock {
        val response = authApiClient.loginWithEmail(email = email, password = password)
        saveSignIn(response.session)
    }

    internal suspend fun savedAddresses(): List<SavedDeliveryAddress> {
        val session = checkNotNull(sessionStore.get())
        return authApiClient.savedAddresses(session.accessToken)
    }

    suspend fun currentUser(): CurrentUser? {
        val session = sessionStore.get() ?: return null
        return authApiClient.currentUser(session.accessToken)
    }

    suspend fun restoreSavedSession(): CurrentUser? = sessionMutation.withLock {
        val session = sessionStore.get() ?: return@withLock null

        try {
            val user = try {
                authApiClient.currentUser(session.accessToken)
            } catch (error: AuthApiException) {
                if (error.statusCode != 401) throw error
                val refreshed = refreshAndSave(session.refreshToken, registeredDeviceId(session))
                authApiClient.currentUser(refreshed.accessToken)
            }
            sessionStore.saveRememberedUser(user)
            user
        } catch (error: AuthApiException) {
            if (error.endsLocalSession) clearStoredSession()
            throw error
        }
    }

    suspend fun restoreUnlockedSession(refreshToken: String): CurrentUser = sessionMutation.withLock {
        val saved = sessionStore.get()
        if (!secureSessionCache.hasCurrentRefreshToken(refreshToken) ||
            (saved != null && saved.refreshToken != refreshToken)
        ) {
            throw AuthApiException(409, AuthUserMessage.SessionRestoreFailed)
        }

        try {
            val refreshed = refreshAndSave(refreshToken, registeredDeviceId(saved), recoveringCache = saved == null)
            authApiClient.currentUser(refreshed.accessToken).also { sessionStore.saveRememberedUser(it) }
        } catch (error: AuthApiException) {
            if (error.endsLocalSession) clearStoredSession()
            throw error
        }
    }

    suspend fun getRememberedUser(): CurrentUser? =
        sessionStore.getRememberedUser()

    suspend fun rememberUser(user: CurrentUser) {
        sessionStore.saveRememberedUser(user)
    }

    suspend fun getSavedSession(): AuthSession? =
        sessionStore.get()

    internal suspend fun updateDisplayEmail(account: CurrentUser, email: String): CurrentUser =
        sessionMutation.withLock {
            if (!sessionStore.getRememberedUser().matchesAccount(account)) throw displayEmailSessionUnavailable()
            val session = sessionStore.get() ?: throw displayEmailSessionUnavailable()
            val updated = try {
                authApiClient.updateDisplayEmail(session.accessToken, email)
            } catch (error: DisplayEmailUpdateException) {
                if (error.reason != DisplayEmailUpdateFailure.SessionUnavailable) throw error
                val refreshed = try {
                    refreshAndSave(session.refreshToken, registeredDeviceId(session))
                } catch (refreshError: AuthApiException) {
                    if (!refreshError.endsLocalSession) throw refreshError
                    clearStoredSession()
                    throw displayEmailSessionUnavailable()
                }
                authApiClient.updateDisplayEmail(refreshed.accessToken, email)
            }
            if (!updated.matchesAccount(account)) throw displayEmailSessionUnavailable()
            sessionStore.saveRememberedUser(updated)
            updated
        }

    internal suspend fun adminApprovalAccessToken(account: CurrentUser, rejectedToken: String?): String? =
        sessionMutation.withLock {
            if (!sessionStore.getRememberedUser().matchesAccount(account)) return@withLock null
            val session = sessionStore.get() ?: return@withLock null
            if (session.accessToken != rejectedToken) return@withLock session.accessToken

            try {
                val refreshed = refreshAndSave(session.refreshToken, registeredDeviceId(session))
                val user = authApiClient.currentUser(refreshed.accessToken)
                sessionStore.saveRememberedUser(user)
                refreshed.accessToken.takeIf { user.matchesAccount(account) }
            } catch (error: AuthApiException) {
                if (error.endsLocalSession) clearStoredSession()
                throw error
            }
        }

    suspend fun hasCachedRefreshToken(): Boolean =
        secureSessionCache.hasCachedRefreshToken()

    suspend fun migrateSavedSessionToSecureCache() {
        val session = sessionStore.get() ?: return
        secureSessionCache.cache(session)
    }

    suspend fun unlockCachedSession(promptConfig: BiometricPromptConfig = BiometricPromptConfig()): SecureSessionUnlockResult =
        secureSessionCache.unlockCachedSession(promptConfig)

    internal suspend fun clearLocalSession() = sessionMutation.withLock {
        clearStoredSession()
    }

    suspend fun logout() = sessionMutation.withLock {
        val session = sessionStore.get()
        clearStoredSession()
        if (session != null) {
            try {
                authApiClient.logout(session.refreshToken)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed server logout must not keep this device signed in.
            }
        }
    }

    private suspend fun clearStoredSession() = withContext(NonCancellable) {
        try {
            sessionStore.clear()
        } finally {
            secureSessionCache.clearSession()
        }
    }

    fun close() {
        authApiClient.close()
    }

    private suspend fun registeredDeviceId(): String = registeredDeviceId(sessionStore.get())

    private suspend fun registeredDeviceId(session: AuthSession?): String =
        session?.registeredDeviceId ?: sessionStore.getRegisteredDeviceId() ?: authApiClient.initialDeviceId

    private suspend fun proofFor(attempt: AuthSignInAttempt): String? {
        val expected = attempt.previousRefreshToken ?: return null
        val saved = sessionStore.get()
        return expected.takeIf { it == saved?.refreshToken && attempt.deviceId == registeredDeviceId(saved) }
    }

    private suspend fun refreshAndSave(refreshToken: String, deviceId: String, recoveringCache: Boolean = false): AuthSession {
        val session = authApiClient.refreshSession(refreshToken, deviceId).copy(registeredDeviceId = deviceId)
        withContext(NonCancellable) {
            if (recoveringCache) sessionStore.saveSignIn(session) else sessionStore.save(session)
            updateBiometricCache(session)
        }
        return session
    }

    private suspend fun saveSignIn(session: AuthSession, deviceId: String? = null): AuthSession = withContext(NonCancellable) {
        val registered = session.copy(registeredDeviceId = deviceId)
        sessionStore.saveSignIn(registered)
        updateBiometricCache(registered)
        registered
    }

    private suspend fun updateBiometricCache(session: AuthSession) {
        try {
            secureSessionCache.cache(session)
        } catch (_: Exception) {
            // The primary session is already saved. An old cache must never restore a replaced account.
            runCatching { secureSessionCache.clearSession() }
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun freshDeviceId(): String = "sequo-${Uuid.random()}"
}

private fun CurrentUser?.matchesAccount(account: CurrentUser): Boolean =
    this != null && id == account.id && email.equals(account.email, ignoreCase = true)

private fun displayEmailSessionUnavailable() = DisplayEmailUpdateException(DisplayEmailUpdateFailure.SessionUnavailable)

internal val AuthApiException.endsLocalSession: Boolean
    get() = statusCode == 401 || statusCode == 403

class GoogleIdTokenMissingException : Exception(
    AuthUserMessage.GoogleSignInTemporarilyUnavailable.name,
)

class FacebookAccessTokenMissingException : Exception(
    AuthUserMessage.SocialSignInUnavailable.name,
)

object AuthDebugLogger {
    fun logBackendStatus(statusCode: Int, provider: String = "Google") {
        println("$provider backend login status=$statusCode")
    }
}
