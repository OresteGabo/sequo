package dev.orestegabo.sequo.core.auth

import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.network.createSequoHttpClient
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.SerialName

class AuthApiClient(
    private val baseUrl: String = NetworkConfig.BaseUrl,
    private val httpClient: HttpClient = createSequoHttpClient(baseUrl),
    private val deviceIdProvider: () -> String,
    private val environment: String = NetworkConfig.Environment,
) {
    internal val initialDeviceId: String get() = deviceIdProvider()

    suspend fun testAccountsAvailable(): Boolean = httpClient.get("${baseUrl.trimEnd('/')}/api/auth/test-accounts").body<TestCapability>().enabled
    suspend fun loginWithTestAccount(
        username: String,
        password: String,
        deviceId: String = initialDeviceId,
        previousRefreshToken: String? = null,
    ): AuthSession {
        val response = try {
            httpClient.post("${baseUrl.trimEnd('/')}/api/auth/test-accounts/session") {
                setBody(TestLoginRequest(username, password, "CUSTOMER", DeviceRequest(deviceId, AppSource.SequoApp, previousRefreshToken)))
            }
        } catch (error: SequoApiException) {
            throw deviceSessionConflict(error.statusCode, error.responseBody) ?: error
        }
        if (response.status.value == 409) {
            deviceSessionConflict(response.status.value, response.bodyAsText())?.let { throw it }
        }
        return response.body()
    }

    suspend fun loginWithDemo(accessCode: String, deviceId: String = initialDeviceId): AuthSession {
        check(environment == "DEMO") { "Demo sign-in is unavailable in this build." }
        return httpClient.post("${baseUrl.trimEnd('/')}/api/auth/demo/session") {
            setBody(DemoSessionRequest(accessCode.trim(), deviceId))
        }.body()
    }

    suspend fun localFixtureAccounts(): List<LocalFixtureAccount> {
        if (!allowsLocalFixtureAccess(environment, baseUrl)) return emptyList()
        val access = httpClient.get("${baseUrl.trimEnd('/')}/api/auth/development-access") {
            url.parameters.append("appSource", "SEQUO_APP")
        }.body<LocalFixtureAccess>()
        return if (access.enabled && access.mode == "LOCAL_FIXTURE") access.accounts else emptyList()
    }

    suspend fun loginWithLocalFixture(accountKey: String, deviceId: String = initialDeviceId): AuthSession {
        check(allowsLocalFixtureAccess(environment, baseUrl)) { "Local practice access is unavailable." }
        check(localFixtureAccounts().any { it.key == accountKey }) { "Practice account is unavailable." }
        return httpClient.post("${baseUrl.trimEnd('/')}/api/auth/development-session") {
            headers.append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody(LocalFixtureSessionRequest(appSource = "SEQUO_APP", accountKey = accountKey, deviceId = deviceId))
        }.body()
    }

    suspend fun loginWithGoogle(
        idToken: String,
        deviceId: String = initialDeviceId,
        previousRefreshToken: String? = null,
    ): AuthApiResponse = loginWithSocialToken(SocialLoginProvider.Google, idToken, deviceId, previousRefreshToken)

    suspend fun loginWithFacebook(accessToken: String, deviceId: String = initialDeviceId): AuthApiResponse =
        loginWithSocialToken(SocialLoginProvider.Facebook, accessToken, deviceId)

    suspend fun appleSignInChallenge(deviceId: String = initialDeviceId): AppleSignInChallenge =
        httpClient.post("${baseUrl.trimEnd('/')}/api/auth/apple/challenge") {
            headers.append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody(DeviceRequest(deviceId, AppSource.SequoApp))
        }.body()

    suspend fun loginWithApple(
        idToken: String,
        challengeId: String,
        deviceId: String = initialDeviceId,
        previousRefreshToken: String? = null,
    ): AuthApiResponse = loginWithSocialToken(SocialLoginProvider.Apple, idToken, deviceId, previousRefreshToken, challengeId)

    internal suspend fun linkAppleToOwner(
        linkToken: String,
        idToken: String,
        challengeId: String,
        deviceId: String,
        previousRefreshToken: String?,
    ): AuthSession {
        val response = httpClient.post("${baseUrl.trimEnd('/')}/api/auth/apple/link") {
            expectSuccess = false
            contentType(ContentType.Application.Json)
            setBody(
                OwnerAppleLinkRequest(
                    linkToken = linkToken,
                    token = idToken,
                    challengeId = challengeId,
                    device = DeviceRequest(deviceId, AppSource.SequoApp, previousRefreshToken),
                )
            )
        }
        if (response.status.isSuccess()) return response.body()
        val status = response.status.value
        val body = response.bodyAsText()
        deviceSessionConflict(status, body)?.let { throw it }
        val errorCode = runCatching { defaultNetworkJson.decodeFromString<AuthErrorResponse>(body).code }.getOrNull()
        val message = when (errorCode) {
            "apple_link_invalid" -> AuthUserMessage.OwnerAppleLinkExpired
            "apple_link_denied", "invalid_request" -> AuthUserMessage.OwnerAppleLinkDenied
            "apple_link_email_mismatch" -> AuthUserMessage.OwnerAppleLinkEmailMismatch
            "apple_link_already_linked" -> AuthUserMessage.OwnerAppleLinkAlreadyLinked
            else -> if (status == 429) AuthUserMessage.TooManyAttempts else AuthUserMessage.AuthenticationUnavailable
        }
        throw AuthApiException(status, message)
    }

    private suspend fun loginWithSocialToken(
        provider: SocialLoginProvider,
        token: String,
        deviceId: String,
        previousRefreshToken: String? = null,
        challengeId: String? = null,
    ): AuthApiResponse {
        val response = try {
            httpClient.post("${baseUrl.trimEnd('/')}/api/auth/social/${provider.wireName}") {
                headers.append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                setBody(
                    SocialLoginRequest(
                        token = token,
                        challengeId = challengeId,
                        device = DeviceRequest(
                            deviceId = deviceId,
                            appSource = AppSource.SequoApp,
                            previousRefreshToken = previousRefreshToken,
                        ),
                    ),
                )
            }
        } catch (error: SequoApiException) {
            throw deviceSessionConflict(error.statusCode, error.responseBody) ?: AuthApiException(
                statusCode = error.statusCode,
                userMessage = socialLoginFailureMessage(provider, error.statusCode, error.responseBody),
                cause = error,
            )
        }
        return response.toAuthApiResponse(provider)
    }

    suspend fun signUpWithEmail(email: String, password: String, name: String?): AuthApiResponse {
        val response = try {
            httpClient.post("${baseUrl.trimEnd('/')}/api/auth/signup") {
                headers.append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                setBody(EmailSignUpRequest(email = email, password = password, name = name?.takeIf { it.isNotBlank() }))
            }
        } catch (error: SequoApiException) {
            throw AuthApiException(
                statusCode = error.statusCode,
                userMessage = emailAuthFailureMessage(error.statusCode, error.responseBody),
                cause = error,
            )
        }
        return response.toAuthApiResponse()
    }

    suspend fun loginWithEmail(email: String, password: String): AuthApiResponse {
        val response = try {
            httpClient.post("${baseUrl.trimEnd('/')}/api/auth/login") {
                headers.append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                setBody(EmailLoginRequest(email = email, password = password))
            }
        } catch (error: SequoApiException) {
            throw AuthApiException(
                statusCode = error.statusCode,
                userMessage = emailAuthFailureMessage(error.statusCode, error.responseBody),
                cause = error,
            )
        }
        return response.toAuthApiResponse()
    }

    internal suspend fun savedAddresses(accessToken: String): List<SavedDeliveryAddress> =
        httpClient.get("${baseUrl.trimEnd('/')}/api/customer/addresses") {
            bearerAuth(accessToken)
        }.body()

    suspend fun currentUser(accessToken: String): CurrentUser {
        return try {
            httpClient.get("${baseUrl.trimEnd('/')}/api/auth/me") {
                bearerAuth(accessToken)
            }.body()
        } catch (error: SequoApiException) {
            throw AuthApiException(
                statusCode = error.statusCode,
                userMessage = AuthUserMessage.ProfileLoadFailed,
                cause = error,
            )
        }
    }

    internal suspend fun updateDisplayEmail(accessToken: String, email: String): CurrentUser {
        val response = httpClient.put("${baseUrl.trimEnd('/')}/api/auth/me/display-email") {
            expectSuccess = false
            bearerAuth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(DisplayEmailRequest(email))
        }
        if (response.status.isSuccess()) return response.body()
        if (response.status == HttpStatusCode.Unauthorized) {
            throw DisplayEmailUpdateException(DisplayEmailUpdateFailure.SessionUnavailable)
        }
        val body = response.bodyAsText()
        val code = runCatching { defaultNetworkJson.decodeFromString<AuthErrorResponse>(body).code }.getOrNull()
        val failure = when (code) {
            "display_email_invalid" -> DisplayEmailUpdateFailure.InvalidAddress
            "display_email_not_equivalent" -> DisplayEmailUpdateFailure.DifferentMailbox
            else -> DisplayEmailUpdateFailure.Unavailable
        }
        throw DisplayEmailUpdateException(failure)
    }

    suspend fun refreshSession(refreshToken: String, deviceId: String = initialDeviceId): AuthSession {
        return try {
            httpClient.post("${baseUrl.trimEnd('/')}/api/auth/refresh") {
                headers.append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                setBody(RefreshRequest(refreshToken = refreshToken, deviceId = deviceId))
            }.body()
        } catch (error: SequoApiException) {
            throw AuthApiException(
                statusCode = error.statusCode,
                userMessage = AuthUserMessage.SessionRestoreFailed,
                cause = error,
            )
        }
    }

    suspend fun logout(refreshToken: String) {
        try {
            httpClient.post("${baseUrl.trimEnd('/')}/api/auth/logout") {
                headers.append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                setBody(LogoutRequest(refreshToken))
            }
        } catch (_: SequoApiException) {
            // Local logout must still complete when the network is unavailable.
        }
    }

    fun close() {
        httpClient.close()
    }

    private suspend fun HttpResponse.toAuthApiResponse(provider: SocialLoginProvider = SocialLoginProvider.Google): AuthApiResponse {
        val statusCode = status.value
        if (statusCode !in 200..299) {
            val body = bodyAsText()
            throw deviceSessionConflict(statusCode, body) ?: AuthApiException(
                statusCode = statusCode,
                userMessage = socialLoginFailureMessage(provider, statusCode, body),
            )
        }

        return AuthApiResponse(
            statusCode = statusCode,
            session = body(),
        )
    }
}

