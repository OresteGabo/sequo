package dev.orestegabo.sequo.logic

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.data.*
import dev.orestegabo.sequo.domain.*
import dev.orestegabo.sequo.logic.*
import dev.orestegabo.sequo.model.*
import dev.orestegabo.sequo.theme.*
import dev.orestegabo.sequo.ui.account.*
import dev.orestegabo.sequo.ui.app.*
import dev.orestegabo.sequo.ui.basket.*
import dev.orestegabo.sequo.ui.catalog.*
import dev.orestegabo.sequo.ui.chrome.*
import dev.orestegabo.sequo.ui.components.*
import dev.orestegabo.sequo.ui.home.*
import dev.orestegabo.sequo.ui.markets.*
import dev.orestegabo.sequo.ui.orders.*
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource
import sequo.shared.generated.resources.*

internal fun baseDelivery(distanceKm: Double): Int =
    calculateDeliveryPricing(DeliveryPricingInput(distanceKm)).baseFeeCfa

internal fun SequoOrder.itemCount(): Int =
    items.sumOf { it.quantity }

internal fun orderTitle(order: SequoOrder): String =
    if (order.itemCount() == 1) {
        order.items.first().name
    } else if (order.sellers.size == 1) {
        "${order.itemCount()} items from ${order.sellers.first()}"
    } else {
        "Grouped Sequo package"
    }

internal fun sellerSummary(order: SequoOrder): String =
    if (order.sellers.size == 1) {
        order.sellers.first()
    } else {
        "${order.sellers.size} sellers: ${order.sellers.take(2).joinToString(" + ")}"
    }

internal fun orderMetaLine(order: SequoOrder): String =
    "${formatCfa(order.amountCfa)} / ${order.itemCount()} item${if (order.itemCount() == 1) "" else "s"} / ${order.paymentMethod}"

internal fun orderTimelineEvents(order: SequoOrder): List<OrderTimelineEvent> {
    val states = orderTimelineStates(order.state)
    return states.mapIndexed { index, state ->
        val isCurrent = state == order.state
        OrderTimelineEvent(
            state = state,
            time = orderTimelineTime(order, state, index, states.lastIndex, isCurrent),
            detail = orderTimelineDetail(order, state, isCurrent),
            isCurrent = isCurrent,
        )
    }.asReversed()
}

internal fun orderTimelineStates(state: SequoOrderState): List<SequoOrderState> {
    val acceptedFlow = listOf(
        SequoOrderState.Ordered,
        SequoOrderState.Paid,
        SequoOrderState.MerchantAccepted,
    )
    val preparedFlow = acceptedFlow + SequoOrderState.Preparing
    val deliveryFlow = preparedFlow + listOf(
        SequoOrderState.ReadyForPickup,
        SequoOrderState.PickedUp,
        SequoOrderState.InDelivery,
    )
    val deliveredFlow = deliveryFlow + SequoOrderState.Delivered
    val returnFlow = deliveredFlow + SequoOrderState.ReturnRequested

    return when (state) {
        SequoOrderState.Ordered -> listOf(SequoOrderState.Ordered)
        SequoOrderState.PaymentPending -> listOf(SequoOrderState.Ordered, SequoOrderState.PaymentPending)
        SequoOrderState.Paid -> listOf(SequoOrderState.Ordered, SequoOrderState.Paid)
        SequoOrderState.MerchantAccepted -> acceptedFlow
        SequoOrderState.MerchantDeclined -> listOf(SequoOrderState.Ordered, SequoOrderState.Paid, SequoOrderState.MerchantDeclined)
        SequoOrderState.Preparing -> preparedFlow
        SequoOrderState.ReadyForPickup -> preparedFlow + SequoOrderState.ReadyForPickup
        SequoOrderState.PickedUp -> preparedFlow + SequoOrderState.ReadyForPickup + SequoOrderState.PickedUp
        SequoOrderState.InDelivery -> deliveryFlow
        SequoOrderState.DeliveryAttempted -> deliveryFlow + SequoOrderState.DeliveryAttempted
        SequoOrderState.Delivered -> deliveredFlow
        SequoOrderState.ReturnRequested -> returnFlow
        SequoOrderState.ReturnInInspection -> returnFlow + SequoOrderState.ReturnInInspection
        SequoOrderState.RefundIssued -> returnFlow + SequoOrderState.ReturnInInspection + SequoOrderState.RefundIssued
        SequoOrderState.ReturnRejected -> returnFlow + SequoOrderState.ReturnInInspection + SequoOrderState.ReturnRejected
        SequoOrderState.CancelledByCustomer -> listOf(SequoOrderState.Ordered, SequoOrderState.CancelledByCustomer)
        SequoOrderState.CancelledByMerchant -> listOf(SequoOrderState.Ordered, SequoOrderState.Paid, SequoOrderState.CancelledByMerchant)
        SequoOrderState.CancelledBySequo -> preparedFlow + SequoOrderState.CancelledBySequo
    }
}

