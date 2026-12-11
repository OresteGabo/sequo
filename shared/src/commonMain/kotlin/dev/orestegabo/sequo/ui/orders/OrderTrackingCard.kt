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
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*
import kotlin.time.Instant

@Composable
internal fun OrderTrackingSummary(progress: OrderTrackingProgress) {
    val notice = progress.notice
    if (notice != null) {
        OrderTrackingNoticeCard(notice)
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
    val finished = progress.current == OrderTrackingStage.Delivered || progress.current == OrderTrackingStage.Collected
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showTitle) {
            Text(
                text = appText(Res.string.orders_tracking_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        if (notice != null) OrderTrackingNoticeCard(notice)
        Column {
            steps.forEachIndexed { index, step ->
                OrderTrackingTimelineRow(
                    step = step,
                    current = index == currentIndex && notice == null && !finished,
                    completed = index < currentIndex || (index == currentIndex && (notice != null || finished)),
                    hasPrevious = index > 0,
                    hasNext = index < steps.lastIndex,
                )
            }
        }
    }
}

@Composable
private fun OrderTrackingTimelineRow(
    step: OrderTrackingStep,
    current: Boolean,
    completed: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val markerSize = 26.dp
    val stage = appText(step.stage.label)
    val status = appText(when {
        current -> Res.string.orders_tracking_current
        completed -> Res.string.orders_tracking_completed
        else -> Res.string.orders_tracking_upcoming
    })
    val timestamp = step.reachedAt?.let(::trackingTimestamp)
    val activeConnector = colors.primary.copy(alpha = 0.4f)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).height(IntrinsicSize.Min)
            .clearAndSetSemantics {
                contentDescription = listOfNotNull(stage, status, timestamp).joinToString(". ")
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
                        imageVector = if (completed) Icons.Filled.Check else step.stage.icon,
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
                text = stage,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    current -> colors.primary
                    completed -> colors.onSurface
                    else -> colors.onSurfaceVariant
                },
            )
            if (timestamp != null) {
                Text(timestamp, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun OrderTrackingNoticeCard(notice: OrderTrackingNotice) {
    val colors = MaterialTheme.colorScheme
    val error = notice == OrderTrackingNotice.DeliveryProblem || notice == OrderTrackingNotice.Cancelled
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
                    OrderTrackingNotice.Cancelled -> Icons.Filled.Close
                    OrderTrackingNotice.ReturnRequested -> Icons.Outlined.Schedule
                    OrderTrackingNotice.Refunded -> Icons.Filled.Check
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(appText(notice.label), style = MaterialTheme.typography.labelLarge)
        }
    }
}

// Keep the event's UTC time explicit and omit values the server did not confirm.
private fun trackingTimestamp(value: String): String? {
    val utc = runCatching { Instant.parse(value) }.getOrNull()?.toString() ?: return null
    return "${utc.substringBefore('T')} · ${utc.substringAfter('T').take(5)} UTC"
}

private val OrderTrackingStage.label: StringResource
    get() = when (this) {
        OrderTrackingStage.Paid -> Res.string.orders_tracking_paid
        OrderTrackingStage.WaitingForSeller -> Res.string.orders_tracking_waiting_seller
        OrderTrackingStage.Preparing -> Res.string.orders_tracking_preparing
        OrderTrackingStage.ReadyForRider -> Res.string.orders_tracking_ready_rider
        OrderTrackingStage.RiderAssigned -> Res.string.orders_tracking_rider_assigned
        OrderTrackingStage.OnTheWay -> Res.string.orders_tracking_on_the_way
        OrderTrackingStage.ReadyAtRelay -> Res.string.orders_tracking_ready_at_relay
        OrderTrackingStage.Delivered -> Res.string.orders_delivered
        OrderTrackingStage.Collected -> Res.string.orders_tracking_collected
    }

private val OrderTrackingStage.icon: ImageVector
    get() = when (this) {
        OrderTrackingStage.Paid -> Icons.Outlined.CreditCard
        OrderTrackingStage.WaitingForSeller, OrderTrackingStage.ReadyAtRelay -> Icons.Outlined.Storefront
        OrderTrackingStage.Preparing, OrderTrackingStage.ReadyForRider -> Icons.Outlined.Inventory2
        OrderTrackingStage.RiderAssigned, OrderTrackingStage.OnTheWay -> Icons.Outlined.LocalShipping
        OrderTrackingStage.Delivered -> Icons.Filled.Check
        OrderTrackingStage.Collected -> Icons.Outlined.ShoppingBag
    }

private val OrderTrackingNotice.label: StringResource
    get() = when (this) {
        OrderTrackingNotice.DeliveryProblem -> Res.string.orders_delivery_problem
        OrderTrackingNotice.Cancelled -> Res.string.orders_tracking_cancelled
        OrderTrackingNotice.ReturnRequested -> Res.string.orders_return_requested
        OrderTrackingNotice.Refunded -> Res.string.orders_refunded
    }
