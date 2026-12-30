package dev.orestegabo.sequo.ui.basket

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.outlined.AddLocationAlt
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.orestegabo.sequo.core.auth.SavedDeliveryAddress
import dev.orestegabo.sequo.core.catalog.CartItemBlock
import dev.orestegabo.sequo.core.catalog.CartLine
import dev.orestegabo.sequo.core.catalog.CartQuote
import dev.orestegabo.sequo.core.catalog.DeliveryAddressInput
import dev.orestegabo.sequo.core.catalog.DeliveryModeOffer
import dev.orestegabo.sequo.core.catalog.DeliveryModeRestriction
import dev.orestegabo.sequo.core.catalog.RelayDestination
import dev.orestegabo.sequo.core.platform.DeliveryCoordinates
import dev.orestegabo.sequo.core.platform.isInTogo
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.selectedProductOptionLabels
import dev.orestegabo.sequo.logic.formatCfa
import dev.orestegabo.sequo.ui.components.SequoCard
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

private const val DestinationTransitionMillis = 220
private enum class CheckoutDestination { Home, Relay, Friend }

@Composable
internal fun CheckoutDeliveryContent(
    addresses: List<SavedDeliveryAddress>?,
    addressesFailed: Boolean,
    addressId: String?,
    relayPickup: Boolean,
    friendDelivery: Boolean,
    friendDestination: @Composable () -> Unit,
    relayPoints: List<RelayDestination>?,
    relaysFailed: Boolean,
    relayPointId: String?,
    deliveryChoices: CartQuote?,
    incompatibleModes: List<DeliveryModeRestriction>?,
    blockedArticles: List<CartItemBlock>,
    selectedModeId: String?,
    deliveryModeChanged: Boolean,
    activeLines: List<CartLine>,
    relayRestrictions: Map<String, String>,
    splitPending: Boolean,
    enabled: Boolean,
    onFulfillmentChanged: (Boolean) -> Unit,
    onFriendSelected: () -> Unit,
    onAddressSelected: (String) -> Unit,
    onRelaySelected: (String) -> Unit,
    onModeSelected: (String) -> Unit,
    onReviewCart: () -> Unit,
    onSaveForLater: (List<String>) -> Unit,
    onSplitForHomeDelivery: () -> Unit,
    saveAddress: suspend (String?, DeliveryAddressInput) -> SavedDeliveryAddress,
    onAddressSaved: (SavedDeliveryAddress) -> Unit,
    editAddressRequested: Boolean,
    onAddressEditRequestHandled: () -> Unit,
    destinationIssue: @Composable () -> Unit = {},
) {
    val restrictedLines = if (relayPickup) activeLines.filter { it.available && it.id in relayRestrictions } else emptyList()
    val unavailableLines = if (relayPickup) activeLines.filterNot { it.available } else emptyList()
    val showRelayEligibility = restrictedLines.isNotEmpty() || unavailableLines.isNotEmpty()
    CheckoutFulfillmentPicker(
        relayPickup = relayPickup,
        friendDelivery = friendDelivery,
        enabled = enabled && !splitPending,
        onFulfillmentChanged = onFulfillmentChanged,
    )
    if (relayPickup || friendDelivery) {
        CheckoutFriendOption(friendDelivery, enabled && !splitPending, onFriendSelected)
    }

    val destination = when {
        friendDelivery -> CheckoutDestination.Friend
        relayPickup -> CheckoutDestination.Relay
        else -> CheckoutDestination.Home
    }
    AnimatedCheckoutDestination(destination) {
        if (friendDelivery) {
            friendDestination()
        } else if (relayPickup) {
            if (showRelayEligibility) {
                CheckoutRelayEligibility(
                    eligibleQuantity = activeLines.filter { it.available && it.id !in relayRestrictions }.sumOf { it.quantity },
                    restrictedLines = restrictedLines,
                    relayRestrictions = relayRestrictions,
                    unavailableLines = unavailableLines,
                    splitPending = splitPending,
                    enabled = enabled,
                    onSaveForLater = onSaveForLater,
                    onSplitForHomeDelivery = onSplitForHomeDelivery,
                    onChooseHomeDelivery = { onFulfillmentChanged(false) },
                )
            } else if (!relaysFailed && (relayPoints == null || relayPoints.isNotEmpty())) {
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
                        relayPoints == null -> CheckoutDeliveryDetail(appText(Res.string.cart_loading))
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
            CheckoutHomeAddress(
                addresses = addresses,
                addressesFailed = addressesFailed,
                addressId = addressId,
                enabled = enabled,
                editAddressRequested = editAddressRequested,
                onAddressEditRequestHandled = onAddressEditRequestHandled,
                destinationIssue = destinationIssue,
                onAddressSelected = onAddressSelected,
                saveAddress = saveAddress,
                onAddressSaved = onAddressSaved,
            )
        }

        if (relayPickup || friendDelivery) destinationIssue()
    }
    if (destination == CheckoutDestination.Home) {
        CheckoutFriendOption(friendDelivery, enabled && !splitPending, onFriendSelected)
    }

    if (blockedArticles.isNotEmpty()) {
        CheckoutDeliveryPanel(appText(Res.string.checkout_delivery_blocked_items)) {
            for (item in blockedArticles) {
                val reason = appText(checkoutBlockReason(item.reason))
                val line = activeLines.firstOrNull { it.id == item.cartItemId }
                if (line != null) CheckoutRestrictedItem(
                    line, reason,
                    onSaveForLater = if (relayPickup) ({ onSaveForLater(listOf(line.id)) }) else null,
                    enabled = enabled && !splitPending,
                )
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
                if (offers.isNotEmpty() || restrictions.isNotEmpty()) Column(
                    Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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
private fun AnimatedCheckoutDestination(destination: CheckoutDestination, content: @Composable () -> Unit) {
    var previousDestination by remember { mutableStateOf(destination) }
    val opacity = remember { Animatable(1f) }

    LaunchedEffect(destination) {
        if (previousDestination == destination) return@LaunchedEffect
        previousDestination = destination
        opacity.snapTo(0.55f)
        opacity.animateTo(1f, tween(DestinationTransitionMillis))
    }

    Column(
        modifier = Modifier.fillMaxWidth()
            .animateContentSize(tween(DestinationTransitionMillis))
            .graphicsLayer { alpha = opacity.value },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        content()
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
    relayRestrictions: Map<String, String>,
    unavailableLines: List<CartLine>,
    splitPending: Boolean,
    enabled: Boolean,
    onSaveForLater: (List<String>) -> Unit,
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
                modifier = Modifier.fillMaxWidth().background(colors.primaryContainer.copy(alpha = 0.55f), shape)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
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
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = appText(Res.string.cart_relay_home_only_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                for (line in restrictedLines) {
                    CheckoutRestrictedItem(
                        line,
                        appText(checkoutBlockReason(relayRestrictions[line.id])),
                        onSaveForLater = { onSaveForLater(listOf(line.id)) },
                        enabled = enabled && !splitPending,
                    )
                }
            }
        }

        if (unavailableLines.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = appText(Res.string.cart_relay_unavailable_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.error,
                )
                for (line in unavailableLines) {
                    CheckoutRestrictedItem(
                        line,
                        line.unavailabilityCode?.let { appText(checkoutBlockReason(it)) } ?: line.unavailableReason,
                        onSaveForLater = { onSaveForLater(listOf(line.id)) },
                        enabled = enabled && !splitPending,
                    )
                }
            }
        }

        when {
            eligibleQuantity == 0 && unavailableLines.isEmpty() -> {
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
            eligibleQuantity > 0 -> {
                CheckoutDeliveryDetail(appText(Res.string.cart_relay_split_detail))
                val blockedIds = (restrictedLines + unavailableLines).map { it.id }
                if (blockedIds.size > 1) {
                    Button(
                        onClick = { onSaveForLater(blockedIds) },
                        enabled = enabled && !splitPending,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = shape,
                    ) {
                        Text(appText(Res.string.cart_relay_split_pickup))
                    }
                }
                if (unavailableLines.isEmpty()) {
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
    }
}

@Composable
private fun CheckoutRestrictedItem(
    line: CartLine,
    reason: String? = null,
    onSaveForLater: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val options = selectedProductOptionLabels(line.product.customizations, line.selections).joinToString()
    val detail = listOfNotNull(options.takeIf(String::isNotBlank), reason).joinToString(" · ")
    val name = if (line.quantity > 1) "${line.quantity} × ${line.product.name}" else line.product.name
    CheckoutRestrictedItem(name, detail, onSaveForLater, enabled)
}

@Composable
private fun CheckoutRestrictedItem(
    name: String,
    detail: String,
    onSaveForLater: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = if (onSaveForLater == null) Color.Transparent else colors.surfaceContainerLow,
        border = if (onSaveForLater == null) null else BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Row(
            modifier = if (onSaveForLater == null) Modifier else Modifier.padding(start = 10.dp, end = 10.dp, top = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(Icons.Outlined.ShoppingBag, null, Modifier.padding(top = 1.dp).size(18.dp), tint = colors.onSurfaceVariant)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                if (detail.isNotBlank()) CheckoutDeliveryDetail(detail)
                if (onSaveForLater != null) {
                    val saveLabel = appText(Res.string.cart_relay_save_product).replace("%1\$s", name)
                    TextButton(
                        onClick = onSaveForLater,
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = saveLabel },
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Outlined.BookmarkBorder, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(appText(Res.string.cart_save_for_later))
                    }
                }
            }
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
        if (!expanded) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
        }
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
private fun CheckoutFulfillmentPicker(
    relayPickup: Boolean,
    friendDelivery: Boolean,
    enabled: Boolean,
    onFulfillmentChanged: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val indicatorProgress by animateFloatAsState(
        targetValue = if (relayPickup) 1f else 0f,
        animationSpec = tween(DestinationTransitionMillis),
        label = "Delivery selection position",
    )
    val indicatorColor by animateColorAsState(
        targetValue = when {
            friendDelivery -> Color.Transparent
            enabled -> colors.primary
            else -> colors.primary.copy(alpha = 0.56f)
        },
        animationSpec = tween(150),
        label = "Delivery selection color",
    )
    val segmentGap = 4.dp
    Column(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CheckoutDestinationHeading(appText(Res.string.checkout_delivery_method))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(4.dp).height(IntrinsicSize.Min)
                    .drawBehind {
                        val gap = segmentGap.toPx()
                        val segmentWidth = (size.width - gap).coerceAtLeast(0f) / 2f
                        val progress = if (layoutDirection == LayoutDirection.Ltr) indicatorProgress else 1f - indicatorProgress
                        drawRoundRect(
                            color = indicatorColor,
                            topLeft = Offset((segmentWidth + gap) * progress, 0f),
                            size = Size(segmentWidth, size.height),
                            cornerRadius = CornerRadius(size.height / 2f),
                        )
                    },
                horizontalArrangement = Arrangement.spacedBy(segmentGap),
            ) {
                CheckoutFulfillmentSegment(
                    title = appText(Res.string.basket_delivery_home),
                    selected = !relayPickup && !friendDelivery,
                    enabled = enabled,
                    onClick = { onFulfillmentChanged(false) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                CheckoutFulfillmentSegment(
                    title = appText(Res.string.basket_delivery_relay),
                    selected = relayPickup,
                    enabled = enabled,
                    onClick = { onFulfillmentChanged(true) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun CheckoutFriendOption(selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = when {
        !enabled -> colors.onSurface.copy(alpha = 0.38f)
        selected -> colors.onPrimaryContainer
        else -> colors.primary
    }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = SequoDesign.ControlHeight)
            .clip(SequoDesign.ControlShape)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Person, contentDescription = null, modifier = Modifier.size(19.dp), tint = tint)
        Text(
            appText(Res.string.friend_delivery_title),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = tint,
        )
        Icon(
            if (selected) Icons.Filled.CheckCircle else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = tint,
        )
    }
}

@Composable
private fun CheckoutFulfillmentSegment(
    title: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val foreground by animateColorAsState(
        targetValue = when {
            selected -> colors.onPrimary
            enabled -> colors.onSurface
            else -> colors.onSurface.copy(alpha = 0.38f)
        },
        animationSpec = tween(150),
        label = "Delivery option text color",
    )
    Box(
        modifier = modifier.heightIn(min = SequoDesign.ControlHeight)
            .clip(CircleShape)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, color = foreground)
    }
}

@Composable
private fun CheckoutDestinationHeading(title: String) {
    Text(
        title.uppercase(),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun CheckoutHomeAddress(
    addresses: List<SavedDeliveryAddress>?,
    addressesFailed: Boolean,
    addressId: String?,
    enabled: Boolean,
    editAddressRequested: Boolean,
    onAddressEditRequestHandled: () -> Unit,
    destinationIssue: @Composable () -> Unit,
    onAddressSelected: (String) -> Unit,
    saveAddress: suspend (String?, DeliveryAddressInput) -> SavedDeliveryAddress,
    onAddressSaved: (SavedDeliveryAddress) -> Unit,
) {
    var addressEditorOpen by remember { mutableStateOf(false) }
    var editingAddress by remember { mutableStateOf<SavedDeliveryAddress?>(null) }
    var showAllAddresses by remember { mutableStateOf(false) }
    val selectedAddress = addresses?.firstOrNull { it.id == addressId }
    val canOpenEditor = enabled && (addresses != null || addressesFailed)

    fun openEditor(address: SavedDeliveryAddress?) {
        editingAddress = address
        addressEditorOpen = true
    }

    LaunchedEffect(editAddressRequested, canOpenEditor) {
        if (editAddressRequested && canOpenEditor) {
            openEditor(selectedAddress)
            onAddressEditRequestHandled()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.weight(1f)) {
                CheckoutDestinationHeading(appText(Res.string.checkout_delivery_address))
            }
            if (selectedAddress != null) {
                DeliveryDestinationToggle(showAllAddresses, enabled) { showAllAddresses = !showAllAddresses }
            }
        }
        when {
            addressesFailed -> Unit
            addresses == null -> CheckoutDeliveryDetail(appText(Res.string.cart_loading))
            addresses.isEmpty() -> CheckoutDeliveryDetail(appText(Res.string.cart_no_addresses))
            else -> Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val shownAddresses = if (!showAllAddresses && selectedAddress != null) listOf(selectedAddress) else addresses
                for (address in shownAddresses) {
                    CheckoutAddressCard(
                        address = address,
                        selected = address.id == addressId,
                        showSelection = showAllAddresses || selectedAddress == null,
                        enabled = enabled,
                        onSelect = {
                            onAddressSelected(address.id)
                            showAllAddresses = false
                        },
                        onEdit = { openEditor(address) },
                    )
                }
            }
        }
        destinationIssue()
        if (selectedAddress == null || showAllAddresses) {
            TextButton(
                onClick = { openEditor(null) },
                enabled = canOpenEditor,
                modifier = Modifier.heightIn(min = SequoDesign.ControlHeight),
            ) {
                Icon(Icons.Outlined.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(appText(Res.string.cart_add_address))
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

@Composable
private fun CheckoutAddressCard(
    address: SavedDeliveryAddress,
    selected: Boolean,
    showSelection: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val mapLink = if (selected && !showSelection) {
        val latitude = address.latitude
        val longitude = address.longitude
        if (latitude != null && longitude != null) {
            DeliveryCoordinates(latitude, longitude).takeIf { it.valid() && it.isInTogo() }?.mapLink()
        } else null
    } else null
    val uriHandler = LocalUriHandler.current
    var mapFailed by remember(mapLink) { mutableStateOf(false) }
    val recipient = address.recipientName.takeIf { address.kind == "OTHER" && it != address.label }
    val detail = listOfNotNull(recipient, address.streetHint, address.area, address.city)
        .filter { it.isNotBlank() }.joinToString(", ")
    val selectAddress = if (showSelection) {
        Modifier.selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
    } else Modifier

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = SequoDesign.ControlShape,
        color = colors.surface,
        border = BorderStroke(1.dp, if (showSelection && selected) colors.primary else colors.outlineVariant),
        shadowElevation = 1.dp,
    ) {
        Column {
            Row(
                modifier = Modifier.padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f).heightIn(min = 70.dp)
                        .then(selectAddress)
                        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier.size(38.dp),
                        shape = CircleShape,
                        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Place, contentDescription = null, modifier = Modifier.size(21.dp))
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(address.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (detail.isNotBlank()) CheckoutDeliveryDetail(detail)
                    }
                    if (showSelection) RadioButton(selected = selected, onClick = null, enabled = enabled)
                }
                if (mapLink != null) {
                    CheckoutAddressMapAction(enabled) {
                        mapFailed = runCatching { uriHandler.openUri(mapLink) }.isFailure
                    }
                }
                IconButton(onClick = onEdit, enabled = enabled, modifier = Modifier.size(SequoDesign.ControlHeight)) {
                    Surface(
                        modifier = Modifier.size(36.dp),
                        shape = CircleShape,
                        color = colors.surface,
                        contentColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                        shadowElevation = 1.dp,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.Edit,
                                contentDescription = appText(Res.string.cart_edit_address) + " · " + address.label,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
            if (mapFailed) {
                Text(
                    appText(Res.string.cart_saved_pin_open_failed),
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun CheckoutAddressMapAction(enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = appText(Res.string.cart_view_saved_pin)
    val fold = colors.surfaceVariant
    Box(
        modifier = Modifier.size(width = 54.dp, height = SequoDesign.ControlHeight)
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.horizontalGradient(listOf(colors.surface, colors.surfaceContainerHigh)))
            .drawBehind {
                // Folded-map symbol. The tap opens the actual saved coordinates.
                val folds = Path().apply {
                    moveTo(size.width * 0.28f, size.height * 0.02f)
                    lineTo(size.width * 0.53f, size.height * 0.27f)
                    lineTo(size.width * 0.72f, size.height * 0.03f)
                    lineTo(size.width * 0.96f, size.height * 0.19f)
                    lineTo(size.width * 0.82f, size.height * 0.90f)
                    lineTo(size.width * 0.63f, size.height * 0.72f)
                    lineTo(size.width * 0.43f, size.height * 0.98f)
                    lineTo(size.width * 0.19f, size.height * 0.76f)
                    close()
                }
                drawPath(folds, fold)
                drawLine(colors.surface, Offset(size.width * 0.53f, size.height * 0.27f),
                    Offset(size.width * 0.43f, size.height * 0.98f), 1.5.dp.toPx())
                drawLine(colors.surface, Offset(size.width * 0.72f, size.height * 0.03f),
                    Offset(size.width * 0.63f, size.height * 0.72f), 1.5.dp.toPx())
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.Place,
            contentDescription = null,
            modifier = Modifier.size(26.dp),
            tint = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f),
        )
    }
}

@Composable
private fun CheckoutDeliveryChoice(
    title: String,
    detail: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.primaryContainer.copy(alpha = 0.38f) else colors.surfaceContainerLow,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = SequoDesign.ControlHeight)
                .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RadioButton(selected = selected, onClick = null, enabled = enabled)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (detail.isNotBlank()) CheckoutDeliveryDetail(detail)
            }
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