internal fun orderTimelineTime(
    order: SequoOrder,
    state: SequoOrderState,
    index: Int,
    lastIndex: Int,
    isCurrent: Boolean,
): String =
    if (isCurrent) {
        currentTimelineTime(order, state)
    } else {
        val dayPrefix = pastTimelineDayPrefix(order)
        val time = timelineFallbackTime(state)
        if (dayPrefix == null || index < lastIndex - 1) {
            time
        } else {
            "$dayPrefix $time"
        }
    }

internal fun currentTimelineTime(order: SequoOrder, state: SequoOrderState): String {
    val explicitTime = order.dateLine.extractClockTime()
    return when {
        explicitTime != null && order.dateLine.contains("yesterday", ignoreCase = true) -> "Yesterday $explicitTime"
        explicitTime != null && order.dateLine.contains("friday", ignoreCase = true) -> "Friday $explicitTime"
        explicitTime != null -> explicitTime
        state == SequoOrderState.InDelivery -> "In progress"
        order.dateLine.contains("now", ignoreCase = true) -> "Now"
        order.dateLine.contains("min", ignoreCase = true) -> "Now"
        order.dateLine.contains("today", ignoreCase = true) -> "Today ${timelineFallbackTime(state)}"
        order.dateLine.contains("monday", ignoreCase = true) -> "Monday ${timelineFallbackTime(state)}"
        else -> timelineFallbackTime(state)
    }
}

internal fun timelineFallbackTime(state: SequoOrderState): String =
    when (state) {
        SequoOrderState.Ordered -> "11:52"
        SequoOrderState.PaymentPending -> "11:54"
        SequoOrderState.Paid -> "11:58"
        SequoOrderState.MerchantAccepted -> "12:09"
        SequoOrderState.MerchantDeclined -> "12:12"
        SequoOrderState.Preparing -> "12:18"
        SequoOrderState.ReadyForPickup -> "12:31"
        SequoOrderState.PickedUp -> "12:44"
        SequoOrderState.InDelivery -> "12:51"
        SequoOrderState.DeliveryAttempted -> "13:08"
        SequoOrderState.Delivered -> "18:40"
        SequoOrderState.ReturnRequested -> "10:24"
        SequoOrderState.ReturnInInspection -> "14:12"
        SequoOrderState.RefundIssued -> "16:05"
        SequoOrderState.ReturnRejected -> "16:05"
        SequoOrderState.CancelledByCustomer -> "12:02"
        SequoOrderState.CancelledByMerchant -> "12:16"
        SequoOrderState.CancelledBySequo -> "12:27"
    }

internal fun pastTimelineDayPrefix(order: SequoOrder): String? =
    when {
        order.dateLine.contains("yesterday", ignoreCase = true) -> "Yesterday"
        order.dateLine.contains("friday", ignoreCase = true) -> "Friday"
        order.dateLine.contains("monday", ignoreCase = true) -> "Monday"
        else -> null
    }

internal fun String.extractClockTime(): String? {
    val index = windowed(size = 5, step = 1).indexOfFirst { candidate ->
        candidate[0].isDigit() &&
            candidate[1].isDigit() &&
            candidate[2] == ':' &&
            candidate[3].isDigit() &&
            candidate[4].isDigit()
    }
    return if (index >= 0) substring(index, index + 5) else null
}

