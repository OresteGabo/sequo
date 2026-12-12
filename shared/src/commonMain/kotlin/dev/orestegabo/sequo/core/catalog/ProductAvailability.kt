package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import kotlinx.serialization.Serializable

internal enum class ProductPurchaseProblem {
    OutOfStock, OfferUnavailable, SelectionUnavailable, OrdersPaused,
}

internal fun Exception.productPurchaseProblem(): ProductPurchaseProblem? {
    val error = this as? SequoApiException ?: return null
    if (error.statusCode != 400) return null
    val code = error.responseBody?.let { body ->
        runCatching { defaultNetworkJson.decodeFromString<ProductPurchaseError>(body).code }.getOrNull()
    }
    return when (code) {
        "product_out_of_stock" -> ProductPurchaseProblem.OutOfStock
        "product_unavailable" -> ProductPurchaseProblem.OfferUnavailable
        "product_selection_unavailable" -> ProductPurchaseProblem.SelectionUnavailable
        "merchant_not_accepting_orders" -> ProductPurchaseProblem.OrdersPaused
        else -> null
    }
}

@Serializable
private data class ProductPurchaseError(val code: String)
