package dev.orestegabo.sequo.ui.orders

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.formatCfa
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*
import kotlin.time.Instant

@Composable
internal fun OrderTrackingSummary(progress: OrderTrackingProgress) {
    val notice = progress.notice
    if (notice != null) {
        OrderTrackingNoticeCard(
            notice,
            progress.merchantResponseUnderReview,
            detailOverride = progress.confirmationExpiry?.let { expiry ->
                visibleExpiryRefund(expiry)?.expiryLabel ?: Res.string.orders_tracking_cancelled
            },
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    val current = appText(progress.current.label)
    val next = progress.next?.let { appText(Res.string.orders_tracking_next).replace("%1\$s", appText(it.label)) }
    val currentIndex = progress.steps.indexOfFirst { it.stage == progress.current }
    Surface(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = listOfNotNull(current, next).joinToString(". ")
            liveRegion = LiveRegionMode.Polite
        },
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerLow,
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(32.dp).background(colors.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = progress.current.icon,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = colors.onPrimaryContainer,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = current,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                    )
                    if (next != null) {
                        Text(next, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
            if (progress.steps.size > 1) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    progress.steps.forEachIndexed { index, _ ->
                        Box(
                            Modifier.weight(1f).height(4.dp).background(
                                color = when {
                                    index == currentIndex -> colors.primary
                                    index < currentIndex -> colors.primary.copy(alpha = 0.62f)
                                    else -> colors.outlineVariant
                                },
                                shape = CircleShape,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun OrderTrackingTimeline(progress: OrderTrackingProgress, showTitle: Boolean = true) {
    val currentIndex = progress.steps.indexOfFirst { it.stage == progress.current }
    val notice = progress.notice
    val steps = if (notice == null) progress.steps else progress.steps.take(currentIndex + 1)
    val finished = progress.steps.lastOrNull()?.stage == progress.current
    val expiry = progress.confirmationExpiry
    val refund = visibleExpiryRefund(expiry)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showTitle) {
            Text(
                text = appText(Res.string.orders_tracking_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        if (notice != null && expiry == null) OrderTrackingNoticeCard(notice, progress.merchantResponseUnderReview)
        Column {
            steps.forEachIndexed { index, step ->
                OrderTrackingTimelineRow(
                    label = step.stage.label,
                    icon = step.stage.icon,
                    reachedAt = step.reachedAt,
                    current = index == currentIndex && notice == null && !finished,
                    completed = index < currentIndex || (index == currentIndex && (notice != null || finished)),
                    hasPrevious = index > 0,
                    hasNext = index < steps.lastIndex || expiry != null,
                )
            }
            if (expiry != null) {
                OrderTrackingTimelineRow(
                    label = OrderTrackingNotice.MerchantConfirmationExpired.label,
                    icon = Icons.Outlined.Schedule,
                    reachedAt = expiry.expiredAt,
                    current = false,
                    completed = true,
                    hasPrevious = steps.isNotEmpty(),
                    hasNext = refund != null,
                    detail = appText(Res.string.orders_tracking_expiry_cancelled),
                )
                if (refund != null) {
                    val finishedRefund = refund == OrderRefundTracking.Confirmed || refund == OrderRefundTracking.NotApplicable
                    OrderTrackingTimelineRow(
                        label = refund.expiryLabel,
                        icon = if (refund == OrderRefundTracking.Confirmed) Icons.Filled.Check else Icons.Outlined.CreditCard,
                        reachedAt = expiry.refundUpdatedAt,
                        current = !finishedRefund,
                        completed = finishedRefund,
                        hasPrevious = true,
                        hasNext = false,
                        detail = appText(refund.expiryDetail),
                        amountCfa = expiry.amountCfa,
                    )
                }
            }
        }
    }
}

@Composable
internal fun OrderTrackingParts(parts: List<OrderTrackingPart>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = appText(Res.string.orders_tracking_shop_packages),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        parts.forEach { part ->
            val status = when (part.notice) {
                OrderTrackingNotice.MerchantRefused -> Res.string.orders_tracking_part_refused
                OrderTrackingNotice.Cancelled -> Res.string.orders_tracking_part_cancelled
                null -> part.stage.label
                else -> part.notice.label
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    part.sellerName ?: appText(Res.string.orders_tracking_shop_package),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    appText(status),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun OrderTrackingTimelineRow(
    label: StringResource,
    icon: ImageVector,
    reachedAt: String?,
    current: Boolean,
    completed: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    detail: String? = null,
    amountCfa: Int? = null,
) {
    val colors = MaterialTheme.colorScheme
    val markerSize = 26.dp
    val upcoming = !current && !completed
    val stage = appText(label)
    val status = detail ?: appText(when {
        current -> Res.string.orders_tracking_current
        completed -> Res.string.orders_tracking_completed
        else -> Res.string.orders_tracking_upcoming
    })
    val metadata = listOfNotNull(amountCfa?.let(::formatCfa), reachedAt?.let(::trackingTimestamp))
        .joinToString(" · ").takeIf(String::isNotEmpty)
    val activeConnector = colors.primary.copy(alpha = 0.4f)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).height(IntrinsicSize.Min)
            .clearAndSetSemantics {
                val announcement = if (upcoming) "$status. $stage" else "$stage. $status"
                contentDescription = listOfNotNull(announcement, metadata).joinToString(". ")
                if (detail != null) liveRegion = LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(markerSize).fillMaxHeight()) {
            Canvas(Modifier.matchParentSize()) {
                val middle = Offset(center.x, markerSize.toPx() / 2f)
                if (hasPrevious) {
                    drawLine(
                        color = if (current || completed) activeConnector else colors.outlineVariant,
                        start = Offset(center.x, 0f),
                        end = middle,
                        strokeWidth = 2.dp.toPx(),
                    )
                }
                if (hasNext) {
                    drawLine(
                        color = if (completed) activeConnector else colors.outlineVariant,
                        start = middle,
                        end = Offset(center.x, size.height),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
            Surface(
                modifier = Modifier.size(markerSize),
                shape = CircleShape,
                color = when {
                    current -> colors.primary
                    completed -> colors.primaryContainer
                    else -> colors.surface
                },
                contentColor = when {
                    current -> colors.onPrimary
                    completed -> colors.onPrimaryContainer
                    else -> colors.onSurfaceVariant
                },
                border = if (current || completed) null else BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = when {
                            upcoming -> Icons.Outlined.Schedule
                            completed && detail == null -> Icons.Filled.Check
                            else -> icon
                        },
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Column(
            Modifier.weight(1f).padding(top = 3.dp, bottom = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = if (upcoming) "$status · $stage" else stage,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    current -> colors.primary
                    completed -> colors.onSurface
                    else -> colors.onSurfaceVariant
                },
            )
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (metadata != null) {
                Text(metadata, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun OrderTrackingNoticeCard(
    notice: OrderTrackingNotice,
    responseUnderReview: Boolean,
    detailOverride: StringResource? = null,
) {
    val colors = MaterialTheme.colorScheme
    val error = notice.isMerchantResponse || notice in setOf(
        OrderTrackingNotice.DeliveryProblem, OrderTrackingNotice.Cancelled, OrderTrackingNotice.MerchantCancelled,
    )
    val detail = detailOverride ?: when {
        notice == OrderTrackingNotice.MerchantCancelled -> Res.string.orders_tracking_paid
        notice == OrderTrackingNotice.MerchantCancellationReview -> Res.string.orders_tracking_merchant_review
        notice.isMerchantResponse -> if (responseUnderReview) Res.string.orders_tracking_merchant_review else Res.string.orders_tracking_merchant_cancelled
        else -> null
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (error) colors.errorContainer else colors.surfaceContainerLow,
        contentColor = if (error) colors.onErrorContainer else colors.onSurfaceVariant,
    ) {
        Row(
            Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = when (notice) {
                    OrderTrackingNotice.DeliveryProblem -> Icons.Outlined.ErrorOutline
                    OrderTrackingNotice.Cancelled, OrderTrackingNotice.MerchantRefused, OrderTrackingNotice.MerchantCancelled -> Icons.Filled.Close
                    OrderTrackingNotice.ReturnRequested, OrderTrackingNotice.MerchantConfirmationExpired,
                    OrderTrackingNotice.MerchantCancellationReview, OrderTrackingNotice.OperationsReview,
                    OrderTrackingNotice.RefundInstructionRecorded, OrderTrackingNotice.RefundSubmitted,
                    OrderTrackingNotice.RefundReviewRequired, OrderTrackingNotice.RefundUnconfirmed -> Icons.Outlined.Schedule
                    OrderTrackingNotice.Refunded, OrderTrackingNotice.RefundNotApplicable -> Icons.Filled.Check
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(appText(notice.label), style = MaterialTheme.typography.labelLarge)
                detail?.let { Text(appText(it), style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

// Keep the event's UTC time explicit and omit values the server did not confirm.
private fun trackingTimestamp(value: String): String? {
    val utc = runCatching { Instant.parse(value) }.getOrNull()?.toString() ?: return null
    return "${utc.substringBefore('T')} · ${utc.substringAfter('T').take(5)} UTC"
}

internal val OrderTrackingStage.label: StringResource
    get() = when (this) {
        OrderTrackingStage.Paid -> Res.string.orders_tracking_paid
        OrderTrackingStage.WaitingForSeller -> Res.string.orders_tracking_waiting_seller
        OrderTrackingStage.SellerAccepted -> Res.string.orders_tracking_merchant_accepted
        OrderTrackingStage.Preparing -> Res.string.orders_tracking_preparing
        OrderTrackingStage.ReadyForRider -> Res.string.orders_tracking_ready_rider
        OrderTrackingStage.RiderAssigned -> Res.string.orders_tracking_rider_assigned
        OrderTrackingStage.HandedOff -> Res.string.orders_tracking_handed_off
        OrderTrackingStage.FinalCourierAssigned -> Res.string.orders_tracking_final_rider_assigned
        OrderTrackingStage.OnTheWay -> Res.string.orders_tracking_on_the_way
        OrderTrackingStage.ReceivedAtSequo -> Res.string.orders_tracking_received_at_sequo
        OrderTrackingStage.ReadyAtRelay -> Res.string.orders_tracking_ready_at_relay
        OrderTrackingStage.ReadyForCollection -> Res.string.orders_tracking_ready_for_collection
        OrderTrackingStage.Delivered -> Res.string.orders_delivered
        OrderTrackingStage.Collected -> Res.string.orders_tracking_collected
    }

private val OrderTrackingStage.icon: ImageVector
    get() = when (this) {
        OrderTrackingStage.Paid -> Icons.Outlined.CreditCard
        OrderTrackingStage.WaitingForSeller, OrderTrackingStage.ReadyAtRelay, OrderTrackingStage.ReadyForCollection -> Icons.Outlined.Storefront
        OrderTrackingStage.SellerAccepted -> Icons.Filled.Check
        OrderTrackingStage.Preparing, OrderTrackingStage.ReadyForRider -> Icons.Outlined.Inventory2
        OrderTrackingStage.RiderAssigned, OrderTrackingStage.HandedOff, OrderTrackingStage.FinalCourierAssigned,
        OrderTrackingStage.OnTheWay -> Icons.Outlined.LocalShipping
        OrderTrackingStage.Delivered, OrderTrackingStage.ReceivedAtSequo -> Icons.Filled.Check
        OrderTrackingStage.Collected -> Icons.Outlined.ShoppingBag
    }

internal val OrderTrackingNotice.label: StringResource
    get() = when (this) {
        OrderTrackingNotice.DeliveryProblem -> Res.string.orders_delivery_problem
        OrderTrackingNotice.Cancelled -> Res.string.orders_tracking_cancelled
        OrderTrackingNotice.MerchantRefused -> Res.string.orders_tracking_merchant_refused
        OrderTrackingNotice.MerchantConfirmationExpired -> Res.string.orders_tracking_merchant_expired
        OrderTrackingNotice.MerchantCancelled -> Res.string.orders_tracking_merchant_cancelled_by_shop
        OrderTrackingNotice.MerchantCancellationReview -> Res.string.orders_tracking_merchant_cancellation_review
        OrderTrackingNotice.OperationsReview -> Res.string.orders_tracking_merchant_review
        OrderTrackingNotice.ReturnRequested -> Res.string.orders_return_requested
        OrderTrackingNotice.RefundInstructionRecorded -> Res.string.orders_tracking_refund_instruction
        OrderTrackingNotice.RefundSubmitted -> Res.string.orders_tracking_refund_submitted
        OrderTrackingNotice.RefundReviewRequired -> Res.string.orders_tracking_refund_review
        OrderTrackingNotice.RefundUnconfirmed -> Res.string.orders_tracking_refund_unconfirmed
        OrderTrackingNotice.Refunded -> Res.string.orders_refunded
        OrderTrackingNotice.RefundNotApplicable -> Res.string.orders_tracking_refund_not_applicable
    }

@Composable
private fun visibleExpiryRefund(expiry: OrderConfirmationExpiry?): OrderRefundTracking? =
    expiry?.refund?.takeUnless { it == OrderRefundTracking.NotApplicable && LocalOrdersScreenshotMode.current }

private val OrderRefundTracking.expiryLabel: StringResource
    get() = when (this) {
        OrderRefundTracking.InstructionRecorded -> Res.string.orders_tracking_refund_pending
        OrderRefundTracking.Confirmed -> Res.string.orders_tracking_refund_confirmed
        else -> notice.label
    }

private val OrderRefundTracking.expiryDetail: StringResource
    get() = when (this) {
        OrderRefundTracking.InstructionRecorded -> Res.string.orders_tracking_refund_pending_detail
        OrderRefundTracking.Submitted -> Res.string.orders_tracking_refund_submitted_detail
        OrderRefundTracking.ReviewRequired -> Res.string.orders_tracking_refund_review_detail
        OrderRefundTracking.Unconfirmed -> Res.string.orders_tracking_refund_unconfirmed_detail
        OrderRefundTracking.Confirmed -> Res.string.orders_tracking_refund_confirmed_detail
        OrderRefundTracking.NotApplicable -> Res.string.orders_tracking_refund_not_applicable_detail
    }
