package dev.orestegabo.sequo.ui.basket

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.settings.appText
import sequo.shared.generated.resources.Res
import sequo.shared.generated.resources.basket_delivery
import sequo.shared.generated.resources.cart_step_payment
import sequo.shared.generated.resources.cart_step_progress
import sequo.shared.generated.resources.nav_basket_title

internal enum class CheckoutStep { Cart, Delivery, Payment }

@Composable
internal fun checkoutStepLabels(): List<String> = listOf(
    appText(Res.string.nav_basket_title),
    appText(Res.string.basket_delivery),
    appText(Res.string.cart_step_payment),
)

@Composable
internal fun CheckoutStep.progressDescription(labels: List<String>): String =
    appText(Res.string.cart_step_progress)
        .replace("%1\$d", (ordinal + 1).toString())
        .replace("%2\$d", CheckoutStep.entries.size.toString())
        .replace("%3\$s", labels[ordinal])

internal val ColorScheme.cartScreenBackground: Color
    get() = if (background.luminance() > 0.5f) lerp(background, Color(0xFFFAF6EF), 0.5f) else background

@Composable
internal fun CheckoutProgress(
    currentStep: CheckoutStep,
    labels: List<String>,
    stepDescription: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val steps = CheckoutStep.entries
    val markerSize = 32.dp
    Surface(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = stepDescription
        },
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Canvas(Modifier.fillMaxWidth().height(markerSize)) {
                val spacing = size.width / steps.size
                val first = spacing / 2f
                val last = size.width - first
                val leftToRight = layoutDirection == LayoutDirection.Ltr
                val start = if (leftToRight) first else last
                val direction = if (leftToRight) 1 else -1
                drawLine(
                    color = colors.outlineVariant,
                    start = Offset(first, center.y),
                    end = Offset(last, center.y),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                val filledSegments = currentStep.ordinal.coerceAtLeast(1)
                drawLine(
                    color = colors.primary,
                    start = Offset(start, center.y),
                    end = Offset(start + direction * spacing * filledSegments, center.y),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            Row(Modifier.fillMaxWidth()) {
                steps.forEach { step ->
                    val current = step == currentStep
                    val complete = step < currentStep
                    Column(
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(markerSize),
                            shape = CircleShape,
                            color = when {
                                current -> colors.primary
                                complete -> colors.primaryContainer
                                else -> colors.surface
                            },
                            border = if (current || complete) null else BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (complete) Icons.Filled.Check else when (step) {
                                        CheckoutStep.Cart -> Icons.Outlined.ShoppingCart
                                        CheckoutStep.Delivery -> Icons.Outlined.LocalShipping
                                        CheckoutStep.Payment -> Icons.Outlined.AccountBalanceWallet
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp),
                                    tint = when {
                                        current -> colors.onPrimary
                                        complete -> colors.onPrimaryContainer
                                        else -> colors.onSurfaceVariant
                                    },
                                )
                            }
                        }
                        Text(
                            text = "${step.ordinal + 1}. ${labels[step.ordinal]}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                            color = if (current) colors.primary else colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CompactCheckoutProgress(
    currentStep: CheckoutStep,
    labels: List<String>,
    stepDescription: String,
    modifier: Modifier = Modifier,
    nextStepDescription: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val nextStep = CheckoutStep.entries.getOrNull(currentStep.ordinal + 1)
    val nextLabel = nextStep?.let { labels[it.ordinal] }
    val description = if (nextLabel == null) stepDescription
        else "$stepDescription. ${nextStepDescription ?: nextLabel}"
    val labelStyle = MaterialTheme.typography.labelMedium

    Row(
        modifier = modifier.heightIn(min = 18.dp).clearAndSetSemantics {
            contentDescription = description
        },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (step in CheckoutStep.entries) {
                Box(
                    Modifier.size(width = if (step == currentStep) 11.dp else 7.dp, height = 3.dp)
                        .background(
                            color = when {
                                step == currentStep -> colors.primary
                                step < currentStep -> colors.primary.copy(alpha = 0.62f)
                                else -> colors.outlineVariant
                            },
                            shape = CircleShape,
                        ),
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = labels[currentStep.ordinal],
                modifier = Modifier.align(Alignment.CenterVertically),
                style = labelStyle,
                fontWeight = FontWeight.Bold,
                color = colors.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (nextLabel != null) {
                Row(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = colors.onSurfaceVariant,
                    )
                    Text(
                        text = nextLabel,
                        style = labelStyle,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
