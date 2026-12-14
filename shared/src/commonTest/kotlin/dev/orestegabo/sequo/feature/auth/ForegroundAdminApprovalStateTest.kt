package dev.orestegabo.sequo.feature.auth

import dev.orestegabo.sequo.core.auth.AdminLoginApprovalException
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalMessage
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalRepository
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalResult
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalStatus
import dev.orestegabo.sequo.core.auth.AdminLoginRequestSummary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ForegroundAdminApprovalStateTest {
    @Test
    fun loadsImmediatelyOnEveryResumeAndIgnoresRefreshWhilePaused() = withForegroundScope { scope ->
        val state = approvalState()
        val repository = FakeRepository()

        state.refresh()
        assertEquals(0, repository.reads)
        val firstResume = scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }
        assertEquals(1, repository.reads)
        state.refresh()
        assertEquals(2, repository.reads)
        firstResume.cancel()
        state.refresh()
        assertEquals(2, repository.reads)
        assertEquals(ForegroundAdminApprovalUiState(), state.state.value)

        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }
        assertEquals(3, repository.reads)
    }

    @Test
    fun presentsOneRequestAndCanReopenDismissedRequestsFromTheList() = withForegroundScope { scope ->
        val state = approvalState()
        val repository = FakeRepository(listOf(request("first"), request("second")))
        var foreground = scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }

        assertEquals("first", state.state.value.prompt?.requestId)
        state.openRequest("second")
        state.refresh()
        assertEquals("first", state.state.value.prompt?.requestId)
        state.dismissPrompt()
        assertNull(state.state.value.prompt)
        assertEquals(listOf("first", "second"), state.state.value.requests.map { it.requestId })
        state.refresh()
        assertEquals("second", state.state.value.prompt?.requestId)
        state.dismissPrompt()
        state.refresh()
        assertNull(state.state.value.prompt)

        foreground.cancel()
        foreground = scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }
        assertNull(state.state.value.prompt)
        state.openRequest("first")
        assertEquals("first", state.state.value.prompt?.requestId)
        foreground.cancel()
        assertNull(state.state.value.prompt)
        assertTrue(state.state.value.requests.isEmpty())
    }

    @Test
    fun resumesAnOpenRequestEvenIfTheOrderChangesButRespectsExplicitDismissal() = withForegroundScope { scope ->
        val state = approvalState()
        val repository = FakeRepository(listOf(request("first"), request("second")))
        var foreground = scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }
        assertEquals("first", state.state.value.prompt?.requestId)
        val firstPresentation = state.state.value.promptPresentation
        foreground.cancel()
        assertNull(state.state.value.prompt)

        repository.requests = repository.requests.reversed()
        foreground = scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }
        assertEquals("first", state.state.value.prompt?.requestId)
        assertNotEquals(firstPresentation, state.state.value.promptPresentation)
        state.dismissPrompt()
        foreground.cancel()

        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }
        assertEquals("second", state.state.value.prompt?.requestId)
    }

    @Test
    fun cancelledReadCannotPublishIntoAnOutgoingOrNewAccountsState() = withForegroundScope { scope ->
        val delayedResponse = CompletableDeferred<Unit>()
        val oldRepository = FakeRepository().apply {
            load = {
                withContext(NonCancellable) { delayedResponse.await() }
                Result.success(listOf(request("outgoing-only")))
            }
        }
        val oldState = approvalState()
        val observedOldPrompts = mutableListOf<String>()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            oldState.state.collect { it.prompt?.let { request -> observedOldPrompts.add(request.requestId) } }
        }
        val oldForeground = scope.launch(start = CoroutineStart.UNDISPATCHED) { oldState.pollWhileForeground(oldRepository) }
        assertEquals(1, oldRepository.reads)
        oldForeground.cancel()

        val newState = approvalState()
        val newRepository = FakeRepository(listOf(request("new-account")))
        scope.launch(start = CoroutineStart.UNDISPATCHED) { newState.pollWhileForeground(newRepository) }
        delayedResponse.complete(Unit)

        assertTrue(oldForeground.isCompleted)
        assertTrue(observedOldPrompts.isEmpty())
        assertEquals(ForegroundAdminApprovalUiState(), oldState.state.value)
        assertEquals("new-account", newState.state.value.prompt?.requestId)
    }

    @Test
    fun supportsCodeRetryAndDoesNotRestoreAResolvedRequestFromPendingRead() = withForegroundScope { scope ->
        val state = approvalState()
        val repository = FakeRepository(listOf(request("first"))).apply {
            approve = { _, code ->
                if (code == "123456") approved() else failed(AdminLoginApprovalMessage.IncorrectCode)
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }

        state.approve("000000")
        assertEquals(AdminLoginApprovalMessage.IncorrectCode, state.state.value.failure)
        assertEquals("first", state.state.value.prompt?.requestId)
        state.approve("123456")
        assertNull(state.state.value.prompt)
        assertEquals(AdminLoginApprovalMessage.RequestApproved, state.state.value.feedback)
        assertEquals(listOf("first" to "000000", "first" to "123456"), repository.submittedCodes)
        state.refresh()
        assertTrue(state.state.value.requests.isEmpty())
        assertNull(state.state.value.prompt)
    }

    @Test
    fun qrApprovalClearsOnlyItsRequestAcrossRefreshes() = withForegroundScope { scope ->
        val state = approvalState()
        val repository = FakeRepository(listOf(request("qr-request"), request("other")))
        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }
        assertEquals("qr-request", state.state.value.prompt?.requestId)

        state.recordQrApproval("qr-request")

        assertEquals(listOf("other"), state.state.value.requests.map { it.requestId })
        assertEquals("other", state.state.value.prompt?.requestId)
        assertEquals(AdminLoginApprovalMessage.RequestApproved, state.state.value.feedback)
        assertTrue(repository.submittedCodes.isEmpty())
    }

    @Test
    fun attemptThrottleKeepsTheRequestAvailableForRetry() = withForegroundScope { scope ->
        val state = approvalState()
        val repository = FakeRepository(listOf(request("first"))).apply {
            approve = { _, _ -> failed(AdminLoginApprovalMessage.TooManyAttempts) }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }

        state.approve("123456")
        state.refresh()
        assertEquals(listOf("first"), state.state.value.requests.map { it.requestId })
        assertEquals("first", state.state.value.prompt?.requestId)
        assertEquals(AdminLoginApprovalMessage.TooManyAttempts, state.state.value.failure)
        repository.approve = { _, _ -> approved() }
        state.approve("123456")
        assertEquals(AdminLoginApprovalMessage.RequestApproved, state.state.value.feedback)
    }

    @Test
    fun preservesTerminalFeedbackWhenThePendingListDropsTheOpenRequest() = withForegroundScope { scope ->
        val state = approvalState()
        val repository = FakeRepository(listOf(request("first", expiresAt = "2026-12-12T08:59:59Z")))
        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }

        repository.requests = emptyList()
        state.refresh()
        assertEquals("first", state.state.value.prompt?.requestId)
        assertEquals(AdminLoginApprovalMessage.RequestExpired, state.state.value.failure)
        assertTrue(state.state.value.requests.isEmpty())
        state.refresh()
        state.approve("123456")
        assertTrue(repository.submittedCodes.isEmpty())
        assertEquals(AdminLoginApprovalMessage.RequestExpired, state.state.value.failure)
        state.dismissPrompt()
        assertNull(state.state.value.prompt)
        assertNull(state.state.value.failure)
    }

    @Test
    fun coordinatesRejectionAndKeepsJustOneActionInFlight() = withForegroundScope { scope ->
        val state = approvalState()
        val result = CompletableDeferred<AdminLoginApprovalResult>()
        val repository = FakeRepository(listOf(request("first"), request("second"))).apply {
            reject = { Result.success(result.await()) }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.pollWhileForeground(repository) }

        state.reject("first")
        assertEquals("first", state.state.value.busyRequestId)
        state.reject("second")
        state.approve("123456")
        assertEquals(listOf("first"), repository.rejections)
        assertTrue(repository.submittedCodes.isEmpty())
        result.complete(AdminLoginApprovalResult(AdminLoginApprovalStatus.Rejected, AdminLoginApprovalMessage.RequestRejected))
        assertFalse(state.state.value.isSubmitting)
        assertNull(state.state.value.prompt)
        assertEquals(AdminLoginApprovalMessage.RequestRejected, state.state.value.feedback)
        state.refresh()
        assertEquals("second", state.state.value.prompt?.requestId)
    }

    private fun approvalState() = ForegroundAdminApprovalState(
        now = { Instant.parse("2026-12-12T09:00:00Z") },
        pollIntervalMillis = 60_000,
    )

    private fun request(id: String, expiresAt: String = "2026-12-12T09:05:00Z") = AdminLoginRequestSummary(
        requestId = id,
        requestedAt = "2026-12-12T08:55:00Z",
        expiresAt = expiresAt,
    )

    private fun withForegroundScope(block: (CoroutineScope) -> Unit) {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            block(scope)
        } finally {
            scope.cancel()
        }
    }

    private class FakeRepository(var requests: List<AdminLoginRequestSummary> = emptyList()) : AdminLoginApprovalRepository {
        var reads = 0
        val submittedCodes = mutableListOf<Pair<String, String>>()
        val rejections = mutableListOf<String>()
        var load: suspend () -> Result<List<AdminLoginRequestSummary>> = { Result.success(requests) }
        var approve: suspend (String, String) -> Result<AdminLoginApprovalResult> = { _, _ -> approved() }
        var reject: suspend (String) -> Result<AdminLoginApprovalResult> = {
            Result.success(AdminLoginApprovalResult(AdminLoginApprovalStatus.Rejected, AdminLoginApprovalMessage.RequestRejected))
        }

        override suspend fun getPendingLoginRequests(): Result<List<AdminLoginRequestSummary>> {
            reads++
            return load()
        }

        override suspend fun approveLoginRequest(requestId: String, code: String): Result<AdminLoginApprovalResult> {
            submittedCodes.add(requestId to code)
            return approve(requestId, code)
        }

        override suspend fun rejectLoginRequest(requestId: String): Result<AdminLoginApprovalResult> {
            rejections.add(requestId)
            return reject(requestId)
        }
    }

    private companion object {
        fun approved(): Result<AdminLoginApprovalResult> =
            Result.success(AdminLoginApprovalResult(AdminLoginApprovalStatus.Approved, AdminLoginApprovalMessage.RequestApproved))

        fun failed(message: AdminLoginApprovalMessage): Result<AdminLoginApprovalResult> =
            Result.failure(AdminLoginApprovalException(message))
    }
}
