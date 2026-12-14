package dev.orestegabo.sequo.core.auth

import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.core.network.SequoNetworkException
import dev.orestegabo.sequo.core.network.createSequoHttpClient
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

class AdminLoginApprovalApiClient(
    private val baseUrl: String = NetworkConfig.BaseUrl,
    private val accessTokenProvider: suspend (rejectedToken: String?) -> String?,
    private val httpClient: HttpClient = createSequoHttpClient(baseUrl = baseUrl),
) : AdminLoginApprovalRepository {
    override suspend fun getPendingLoginRequests(): Result<List<AdminLoginRequestSummary>> =
        call { token ->
            httpClient.get(requestsUrl) {
                expectSuccess = false
                bearerAuth(token)
            }
        }

    override suspend fun approveLoginRequest(requestId: String, code: String): Result<AdminLoginApprovalResult> =
        call<AdminLoginApprovalResponseDto> { token ->
            httpClient.post("$requestsUrl/${requestId.safePathSegment()}/approve") {
                expectSuccess = false
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(AdminLoginCodeRequestDto(code))
            }
        }.map(AdminLoginApprovalResponseDto::toResult)

    override suspend fun rejectLoginRequest(requestId: String): Result<AdminLoginApprovalResult> =
        call<AdminLoginApprovalResponseDto> { token ->
            httpClient.post("$requestsUrl/${requestId.safePathSegment()}/reject") {
                expectSuccess = false
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(AdminLoginRejectionRequestDto(reason = "not_me"))
            }
        }.map(AdminLoginApprovalResponseDto::toResult)

    internal suspend fun previewQrLoginRequest(qrToken: String): Result<AdminLoginRequestSummary> =
        postQr("preview", qrToken)

    internal suspend fun approveQrLoginRequest(qrToken: String): Result<AdminLoginApprovalResult> =
        postQr<AdminLoginApprovalResponseDto>("approve", qrToken).map(AdminLoginApprovalResponseDto::toResult)

    private suspend inline fun <reified T> postQr(action: String, qrToken: String): Result<T> =
        call { token ->
            httpClient.post("$requestsUrl/qr/$action") {
                expectSuccess = false
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(AdminLoginQrRequestDto(qrToken))
            }
        }

    fun close() {
        httpClient.close()
    }

    private val requestsUrl = "${baseUrl.trimEnd('/')}/api/admin-auth/mobile/login-requests"

    private suspend inline fun <reified T> call(request: (String) -> HttpResponse): Result<T> = try {
        val token = accessTokenProvider(null) ?: throw noSession()
        val initialResponse = request(token)
        val response = if (initialResponse.status == HttpStatusCode.Unauthorized) {
            val refreshedToken = accessTokenProvider(token) ?: throw noSession()
            request(refreshedToken)
        } else {
            initialResponse
        }
        if (!response.status.isSuccess()) throw AdminLoginApprovalException(response.approvalMessage())
        Result.success(response.body())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: AdminLoginApprovalException) {
        Result.failure(error)
    } catch (error: AuthApiException) {
        Result.failure(if (error.endsLocalSession) noSession() else AdminLoginApprovalException(AdminLoginApprovalMessage.ActionFailed))
    } catch (_: SequoNetworkException) {
        Result.failure(AdminLoginApprovalException(AdminLoginApprovalMessage.NetworkUnavailable))
    } catch (_: Exception) {
        Result.failure(AdminLoginApprovalException(AdminLoginApprovalMessage.ActionFailed))
    }
}

class AdminLoginApprovalException(
    val messageKey: AdminLoginApprovalMessage,
) : Exception(messageKey.name)

@Serializable
private class AdminLoginQrRequestDto(val token: String)

@Serializable
private class AdminLoginCodeRequestDto(val code: String)

@Serializable
private data class AdminLoginRejectionRequestDto(
    val reason: String? = null,
)

@Serializable
private data class AdminLoginApprovalResponseDto(
    val status: String,
)

@Serializable
private data class AdminLoginApprovalErrorDto(val code: String? = null)

private fun AdminLoginApprovalResponseDto.toResult(): AdminLoginApprovalResult {
    val approvalStatus = status.toApprovalStatus()
    return AdminLoginApprovalResult(
        status = approvalStatus,
        message = when (approvalStatus) {
            AdminLoginApprovalStatus.Approved -> AdminLoginApprovalMessage.RequestApproved
            AdminLoginApprovalStatus.Rejected -> AdminLoginApprovalMessage.RequestRejected
            AdminLoginApprovalStatus.Expired -> AdminLoginApprovalMessage.RequestExpired
            else -> AdminLoginApprovalMessage.PendingRequestsLoaded
        },
    )
}

private fun noSession() = AdminLoginApprovalException(AdminLoginApprovalMessage.NoEligibleSession)

private suspend fun HttpResponse.approvalMessage(): AdminLoginApprovalMessage =
    when (status) {
        HttpStatusCode.BadRequest -> {
            val body = bodyAsText()
            val errorCode = runCatching { defaultNetworkJson.decodeFromString<AdminLoginApprovalErrorDto>(body).code }.getOrNull()
            if (errorCode == "admin_login_code_incorrect") AdminLoginApprovalMessage.IncorrectCode
            else AdminLoginApprovalMessage.ActionFailed
        }
        HttpStatusCode.Unauthorized -> AdminLoginApprovalMessage.NoEligibleSession
        HttpStatusCode.Forbidden -> {
            val errorCode = runCatching {
                defaultNetworkJson.decodeFromString<AdminLoginApprovalErrorDto>(bodyAsText()).code
            }.getOrNull()
            if (errorCode == "admin_login_qr_denied") AdminLoginApprovalMessage.QrUnavailable
            else AdminLoginApprovalMessage.NoEligibleSession
        }
        HttpStatusCode.Gone -> AdminLoginApprovalMessage.RequestExpired
        HttpStatusCode.Conflict -> AdminLoginApprovalMessage.RequestResolved
        HttpStatusCode.TooManyRequests -> AdminLoginApprovalMessage.TooManyAttempts
        else -> AdminLoginApprovalMessage.ActionFailed
    }

private fun String.toApprovalStatus(): AdminLoginApprovalStatus =
    when (uppercase()) {
        "PENDING" -> AdminLoginApprovalStatus.Pending
        "APPROVED" -> AdminLoginApprovalStatus.Approved
        "REJECTED" -> AdminLoginApprovalStatus.Rejected
        "EXPIRED" -> AdminLoginApprovalStatus.Expired
        "CONSUMED" -> AdminLoginApprovalStatus.Consumed
        else -> AdminLoginApprovalStatus.Failed
    }

private fun String.safePathSegment(): String =
    trim().filter { it.isLetterOrDigit() || it == '-' || it == '_' }