internal fun orderTimelineDetail(order: SequoOrder, state: SequoOrderState, isCurrent: Boolean): String =
    if (isCurrent) {
        order.dateLine
    } else {
        when (state) {
            SequoOrderState.Ordered -> sellerSummary(order)
            SequoOrderState.PaymentPending -> order.paymentMethod
            SequoOrderState.Paid -> "Paid"
            SequoOrderState.MerchantAccepted -> order.sellers.first()
            SequoOrderState.MerchantDeclined -> "Unavailable"
            SequoOrderState.Preparing -> "Preparing"
            SequoOrderState.ReadyForPickup -> "Ready"
            SequoOrderState.PickedUp -> "Picked up"
            SequoOrderState.InDelivery -> "On route"
            SequoOrderState.DeliveryAttempted -> "Action needed"
            SequoOrderState.Delivered -> "Delivered"
            SequoOrderState.ReturnRequested -> "Relay"
            SequoOrderState.ReturnInInspection -> "Inspection"
            SequoOrderState.RefundIssued -> "Refunded"
            SequoOrderState.ReturnRejected -> "Rejected"
            SequoOrderState.CancelledByCustomer -> "Closed"
            SequoOrderState.CancelledByMerchant -> "Closed"
            SequoOrderState.CancelledBySequo -> "Closed"
        }
    }

internal val SequoOrderState.shouldShowPickupCode: Boolean
    get() = when (this) {
        SequoOrderState.MerchantAccepted,
        SequoOrderState.Preparing,
        SequoOrderState.ReadyForPickup -> true
        SequoOrderState.Ordered,
        SequoOrderState.PaymentPending,
        SequoOrderState.Paid,
        SequoOrderState.MerchantDeclined,
        SequoOrderState.PickedUp,
        SequoOrderState.InDelivery,
        SequoOrderState.DeliveryAttempted,
        SequoOrderState.Delivered,
        SequoOrderState.ReturnRequested,
        SequoOrderState.ReturnInInspection,
        SequoOrderState.RefundIssued,
        SequoOrderState.ReturnRejected,
        SequoOrderState.CancelledByCustomer,
        SequoOrderState.CancelledByMerchant,
        SequoOrderState.CancelledBySequo -> false
    }

internal fun orderNextStepTag(state: SequoOrderState): String =
    when (state) {
        SequoOrderState.Ordered -> "order"
        SequoOrderState.PaymentPending -> "payment"
        SequoOrderState.Paid -> "paid"
        SequoOrderState.MerchantAccepted -> "accepted"
        SequoOrderState.MerchantDeclined -> "declined"
        SequoOrderState.Preparing -> "check"
        SequoOrderState.ReadyForPickup -> "ready"
        SequoOrderState.PickedUp -> "pickup"
        SequoOrderState.InDelivery -> "route"
        SequoOrderState.DeliveryAttempted -> "action"
        SequoOrderState.Delivered -> "72h"
        SequoOrderState.ReturnRequested -> "relay"
        SequoOrderState.ReturnInInspection -> "inspect"
        SequoOrderState.RefundIssued -> "refund"
        SequoOrderState.ReturnRejected -> "support"
        SequoOrderState.CancelledByCustomer -> "closed"
        SequoOrderState.CancelledByMerchant -> "closed"
        SequoOrderState.CancelledBySequo -> "closed"
    }

internal fun orderNextStepTitle(state: SequoOrderState): String =
    when (state) {
        SequoOrderState.Ordered -> "Complete payment"
        SequoOrderState.PaymentPending -> "Validate payment"
        SequoOrderState.Paid -> "Merchant checks availability"
        SequoOrderState.MerchantAccepted -> "Prepare the package"
        SequoOrderState.MerchantDeclined -> "Payment reversal"
        SequoOrderState.Preparing -> "Item check"
        SequoOrderState.ReadyForPickup -> "Assign a rider"
        SequoOrderState.PickedUp -> "Route consolidation"
        SequoOrderState.InDelivery -> "Follow the rider"
        SequoOrderState.DeliveryAttempted -> "Resolve delivery"
        SequoOrderState.Delivered -> "Return window"
        SequoOrderState.ReturnRequested -> "Drop-off received"
        SequoOrderState.ReturnInInspection -> "Inspection in progress"
        SequoOrderState.RefundIssued -> "Refund triggered"
        SequoOrderState.ReturnRejected -> "Return rejected"
        SequoOrderState.CancelledByCustomer -> "Order closed"
        SequoOrderState.CancelledByMerchant -> "Order closed"
        SequoOrderState.CancelledBySequo -> "Order closed"
    }

