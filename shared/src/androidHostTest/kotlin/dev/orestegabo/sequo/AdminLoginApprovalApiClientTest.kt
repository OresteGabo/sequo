package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.auth.AdminLoginApprovalApiClient
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalException
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalMessage
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalStatus
import dev.orestegabo.sequo.core.auth.CurrentUser
import dev.orestegabo.sequo.core.auth.canApproveAdminLogin
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import dev.orestegabo.sequo.feature.auth.ForegroundAdminApprovalState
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AdminLoginApprovalApiClientTest {
    @Test
    fun discoversRequestsWithoutCodesAndSubmitsTheEnteredCodeInTheBody() = runBlocking {
        val code = listOf("QZK", "729").joinToString("-")
        val http = mockHttp(MockEngine { request ->
            assertTrue(request.headers[HttpHeaders.Authorization] == "Bearer fixture-access")
            assertNull(request.url.parameters["code"])
            if (request.method == HttpMethod.Get) {
                assertEquals("/api/admin-auth/mobile/login-requests", request.url.encodedPath)
                respond(
                    """[
                        {"requestId":"request-1","deviceLabel":"Firefox on macOS","requestedAt":"2030-01-01T00:00:00Z","expiresAt":"2030-01-01T00:03:00Z","keypadKeys":"Q7Z2K9G35P8M4"},
                        {"requestId":"legacy-request","requestedAt":"2030-01-01T00:00:00Z","expiresAt":"2030-01-01T00:03:00Z"}
                    ]""".trimIndent(),
                    headers = JsonHeaders,
                )
            } else {
                assertEquals(HttpMethod.Post, request.method)
                assertEquals("/api/admin-auth/mobile/login-requests/request-1/approve", request.url.encodedPath)
                val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                assertTrue(body == """{"code":"$code"}""")
                respond("""{"status":"APPROVED"}""", headers = JsonHeaders)
            }
        })
        val client = AdminLoginApprovalApiClient(accessTokenProvider = { "fixture-access" }, httpClient = http)
        try {
            val (request, legacy) = client.getPendingLoginRequests().getOrThrow()
            assertEquals("Firefox on macOS", request.deviceLabel)
            assertEquals("Q7Z2K9G35P8M4", request.keypadKeys)
            assertNull(legacy.keypadKeys)
            assertEquals(AdminLoginApprovalStatus.Approved, client.approveLoginRequest(request.requestId, code).getOrThrow().status)
        } finally {
            client.close()
        }
    }

    @Test
    fun previewsAndApprovesQrWithTheSignedInAccountAndNoTokenInTheUrl() = runBlocking {
        val token = "A".repeat(43)
        val paths = mutableListOf<String>()
        val http = mockHttp(MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("Bearer fixture-access", request.headers[HttpHeaders.Authorization])
            assertFalse(request.url.toString().contains(token))
            assertEquals("""{"token":"$token"}""", (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
            paths += request.url.encodedPath
            if (paths.size == 1) {
                respond(
                    """{"requestId":"request-1","deviceLabel":"Firefox","requestedAt":"2030-01-01T00:00:00Z","expiresAt":"2030-01-01T00:03:00Z"}""",
                    headers = JsonHeaders,
                )
            } else {
                respond("""{"status":"APPROVED"}""", headers = JsonHeaders)
            }
        })
        val client = AdminLoginApprovalApiClient(accessTokenProvider = { "fixture-access" }, httpClient = http)
        try {
            val request = client.previewQrLoginRequest(token).getOrThrow()
            assertEquals("Firefox", request.deviceLabel)
            assertNull(request.keypadKeys)
            assertEquals(1, paths.size)
            assertEquals(AdminLoginApprovalStatus.Approved, client.approveQrLoginRequest(token).getOrThrow().status)
            assertEquals(
                listOf("/api/admin-auth/mobile/login-requests/qr/preview", "/api/admin-auth/mobile/login-requests/qr/approve"),
                paths,
            )
        } finally {
            client.close()
        }
    }

    @Test
    fun qrDenialUsesLocalFeedbackWithoutExposingTheResponse() = runBlocking {
        val http = mockHttp(MockEngine {
            respond(
                """{"code":"admin_login_qr_denied","message":"fixture server detail"}""",
                HttpStatusCode.Forbidden,
                JsonHeaders,
            )
        })
        val client = AdminLoginApprovalApiClient(accessTokenProvider = { "fixture-access" }, httpClient = http)
        try {
            val result = client.previewQrLoginRequest("A".repeat(43))
            val error = assertFailsWith<AdminLoginApprovalException> { result.getOrThrow() }
            assertEquals(AdminLoginApprovalMessage.QrUnavailable, error.messageKey)
            assertFalse(error.toString().contains("fixture server detail"))
        } finally {
            client.close()
        }
    }

    @Test
    fun discoversANewRequestThroughForegroundPollingWithoutManualRefresh() = runBlocking {
        var firstRead = true
        val http = mockHttp(MockEngine {
            val body = if (firstRead) {
                firstRead = false
                "[]"
            } else {
                """[{"requestId":"new-request","requestedAt":"2030-01-01T00:00:00Z","expiresAt":"2030-01-01T00:03:00Z"}]"""
            }
            respond(body, headers = JsonHeaders)
        })
        val client = AdminLoginApprovalApiClient(accessTokenProvider = { "fixture-access" }, httpClient = http)
        val approval = ForegroundAdminApprovalState(pollIntervalMillis = 10)
        val foreground = launch { approval.pollWhileForeground(client) }
        try {
            val discovered = withTimeout(5_000) { approval.state.first { it.prompt != null } }
            assertEquals("new-request", discovered.prompt?.requestId)
        } finally {
            foreground.cancelAndJoin()
            client.close()
        }
    }

    @Test
    fun mapsApprovalFailuresWithoutReturningServerMessages() = runBlocking {
        val responses = ArrayDeque(listOf(
            Triple(HttpStatusCode.BadRequest, "admin_login_code_incorrect", AdminLoginApprovalMessage.IncorrectCode),
            Triple(HttpStatusCode.Gone, "admin_login_request_expired", AdminLoginApprovalMessage.RequestExpired),
            Triple(HttpStatusCode.Conflict, "admin_login_request_resolved", AdminLoginApprovalMessage.RequestResolved),
            Triple(HttpStatusCode.Forbidden, "admin_login_approval_denied", AdminLoginApprovalMessage.NoEligibleSession),
            Triple(HttpStatusCode.TooManyRequests, "rate_limited", AdminLoginApprovalMessage.TooManyAttempts),
        ))
        var expected: AdminLoginApprovalMessage? = null
        val http = mockHttp(MockEngine {
            val (status, errorCode, failure) = responses.removeFirst()
            expected = failure
            respond("""{"code":"$errorCode","message":"fixture server detail"}""", status, JsonHeaders)
        })
        val client = AdminLoginApprovalApiClient(accessTokenProvider = { "fixture-access" }, httpClient = http)
        try {
            while (responses.isNotEmpty()) {
                val result = client.approveLoginRequest("request-1", "fixture-code")
                val error = assertFailsWith<AdminLoginApprovalException> { result.getOrThrow() }
                assertEquals(expected, error.messageKey)
                assertFalse(error.toString().contains("fixture server detail"))
                assertNull(error.cause)
            }
        } finally {
            client.close()
        }
    }

    @Test
    fun retriesOnceWithARefreshedCredentialAndStopsWhenTheAccountIsGone() = runBlocking {
        var requests = 0
        val http = mockHttp(MockEngine { request ->
            val authentication = request.headers[HttpHeaders.Authorization]
            assertTrue(authentication == if (requests == 1) "Bearer refreshed-fixture" else "Bearer original-fixture")
            requests++
            respond("[]", if (requests == 2) HttpStatusCode.OK else HttpStatusCode.Unauthorized, JsonHeaders)
        })
        var allowRefresh = true
        val client = AdminLoginApprovalApiClient(
            accessTokenProvider = { rejected ->
                if (rejected == null) "original-fixture"
                else {
                    assertTrue(rejected == "original-fixture")
                    "refreshed-fixture".takeIf { allowRefresh }
                }
            },
            httpClient = http,
        )
        try {
            assertTrue(client.getPendingLoginRequests().getOrThrow().isEmpty())
            assertEquals(2, requests)
            allowRefresh = false
            val failure = client.getPendingLoginRequests().exceptionOrNull() as AdminLoginApprovalException
            assertEquals(AdminLoginApprovalMessage.NoEligibleSession, failure.messageKey)
            assertEquals(3, requests)
        } finally {
            client.close()
        }
    }

    @Test
    fun cancellationIsPropagatedAndUsesNoSessionCredential() = runBlocking {
        val http = mockHttp(MockEngine { error("A cancelled request must not reach the API.") })
        val client = AdminLoginApprovalApiClient(
            accessTokenProvider = { throw CancellationException() },
            httpClient = http,
        )
        try {
            assertFailsWith<CancellationException> { client.getPendingLoginRequests() }
            Unit
        } finally {
            client.close()
        }
    }

    @Test
    fun enablesApprovalOnlyForActiveSupportedStaffRolesWithAnEmail() {
        val profile = defaultNetworkJson.decodeFromString<CurrentUser>(
            """{"id":"profile-1","provider":"EMAIL","status":"ACTIVE","email":"staff@example.test","roles":["ADMIN","CUSTOMER"]}""",
        )
        for (role in listOf("SUPER_ADMIN", "STAFF_MANAGER", "ADMIN")) {
            assertTrue(profile.copy(roles = setOf(role)).canApproveAdminLogin)
        }
        assertTrue(profile.canApproveAdminLogin)
        assertFalse(profile.copy(roles = setOf("CUSTOMER")).canApproveAdminLogin)
        assertFalse(profile.copy(active = false).canApproveAdminLogin)
        assertFalse(profile.copy(status = "LOCKED").canApproveAdminLogin)
        assertFalse(profile.copy(email = null).canApproveAdminLogin)
    }

    private fun mockHttp(engine: MockEngine): HttpClient = HttpClient(engine) {
        expectSuccess = true
        install(ContentNegotiation) { json(defaultNetworkJson) }
    }

    private companion object {
        val JsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
