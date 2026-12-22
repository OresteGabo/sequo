package dev.orestegabo.sequo.core.account

import dev.orestegabo.sequo.core.network.createSequoHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable

internal const val ShopReportDetailsLimit = 1000

@Serializable
internal enum class ShopReportReason {
    MISLEADING_LISTING,
    ORDER_ISSUE,
    UNSAFE_PRODUCT,
    INAPPROPRIATE_BEHAVIOR,
    OTHER,
}

@Serializable
internal data class ShopReportRequest(
    val merchantId: String,
    val reason: ShopReportReason,
    val details: String? = null,
    val requestId: String,
) {
    init {
        require(merchantId.isNotBlank() && requestId.isNotBlank())
        require(details == null || details.length <= ShopReportDetailsLimit)
        require(reason != ShopReportReason.OTHER || !details.isNullOrBlank())
    }
}

@Serializable
internal data class ShopReportReceipt(val id: String, val createdAt: String)

internal class ShopReportClient(private val client: HttpClient = createSequoHttpClient()) {
    suspend fun send(token: String, report: ShopReportRequest): ShopReportReceipt {
        require(token.isNotBlank())
        val receipt = client.post("/api/shop-reports") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(report)
        }.body<ShopReportReceipt>()
        check(receipt.id.isNotBlank() && receipt.createdAt.isNotBlank())
        return receipt
    }

    fun close() = client.close()
}
