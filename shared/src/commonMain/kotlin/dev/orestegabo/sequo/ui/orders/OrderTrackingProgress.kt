package dev.orestegabo.sequo.ui.orders

import dev.orestegabo.sequo.core.catalog.CustomerDeliveryTracking
import dev.orestegabo.sequo.core.catalog.CustomerMerchantSubOrder
import dev.orestegabo.sequo.core.catalog.CustomerOrderDetails
import dev.orestegabo.sequo.ui.orders.OrderTrackingStage.*
import kotlin.time.Instant

internal enum class OrderTrackingStage {
    Paid, WaitingForSeller, SellerAccepted, Preparing, ReadyForRider, RiderAssigned, HandedOff, ReceivedAtSequo,
    FinalCourierAssigned, OnTheWay, ReadyAtRelay, ReadyForCollection, Delivered, Collected,
}

internal enum class OrderTrackingNotice {
    DeliveryProblem, Cancelled, MerchantRefused, MerchantConfirmationExpired, MerchantCancelled, MerchantCancellationReview,
    OperationsReview, ReturnRequested, RefundInstructionRecorded, RefundSubmitted, RefundReviewRequired,
    RefundUnconfirmed, Refunded, RefundNotApplicable;

    val isMerchantResponse: Boolean get() = this == MerchantRefused || this == MerchantConfirmationExpired
}

internal enum class OrderRefundTracking(val notice: OrderTrackingNotice) {
    InstructionRecorded(OrderTrackingNotice.RefundInstructionRecorded),
    Submitted(OrderTrackingNotice.RefundSubmitted),
    ReviewRequired(OrderTrackingNotice.RefundReviewRequired),
    Unconfirmed(OrderTrackingNotice.RefundUnconfirmed),
    Confirmed(OrderTrackingNotice.Refunded),
    NotApplicable(OrderTrackingNotice.RefundNotApplicable);

    val awaitsProvider: Boolean get() = this == InstructionRecorded || this == Submitted
}

internal data class OrderConfirmationExpiry(
    val expiredAt: String?,
    val refund: OrderRefundTracking,
    val amountCfa: Int?,
    val refundUpdatedAt: String?,
)

internal data class OrderTrackingStep(val stage: OrderTrackingStage, val reachedAt: String? = null)

internal data class OrderTrackingPart(
    val sellerName: String?,
    val stage: OrderTrackingStage,
    val notice: OrderTrackingNotice? = null,
)

internal data class OrderTrackingProgress(
    val steps: List<OrderTrackingStep>,
    val current: OrderTrackingStage,
    val notice: OrderTrackingNotice? = null,
    val merchantResponseUnderReview: Boolean = false,
    val sellerParts: List<OrderTrackingPart> = emptyList(),
    val confirmationExpiry: OrderConfirmationExpiry? = null,
) {
    val next: OrderTrackingStage?
        get() = if (notice == null) steps.dropWhile { it.stage != current }.getOrNull(1)?.stage else null
}

private val sellerStages = listOf(Paid, WaitingForSeller, SellerAccepted, Preparing)
private val handoffStages = listOf(ReadyForRider, RiderAssigned, HandedOff)
private val riderStages = listOf(ReadyForRider, RiderAssigned, OnTheWay)
private val deliveryStages = riderStages + Delivered
private val relayStages = riderStages + listOf(ReadyAtRelay, Collected)
private val unavailablePartStatuses = setOf("REJECTED", "CANCELLED")
private val persistedOrderStatuses = setOf("ACCEPTED_FOR_FULFILLMENT", "DELIVERED", "CANCELLED", "RETURN_REQUESTED", "REFUNDED")

internal fun CustomerOrderDetails.refundTracking(): OrderRefundTracking? = when (refundStatus) {
    "INSTRUCTION_RECORDED" -> OrderRefundTracking.InstructionRecorded
    "SUBMITTED" -> OrderRefundTracking.Submitted
    "REVIEW_REQUIRED" -> OrderRefundTracking.ReviewRequired
    "UNCONFIRMED" -> OrderRefundTracking.Unconfirmed
    "PROVIDER_CONFIRMED" -> OrderRefundTracking.Confirmed
    "NOT_APPLICABLE" -> OrderRefundTracking.NotApplicable
    else -> OrderRefundTracking.Unconfirmed.takeIf { order.orderStatus == "REFUNDED" }
}

