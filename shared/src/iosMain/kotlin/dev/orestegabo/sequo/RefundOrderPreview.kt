package dev.orestegabo.sequo

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import dev.orestegabo.sequo.core.catalog.CustomerMerchantSubOrder
import dev.orestegabo.sequo.core.catalog.CustomerOrder
import dev.orestegabo.sequo.core.catalog.CustomerOrderDetails
import dev.orestegabo.sequo.core.catalog.CustomerOrderTimelineEvent
import dev.orestegabo.sequo.core.catalog.CustomerReturnEligibility
import dev.orestegabo.sequo.core.catalog.OrderedProduct
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoSection
import dev.orestegabo.sequo.reference.HumanReference
import dev.orestegabo.sequo.reference.PublicReferenceKind
import dev.orestegabo.sequo.theme.SequoTheme
import dev.orestegabo.sequo.ui.chrome.SequoBottomBar
import dev.orestegabo.sequo.ui.orders.LocalOrdersScreenshotMode
import dev.orestegabo.sequo.ui.orders.OrdersContent

private fun previewProduct(id: String, name: String, priceCfa: Int) = SequoProduct(
    id = id,
    name = name,
    priceCfa = priceCfa,
    detail = "",
    label = "",
    optionHint = "",
    imageUrl = "/api/catalog/products/$id/image",
)

private val previewShirt = previewProduct("demo-v1-mode-01", "T-shirt essentiel", 4500)
private val previewCottonShirt = previewProduct("demo-v1-mode-02", "Chemise coton", 4650)

private fun previewOrder(
    product: SequoProduct,
    option: String,
    reference: String,
    paidAt: String,
    expiredAt: String,
    orderStatus: String,
    refundStatus: String,
    refundUpdatedAt: String,
): CustomerOrderDetails {
    val totalCfa = product.priceCfa + 500
    return CustomerOrderDetails(
        order = CustomerOrder(
            id = "preview-order-${product.id}",
            checkoutId = "preview-checkout-${product.id}",
            orderStatus = orderStatus,
            totalCfa = totalCfa,
            createdAt = paidAt,
            publicReference = HumanReference.encode(PublicReferenceKind.ORDER, reference),
            route = "PointDeRelai",
            paymentStatus = "Validated",
        ),
        lines = listOf(OrderedProduct(product.name, 1, optionLabel = option, productId = product.id)),
        merchantSubOrders = listOf(CustomerMerchantSubOrder(status = "CANCELLED", responseState = "EXPIRED")),
        timeline = listOf(
            CustomerOrderTimelineEvent("ACCEPTED_FOR_FULFILLMENT", paidAt),
            CustomerOrderTimelineEvent("MERCHANT_RESPONSE_EXPIRED", expiredAt),
        ),
        refundStatus = refundStatus,
        refundAmountCfa = totalCfa,
        refundUpdatedAt = refundUpdatedAt,
    )
}

private val previewOrders = listOf(
    previewOrder(
        product = previewShirt,
        option = "M · Corail",
        reference = "C4PA52",
        paidAt = "2026-12-16T01:26:00Z",
        expiredAt = "2026-12-16T01:41:00Z",
        orderStatus = "CANCELLED",
        refundStatus = "SUBMITTED",
        refundUpdatedAt = "2026-12-16T01:41:04Z",
    ),
    previewOrder(
        product = previewCottonShirt,
        option = "L · Sable",
        reference = "19WJ25",
        paidAt = "2026-12-16T01:21:00Z",
        expiredAt = "2026-12-16T01:36:00Z",
        orderStatus = "REFUNDED",
        refundStatus = "PROVIDER_CONFIRMED",
        refundUpdatedAt = "2026-12-16T01:48:00Z",
    ),
)

@Composable
internal fun RefundOrderPreview(language: AppLanguage) {
    // All order data stays in memory. The screenshot switch removes demo-only actions.
    CompositionLocalProvider(LocalAppLanguage provides language, LocalOrdersScreenshotMode provides true) {
        SequoTheme {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    SequoBottomBar(currentDestination = SequoSection.Orders, onDestinationSelected = {})
                },
            ) { padding ->
                OrdersContent(
                    onBrowse = {},
                    loadCheckouts = { emptyList() },
                    loadOrders = { previewOrders },
                    sessionKey = "refund-preview",
                    startKkiapayPayment = { error("Unavailable in refund preview") },
                    refreshKkiapayPayment = { error("Unavailable in refund preview") },
                    confirmTestPayment = { error("Unavailable in refund preview") },
                    loadTestDispatch = { error("Unavailable in refund preview") },
                    assignTestRider = { _, _ -> error("Unavailable in refund preview") },
                    loadDemoJourney = { error("Unavailable in refund preview") },
                    advanceDemoJourney = { _, _, _ -> error("Unavailable in refund preview") },
                    loadDeliveryPin = { _, _ -> error("Unavailable in refund preview") },
                    loadRelayPickups = { emptyList() },
                    renewRelayPickup = { _, _ -> error("Unavailable in refund preview") },
                    confirmCustomerPickup = { _, _ -> error("Unavailable in refund preview") },
                    checkCustomerPickup = { error("Unavailable in refund preview") },
                    loadReturnEligibility = {
                        CustomerReturnEligibility(it, false, dropoffMethod = "MANUAL", instructions = "")
                    },
                    loadReturns = { emptyList() },
                    submitReturn = { _, _, _ -> error("Unavailable in refund preview") },
                    modifier = Modifier.fillMaxSize().padding(padding),
                    productsById = listOf(previewShirt, previewCottonShirt).associateBy { it.id },
                )
            }
        }
    }
}
