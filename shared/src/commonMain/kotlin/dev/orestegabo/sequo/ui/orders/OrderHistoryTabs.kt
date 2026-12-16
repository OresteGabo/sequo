package dev.orestegabo.sequo.ui.orders

internal enum class OrderHistoryTab { All, Active, Past, Returns }

internal fun OrderHistoryTab.includesOrder(status: String, persistedOrder: Boolean, hasRefund: Boolean): Boolean =
    when (this) {
        OrderHistoryTab.All -> true
        OrderHistoryTab.Active -> if (persistedOrder) {
            status == "ACCEPTED_FOR_FULFILLMENT"
        } else {
            status == "AWAITING_WEBHOOK" || status == "COMPLETED"
        }
        OrderHistoryTab.Past -> status == "CANCELLED" ||
            if (persistedOrder) status == "DELIVERED" else status == "FAILED"
        OrderHistoryTab.Returns -> hasRefund ||
            (persistedOrder && (status == "RETURN_REQUESTED" || status == "REFUNDED"))
    }
