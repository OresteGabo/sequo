package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.core.network.createSequoHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import kotlinx.serialization.Serializable

internal class FriendDeliveryClient(private val client: HttpClient = createSequoHttpClient()) {
    private var createdLink: FriendDeliveryRequest? = null

    suspend fun outgoing(token: String): List<FriendDeliveryRequest> =
        client.get("/api/delivery-requests/me") { bearerAuth(token) }.body<FriendDeliveryOutbox>().outgoing.map { request ->
            val cached = createdLink?.takeIf { it.id == request.id }
            if (request.status == "PENDING" && cached != null) request.copy(linkToken = cached.linkToken) else request
        }

    suspend fun create(token: String, sequoId: String?): FriendDeliveryRequest =
        client.post("/api/delivery-requests") {
            bearerAuth(token)
            setBody(CreateFriendDeliveryRequest(sequoId))
        }.body<FriendDeliveryRequest>().also { createdLink = it.takeIf { request -> request.linkToken != null } }

    suspend fun cancel(token: String, id: String): FriendDeliveryRequest =
        client.post("/api/delivery-requests/$id/cancel") { bearerAuth(token) }.body<FriendDeliveryRequest>().also {
            if (createdLink?.id == id) createdLink = null
        }

    fun close() {
        createdLink = null
        client.close()
    }
}

@Serializable
internal data class FriendDeliveryRequest(
    val id: String,
    val status: String,
    val linkToken: String? = null,
) {
    val active: Boolean get() = status == "PENDING" || status == "READY"

    fun link(): String? = linkToken
        ?.takeIf { status == "PENDING" && it.matches(Regex("[A-Za-z0-9_-]{43}")) }
        ?.let { NetworkConfig.BaseUrl.trimEnd('/') + "/delivery-request.html#" + it }
}

@Serializable
private data class FriendDeliveryOutbox(val outgoing: List<FriendDeliveryRequest>)

@Serializable
private data class CreateFriendDeliveryRequest(val sequoId: String?)
