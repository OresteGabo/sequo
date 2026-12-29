package dev.orestegabo.sequo.ui.basket

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.settings.appText
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

internal enum class DeliveryRecovery { EditPin, ReloadAddresses, ReloadRelays, RefreshQuote, SwitchDestination }

internal enum class CheckoutDeliveryIssue(
    val title: StringResource,
    val body: StringResource,
    val recovery: DeliveryRecovery,
) {
    MissingPin(Res.string.checkout_quote_missing_pin_title, Res.string.cart_quote_address_requires_pin, DeliveryRecovery.EditPin),
    OutsideTogo(Res.string.checkout_quote_outside_togo_title, Res.string.cart_quote_address_outside_togo, DeliveryRecovery.EditPin),
    OutsideCoverage(Res.string.checkout_quote_outside_zone_title, Res.string.cart_quote_address_outside_zone, DeliveryRecovery.EditPin),
    RecipientOutsideCoverage(Res.string.checkout_quote_outside_zone_title, Res.string.checkout_quote_recipient_outside_zone, DeliveryRecovery.SwitchDestination),
    AddressesUnavailable(Res.string.checkout_quote_addresses_unavailable, Res.string.checkout_quote_reload_details, DeliveryRecovery.ReloadAddresses),
    RelaysUnavailable(Res.string.checkout_quote_relays_unavailable, Res.string.checkout_quote_reload_details, DeliveryRecovery.ReloadRelays),
    NoRelays(Res.string.checkout_quote_no_relays_title, Res.string.cart_relay_unavailable, DeliveryRecovery.SwitchDestination),
    QuoteUnavailable(Res.string.checkout_quote_unavailable_title, Res.string.cart_quote_failed, DeliveryRecovery.RefreshQuote),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CheckoutDeliveryIssueCard(
    issue: CheckoutDeliveryIssue,
    primaryLabel: StringResource,
    onPrimary: () -> Unit,
    secondaryLabel: StringResource?,
    onSecondary: () -> Unit,
    enabled: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val isAvailabilityNotice = issue == CheckoutDeliveryIssue.NoRelays
    val accent = if (isAvailabilityNotice) colors.primary else colors.error
    val background = if (isAvailabilityNotice) colors.surface
        else colors.errorContainer.copy(alpha = 0.3f).compositeOver(colors.surface)
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(14.dp),
        color = background,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.48f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    appText(issue.title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                )
            }
            Text(appText(issue.body), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = onPrimary,
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                    border = BorderStroke(1.dp, accent.copy(alpha = if (enabled) 0.48f else 0.22f)),
                ) {
                    Text(appText(primaryLabel))
                }
                if (secondaryLabel != null) {
                    TextButton(onClick = onSecondary, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(appText(secondaryLabel))
                    }
                }
            }
        }
    }
}