internal fun CustomerOrderDetails.trackingProgress(): OrderTrackingProgress? {
    if (order.orderStatus !in persistedOrderStatuses ||
        order.paymentStatus?.equals("Validated", ignoreCase = true) == false
    ) return null

    val consolidationLegs = deliveries.filter { it.isConsolidationLeg }
    val pickup = order.route == "Pickup"
    val relayRoute = order.route == "PointDeRelai" || (deliveries.isNotEmpty() && deliveries.all { it.isRelay })
    // Multi-shop relay checkout can set the consolidation flag while retaining separate relay deliveries.
    val grouped = !pickup && (order.route == "GroupedSequo" || consolidationLegs.isNotEmpty() ||
        (!relayRoute && order.requiresConsolidation == true))
    val finalDeliveries = deliveries.filter { !it.isConsolidationLeg && (!grouped || it.merchantId == null) }
    val relay = !pickup && (order.route == "PointDeRelai" ||
        (finalDeliveries.isNotEmpty() && finalDeliveries.all { it.isRelay }))
    val stages = sellerStages + if (pickup) {
        listOf(ReadyForCollection, Collected)
    } else {
        handoffStages + (if (grouped) listOf(ReceivedAtSequo, FinalCourierAssigned) else emptyList()) +
            OnTheWay + (if (relay) listOf(ReadyAtRelay, Collected) else listOf(Delivered))
    }

    val paidAt = timeline.firstOrNull { it.eventType == "ACCEPTED_FOR_FULFILLMENT" }?.createdAt ?: order.createdAt
    val finishedAt = order.deliveredAt ?: timeline.lastOrNull { it.eventType == "DELIVERED" }?.createdAt
    val finished = finishedAt != null || order.orderStatus == "DELIVERED" || order.orderStatus == "RETURN_REQUESTED"
    val partStages = merchantSubOrders.map { it.fulfillmentStage(pickup) }
    val sellerStage = partStages.minByOrNull(stages::indexOf) ?: WaitingForSeller
    val sellersReady = partStages.isNotEmpty() && stages.indexOf(sellerStage) >= stages.indexOf(ReadyForRider) &&
        merchantSubOrders.none { it.status in unavailablePartStatuses }

    // First-mile receipts and the consolidated delivery serve different milestones. A direct order
    // needs every known shop's leg before the parent advances through delivery.
    val firstMile = consolidationLegs.takeIf { sellersReady && it.coversParts(merchantSubOrders) }.orEmpty()
    val lastMile = finalDeliveries.takeIf {
        !pickup && (merchantSubOrders.isEmpty() || sellersReady) && (grouped || it.coversParts(merchantSubOrders))
    }.orEmpty()
    val firstMileStage = firstMile.map { delivery ->
        when (val stage = delivery.trackingProgress().current) {
            OnTheWay -> HandedOff
            else -> stage
        }
    }.minByOrNull(stages::indexOf)
    val lastMileStage = lastMile.map { delivery ->
        when (val stage = delivery.trackingProgress().current) {
            ReadyForRider -> if (grouped) ReceivedAtSequo else ReadyForRider
            RiderAssigned -> if (grouped) FinalCourierAssigned else RiderAssigned
            ReadyAtRelay, Collected -> if (relay) ReadyAtRelay else OnTheWay
            Delivered -> OnTheWay
            else -> stage
        }
    }.minByOrNull(stages::indexOf)
    val current = if (finished) stages.last() else listOfNotNull(sellerStage, firstMileStage, lastMileStage).maxBy(stages::indexOf)

    val canBeUnderReview = order.orderStatus == "ACCEPTED_FOR_FULFILLMENT" && !finished
    val responseNotice = timeline.asReversed().firstNotNullOfOrNull { event ->
        when (event.eventType) {
            "MERCHANT_RESPONSE_REJECTED" -> OrderTrackingNotice.MerchantRefused
            "MERCHANT_RESPONSE_EXPIRED" -> OrderTrackingNotice.MerchantConfirmationExpired
            "MERCHANT_CANCELLED_ORDER" -> OrderTrackingNotice.MerchantCancelled.takeIf { order.orderStatus == "CANCELLED" }
            "MERCHANT_CANCELLATION_REVIEW_REQUESTED" -> OrderTrackingNotice.MerchantCancellationReview.takeIf { canBeUnderReview }
            else -> null
        }
    }
    val merchantResponseUnderReview = canBeUnderReview && (orderUnderReview ?: (responseNotice != null))
    val confirmationExpiry = if (!finished &&
        (order.orderStatus == "CANCELLED" || order.orderStatus == "REFUNDED") &&
        responseNotice == OrderTrackingNotice.MerchantConfirmationExpired
    ) {
        val refund = if (order.testOrder) OrderRefundTracking.NotApplicable else refundTracking() ?: OrderRefundTracking.Unconfirmed
        OrderConfirmationExpiry(
            expiredAt = timeline.lastOrNull { it.eventType == "MERCHANT_RESPONSE_EXPIRED" }?.createdAt,
            refund = refund,
            amountCfa = refundAmountCfa?.takeIf { it > 0 && refund != OrderRefundTracking.NotApplicable },
            refundUpdatedAt = refundUpdatedAt.takeUnless { refund == OrderRefundTracking.NotApplicable },
        )
    } else null
    val notice = when {
        confirmationExpiry != null -> OrderTrackingNotice.MerchantConfirmationExpired
        order.orderStatus == "CANCELLED" -> responseNotice ?: OrderTrackingNotice.Cancelled
        order.orderStatus == "RETURN_REQUESTED" -> OrderTrackingNotice.ReturnRequested
        order.orderStatus == "REFUNDED" -> refundTracking()?.notice ?: OrderTrackingNotice.RefundUnconfirmed
        merchantResponseUnderReview && responseNotice == OrderTrackingNotice.MerchantCancellationReview -> responseNotice
        merchantResponseUnderReview && (grouped || merchantSubOrders.size > 1) -> OrderTrackingNotice.OperationsReview
        merchantResponseUnderReview -> responseNotice ?: OrderTrackingNotice.OperationsReview
        !finished && (deliveries.any { it.status == "PROBLEM_REPORTED" || it.status == "CANCELLED" } ||
            merchantSubOrders.any { it.status in unavailablePartStatuses }) -> OrderTrackingNotice.DeliveryProblem
        else -> null
    }
    val sellerNames = lines.mapNotNull { line ->
        val sellerId = line.sellerId ?: return@mapNotNull null
        line.sellerName?.takeIf(String::isNotBlank)?.let { sellerId to it }
    }.toMap()
    val sellerParts = if (partStages.size > 1) merchantSubOrders.zip(partStages) { part, stage ->
        OrderTrackingPart(
            sellerName = part.merchantId?.let(sellerNames::get),
            stage = stage,
            notice = when {
                part.cancellationReviewPending == true -> OrderTrackingNotice.MerchantCancellationReview
                part.responseState == "EXPIRED" -> OrderTrackingNotice.MerchantConfirmationExpired
                part.status == "REJECTED" -> OrderTrackingNotice.MerchantRefused
                part.status == "CANCELLED" -> OrderTrackingNotice.Cancelled
                else -> null
            },
        )
    } else emptyList()
    return progress(stages, current, notice) { stage ->
        when (stage) {
            Paid -> paidAt
            SellerAccepted -> merchantSubOrders.map { it.acceptedAt }.lastPackageTime()
            Preparing -> merchantSubOrders.map { it.preparingAt }.lastPackageTime()
            ReadyForRider, ReadyForCollection -> merchantSubOrders.map { it.packedReadyAt }.lastPackageTime()
            RiderAssigned -> (if (grouped) firstMile else lastMile).map { it.acceptedAt }.lastPackageTime()
            HandedOff -> merchantSubOrders.map { it.handedToCourierAt }.lastPackageTime()
            ReceivedAtSequo -> firstMile.map { leg -> leg.updatedAt.takeIf { leg.status == "HANDED_TO_SEQUO" } }.lastPackageTime()
            FinalCourierAssigned -> lastMile.map { it.acceptedAt }.lastPackageTime()
            OnTheWay -> lastMile.map { it.pickupAt }.lastPackageTime()
            ReadyAtRelay -> lastMile.map { it.relayDepositedAt }.lastPackageTime()
            Delivered, Collected -> finishedAt
            WaitingForSeller -> null
        }
    }.copy(
        merchantResponseUnderReview = merchantResponseUnderReview,
        sellerParts = sellerParts,
        confirmationExpiry = confirmationExpiry,
    )
}

