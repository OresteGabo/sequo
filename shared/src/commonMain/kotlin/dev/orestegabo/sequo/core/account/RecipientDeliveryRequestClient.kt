package dev.orestegabo.sequo.core.account

import dev.orestegabo.sequo.core.network.createSequoHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import kotlinx.serialization.Serializable

@Serializable
internal data class RecipientDeliveryInbox(
    val sequoId: String,
    val incoming: List<RecipientDeliveryRequest> = emptyList(),
)

@Serializable
internal data class RecipientDeliveryRequest(
    val id: String,
    val status: String,
    val requesterName: String? = null,
)

@Serializable
internal data class RecipientDeliveryReply(
    val decision: String,
    val recipientName: String? = null,
    val phoneNumber: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val area: String? = null,
    val city: String? = null,
    val landmark: String? = null,
    val directions: String? = null,
    val firstName: String? = null,
    val lastName: String? = null,
)

internal class RecipientDeliveryRequestClient(
    private val client: HttpClient = createSequoHttpClient(),
) {
    suspend fun inbox(token: String): RecipientDeliveryInbox = client.get("/api/delivery-requests/me") {
        bearerAuth(token)
    }.body()

    suspend fun reply(token: String, requestId: String, reply: RecipientDeliveryReply): RecipientDeliveryRequest =
        client.post("/api/delivery-requests") {
            url { appendPathSegments(requestId, "reply", encodeSlash = true) }
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(reply)
        }.body()

    fun close() = client.close()
}
