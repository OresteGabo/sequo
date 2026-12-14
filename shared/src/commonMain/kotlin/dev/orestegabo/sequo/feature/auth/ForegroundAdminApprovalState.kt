package dev.orestegabo.sequo.feature.auth

import dev.orestegabo.sequo.core.auth.AdminLoginApprovalException
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalMessage
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalRepository
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalResult
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalStatus
import dev.orestegabo.sequo.core.auth.AdminLoginRequestSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Instant

internal data class ForegroundAdminApprovalUiState(
    val requests: List<AdminLoginRequestSummary> = emptyList(),
    val prompt: AdminLoginRequestSummary? = null,
    val promptPresentation: Long = 0,
    val isLoading: Boolean = false,
    val hasError: Boolean = false,
    val busyRequestId: String? = null,
    val failure: AdminLoginApprovalMessage? = null,
    val feedback: AdminLoginApprovalMessage? = null,
) {
    val isSubmitting: Boolean get() = busyRequestId != null
}

/** Retained for one signed-in account. Call [pollWhileForeground] from its resumed lifecycle. */
internal class ForegroundAdminApprovalState(
    private val now: () -> Instant = { Clock.System.now() },
    private val pollIntervalMillis: Long = 3_000,
) {
    private class ForegroundSession(val scope: CoroutineScope, val repository: AdminLoginApprovalRepository) {
        val refresh = Channel<Unit>(Channel.CONFLATED)
    }

    private val mutableState = MutableStateFlow(ForegroundAdminApprovalUiState())
    val state = mutableState.asStateFlow()
    private val dismissedIds = mutableSetOf<String>()
    private val resolvedIds = mutableSetOf<String>()
    private var resumePromptId: String? = null
    private var nextPromptPresentation = 0L
    private var foreground: ForegroundSession? = null

    suspend fun pollWhileForeground(repository: AdminLoginApprovalRepository) = coroutineScope {
        val session = ForegroundSession(this, repository)
        foreground = session
        var showLoading = true
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                if (showLoading) mutableState.value = mutableState.value.copy(isLoading = true)
                readPending(session, repository.getPendingLoginRequests())
                showLoading = withTimeoutOrNull(pollIntervalMillis) {
                    session.refresh.receive()
                    true
                } ?: false
            }
        } finally {
            session.refresh.close()
            if (foreground === session) {
                foreground = null
                val current = mutableState.value
                resumePromptId = current.prompt?.requestId?.takeUnless { current.failure.isTerminal() } ?: resumePromptId
                mutableState.value = ForegroundAdminApprovalUiState()
            }
        }
    }

    fun refresh() {
        foreground?.refresh?.trySend(Unit)
    }

    fun openRequest(requestId: String) {
        val current = mutableState.value
        if (foreground == null || current.prompt != null || current.isSubmitting) return
        val request = current.requests.firstOrNull { it.requestId == requestId } ?: return
        dismissedIds.remove(requestId)
        mutableState.value = current.copy(prompt = request, promptPresentation = ++nextPromptPresentation, failure = null)
    }

    fun dismissPrompt() {
        val current = mutableState.value
        if (current.isSubmitting) return
        current.prompt?.let { dismissedIds.add(it.requestId) }
        resumePromptId = null
        mutableState.value = current.copy(prompt = null, failure = null)
    }

    fun approve(code: String) {
        val current = mutableState.value
        val request = current.prompt ?: return
        if (current.failure.isTerminal()) return
        submit(request.requestId) { approveLoginRequest(request.requestId, code) }
    }

    fun reject(requestId: String) {
        if (mutableState.value.requests.none { it.requestId == requestId }) return
        submit(requestId) { rejectLoginRequest(requestId) }
    }

    fun recordQrApproval(requestId: String) {
        resolvedIds.add(requestId)
        if (resumePromptId == requestId) resumePromptId = null
        val current = mutableState.value
        val matchesPrompt = current.prompt?.requestId == requestId
        mutableState.value = current.copy(
            requests = current.requests.filterNot { it.requestId == requestId },
            prompt = current.prompt.takeUnless { matchesPrompt },
            failure = current.failure.takeUnless { matchesPrompt },
            feedback = AdminLoginApprovalMessage.RequestApproved,
        )
        refresh()
    }

    fun clearFeedback() {
        mutableState.value = mutableState.value.copy(feedback = null)
    }

    private suspend fun readPending(session: ForegroundSession, result: Result<List<AdminLoginRequestSummary>>) {
        currentCoroutineContext().ensureActive()
        if (foreground !== session) return
        val current = mutableState.value
        val error = result.exceptionOrNull()
        if (error != null) {
            val message = error.approvalMessage()
            mutableState.value = if (message == AdminLoginApprovalMessage.NoEligibleSession) {
                resumePromptId = null
                current.copy(requests = emptyList(), prompt = null, failure = null, isLoading = false, hasError = true)
            } else {
                current.copy(isLoading = false, hasError = true)
            }
            return
        }

        val requests = result.getOrThrow().filterNot { it.requestId in resolvedIds }
        val shown = current.prompt
        val pendingPrompt = requests.firstOrNull { it.requestId == shown?.requestId }
        val resumePrompt = requests.firstOrNull { it.requestId == resumePromptId }
        resumePromptId = null
        val prompt = pendingPrompt ?: shown ?: resumePrompt ?: requests.firstOrNull { it.requestId !in dismissedIds }
        val failure = if (shown != null && pendingPrompt == null && !current.isSubmitting && !current.failure.isTerminal()) {
            val expiry = runCatching { Instant.parse(shown.expiresAt) }.getOrNull()
            val message = if (expiry != null && expiry <= now()) AdminLoginApprovalMessage.RequestExpired
                else AdminLoginApprovalMessage.RequestResolved
            resolvedIds.add(shown.requestId)
            message
        } else current.failure
        mutableState.value = current.copy(
            requests = requests,
            prompt = prompt,
            promptPresentation = if (shown == null && prompt != null) ++nextPromptPresentation else current.promptPresentation,
            failure = failure,
            isLoading = false,
            hasError = false,
        )
    }

    private fun submit(requestId: String, action: suspend AdminLoginApprovalRepository.() -> Result<AdminLoginApprovalResult>) {
        val session = foreground ?: return
        val current = mutableState.value
        if (current.isSubmitting) return
        mutableState.value = current.copy(
            busyRequestId = requestId,
            failure = current.failure.takeUnless { current.prompt?.requestId == requestId },
            feedback = null,
        )
        session.scope.launch {
            val result = session.repository.action()
            currentCoroutineContext().ensureActive()
            if (foreground !== session) return@launch
            val response = result.getOrNull()
            val message = result.exceptionOrNull()?.approvalMessage() ?: when (response?.status) {
                AdminLoginApprovalStatus.Approved -> AdminLoginApprovalMessage.RequestApproved
                AdminLoginApprovalStatus.Rejected -> AdminLoginApprovalMessage.RequestRejected
                AdminLoginApprovalStatus.Expired -> AdminLoginApprovalMessage.RequestExpired
                AdminLoginApprovalStatus.Consumed -> AdminLoginApprovalMessage.RequestResolved
                else -> response?.message?.takeUnless { it == AdminLoginApprovalMessage.PendingRequestsLoaded }
                    ?: AdminLoginApprovalMessage.ActionFailed
            }
            val success = response?.status == AdminLoginApprovalStatus.Approved ||
                response?.status == AdminLoginApprovalStatus.Rejected
            val completed = success || (message.isTerminal() && message != AdminLoginApprovalMessage.NoEligibleSession)
            if (completed) resolvedIds.add(requestId)
            val latest = mutableState.value
            val forPrompt = latest.prompt?.requestId == requestId
            mutableState.value = latest.copy(
                requests = if (completed) latest.requests.filterNot { it.requestId == requestId } else latest.requests,
                prompt = if (success && forPrompt) null else latest.prompt,
                busyRequestId = null,
                failure = if (forPrompt && !success) message else latest.failure,
                feedback = if (!forPrompt || success) message else null,
            )
        }
    }
}

private fun Throwable.approvalMessage(): AdminLoginApprovalMessage {
    if (this is CancellationException) throw this
    return (this as? AdminLoginApprovalException)?.messageKey ?: AdminLoginApprovalMessage.ActionFailed
}

private fun AdminLoginApprovalMessage?.isTerminal(): Boolean = when (this) {
    AdminLoginApprovalMessage.RequestExpired, AdminLoginApprovalMessage.RequestResolved,
    AdminLoginApprovalMessage.NoEligibleSession -> true
    else -> false
}