private fun deviceSessionConflict(status: Int, body: String?): AuthApiException? {
    if (status != 409 || body == null) return null
    val error = runCatching { defaultNetworkJson.decodeFromString<AuthErrorResponse>(body) }.getOrNull()
    if (error?.code != "device_session_conflict") return null
    return AuthApiException(status, AuthUserMessage.AuthenticationUnavailable, isDeviceSessionConflict = true)
}

private fun emailAuthFailureMessage(statusCode: Int, @Suppress("UNUSED_PARAMETER") responseBody: String?): AuthUserMessage {
    return when (statusCode) {
        400 -> AuthUserMessage.EmailFormatInvalid
        401 -> AuthUserMessage.EmailPasswordIncorrect
        409 -> AuthUserMessage.AccountUsesAnotherMethod
        429 -> AuthUserMessage.TooManyAttempts
        else -> AuthUserMessage.AuthenticationUnavailable
    }
}

private fun socialLoginFailureMessage(provider: SocialLoginProvider, statusCode: Int, responseBody: String?): AuthUserMessage {
    if (provider != SocialLoginProvider.Google) {
        return when (statusCode) {
            401 -> AuthUserMessage.SocialSignInFailed
            409 -> AuthUserMessage.AccountUsesAnotherMethod
            429 -> AuthUserMessage.TooManyAttempts
            else -> AuthUserMessage.SocialSignInUnavailable
        }
    }

    val googleError = responseBody
        ?.takeIf { it.isNotBlank() }
        ?.let { body ->
            runCatching { defaultNetworkJson.decodeFromString<GoogleLoginErrorResponse>(body) }.getOrNull()
        }

    return when (googleError?.reason ?: googleError?.code ?: googleError?.error) {
        "forbidden", "access_denied" -> {
            AuthUserMessage.GoogleSignInUnavailable
        }
        "invalid_audience" -> {
            AuthUserMessage.GoogleSignInTemporarilyUnavailable
        }
        "missing_allowed_audience" -> {
            AuthUserMessage.GoogleSignInTemporarilyUnavailable
        }
        "expired_token" -> AuthUserMessage.GoogleSignInExpired
        "missing_email" -> AuthUserMessage.GoogleMissingEmail
        "unverified_email" -> AuthUserMessage.GoogleEmailUnverified
        "invalid_issuer", "invalid_signature", "malformed_token", "invalid_token" -> {
            AuthUserMessage.GoogleSignInCouldNotVerify
        }
        "account_link_required" -> {
            AuthUserMessage.AccountUsesAnotherMethod
        }
        else -> when {
            statusCode == 403 -> AuthUserMessage.GoogleSignInUnavailable
            else -> AuthUserMessage.GoogleSignInUnavailable
        }
    }
}