private fun CustomerMerchantSubOrder.fulfillmentStage(pickup: Boolean): OrderTrackingStage = when {
    !pickup && (status == "HANDED_TO_COURIER" || handedToCourierAt != null) -> HandedOff
    status == "PACKED_READY" || (!pickup && packedReadyAt != null) -> if (pickup) ReadyForCollection else ReadyForRider
    status == "PREPARING" || preparingAt != null -> Preparing
    status == "ACCEPTED" || acceptedAt != null -> SellerAccepted
    else -> WaitingForSeller
}

private fun List<CustomerDeliveryTracking>.coversParts(parts: List<CustomerMerchantSubOrder>): Boolean {
    if (isEmpty()) return false
    val knownSellers = mapNotNullTo(mutableSetOf()) { it.merchantId }
    if (knownSellers.isEmpty() || parts.any { it.merchantId == null }) return distinctBy { it.deliveryCode }.size >= parts.size
    return parts.all { it.merchantId in knownSellers }
}

internal fun CustomerOrderDetails.canConfirmCustomerPickup(progress: OrderTrackingProgress?): Boolean =
    order.route == "Pickup" && order.orderStatus == "ACCEPTED_FOR_FULFILLMENT" &&
        order.paymentStatus.equals("Validated", ignoreCase = true) && progress?.current == ReadyForCollection &&
        progress.notice == null && merchantSubOrders.all { (it.packageCount ?: 0) > 0 }

