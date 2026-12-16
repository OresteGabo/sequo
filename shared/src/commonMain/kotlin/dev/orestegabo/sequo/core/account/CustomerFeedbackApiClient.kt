package dev.orestegabo.sequo.core.account

import dev.orestegabo.sequo.core.network.createSequoHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import kotlinx.serialization.Serializable

private const val feedbackPath = "/api/customer/order-feedback"

internal class CustomerFeedbackApiClient(private val client: HttpClient = createSequoHttpClient()) {
    suspend fun list(token: String): List<CustomerOrderFeedback> =
        client.get(feedbackPath) { bearerAuth(token) }.body()

    suspend fun rate(token: String, target: CustomerOrderFeedback, rating: Int, comment: String): CustomerOrderFeedback {
        val saved = client.put(feedbackPath) {
            bearerAuth(token)
            setBody(FeedbackRatingRequest(target.orderId, target.kind, target.targetId, rating, comment.ifBlank { null }))
        }.body<CustomerOrderFeedback>()
        check(saved.matches(target) && saved.rating == rating)
        return saved
    }

    fun close() = client.close()
}

@Serializable
internal data class CustomerOrderFeedback(
    val orderId: String,
    val orderReference: String? = null,
    val kind: String,
    val targetId: String,
    val targetLabel: String,
    val rating: Int? = null,
    val comment: String? = null,
    val submittedAt: String? = null,
) {
    fun matches(other: CustomerOrderFeedback): Boolean =
        orderId == other.orderId && kind == other.kind && targetId == other.targetId
}

@Serializable
private data class FeedbackRatingRequest(
    val orderId: String,
    val kind: String,
    val targetId: String,
    val rating: Int,
    val comment: String?,
)