data class AuthApiResponse(
    val statusCode: Int,
    val session: AuthSession,
)

@Serializable
internal data class SavedDeliveryAddress(
    val id: String = "",
    val label: String,
    val city: String,
    val area: String? = null,
    val streetHint: String? = null,
    val recipientName: String = "",
    val phoneNumber: String = "",
    val kind: String = "HOME",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val firstName: String? = null,
    val lastName: String? = null,
)

@Serializable
data class CurrentUser(
    val id: String,
    val email: String? = null,
    val name: String? = null,
    @SerialName("displayName")
    val backendDisplayName: String? = null,
    val provider: String,
    val status: String,
    val publicReference: String? = null,
    val roles: Set<String> = emptySet(),
    val active: Boolean = true,
    val displayEmail: String? = null,
    val canEditDisplayEmail: Boolean = false,
    val firstName: String? = null,
    val lastName: String? = null,
) {
    val emailForDisplay: String?
        get() = displayEmail?.takeIf { it.isNotBlank() } ?: email

    val displayName: String
        get() = backendDisplayName?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: emailForDisplay?.substringBefore("@")?.replaceFirstChar { it.uppercase() }
            ?: "Sequo user"
}

internal enum class DisplayEmailUpdateFailure { InvalidAddress, DifferentMailbox, SessionUnavailable, Unavailable }

