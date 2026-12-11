package dev.orestegabo.sequo.ui.orders

import dev.orestegabo.sequo.core.catalog.CustomerDeliveryTracking
import dev.orestegabo.sequo.core.catalog.CustomerOrderDetails
import dev.orestegabo.sequo.ui.orders.OrderTrackingStage.*
import kotlin.time.Instant

internal enum class OrderTrackingStage {
    Paid, WaitingForSeller, Preparing, ReadyForRider, RiderAssigned, OnTheWay, ReadyAtRelay, Delivered, Collected,
}

internal enum class OrderTrackingNotice { DeliveryProblem, Cancelled, ReturnRequested, Refunded }

internal data class OrderTrackingStep(val stage: OrderTrackingStage, val reachedAt: String? = null)

internal data class OrderTrackingProgress(
    val steps: List<OrderTrackingStep>,
    val current: OrderTrackingStage,
    val notice: OrderTrackingNotice? = null,
) {
    val next: OrderTrackingStage?
        get() = if (notice == null) steps.dropWhile { it.stage != current }.getOrNull(1)?.stage else null
}

private val sellerStages = listOf(Paid, WaitingForSeller, Preparing)
private val riderStages = listOf(ReadyForRider, RiderAssigned, OnTheWay)
private val deliveryStages = riderStages + Delivered
private val relayStages = riderStages + listOf(ReadyAtRelay, Collected)
private val readyStatuses = setOf("PACKED_READY", "HANDED_TO_COURIER")
private val preparingStatuses = readyStatuses + "PREPARING"
private val persistedOrderStatuses = setOf("ACCEPTED_FOR_FULFILLMENT", "DELIVERED", "CANCELLED", "RETURN_REQUESTED", "REFUNDED")

internal fun CustomerOrderDetails.trackingProgress(): OrderTrackingProgress? {
    if (order.orderStatus !in persistedOrderStatuses ||
        order.paymentStatus?.equals("Validated", ignoreCase = true) == false
    ) return null

    val finalDeliveries = deliveries.filterNot { it.isConsolidationLeg }
    val pickup = order.route == "Pickup"
    val relay = !pickup && (order.route == "PointDeRelai" ||
        (finalDeliveries.isNotEmpty() && finalDeliveries.all { it.isRelay }))
    val stages = sellerStages + when {
        pickup -> listOf(Collected)
        relay -> relayStages
        else -> deliveryStages
    }

    val paidAt = timeline.firstOrNull { it.eventType == "ACCEPTED_FOR_FULFILLMENT" }?.createdAt ?: order.createdAt
    val finishedAt = order.deliveredAt ?: timeline.lastOrNull { it.eventType == "DELIVERED" }?.createdAt
    val finished = finishedAt != null || order.orderStatus == "DELIVERED" || order.orderStatus == "RETURN_REQUESTED"
    val sellersReady = merchantSubOrders.isNotEmpty() && merchantSubOrders.all {
        it.status in readyStatuses || it.packedReadyAt != null
    }
    val allSellersPreparing = merchantSubOrders.isNotEmpty() && merchantSubOrders.all {
        it.status in preparingStatuses || it.preparingAt != null
    }
    val sellerStage = when {
        sellersReady && !pickup -> ReadyForRider
        sellersReady || allSellersPreparing -> Preparing
        else -> WaitingForSeller
    }

    // A customer delivery leg can advance the order only once the known seller packages are ready.
    // Grouped orders use one final delivery for the combined packages.
    val allPackagesTracked = order.requiresConsolidation == true || order.route == "GroupedSequo" ||
        finalDeliveries.size >= merchantSubOrders.size
    val finalProgress = if (!pickup && allPackagesTracked && (merchantSubOrders.isEmpty() || sellersReady)) {
        finalDeliveries.map { it.trackingProgress() }
    } else {
        emptyList()
    }
    val deliveryStageIndex = finalProgress.minOfOrNull { progress ->
        // The order's own delivered status is authoritative for the last milestone.
        val stage = when (progress.current) {
            ReadyAtRelay, Collected -> if (relay) ReadyAtRelay else OnTheWay
            Delivered -> OnTheWay
            else -> progress.current
        }
        stages.indexOf(stage)
    }
    val current = when {
        finished -> stages.last()
        deliveryStageIndex != null -> stages[deliveryStageIndex]
        else -> sellerStage
    }
    val notice = when (order.orderStatus) {
        "CANCELLED" -> OrderTrackingNotice.Cancelled
        "RETURN_REQUESTED" -> OrderTrackingNotice.ReturnRequested
        "REFUNDED" -> OrderTrackingNotice.Refunded
        else -> if (!finished && (deliveries.any { it.status == "PROBLEM_REPORTED" || it.status == "CANCELLED" } ||
                merchantSubOrders.any { it.status == "REJECTED" || it.status == "CANCELLED" })
        ) OrderTrackingNotice.DeliveryProblem else null
    }
    return progress(stages, current, notice) { stage ->
        when (stage) {
            Paid -> paidAt
            Preparing -> merchantSubOrders.map { it.preparingAt }.lastPackageTime()
            ReadyForRider -> merchantSubOrders.map { it.packedReadyAt }.lastPackageTime()
            RiderAssigned, OnTheWay, ReadyAtRelay -> finalProgress
                .map { milestone -> milestone.steps.firstOrNull { it.stage == stage }?.reachedAt }.lastPackageTime()
            Delivered, Collected -> finishedAt
            WaitingForSeller -> null
        }
    }
}

internal fun CustomerDeliveryTracking.trackingProgress(): OrderTrackingProgress {
    val stages = when {
        isConsolidationLeg -> riderStages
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
        "PICKED_UP_FROM_SELLER", "HANDED_TO_SEQUO" -> OnTheWay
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
            ReadyAtRelay -> relayDepositedAt
            Delivered, Collected -> deliveredAt
            else -> null
        }
    }
}

private val CustomerDeliveryTracking.isConsolidationLeg: Boolean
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