internal fun CustomerDeliveryTracking.trackingProgress(): OrderTrackingProgress {
    val stages = when {
        isConsolidationLeg -> riderStages + ReceivedAtSequo
        isRelay -> relayStages
        else -> deliveryStages
    }
    val notice = when (status) {
        "PROBLEM_REPORTED" -> OrderTrackingNotice.DeliveryProblem
        "CANCELLED" -> OrderTrackingNotice.Cancelled
        else -> null
    }
    val current = when (status) {
        "CREATED" -> ReadyForRider
        "OFFERED_TO_COURIER" -> if (courierAssigned == true) RiderAssigned else ReadyForRider
        "ACCEPTED_BY_COURIER" -> RiderAssigned
        "PICKED_UP_FROM_SELLER" -> OnTheWay
        "HANDED_TO_SEQUO" -> ReceivedAtSequo
        "DEPOSITED_AT_RELAY" -> ReadyAtRelay
        "DELIVERED_TO_CUSTOMER", "RELEASED_BY_RELAY" -> stages.last()
        else -> when {
            deliveredAt != null -> stages.last()
            isRelay && relayDepositedAt != null -> ReadyAtRelay
            pickupAt != null -> OnTheWay
            acceptedAt != null -> RiderAssigned
            else -> ReadyForRider
        }
    }
    return progress(stages, current, notice) { stage ->
        when (stage) {
            RiderAssigned -> acceptedAt
            OnTheWay -> pickupAt
            // This terminal state and its timestamp are written together by SEQUO receipt.
            ReceivedAtSequo -> updatedAt.takeIf { status == "HANDED_TO_SEQUO" }
            ReadyAtRelay -> relayDepositedAt
            Delivered, Collected -> deliveredAt
            else -> null
        }
    }
}

internal val CustomerDeliveryTracking.isConsolidationLeg: Boolean
    get() = destinationType == "SEQUO_CONSOLIDATION" || status == "HANDED_TO_SEQUO"

private val CustomerDeliveryTracking.isRelay: Boolean
    get() = destinationType == "RELAY_POINT" || relayDestination != null || relayDepositedAt != null ||
        status == "DEPOSITED_AT_RELAY" || status == "RELEASED_BY_RELAY"

private fun progress(
    stages: List<OrderTrackingStage>,
    current: OrderTrackingStage,
    notice: OrderTrackingNotice?,
    reachedAt: (OrderTrackingStage) -> String?,
): OrderTrackingProgress {
    val currentIndex = stages.indexOf(current)
    return OrderTrackingProgress(
        steps = stages.mapIndexed { index, stage ->
            OrderTrackingStep(stage, if (index <= currentIndex) reachedAt(stage) else null)
        },
        current = current,
        notice = notice,
    )
}

private fun List<String?>.lastPackageTime(): String? =
    map { value ->
        val timestamp = value ?: return null
        val instant = runCatching { Instant.parse(timestamp) }.getOrNull() ?: return null
        instant to timestamp
    }.maxByOrNull { it.first }?.second