internal class DisplayEmailUpdateException(val reason: DisplayEmailUpdateFailure) : Exception(reason.name)

class AuthApiException(
    val statusCode: Int,
    val userMessage: AuthUserMessage,
    override val cause: Throwable? = null,
    val isDeviceSessionConflict: Boolean = false,
) : Exception(userMessage.name, cause)

enum class AuthUserMessage {
    EmailFormatInvalid,
    EmailPasswordIncorrect,
    AccountUsesAnotherMethod,
    TooManyAttempts,
    AuthenticationUnavailable,
    SocialSignInFailed,
    SocialSignInUnavailable,
    GoogleSignInUnavailable,
    GoogleSignInTemporarilyUnavailable,
    GoogleSignInExpired,
    GoogleMissingEmail,
    GoogleEmailUnverified,
    GoogleSignInCouldNotVerify,
    OwnerAppleLinkExpired,
    OwnerAppleLinkDenied,
    OwnerAppleLinkEmailMismatch,
    OwnerAppleLinkAlreadyLinked,
    ProfileLoadFailed,
    SessionRestoreFailed,
}

@Serializable
data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long,
    internal val registeredDeviceId: String? = null,
)

@Serializable
private data class SocialLoginRequest(
    val token: String,
    val device: DeviceRequest,
    val challengeId: String? = null,
)

@Serializable
private class OwnerAppleLinkRequest(
    val linkToken: String,
    val token: String,
    val challengeId: String,
    val device: DeviceRequest,
)

@Serializable
private data class DeviceRequest(
    val deviceId: String,
    val appSource: AppSource,
    val previousRefreshToken: String? = null,
)

@Serializable
private data class EmailSignUpRequest(
    val email: String,
    val password: String,
    val name: String? = null,
)

@Serializable
private data class EmailLoginRequest(
    val email: String,
    val password: String,
)

@Serializable
private class DisplayEmailRequest(val displayEmail: String)

@Serializable
private data class RefreshRequest(
    val refreshToken: String,
    val deviceId: String,
)

@Serializable
private data class LogoutRequest(
    val refreshToken: String,
)

@Serializable
private data class AuthErrorResponse(
    val code: String? = null,
    val message: String? = null,
    val requiredProvider: String? = null,
)

@Serializable
private data class GoogleLoginErrorResponse(
    val error: String? = null,
    val reason: String? = null,
    val code: String? = null,
    val message: String? = null,
)

@Serializable
private enum class SocialLoginProvider {
    @SerialName("GOOGLE")
    Google,

    @SerialName("FACEBOOK")
    Facebook,

    @SerialName("APPLE")
    Apple;

    val wireName: String
        get() = when (this) {
            Google -> "GOOGLE"
            Facebook -> "FACEBOOK"
            Apple -> "APPLE"
        }

    val displayName: String
        get() = when (this) {
            Google -> "Google"
            Facebook -> "Facebook"
            Apple -> "Apple"
        }
}

@Serializable
private enum class AppSource {
    @SerialName("SEQUO_APP")
    SequoApp,
}

@Serializable
data class LocalFixtureAccount(val key: String, val label: String)

@Serializable
private data class LocalFixtureAccess(val enabled: Boolean = false, val mode: String? = null, val accounts: List<LocalFixtureAccount> = emptyList())

@Serializable
private data class LocalFixtureSessionRequest(val appSource: String, val accountKey: String, val deviceId: String)

internal fun allowsLocalFixtureAccess(environment: String, baseUrl: String): Boolean = runCatching {
    val url = io.ktor.http.Url(baseUrl)
    environment == "LOCAL_FIXTURE" && url.host.lowercase() in setOf("127.0.0.1", "localhost", "10.0.2.2", "::1", "[::1]") &&
        url.protocol.name in setOf("http", "https") && url.user.isNullOrEmpty() && url.password.isNullOrEmpty() &&
        url.encodedPath in setOf("", "/") && url.parameters.isEmpty() && url.fragment.isEmpty()
}.getOrDefault(false)

@Serializable
private data class DemoSessionRequest(val accessCode: String, val deviceId: String)

@Serializable private data class TestCapability(val enabled:Boolean=false)
@Serializable private data class TestLoginRequest(val username:String,val password:String,val appFamily:String,val device:DeviceRequest)
