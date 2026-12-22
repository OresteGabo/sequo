package dev.orestegabo.sequo.ui.basket

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AddLocationAlt
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.LocalShipping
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.auth.SavedDeliveryAddress
import dev.orestegabo.sequo.core.catalog.CartItemBlock
import dev.orestegabo.sequo.core.catalog.CartLine
import dev.orestegabo.sequo.core.catalog.CartQuote
import dev.orestegabo.sequo.core.catalog.DeliveryAddressInput
import dev.orestegabo.sequo.core.catalog.DeliveryModeOffer
import dev.orestegabo.sequo.core.catalog.DeliveryModeRestriction
import dev.orestegabo.sequo.core.catalog.RelayDestination
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.selectedProductOptionLabels
import dev.orestegabo.sequo.logic.formatCfa
import dev.orestegabo.sequo.ui.components.SequoCard
import org.jetbrains.compose.resources.StringResource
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
    deliveryChoices: CartQuote?,
    incompatibleModes: List<DeliveryModeRestriction>?,
    blockedArticles: List<CartItemBlock>,
    selectedModeId: String?,
    deliveryModeChanged: Boolean,
    activeLines: List<CartLine>,
    splitPending: Boolean,
    splitFailed: Boolean,
    enabled: Boolean,
    onFulfillmentChanged: (Boolean) -> Unit,
    onAddressSelected: (String) -> Unit,
    onRelaySelected: (String) -> Unit,
    onModeSelected: (String) -> Unit,
    onReviewCart: () -> Unit,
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
                onChooseHomeDelivery = { onFulfillmentChanged(false) },
            )
        } else {
            var showAllRelays by remember { mutableStateOf(false) }
            val selectedRelay = relayPoints?.firstOrNull { it.id == relayPointId }
            CheckoutDeliveryPanel(
                title = appText(Res.string.basket_delivery_relay),
                headerAction = {
                    if (selectedRelay != null && relayPoints.orEmpty().size > 1) {
                        DeliveryDestinationToggle(showAllRelays, enabled) { showAllRelays = !showAllRelays }
                    }
                },
            ) {
                when {
                    relaysFailed -> CheckoutDeliveryDetail(appText(Res.string.cart_load_failed), error = true)
                    relayPoints == null -> CheckoutDeliveryDetail(appText(Res.string.cart_loading))
                    relayPoints.isEmpty() -> CheckoutDeliveryDetail(appText(Res.string.cart_relay_unavailable))
                    else -> Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (relayPoints.none { it.id == relayPointId }) {
                            CheckoutDeliveryDetail(appText(Res.string.cart_choose_relay))
                        }
                        val shownRelays = if (!showAllRelays && selectedRelay != null) listOf(selectedRelay) else relayPoints
                        for (relay in shownRelays) {
                            CheckoutDeliveryChoice(
                                title = relay.name,
                                detail = listOfNotNull(relay.neighborhood, relay.city, relay.landmark)
                                    .filter { it.isNotBlank() }.joinToString(", "),
                                selected = relay.id == relayPointId,
                                enabled = enabled,
                                onClick = {
                                    onRelaySelected(relay.id)
                                    showAllRelays = false
                                },
                            )
                        }
                    }
                }
            }
        }
    } else {
        var addressEditorOpen by remember { mutableStateOf(false) }
        var editingAddress by remember { mutableStateOf<SavedDeliveryAddress?>(null) }
        var showAllAddresses by remember { mutableStateOf(false) }
        val selectedAddress = addresses?.firstOrNull { it.id == addressId }
        CheckoutDeliveryPanel(
            title = appText(Res.string.cart_your_address),
            headerAction = {
                if (selectedAddress != null) {
                    DeliveryDestinationToggle(showAllAddresses, enabled) { showAllAddresses = !showAllAddresses }
                }
            },
        ) {
            when {
                addressesFailed -> CheckoutDeliveryDetail(appText(Res.string.cart_load_failed), error = true)
                addresses == null -> CheckoutDeliveryDetail(appText(Res.string.cart_loading))
                addresses.isEmpty() -> CheckoutDeliveryDetail(appText(Res.string.cart_no_addresses))
                else -> Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val shownAddresses = if (!showAllAddresses && selectedAddress != null) listOf(selectedAddress) else addresses
                    for (address in shownAddresses) {
                        val detail = listOfNotNull(address.streetHint, address.area, address.city)
                            .filter { it.isNotBlank() }.joinToString(", ")
                        CheckoutDeliveryChoice(
                            title = address.label,
                            detail = detail,
                            selected = address.id == addressId,
                            enabled = enabled,
                            onClick = {
                                onAddressSelected(address.id)
                                showAllAddresses = false
                            },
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
            if (selectedAddress == null || showAllAddresses) {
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
        }

        if (addressEditorOpen) {
            DeliveryAddressEditor(editingAddress, onDismiss = { addressEditorOpen = false }) { id, request ->
                val saved = saveAddress(id, request)
                onAddressSaved(saved)
                showAllAddresses = false
                addressEditorOpen = false
            }
        }
    }

    if (blockedArticles.isNotEmpty()) {
        CheckoutDeliveryPanel(appText(Res.string.checkout_delivery_blocked_items)) {
            for (item in blockedArticles) {
                val reason = appText(checkoutBlockReason(item.reason))
                val line = activeLines.firstOrNull { it.id == item.cartItemId }
                if (line != null) CheckoutRestrictedItem(line, reason)
                else CheckoutRestrictedItem(item.productName, reason)
            }
            TextButton(onClick = onReviewCart, enabled = enabled) {
                Text(appText(Res.string.checkout_delivery_review_cart))
            }
        }
    }

    if (!showRelayEligibility && (deliveryChoices != null || deliveryModeChanged || incompatibleModes != null)) {
        CheckoutDeliveryPanel(appText(Res.string.delivery_mode_title)) {
            if (deliveryModeChanged) {
                CheckoutDeliveryDetail(
                    appText(Res.string.checkout_delivery_mode_changed),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (incompatibleModes != null) {
                CheckoutDeliveryDetail(
                    appText(Res.string.checkout_delivery_no_compatible_mode),
                    error = true,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (deliveryChoices != null || !incompatibleModes.isNullOrEmpty()) {
                val offers = deliveryChoices?.availableDeliveryModes.orEmpty().associateBy { it.id }
                val restrictions = (incompatibleModes ?: deliveryChoices?.unavailableDeliveryModes.orEmpty()).associateBy { it.id }
                if (incompatibleModes == null && offers.isEmpty()) {
                    CheckoutDeliveryDetail(appText(Res.string.delivery_eta_unavailable))
                }
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (id in listOf("EXPRESS", "CLASSIC", "DEFERRED")) {
                        val offer = offers[id]
                        val restriction = restrictions[id]
                        if (id == "CLASSIC" && offer == null && restriction == null) continue
                        CheckoutDeliveryModeChoice(
                            id = id,
                            offer = offer,
                            reason = when {
                                id == "EXPRESS" && restriction?.reason == "UNAVAILABLE" && restriction.cartItemIds.isNotEmpty() ->
                                    Res.string.checkout_delivery_required_express_unavailable
                                else -> checkoutBlockReason(restriction?.reason)
                            },
                            blockingLines = activeLines.filter { it.id in restriction?.cartItemIds.orEmpty() },
                            selected = offer != null && id == selectedModeId,
                            enabled = enabled,
                            onClick = { onModeSelected(id) },
                            onReviewCart = onReviewCart.takeIf { incompatibleModes == null },
                        )
                    }
                }
            }
            if (incompatibleModes != null) {
                TextButton(onClick = onReviewCart, enabled = enabled) {
                    Text(appText(Res.string.checkout_delivery_review_cart))
                }
            }
        }
    }
}

@Composable
private fun CheckoutDeliveryModeChoice(
    id: String,
    offer: DeliveryModeOffer?,
    reason: StringResource,
    blockingLines: List<CartLine>,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onReviewCart: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val modifier = Modifier.fillMaxWidth()
    Surface(
        modifier = if (offer == null) modifier else modifier.selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.primaryContainer.copy(alpha = 0.38f) else colors.surfaceContainerLow,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = if (selected) CircleShape else RoundedCornerShape(10.dp),
                    color = if (selected) colors.primary else colors.surfaceContainerHighest,
                    contentColor = when {
                        selected -> colors.onPrimary
                        offer == null -> colors.onSurfaceVariant.copy(alpha = 0.68f)
                        else -> colors.onSurfaceVariant
                    },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(deliveryModeIcon(id), contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            appText(deliveryModeName(id)),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (offer == null) colors.onSurfaceVariant else colors.onSurface,
                        )
                        if (offer == null) {
                            Surface(shape = CircleShape, color = colors.surfaceContainerHighest) {
                                Text(appText(Res.string.checkout_delivery_mode_unavailable),
                                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            }
                        } else {
                            Text(formatCfa(offer.deliveryFeeCfa), style = MaterialTheme.typography.labelLarge,
                                color = colors.primary, textAlign = TextAlign.End)
                        }
                    }
                    if (offer != null) CheckoutDeliveryDetail(checkoutDeliveryEstimate(offer))
                }
                if (offer != null) RadioButton(selected = selected, onClick = null, enabled = enabled)
            }
            if (offer == null) {
                CheckoutDeliveryDetail(appText(reason))
                for (line in blockingLines) CheckoutRestrictedItem(line)
                if (blockingLines.isNotEmpty() && onReviewCart != null) {
                    TextButton(onClick = onReviewCart, enabled = enabled) {
                        Text(appText(Res.string.checkout_delivery_review_cart))
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}

internal fun deliveryModeIcon(id: String): ImageVector = when (id) {
    "EXPRESS" -> Icons.Outlined.Bolt
    "DEFERRED" -> Icons.Outlined.CalendarMonth
    else -> Icons.Outlined.LocalShipping
}

@Composable
internal fun checkoutDeliveryEstimate(mode: DeliveryModeOffer): String {
    val start = mode.etaMinMinutes
    val end = mode.etaMaxMinutes
    if (start <= 0 || end < start) return appText(Res.string.delivery_eta_unavailable)
    val day = appText(Res.string.checkout_delivery_duration_day)
    val duration = if (start == end) formatDeliveryDuration(start, day)
    else "${formatDeliveryDuration(start, day)} – ${formatDeliveryDuration(end, day)}"
    return appText(Res.string.checkout_delivery_estimate).replace("%1\$s", duration)
}

private fun formatDeliveryDuration(minutes: Int, day: String): String = buildList {
    val days = minutes / 1440
    val hours = (minutes % 1440) / 60
    val remainingMinutes = minutes % 60
    if (days > 0) add("$days $day")
    if (hours > 0) add("$hours h")
    if (remainingMinutes > 0) add("$remainingMinutes min")
}.joinToString(" ")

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
    onChooseHomeDelivery: () -> Unit,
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
                    CheckoutRestrictedItem(line, appText(checkoutBlockReason(line.relayRestriction)))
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
                    for (line in unavailableLines) CheckoutRestrictedItem(line)
                    CheckoutDeliveryDetail(appText(Res.string.cart_review_unavailable), error = true)
                }
            }
            eligibleQuantity == 0 -> {
                CheckoutDeliveryDetail(appText(Res.string.cart_relay_no_eligible))
                OutlinedButton(
                    onClick = onChooseHomeDelivery,
                    enabled = enabled && !splitPending,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = shape,
                ) {
                    Text(appText(Res.string.basket_delivery_home))
                }
            }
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
private fun CheckoutRestrictedItem(line: CartLine, reason: String? = null) {
    val options = selectedProductOptionLabels(line.product.customizations, line.selections).joinToString()
    val detail = listOfNotNull(options.takeIf(String::isNotBlank), reason).joinToString(" · ")
    val name = if (line.quantity > 1) "${line.quantity} × ${line.product.name}" else line.product.name
    CheckoutRestrictedItem(name, detail)
}

@Composable
private fun CheckoutRestrictedItem(name: String, detail: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Outlined.ShoppingBag, null, Modifier.size(17.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (detail.isNotBlank()) CheckoutDeliveryDetail(detail)
        }
    }
}

private fun checkoutBlockReason(reason: String?): StringResource = when (reason) {
    "MISSING_ITEM_WEIGHT" -> Res.string.checkout_delivery_missing_item_weight
    "STORE_CLOSED" -> Res.string.checkout_delivery_store_closed
    "ITEMS_NOT_SUPPORTED" -> Res.string.checkout_delivery_items_express_only
    "PAUSED", "NOT_ACCEPTING_ORDERS", "merchant_not_accepting_orders" -> Res.string.catalog_shop_paused
    "TEMPORARILY_CLOSED" -> Res.string.catalog_shop_temporarily_closed
    "CLOSED_BY_EXCEPTION" -> Res.string.catalog_shop_special_closure
    "product_out_of_stock" -> Res.string.catalog_product_sold_out
    "product_selection_unavailable", "PRODUCT_CONFIGURATION_UNAVAILABLE" -> Res.string.cart_stale_options
    "product_unavailable" -> Res.string.catalog_product_unavailable
    "NEGOTIATED_PRICE_UNAVAILABLE" -> Res.string.checkout_delivery_negotiated_price_unavailable
    "FOOD_OR_GROCERY" -> Res.string.cart_relay_reason_food
    "PERISHABLE" -> Res.string.cart_relay_reason_perishable
    "SENSITIVE" -> Res.string.cart_relay_reason_sensitive
    "RELAY_UNAVAILABLE_FOR_ITEM", "relay_items_not_supported" -> Res.string.cart_relay_reason_other
    else -> Res.string.checkout_delivery_mode_not_offered
}

@Composable
private fun DeliveryDestinationToggle(expanded: Boolean, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) {
        Text(appText(if (expanded) Res.string.settings_close else Res.string.checkout_delivery_change_destination))
    }
}

@Composable
private fun CheckoutDeliveryPanel(
    title: String,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    SequoCard {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                headerAction?.invoke()
            }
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
        color = if (selected) colors.primaryContainer.copy(alpha = 0.38f) else colors.surfaceContainerLow,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.7f)),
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
