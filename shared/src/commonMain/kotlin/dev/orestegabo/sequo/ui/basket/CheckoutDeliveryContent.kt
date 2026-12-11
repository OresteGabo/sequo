package dev.orestegabo.sequo.ui.basket

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AddLocationAlt
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.auth.SavedDeliveryAddress
import dev.orestegabo.sequo.core.catalog.CartLine
import dev.orestegabo.sequo.core.catalog.DeliveryAddressInput
import dev.orestegabo.sequo.core.catalog.DeliveryModeOffer
import dev.orestegabo.sequo.core.catalog.RelayDestination
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.displayLabel
import dev.orestegabo.sequo.logic.formatCfa
import dev.orestegabo.sequo.ui.components.SequoCard
import sequo.shared.generated.resources.*

@Composable
internal fun CheckoutDeliveryContent(
    addresses: List<SavedDeliveryAddress>?,
    addressesFailed: Boolean,
    addressId: String?,
    relayPickup: Boolean,
    relayPoints: List<RelayDestination>?,
    relaysFailed: Boolean,
    relayPointId: String?,
    modes: List<DeliveryModeOffer>,
    selectedModeId: String?,
    quoteAvailable: Boolean,
    activeLines: List<CartLine>,
    splitPending: Boolean,
    splitFailed: Boolean,
    enabled: Boolean,
    onFulfillmentChanged: (Boolean) -> Unit,
    onAddressSelected: (String) -> Unit,
    onRelaySelected: (String) -> Unit,
    onModeSelected: (String) -> Unit,
    onSplitForPickup: () -> Unit,
    onSplitForHomeDelivery: () -> Unit,
    saveAddress: suspend (String?, DeliveryAddressInput) -> SavedDeliveryAddress,
    onAddressSaved: (SavedDeliveryAddress) -> Unit,
) {
    val restrictedLines = if (relayPickup) activeLines.filter { it.available && it.relayRestriction != null } else emptyList()
    val unavailableLines = if (relayPickup) activeLines.filterNot { it.available } else emptyList()
    val showRelayEligibility = restrictedLines.isNotEmpty() || unavailableLines.isNotEmpty()
    CheckoutDeliveryPanel(appText(Res.string.cart_relay_title)) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CheckoutFulfillmentOption(
                title = appText(Res.string.basket_delivery_home),
                icon = Icons.Outlined.Home,
                selected = !relayPickup,
                enabled = enabled && !splitPending,
                onClick = { onFulfillmentChanged(false) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            CheckoutFulfillmentOption(
                title = appText(Res.string.basket_delivery_relay),
                icon = Icons.Outlined.Storefront,
                selected = relayPickup,
                enabled = enabled && !splitPending,
                onClick = { onFulfillmentChanged(true) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }

    if (relayPickup) {
        if (showRelayEligibility) {
            CheckoutRelayEligibility(
                eligibleQuantity = activeLines.filter { it.available && it.relayRestriction == null }.sumOf { it.quantity },
                restrictedLines = restrictedLines,
                unavailableLines = unavailableLines,
                splitPending = splitPending,
                splitFailed = splitFailed,
                enabled = enabled,
                onSplitForPickup = onSplitForPickup,
                onSplitForHomeDelivery = onSplitForHomeDelivery,
            )
        } else {
            CheckoutDeliveryPanel(appText(Res.string.basket_delivery_relay)) {
                when {
                    relaysFailed -> CheckoutDeliveryDetail(appText(Res.string.cart_load_failed), error = true)
                    relayPoints == null -> CheckoutDeliveryDetail(appText(Res.string.cart_loading))
                    relayPoints.isEmpty() -> CheckoutDeliveryDetail(appText(Res.string.cart_relay_unavailable))
                    else -> Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (relayPoints.none { it.id == relayPointId }) {
                            CheckoutDeliveryDetail(appText(Res.string.cart_choose_relay))
                        }
                        for (relay in relayPoints) {
                            CheckoutDeliveryChoice(
                                title = relay.name,
                                detail = listOfNotNull(relay.neighborhood, relay.city, relay.landmark)
                                    .filter { it.isNotBlank() }.joinToString(", "),
                                selected = relay.id == relayPointId,
                                enabled = enabled,
                                onClick = { onRelaySelected(relay.id) },
                            )
                        }
                    }
                }
            }
        }
    } else {
        var addressEditorOpen by remember { mutableStateOf(false) }
        var editingAddress by remember { mutableStateOf<SavedDeliveryAddress?>(null) }
        CheckoutDeliveryPanel(appText(Res.string.cart_your_address)) {
            when {
                addressesFailed -> CheckoutDeliveryDetail(appText(Res.string.cart_load_failed), error = true)
                addresses == null -> CheckoutDeliveryDetail(appText(Res.string.cart_loading))
                addresses.isEmpty() -> CheckoutDeliveryDetail(appText(Res.string.cart_no_addresses))
                else -> Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (address in addresses) {
                        val detail = listOfNotNull(address.streetHint, address.area, address.city)
                            .filter { it.isNotBlank() }.joinToString(", ")
                        CheckoutDeliveryChoice(
                            title = address.label,
                            detail = detail,
                            selected = address.id == addressId,
                            enabled = enabled,
                            onClick = { onAddressSelected(address.id) },
                            trailingAction = {
                                IconButton(
                                    enabled = enabled,
                                    onClick = {
                                        editingAddress = address
                                        addressEditorOpen = true
                                    },
                                ) {
                                    Icon(
                                        Icons.Outlined.Edit,
                                        contentDescription = appText(Res.string.cart_edit_address) + " · " + address.label,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = {
                    editingAddress = null
                    addressEditorOpen = true
                },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(appText(Res.string.cart_add_address))
                }
            }
        }

        if (addressEditorOpen) {
            DeliveryAddressEditor(editingAddress, onDismiss = { addressEditorOpen = false }) { id, request ->
                val saved = saveAddress(id, request)
                onAddressSaved(saved)
                addressEditorOpen = false
            }
        }
    }

    if (!showRelayEligibility && (modes.isNotEmpty() || quoteAvailable)) {
        CheckoutDeliveryPanel(appText(Res.string.delivery_mode_title)) {
            if (modes.isNotEmpty()) {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (mode in modes) {
                        CheckoutDeliveryChoice(
                            title = appText(deliveryModeName(mode.id)),
                            detail = "${mode.etaMinMinutes}–${mode.etaMaxMinutes} min · ${formatCfa(mode.deliveryFeeCfa)}",
                            selected = mode.id == selectedModeId,
                            enabled = enabled,
                            onClick = { onModeSelected(mode.id) },
                        )
                    }
                }
            } else {
                CheckoutDeliveryDetail(appText(Res.string.delivery_eta_unavailable))
            }
        }
    }
}

@Composable
private fun CheckoutRelayEligibility(
    eligibleQuantity: Int,
    restrictedLines: List<CartLine>,
    unavailableLines: List<CartLine>,
    splitPending: Boolean,
    splitFailed: Boolean,
    enabled: Boolean,
    onSplitForPickup: () -> Unit,
    onSplitForHomeDelivery: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    CheckoutDeliveryPanel(appText(Res.string.cart_relay_eligibility_title)) {
        if (eligibleQuantity > 0) {
            val label = if (eligibleQuantity == 1) appText(Res.string.cart_relay_eligible_one)
            else appText(Res.string.cart_relay_eligible_count).replace("%1\$d", eligibleQuantity.toString())
            Row(
                modifier = Modifier.fillMaxWidth().background(colors.primaryContainer, shape).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onPrimaryContainer,
                )
                Text(label, style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
            }
        }

        if (restrictedLines.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().background(colors.surfaceContainerLow, shape).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = appText(Res.string.cart_relay_home_only_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                for (line in restrictedLines) {
                    val reason = when (line.relayRestriction) {
                        "FOOD_OR_GROCERY" -> Res.string.cart_relay_reason_food
                        "PERISHABLE" -> Res.string.cart_relay_reason_perishable
                        "SENSITIVE" -> Res.string.cart_relay_reason_sensitive
                        else -> Res.string.cart_relay_reason_other
                    }
                    CheckoutRelayEligibilityLine(line, appText(reason))
                }
            }
        }

        when {
            unavailableLines.isNotEmpty() -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = appText(Res.string.cart_relay_unavailable_title),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.error,
                    )
                    for (line in unavailableLines) CheckoutRelayEligibilityLine(line)
                    CheckoutDeliveryDetail(appText(Res.string.cart_review_unavailable), error = true)
                }
            }
            eligibleQuantity == 0 -> CheckoutDeliveryDetail(appText(Res.string.cart_relay_no_eligible))
            else -> {
                CheckoutDeliveryDetail(appText(Res.string.cart_relay_split_detail))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(
                        onClick = onSplitForPickup,
                        enabled = enabled && !splitPending,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = shape,
                    ) {
                        Text(appText(Res.string.cart_relay_split_pickup))
                    }
                    OutlinedButton(
                        onClick = onSplitForHomeDelivery,
                        enabled = enabled && !splitPending,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = shape,
                    ) {
                        Text(appText(Res.string.cart_relay_split_home))
                    }
                }
            }
        }
        if (splitPending) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                CheckoutDeliveryDetail(
                    appText(Res.string.cart_loading),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        if (splitFailed) {
            CheckoutDeliveryDetail(
                appText(Res.string.cart_relay_split_failed),
                error = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun CheckoutRelayEligibilityLine(line: CartLine, reason: String? = null) {
    val options = line.selections.flatMap { selection ->
        val group = line.product.customizations.firstOrNull { it.id == selection.groupId }
            ?: return@flatMap emptyList()
        group.options.filter { it.id in selection.optionIds }.map { it.displayLabel(group) }
    }.joinToString()
    val detail = listOfNotNull(options.takeIf(String::isNotBlank), reason).joinToString(" · ")
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = if (line.quantity > 1) "${line.quantity} × ${line.product.name}" else line.product.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (detail.isNotBlank()) CheckoutDeliveryDetail(detail)
    }
}

@Composable
private fun CheckoutDeliveryPanel(title: String, content: @Composable () -> Unit) {
    SequoCard {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

@Composable
private fun CheckoutFulfillmentOption(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant),
    ) {
        Column(
            Modifier.selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(30.dp),
                    shape = RoundedCornerShape(9.dp),
                    color = if (selected) colors.primary else colors.surface,
                    contentColor = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
                RadioButton(selected = selected, onClick = null, enabled = enabled)
            }
            Text(title, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun CheckoutDeliveryChoice(
    title: String,
    detail: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.primaryContainer.copy(alpha = 0.45f) else colors.surfaceContainerLow,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RadioButton(selected = selected, onClick = null, enabled = enabled)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    if (detail.isNotBlank()) CheckoutDeliveryDetail(detail)
                }
            }
            trailingAction?.invoke()
        }
    }
}

@Composable
private fun CheckoutDeliveryDetail(text: String, error: Boolean = false, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) colors.error else colors.onSurfaceVariant,
    )
}
