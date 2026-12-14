package dev.orestegabo.sequo.core.auth

import kotlinx.serialization.Serializable

private val AdminApproverRoles = setOf("SUPER_ADMIN", "STAFF_MANAGER", "ADMIN")

internal val CurrentUser.canApproveAdminLogin: Boolean
    get() = active && status == "ACTIVE" && !email.isNullOrBlank() && roles.any { it in AdminApproverRoles }

@Serializable
data class AdminLoginRequestSummary(
    val requestId: String,
    val deviceLabel: String? = null,
    val browserInfo: String? = null,
    val requestedAt: String,
    val expiresAt: String,
    val keypadKeys: String? = null,
    val qrAvailable: Boolean = false,
)

@Serializable
data class AdminLoginApprovalResult(
    val status: AdminLoginApprovalStatus,
    val message: AdminLoginApprovalMessage,
)

@Serializable
enum class AdminLoginApprovalStatus {
    Pending,
    Approved,
    Rejected,
    Expired,
    Consumed,
    Failed,
}

@Serializable
enum class AdminLoginApprovalMessage {
    PendingRequestsLoaded,
    RequestApproved,
    RequestRejected,
    RequestExpired,
    RequestResolved,
    IncorrectCode,
    QrUnavailable,
    TooManyAttempts,
    NoEligibleSession,
    NetworkUnavailable,
    ActionFailed,
}

interface AdminLoginApprovalRepository {
    suspend fun getPendingLoginRequests(): Result<List<AdminLoginRequestSummary>>

    suspend fun approveLoginRequest(requestId: String, code: String): Result<AdminLoginApprovalResult>

    suspend fun rejectLoginRequest(requestId: String): Result<AdminLoginApprovalResult>
}