internal fun orderNextStepDetail(state: SequoOrderState): String =
    when (state) {
        SequoOrderState.Ordered -> "Yas / Moov"
        SequoOrderState.PaymentPending -> "Validate"
        SequoOrderState.Paid -> "Merchant check"
        SequoOrderState.MerchantAccepted -> "Pack"
        SequoOrderState.MerchantDeclined -> "Reverse"
        SequoOrderState.Preparing -> "Photo"
        SequoOrderState.ReadyForPickup -> "Pickup code"
        SequoOrderState.PickedUp -> "Group route"
        SequoOrderState.InDelivery -> "Track"
        SequoOrderState.DeliveryAttempted -> "Contact"
        SequoOrderState.Delivered -> "72 hours"
        SequoOrderState.ReturnRequested -> "Relay"
        SequoOrderState.ReturnInInspection -> "Inspect"
        SequoOrderState.RefundIssued -> "Done"
        SequoOrderState.ReturnRejected -> "Support"
        SequoOrderState.CancelledByCustomer -> "Closed"
        SequoOrderState.CancelledByMerchant -> "Closed"
        SequoOrderState.CancelledBySequo -> "Closed"
    }

internal fun pickupCodeFor(orderId: String): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    var value = orderId.fold(0) { accumulator, character ->
        ((accumulator * 31) + character.code).and(0x7fffffff)
    }
    return buildString {
        repeat(6) { index ->
            value = ((value * 1103515245) + 12345 + index).and(0x7fffffff)
            append(alphabet[value % alphabet.length])
        }
    }
}

internal fun orderStateColor(state: SequoOrderState): Color =
    when (state) {
        SequoOrderState.Ordered -> SequoSecondary
        SequoOrderState.PaymentPending -> SequoSecondary
        SequoOrderState.Paid -> SequoPrimary
        SequoOrderState.MerchantAccepted -> SequoPrimary
        SequoOrderState.MerchantDeclined -> Color(0xFF9A5A4E)
        SequoOrderState.Preparing -> SequoAccent
        SequoOrderState.ReadyForPickup -> SequoPrimary
        SequoOrderState.PickedUp -> SequoPrimary
        SequoOrderState.InDelivery -> SequoPrimary
        SequoOrderState.DeliveryAttempted -> SequoSecondary
        SequoOrderState.Delivered -> SequoPrimary
        SequoOrderState.ReturnRequested -> SequoSecondary
        SequoOrderState.ReturnInInspection -> SequoSecondary
        SequoOrderState.RefundIssued -> SequoAccent
        SequoOrderState.ReturnRejected -> Color(0xFF9A5A4E)
        SequoOrderState.CancelledByCustomer -> Color(0xFF9A5A4E)
        SequoOrderState.CancelledByMerchant -> Color(0xFF9A5A4E)
        SequoOrderState.CancelledBySequo -> Color(0xFF9A5A4E)
    }

internal fun formatDistance(km: Double): String {
    val tenths = (km * 10).roundToInt()
    return if (tenths % 10 == 0) "${tenths / 10} km" else "${tenths / 10}.${tenths % 10} km"
}

internal fun formatCfa(amount: Int): String = formatCfa(amount.toLong())

internal fun formatCfa(amount: Long): String =
    amount.toString().reversed().chunked(3).joinToString(" ").reversed() + " CFA"

internal fun formatCompactCfa(amount: Int): String {
    fun compact(value: Double, suffix: String): String {
        val tenths = (value * 10).roundToInt()
        val valueText = if (tenths % 10 == 0) "${tenths / 10}$suffix" else "${tenths / 10}.${tenths % 10}$suffix"
        return "$valueText F"
    }

    return when {
        amount >= 1_000_000 -> compact(amount / 1_000_000.0, "M")
        amount >= 1_000 -> compact(amount / 1_000.0, "k")
        else -> "$amount F"
    }
}
