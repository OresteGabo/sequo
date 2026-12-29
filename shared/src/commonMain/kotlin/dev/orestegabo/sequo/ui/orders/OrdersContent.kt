package dev.orestegabo.sequo.ui.orders

import dev.orestegabo.sequo.ui.components.SequoEmptyState
import dev.orestegabo.sequo.ui.components.EmptyStateVisual
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.orestegabo.sequo.core.catalog.CustomerReturnEligibility
import dev.orestegabo.sequo.core.catalog.CustomerReturnRequest
import dev.orestegabo.sequo.core.catalog.CheckoutSummary
import dev.orestegabo.sequo.core.catalog.CustomerOrderDetails
import dev.orestegabo.sequo.core.catalog.CustomerDeliveryPin
import dev.orestegabo.sequo.core.catalog.CustomerPickupOutcome
import dev.orestegabo.sequo.core.catalog.CustomerDeliveryTracking
import dev.orestegabo.sequo.core.catalog.OrderedProduct
import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.orestegabo.sequo.domain.*
import dev.orestegabo.sequo.core.platform.PlatformBackHandler
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.*
import dev.orestegabo.sequo.model.*
import dev.orestegabo.sequo.theme.*
import dev.orestegabo.sequo.ui.account.*
import dev.orestegabo.sequo.ui.app.*
import dev.orestegabo.sequo.ui.basket.*
import org.jetbrains.compose.resources.StringResource
import dev.orestegabo.sequo.ui.catalog.*
import dev.orestegabo.sequo.ui.chrome.*
import dev.orestegabo.sequo.ui.components.*
import dev.orestegabo.sequo.ui.home.*
import dev.orestegabo.sequo.ui.markets.*
import dev.orestegabo.sequo.ui.orders.*
import kotlin.math.roundToInt
import kotlin.time.Instant
import sequo.shared.generated.resources.*

internal val LocalOrdersScreenshotMode = staticCompositionLocalOf { false }

@Composable
internal fun OrdersContent(
    onBrowse: () -> Unit,
    loadCheckouts: suspend () -> List<CheckoutSummary>,
    loadOrders: suspend () -> List<CustomerOrderDetails>,
    sessionKey: String?,
    startKkiapayPayment: suspend (String) -> dev.orestegabo.sequo.core.catalog.KkiapayPaymentLink,
    refreshKkiapayPayment: suspend (String) -> dev.orestegabo.sequo.core.catalog.KkiapayPaymentStatus,
    confirmTestPayment: suspend (String) -> CheckoutSummary,
    loadTestDispatch: suspend (String) -> dev.orestegabo.sequo.core.catalog.TestDispatchState,
    assignTestRider: suspend (String,String) -> dev.orestegabo.sequo.core.catalog.TestDispatchState,
    loadDemoJourney: suspend (String) -> dev.orestegabo.sequo.core.catalog.DemoJourneyState,
    advanceDemoJourney: suspend (String, String, String?) -> dev.orestegabo.sequo.core.catalog.DemoJourneyState,
    loadDeliveryPin: suspend (String, String) -> CustomerDeliveryPin,
    loadRelayPickups: suspend (String) -> List<dev.orestegabo.sequo.core.catalog.CustomerRelayPickup>,
    renewRelayPickup: suspend (String, String) -> Unit,
    confirmCustomerPickup: suspend (String, String) -> CustomerPickupOutcome,
    checkCustomerPickup: suspend (String) -> CustomerPickupOutcome,
    loadReturnEligibility: suspend (String) -> CustomerReturnEligibility,
    loadReturns: suspend (String) -> List<CustomerReturnRequest>,
    submitReturn: suspend (String, String, String) -> CustomerReturnRequest,
    modifier: Modifier = Modifier,
    allowSystemBack: Boolean = true,
    initialTab: OrderHistoryTab = OrderHistoryTab.All,
    productsById: Map<String, SequoProduct> = emptyMap(),
) {
    var activeTab by remember(sessionKey, initialTab) { mutableStateOf(initialTab) }
    var selectedCheckout by remember(sessionKey) { mutableStateOf<String?>(null) }
    var query by remember(sessionKey) { mutableStateOf("") }
    var searchExpanded by remember(sessionKey) { mutableStateOf(false) }
    var requestSearchFocus by remember(sessionKey) { mutableStateOf(false) }
    var filters by remember(sessionKey) { mutableStateOf(OrderListFilters()) }
    var showFilters by remember(sessionKey) { mutableStateOf(false) }
    val searchFocus = remember(sessionKey) { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val closeSearch: () -> Unit = {
        focusManager.clearFocus()
        searchExpanded = false
        requestSearchFocus = false
        query = ""
    }
    val openFilters: () -> Unit = {
        focusManager.clearFocus()
        showFilters = true
    }
    val listScroll = key(sessionKey) { rememberSaveableStateHolder() }
    var refresh by remember(sessionKey) { mutableIntStateOf(0) }
    var checkouts by remember(sessionKey) { mutableStateOf(emptyList<CheckoutSummary>()) }
    var orders by remember(sessionKey) { mutableStateOf(emptyList<CustomerOrderDetails>()) }
    var loading by remember(sessionKey) { mutableStateOf(true) }
    var refreshing by remember(sessionKey) { mutableStateOf(false) }
    var failed by remember(sessionKey) { mutableStateOf(false) }
    var ordersReadFailed by remember(sessionKey) { mutableStateOf(false) }
    var loadedOnce by remember(sessionKey) { mutableStateOf(false) }
    val allowManualTestPayment = NetworkConfig.Environment == "LOCAL_FIXTURE"
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val readCheckouts by rememberUpdatedState(loadCheckouts)
    val readOrders by rememberUpdatedState(loadOrders)
    LaunchedEffect(refresh, sessionKey, lifecycle) {
        if (sessionKey == null) {
            loading = false
            loadedOnce = true
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var checkedCompletedCheckout = false
            var refundReadbacks = 0
            while (true) {
                refreshing = true
                try {
                    var refreshFailed = false
                    try {
                        orders = readOrders()
                        ordersReadFailed = false
                        loadedOnce = true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        ordersReadFailed = true
                        refreshFailed = true
                    }
                    try {
                        checkouts = readCheckouts()
                        loadedOnce = true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        refreshFailed = true
                    }
                    failed = refreshFailed
                } finally {
                    loading = false
                    refreshing = false
                }
                val activeOrder = orders.any { it.order.orderStatus == "ACCEPTED_FOR_FULFILLMENT" }
                val confirmedCheckouts = orders.mapTo(mutableSetOf()) { it.order.checkoutId }
                val pendingPayment = checkouts.any { checkout ->
                    checkout.status == "AWAITING_WEBHOOK" && checkout.checkoutId !in confirmedCheckouts &&
                        (allowManualTestPayment || !checkout.testOrder || checkout.paymentProvider == "kkiapay")
                }
                val needsOrderReadback = !checkedCompletedCheckout && checkouts.any {
                    it.status == "COMPLETED" && it.checkoutId !in confirmedCheckouts
                }
                val refundCheckout = selectedCheckout
                val awaitingRefund = orders.any {
                    it.order.checkoutId == refundCheckout && it.order.orderStatus == "CANCELLED" &&
                        !it.order.testOrder && it.refundTracking()?.awaitsProvider == true
                }
                // Follow a newly submitted refund briefly while its detail is open.
                val needsRefundReadback = awaitingRefund && refundReadbacks < 6
                refundReadbacks = if (awaitingRefund) refundReadbacks + 1 else 0
                val needsWorkspaceReadback = failed || activeOrder || pendingPayment || needsOrderReadback
                if (!needsWorkspaceReadback && !needsRefundReadback) break
                checkedCompletedCheckout = checkedCompletedCheckout || needsOrderReadback
                delay(if (failed) 30_000L else 10_000L)
                if (!needsWorkspaceReadback && selectedCheckout != refundCheckout) break
            }
        }
    }
    val rows = remember(checkouts, orders) { orderHistoryRows(checkouts, orders) }
    val selected = rows.firstOrNull { it.checkoutId == selectedCheckout }
    val refreshControl: @Composable () -> Unit = {
        IconButton(onClick = { refresh++ }, enabled = !loading) {
            Icon(Icons.Filled.Refresh, contentDescription = appText(Res.string.cart_refresh))
        }
    }
    PlatformBackHandler(enabled = allowSystemBack && (selected != null || searchExpanded)) {
        if (selected != null) selectedCheckout = null else closeSearch()
    }
    if (selected == null) {
        Column(
            modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(start = 16.dp, end = 16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        appText(Res.string.nav_orders_title),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        appText(Res.string.nav_orders_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = {
                        if (searchExpanded) {
                            closeSearch()
                        } else {
                            searchExpanded = true
                            requestSearchFocus = true
                        }
                    }) {
                        Icon(
                            if (searchExpanded) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = appText(
                                if (searchExpanded) Res.string.home_close_search else Res.string.cd_search,
                            ),
                        )
                    }
                    if (!searchExpanded) OrderFiltersButton(onClick = openFilters, active = filters.isActive)
                }
            }
            if (searchExpanded) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OrderSearchRow(
                        query = query,
                        onQueryChange = { query = it },
                        focusRequester = searchFocus,
                        modifier = Modifier.weight(1f),
                    )
                    OrderFiltersButton(onClick = openFilters, active = filters.isActive)
                }
                LaunchedEffect(requestSearchFocus) {
                    if (requestSearchFocus) {
                        withFrameNanos { }
                        searchFocus.requestFocus()
                        keyboard?.show()
                        requestSearchFocus = false
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
            val activeCount = remember(rows) { rows.count { it.inTab(OrderHistoryTab.Active) } }
            OrderFilterBar(
                tabs = OrderHistoryTab.entries.map { tab ->
                    OrderFilterTab(tab.name, appText(tab.label), activeCount.takeIf { tab == OrderHistoryTab.Active })
                },
                selectedKey = activeTab.name,
                onSelect = { key ->
                    focusManager.clearFocus()
                    activeTab = OrderHistoryTab.valueOf(key)
                },
                onRefresh = { refresh++ },
                refreshing = loading || refreshing,
            )
            val statusPadding = Modifier.padding(top = 8.dp)
            if (loading) {
                LinearProgressIndicator(statusPadding.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (failed) {
                Box(statusPadding) { OrdersLoadProblem(loadedOnce) }
            }
            if (showFilters) {
                OrderFiltersSheet(
                    current = filters,
                    onApply = { filters = it; showFilters = false },
                    onDismiss = { showFilters = false },
                )
            }
            val visibleRows = remember(rows, activeTab, query, filters) {
                rows.filter { row ->
                    row.inTab(activeTab) &&
                        row.matchesStatusFilter(filters.status) &&
                        orderMatchesSearch(
                            query, listOfNotNull(row.displayReference, row.checkoutReference),
                            row.lines.map { it.productName },
                        )
                }.let { if (filters.oldestFirst) it.asReversed() else it }
            }
            val rowGroups = remember(visibleRows, activeTab) {
                if (activeTab == OrderHistoryTab.Returns) {
                    val byReturnGroup = visibleRows.groupBy { it.returnGroup ?: OrderReturnGroup.Other }
                    OrderReturnGroup.entries.mapNotNull { group -> byReturnGroup[group]?.let { group to it } }
                } else {
                    listOf(null to visibleRows)
                }
            }
            listScroll.SaveableStateProvider(activeTab.name) {
                LazyColumn(
                    state = rememberLazyListState(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 21.dp, bottom = SequoDesign.SectionGap),
                ) {
                    if (!loading && !failed && rows.isEmpty()) {
                        item {
                            SequoEmptyState(
                                visual = EmptyStateVisual.Orders,
                                title = appText(Res.string.empty_orders_title),
                                detail = appText(Res.string.empty_orders_detail),
                                actionLabel = appText(Res.string.empty_explore),
                                onAction = onBrowse,
                            )
                        }
                    } else if (!loading && !failed && visibleRows.isEmpty()) {
                        item {
                            if (query.isNotBlank() || filters.isActive) {
                                SequoEmptyState(
                                    visual = EmptyStateVisual.Orders,
                                    title = appText(Res.string.orders_no_matches),
                                    detail = appText(Res.string.orders_no_matches_detail),
                                    actionLabel = appText(Res.string.orders_clear_filters),
                                    onAction = { query = ""; filters = OrderListFilters() },
                                )
                            } else {
                                OrderTabEmptyState(activeTab)
                            }
                        }
                    }
                    for ((group, groupRows) in rowGroups) {
                        if (group != null) {
                            item(key = "return-section-" + group.name) {
                                Text(
                                    appText(group.title),
                                    modifier = Modifier.padding(vertical = 3.dp).semantics { heading() },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        items(groupRows, key = { it.checkoutId }) { row ->
                            OrderHistoryTile(
                                row = row,
                                productsById = productsById,
                                showRefund = activeTab == OrderHistoryTab.Returns,
                                onClick = {
                                    focusManager.clearFocus()
                                    selectedCheckout = row.checkoutId
                                    if (row.progress?.confirmationExpiry?.refund?.awaitsProvider == true) refresh++
                                },
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val row = selected
    val showTestTools = !LocalOrdersScreenshotMode.current
    val returnFirst = activeTab == OrderHistoryTab.Returns
    val returnContent: @Composable () -> Unit = {
        if (row.persistedOrder && row.progress?.confirmationExpiry == null) {
            CustomerReturnContent(
                row.id, refresh, loadReturnEligibility, loadReturns, submitReturn,
                onRequested = { refresh++ },
                initiallyExpanded = returnFirst && (row.status == "RETURN_REQUESTED" || row.returnGroup != null),
            )
        }
    }
    key(sessionKey, row.checkoutId) {
        SequoScreenColumn(modifier) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { selectedCheckout = null }, modifier = Modifier.weight(1f, fill = false)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(appText(Res.string.orders_back_to_list))
                }
                refreshControl()
            }
            if (failed) OrdersLoadProblem(loadedOnce)
            SequoCard {
                Column(Modifier.padding(SequoDesign.CardPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OrderHistoryTileContent(row, productsById, showRefund = returnFirst)
                    if (row.progress != null && !returnFirst) OrderTrackingSummary(row.progress)
                    if (row.refund != null && !returnFirst && row.status != "REFUNDED" &&
                        row.progress?.confirmationExpiry == null && row.refund != OrderRefundTracking.NotApplicable
                    ) {
                        Text(appText(row.refund.notice.label), style = MaterialTheme.typography.bodyMedium)
                    }
                    if (returnFirst) returnContent()
                    if (row.lines.isNotEmpty()) HorizontalDivider()
                    for (line in row.lines) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("${line.quantity} × ${line.productName}", Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium)
                                line.lineTotalCfa?.let { paidTotal ->
                                    Text(formatCfa(paidTotal), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            line.optionLabel?.takeIf(String::isNotBlank)?.let { label ->
                                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            line.preparationNote?.takeIf(String::isNotBlank)?.let { note ->
                                Text(
                                    appText(Res.string.food_preparation_note_summary).replace("{note}", note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    val showPaymentControls = showTestTools || (!row.paymentSandbox && !row.testOrder)
                    if (showPaymentControls && row.kkiapay && !row.persistedOrder && row.status == "AWAITING_WEBHOOK") {
                        KkiapayOrderControls(row.id, row.paymentSandbox, startKkiapayPayment, refreshKkiapayPayment, onChanged = { refresh++ })
                    }
                    if (showTestTools && row.testOrder && (row.persistedOrder || (allowManualTestPayment && !row.kkiapay))) {
                        TestOrderControls(
                            row.checkoutId, row.persistedOrder, row.status, refresh, confirmTestPayment, loadTestDispatch, assignTestRider,
                            onChanged = { refresh++ }, trackingStage = row.progress?.current,
                        )
                    }
                    if (showTestTools && !allowManualTestPayment && row.testOrder && !row.kkiapay &&
                        !row.persistedOrder && row.status == "AWAITING_WEBHOOK"
                    ) {
                        Text(appText(Res.string.payment_old_practice_checkout), style = MaterialTheme.typography.bodySmall)
                    }
                    if (showTestTools && NetworkConfig.Environment == "DEMO") {
                        DemoOrderControls(row.checkoutId, refresh, loadDemoJourney, advanceDemoJourney, onChanged = { refresh++ })
                    }
                    if (row.pickupOrder) CustomerPickupConfirmationContent(
                        visible = row.status == "ACCEPTED_FOR_FULFILLMENT",
                        eligible = row.canConfirmPickup && !ordersReadFailed,
                        confirm = { operation -> confirmCustomerPickup(row.id, operation) },
                        check = { checkCustomerPickup(row.id) },
                        onReadback = { refresh++ },
                    )
                    if (row.destination != null || row.progress != null || row.deliveries.isNotEmpty()) HorizontalDivider()
                    row.destination?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    row.progress?.let {
                        OrderTrackingTimeline(it)
                        if (it.sellerParts.isNotEmpty()) OrderTrackingParts(it.sellerParts)
                    }
                    val multipleDeliveries = row.deliveries.size > 1
                    row.deliveries.forEach { delivery ->
                        if (!delivery.isConsolidationLeg && (multipleDeliveries || row.progress == null)) {
                            Text(appText(customerDeliveryStatus(delivery.status)), style = MaterialTheme.typography.titleSmall)
                        }
                        Text(delivery.publicReference?.takeIf(String::isNotBlank) ?: delivery.deliveryCode, style = MaterialTheme.typography.bodySmall)
                        delivery.deliveryOption?.let { mode -> Text("${appText(deliveryModeName(mode.id))} · ${mode.etaMinMinutes}–${mode.etaMaxMinutes} min · ${formatCfa(mode.deliveryFeeCfa)}") }
                        delivery.relayDestination?.let { relay -> Text(listOfNotNull(relay.name, relay.neighborhood, relay.city).joinToString(" · ")) }
                        if (multipleDeliveries || delivery.isConsolidationLeg) {
                            OrderTrackingTimeline(delivery.trackingProgress(), showTitle = false)
                        }
                        if (row.status == "ACCEPTED_FOR_FULFILLMENT" && delivery.status == "PICKED_UP_FROM_SELLER" &&
                            delivery.destinationType == "CUSTOMER_ADDRESS"
                        ) {
                            key(delivery.deliveryCode) { CustomerDeliveryPinContent { loadDeliveryPin(row.id, delivery.deliveryCode) } }
                        }
                    }
                    val readyRelayDeliveries = row.deliveries.filter { it.status == "DEPOSITED_AT_RELAY" }.map { it.deliveryCode }
                    if (readyRelayDeliveries.isNotEmpty()) {
                        key(sessionKey, row.id, refresh, readyRelayDeliveries) { RelayPickupContent(row.id, loadRelayPickups, renewRelayPickup) }
                    }
                    if (!returnFirst) returnContent()
                }
            }
        }
    }
}

private fun orderHistoryRows(
    checkouts: List<CheckoutSummary>,
    orders: List<CustomerOrderDetails>,
): List<OrderHistoryRow> {
    val checkoutsById = checkouts.associateBy { it.checkoutId }
    val completedCheckoutIds = orders.mapTo(mutableSetOf()) { it.order.checkoutId }
    val pendingRows = checkouts.filterNot { it.checkoutId in completedCheckoutIds }.map { checkout ->
        OrderHistoryRow(
            id = checkout.checkoutId, checkoutId = checkout.checkoutId, status = checkout.status,
            totalCfa = checkout.totalCfa, destination = checkout.destinationLabel, createdAt = checkout.createdAt,
            lines = checkout.lines, displayReference = checkout.publicReference, testOrder = checkout.testOrder,
            kkiapay = checkout.paymentProvider == "kkiapay", paymentSandbox = checkout.paymentSandbox,
        )
    }
    val orderRows = orders.map { details ->
        val order = details.order
        val relatedCheckout = checkoutsById[order.checkoutId]
        val relayNames = details.deliveries.mapNotNull { it.relayDestination?.name }.distinct()
        val destination = relayNames.takeIf { it.isNotEmpty() }?.joinToString(" / ")
            ?: relatedCheckout?.destinationLabel
        val progress = details.trackingProgress()
        OrderHistoryRow(
            id = order.id, checkoutId = order.checkoutId, status = order.orderStatus,
            totalCfa = order.totalCfa, destination = destination, createdAt = order.createdAt, lines = details.lines,
            deliveries = details.deliveries, persistedOrder = true, displayReference = order.publicReference,
            checkoutReference = order.checkoutReference ?: relatedCheckout?.publicReference,
            testOrder = order.testOrder, progress = progress, refund = details.refundTracking(),
            returnGroup = when (details.returnState) {
                "ONGOING" -> OrderReturnGroup.Ongoing
                "CLOSED" -> OrderReturnGroup.Closed
                else -> null
            },
            pickupOrder = order.route == "Pickup", canConfirmPickup = details.canConfirmCustomerPickup(progress),
        )
    }
    return (pendingRows + orderRows).sortedByDescending { it.createdInstant }
}

private val OrderHistoryTab.label: StringResource
    get() = when (this) {
        OrderHistoryTab.All -> Res.string.orders_tab_all
        OrderHistoryTab.Active -> Res.string.orders_tab_active
        OrderHistoryTab.Past -> Res.string.orders_tab_past
        OrderHistoryTab.Returns -> Res.string.orders_tab_returns
    }

@Composable
private fun OrderTabEmptyState(tab: OrderHistoryTab) {
    val labels = when (tab) {
        OrderHistoryTab.Active -> Res.string.orders_tab_empty_active to Res.string.orders_tab_empty_active_detail
        OrderHistoryTab.Past -> Res.string.orders_tab_empty_past to Res.string.orders_tab_empty_past_detail
        OrderHistoryTab.Returns -> Res.string.orders_tab_empty_returns to Res.string.orders_tab_empty_returns_detail
        OrderHistoryTab.All -> return
    }
    SequoEmptyState(visual = EmptyStateVisual.Orders, title = appText(labels.first), detail = appText(labels.second))
}

@Composable
private fun OrdersLoadProblem(loadedOnce: Boolean) {
    Text(
        appText(if (loadedOnce) Res.string.orders_tracking_refresh_failed else Res.string.orders_load_failed),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (loadedOnce) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
}

private val OrderTileShape = RoundedCornerShape(16.dp)
private val OrderTileShadow = Shadow(radius = 8.dp, color = Color.Black.copy(alpha = 0.04f), offset = DpOffset(0.dp, 2.dp))

@Composable
private fun OrderHistoryTile(
    row: OrderHistoryRow,
    productsById: Map<String, SequoProduct>,
    showRefund: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().dropShadow(OrderTileShape, OrderTileShadow),
        shape = OrderTileShape,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Box(Modifier.heightIn(min = 84.dp).padding(horizontal = 11.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            OrderHistoryTileContent(row, productsById, showRefund, showChevron = true)
        }
    }
}

@Composable
private fun OrderHistoryTileContent(
    row: OrderHistoryRow,
    productsById: Map<String, SequoProduct>,
    showRefund: Boolean,
    showChevron: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val firstProduct = row.lines.firstOrNull()?.productName?.takeIf(String::isNotBlank)
    val itemCount = row.lines.sumOf { it.quantity }
    val more = if (firstProduct == null) 0 else (itemCount - 1).coerceAtLeast(0)
    val title = firstProduct ?: appText(Res.string.orders_tile_title)
    val itemSuffix = when (more) {
        0 -> ""
        1 -> appText(Res.string.orders_tile_more_one)
        else -> appText(Res.string.orders_tile_more).replace("%1\$d", more.toString())
    }
    val date = row.createdInstant?.let { orderDate(it, LocalAppLanguage.current) }
    val reference = row.displayReference?.takeIf(String::isNotBlank) ?: row.id.takeUnless { showChevron }
    val metadata = listOfNotNull(reference, date).joinToString(" • ")

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OrderThumbnailStack(
            products = row.lines.take(2).map { line -> line.productId?.let(productsById::get) },
            itemCount = itemCount,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = if (itemSuffix.isEmpty()) title else "$title $itemSuffix",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (metadata.isNotBlank()) {
                        Text(
                            metadata, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    formatCfa(row.totalCfa),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    StatusBadge(appText(row.statusLabel(showRefund)), row.statusTone(showRefund))
                }
                if (showChevron) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun OrderHistoryRow.statusLabel(showRefund: Boolean): StringResource = when {
    returnGroup == OrderReturnGroup.Closed -> Res.string.settings_return_closed
    showRefund && refund != null -> refund.notice.label
    returnGroup == OrderReturnGroup.Ongoing -> Res.string.orders_return_requested
    progress?.notice != null -> progress.notice.label
    progress != null -> progress.current.label
    else -> orderHistoryStatus(status, persistedOrder, refund)
}

private fun OrderHistoryRow.statusTone(showRefund: Boolean): StatusTone {
    val label = statusLabel(showRefund)
    return when (label) {
        Res.string.orders_awaiting_payment -> StatusTone.AwaitingPayment
        Res.string.orders_tracking_on_the_way -> StatusTone.InTransit
        Res.string.orders_delivered, Res.string.orders_tracking_collected -> StatusTone.Delivered
        Res.string.orders_return_requested, Res.string.settings_return_closed,
        OrderTrackingNotice.RefundInstructionRecorded.label, OrderTrackingNotice.RefundSubmitted.label,
        OrderTrackingNotice.RefundReviewRequired.label, OrderTrackingNotice.RefundUnconfirmed.label,
        OrderTrackingNotice.Refunded.label -> StatusTone.ReturnRequested
        Res.string.orders_tile_payment_failed -> StatusTone.PaymentFailed
        else -> when {
            status == "CANCELLED" || progress?.confirmationExpiry != null -> StatusTone.Cancelled
            progress?.notice != null -> StatusTone.NeedsAttention
            else -> StatusTone.Neutral
        }
    }
}

private fun OrderHistoryRow.matchesStatusFilter(filter: StatusTone?): Boolean = when (filter) {
    null -> true
    StatusTone.ReturnRequested -> inTab(OrderHistoryTab.Returns)
    StatusTone.Cancelled -> statusTone(showRefund = false) == StatusTone.Cancelled || status == "CANCELLED"
    else -> statusTone(showRefund = false) == filter
}

private fun orderDate(instant: Instant, language: AppLanguage): String {
    val date = instant.toString().substringBefore('T')
    val parts = date.split('-')
    if (parts.size != 3) return date
    val (year, month, day) = parts
    return when (language) {
        AppLanguage.French -> "$day/$month/$year"
        AppLanguage.English -> "$month/$day/$year"
    }
}

@Composable
private fun RelayPickupContent(orderId: String,
    load: suspend (String) -> List<dev.orestegabo.sequo.core.catalog.CustomerRelayPickup>,
    renew: suspend (String, String) -> Unit) {
    var pickups by remember { mutableStateOf<List<dev.orestegabo.sequo.core.catalog.CustomerRelayPickup>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    TextButton(enabled = !busy, onClick = {
        busy = true; failed = false; pickups = null
        scope.launch {
            try { pickups = load(orderId) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }) { Text(appText(Res.string.relay_pickup_show)) }
    if (busy) Text(appText(Res.string.orders_loading))
    if (failed) Text(appText(Res.string.orders_load_failed), color = MaterialTheme.colorScheme.error)
    for (pickup in pickups.orEmpty()) {
        val expiry = pickup.expiresAt?.let { runCatching { kotlin.time.Instant.parse(it) }.getOrNull() }
        var expired by remember(pickup) { mutableStateOf(expiry == null || expiry <= kotlin.time.Clock.System.now()) }
        LaunchedEffect(pickup) {
            if (expiry != null) {
                kotlinx.coroutines.delay((expiry.toEpochMilliseconds() - kotlin.time.Clock.System.now().toEpochMilliseconds()).coerceAtLeast(0))
                expired = true
            }
        }
        Text(pickup.parcelReference?.takeIf(String::isNotBlank) ?: pickup.publicReference?.takeIf(String::isNotBlank) ?: pickup.parcelId, style = MaterialTheme.typography.bodySmall)
        Text(appText(Res.string.relay_pickup_identity))
        if (pickup.credentialState == "READY" && !expired) {
            Text(pickup.numericCode.orEmpty(), style = MaterialTheme.typography.headlineMedium)
            val modules = pickup.qrModules
            if (modules.isNotEmpty()) Canvas(Modifier.size(240.dp)) {
                drawRect(Color.White)
                val cell = size.width / modules.size
                modules.forEachIndexed { y, row -> row.forEachIndexed { x, bit ->
                    if (bit == '1') drawRect(Color.Black, androidx.compose.ui.geometry.Offset(x * cell, y * cell), androidx.compose.ui.geometry.Size(cell, cell))
                } }
            }
            Text(pickup.expiresAt.orEmpty(), style = MaterialTheme.typography.bodySmall)
        } else if (pickup.credentialState != "CLOSED" && pickup.credentialState != "USED") {
            Text(appText(Res.string.relay_pickup_renew_note))
            TextButton(enabled = !busy, onClick = {
                busy = true; failed = false; pickups = null
                scope.launch {
                    try { renew(orderId, pickup.parcelId); pickups = load(orderId) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { failed = true }
                    finally { busy = false }
                }
            }) { Text(appText(Res.string.relay_pickup_renew)) }
        } else Text(appText(Res.string.relay_pickup_closed))
        pickup.depositedAt?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        pickup.pickedUpAt?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

private enum class OrderReturnGroup(val title: StringResource) {
    Ongoing(Res.string.settings_returns_group_ongoing),
    Closed(Res.string.settings_returns_group_closed),
    Other(Res.string.settings_returns_group_other),
}

private data class OrderHistoryRow(
    val id: String,
    val checkoutId: String,
    val status: String,
    val totalCfa: Int,
    val destination: String?,
    val createdAt: String,
    val lines: List<OrderedProduct>,
    val deliveries: List<CustomerDeliveryTracking> = emptyList(),
    val persistedOrder: Boolean = false,
    val displayReference: String? = null,
    val checkoutReference: String? = null,
    val testOrder: Boolean = false,
    val kkiapay: Boolean = false,
    val paymentSandbox: Boolean = false,
    val progress: OrderTrackingProgress? = null,
    val refund: OrderRefundTracking? = null,
    val returnGroup: OrderReturnGroup? = null,
    val pickupOrder: Boolean = false,
    val canConfirmPickup: Boolean = false,
) {
    val createdInstant = runCatching { Instant.parse(createdAt) }.getOrNull()

    fun inTab(tab: OrderHistoryTab): Boolean {
        if (progress?.confirmationExpiry != null) return tab == OrderHistoryTab.All || tab == OrderHistoryTab.Past
        return (tab == OrderHistoryTab.Returns && returnGroup != null) ||
            tab.includesOrder(status, persistedOrder, hasRefund = refund != null && refund != OrderRefundTracking.NotApplicable)
    }
}

private fun customerDeliveryStatus(status: String) = when (status) {
    "CREATED", "OFFERED_TO_COURIER" -> Res.string.orders_delivery_offered
    "ACCEPTED_BY_COURIER" -> Res.string.orders_delivery_accepted
    "PICKED_UP_FROM_SELLER" -> Res.string.orders_on_way
    "DELIVERED_TO_CUSTOMER" -> Res.string.orders_delivered
    "RELEASED_BY_RELAY" -> Res.string.orders_tracking_collected
    "DEPOSITED_AT_RELAY" -> Res.string.orders_tracking_ready_at_relay
    "PROBLEM_REPORTED" -> Res.string.orders_delivery_problem
    "CANCELLED" -> Res.string.orders_tracking_cancelled
    else -> Res.string.orders_status_unknown
}

private fun orderHistoryStatus(status: String, persistedOrder: Boolean, refund: OrderRefundTracking?) = when (status) {
    "AWAITING_WEBHOOK" -> Res.string.orders_awaiting_payment
    "FAILED" -> Res.string.orders_tile_payment_failed
    "CANCELLED" -> if (persistedOrder) Res.string.orders_tracking_cancelled else Res.string.orders_tile_payment_cancelled
    "COMPLETED" -> Res.string.orders_tile_payment_processing
    "ACCEPTED_FOR_FULFILLMENT" -> if (persistedOrder) Res.string.orders_status_unknown else Res.string.orders_tracking_paid
    "DELIVERED" -> Res.string.orders_delivered
    "RETURN_REQUESTED" -> Res.string.orders_return_requested
    "REFUNDED" -> (refund?.notice ?: OrderTrackingNotice.RefundUnconfirmed).label
    else -> Res.string.orders_status_unknown
}

@Composable
private fun OrderListHeader(title: String, action: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ActiveOrderCard(order: SequoOrder, onClick: () -> Unit) {
    val accent = orderStateColor(order.state)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.16f)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OrderPreviewIcon(
                    icon = order.orderTileIcon,
                    accent = accent,
                    modifier = Modifier.size(width = 76.dp, height = 86.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            order.cardEyebrow(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            order.cardTitle(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OrderStatusLabel(order.state)
                    OrderContextLine(order = order, accent = accent)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        formatCompactCfa(order.amountCfa),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "View order details",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            OrderProgressLine(order = order)
        }
    }
}

@Composable
private fun PastOrderReceiptCard(
    order: SequoOrder,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = orderStateColor(order.state)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)),
    ) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                SequoIconMark(order.orderTileIcon, accent, Modifier.size(36.dp))
                Text(
                    order.id.removePrefix("SQ-"),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                orderTitle(order),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            OrderStatusLabel(order.state)
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    formatCompactCfa(order.amountCfa),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Black,
                )
                Text(
                    order.dateLine.shortOrderTime(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun OrderProgressLine(order: SequoOrder) {
    val accent = orderStateColor(order.state)
    val progress = order.progressFraction
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.44f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress)
                    .clip(RoundedCornerShape(999.dp))
                    .background(accent),
            )
        }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                order.progressLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                order.shortProgressPosition,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun OrderContextLine(order: SequoOrder, accent: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Schedule, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
        Text(
            order.dateLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun OrderPreviewIcon(
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.14f)),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(30.dp))
        }
    }
}

@Composable
private fun OrderStatusLabel(state: SequoOrderState) {
    val accent = orderStateColor(state)
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Text(
            state.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun SequoOrder.cardTitle(): String {
    val mainItemName = items.firstOrNull()?.name ?: "Order"
    val remainingCount = itemCount() - (items.firstOrNull()?.quantity ?: 0)
    return if (remainingCount > 0) {
        "$mainItemName +$remainingCount more"
    } else {
        mainItemName
    }
}

private fun SequoOrder.cardEyebrow(): String =
    if (sellers.size == 1) {
        "$id / ${sellers.first()}"
    } else {
        "$id / ${sellers.size} sellers"
    }

private val SequoOrder.belongsInCurrentOrders: Boolean
    get() = state !in pastOrderStates || isInsideReturnWindow || state in activeReturnStates

private val SequoOrder.progressSteps: List<Boolean>
    get() {
        val currentIndex = when (state) {
            SequoOrderState.Ordered -> 0
            SequoOrderState.PaymentPending -> 0
            SequoOrderState.Paid -> 1
            SequoOrderState.MerchantAccepted -> 2
            SequoOrderState.MerchantDeclined -> 1
            SequoOrderState.Preparing -> 2
            SequoOrderState.ReadyForPickup -> 3
            SequoOrderState.PickedUp -> 3
            SequoOrderState.InDelivery -> 4
            SequoOrderState.DeliveryAttempted -> 4
            SequoOrderState.Delivered -> 5
            SequoOrderState.ReturnRequested -> 3
            SequoOrderState.ReturnInInspection -> 4
            SequoOrderState.RefundIssued -> 5
            SequoOrderState.ReturnRejected -> 5
            SequoOrderState.CancelledByCustomer -> 1
            SequoOrderState.CancelledByMerchant -> 1
            SequoOrderState.CancelledBySequo -> 2
        }
        return List(5) { index -> index < currentIndex }
    }

private val SequoOrder.progressFraction: Float
    get() = when (state) {
        SequoOrderState.Ordered,
        SequoOrderState.PaymentPending -> 0.12f
        SequoOrderState.Paid -> 0.25f
        SequoOrderState.MerchantAccepted,
        SequoOrderState.Preparing -> 0.46f
        SequoOrderState.ReadyForPickup,
        SequoOrderState.PickedUp -> 0.66f
        SequoOrderState.InDelivery,
        SequoOrderState.DeliveryAttempted -> 0.84f
        SequoOrderState.Delivered,
        SequoOrderState.RefundIssued,
        SequoOrderState.ReturnRejected -> 1f
        SequoOrderState.ReturnRequested,
        SequoOrderState.ReturnInInspection -> 0.78f
        SequoOrderState.MerchantDeclined,
        SequoOrderState.CancelledByCustomer,
        SequoOrderState.CancelledByMerchant,
        SequoOrderState.CancelledBySequo -> 1f
    }

private val SequoOrder.progressLabel: String
    get() = when (state) {
        SequoOrderState.Ordered -> "Order received"
        SequoOrderState.PaymentPending -> "Waiting for payment"
        SequoOrderState.Paid -> "Paid, waiting for seller"
        SequoOrderState.MerchantAccepted -> "Seller accepted"
        SequoOrderState.MerchantDeclined -> "Seller declined"
        SequoOrderState.Preparing -> "Being prepared"
        SequoOrderState.ReadyForPickup -> "Ready for pickup"
        SequoOrderState.PickedUp -> "Picked up by Sequo"
        SequoOrderState.InDelivery -> "On the way"
        SequoOrderState.DeliveryAttempted -> "Delivery attempt made"
        SequoOrderState.Delivered -> "Delivered"
        SequoOrderState.ReturnRequested -> "Return requested"
        SequoOrderState.ReturnInInspection -> "Return under inspection"
        SequoOrderState.RefundIssued -> "Refund issued"
        SequoOrderState.ReturnRejected -> "Return rejected"
        SequoOrderState.CancelledByCustomer,
        SequoOrderState.CancelledByMerchant,
        SequoOrderState.CancelledBySequo -> "Order closed"
    }

private val SequoOrder.shortProgressPosition: String
    get() = when (state) {
        SequoOrderState.Ordered,
        SequoOrderState.PaymentPending -> "1/5"
        SequoOrderState.Paid -> "2/5"
        SequoOrderState.MerchantAccepted,
        SequoOrderState.Preparing -> "3/5"
        SequoOrderState.ReadyForPickup,
        SequoOrderState.PickedUp -> "4/5"
        SequoOrderState.InDelivery,
        SequoOrderState.DeliveryAttempted -> "5/5"
        SequoOrderState.Delivered -> "Done"
        SequoOrderState.ReturnRequested,
        SequoOrderState.ReturnInInspection -> "Return"
        SequoOrderState.RefundIssued -> "Refund"
        SequoOrderState.ReturnRejected -> "Closed"
        SequoOrderState.MerchantDeclined,
        SequoOrderState.CancelledByCustomer,
        SequoOrderState.CancelledByMerchant,
        SequoOrderState.CancelledBySequo -> "Closed"
    }

private val SequoOrder.isInsideReturnWindow: Boolean
    get() = state == SequoOrderState.Delivered &&
        (note.contains("return open", ignoreCase = true) ||
            dateLine.contains("today", ignoreCase = true) ||
            dateLine.contains("yesterday", ignoreCase = true))

private val activeReturnStates = setOf(
    SequoOrderState.ReturnRequested,
    SequoOrderState.ReturnInInspection,
)

private val pastOrderStates = setOf(
    SequoOrderState.Delivered,
    SequoOrderState.RefundIssued,
    SequoOrderState.ReturnRejected,
    SequoOrderState.CancelledByCustomer,
    SequoOrderState.CancelledByMerchant,
    SequoOrderState.CancelledBySequo,
)

private val SequoOrder.orderTileIcon: ImageVector
    get() = when {
        state in activeReturnStates || isInsideReturnWindow -> Icons.AutoMirrored.Filled.AssignmentReturn
        state == SequoOrderState.InDelivery -> Icons.Filled.LocalShipping
        state.shouldShowPickupCode -> Icons.Filled.Lock
        state == SequoOrderState.Paid || state == SequoOrderState.PaymentPending -> Icons.Filled.Payments
        state in pastOrderStates -> Icons.AutoMirrored.Filled.ReceiptLong
        else -> Icons.Filled.Inventory2
    }

private fun String.shortOrderTime(): String =
    when {
        contains("min", ignoreCase = true) -> substringBefore(" ").takeIf { it.isNotBlank() }?.let { "${it}m" } ?: this
        contains("today", ignoreCase = true) -> "Today"
        contains("yesterday", ignoreCase = true) -> "Yday"
        contains("monday", ignoreCase = true) -> "Mon"
        contains("friday", ignoreCase = true) -> "Fri"
        contains("now", ignoreCase = true) -> "Now"
        else -> substringBefore(" ").take(8)
    }

@Composable
internal fun OrderDetailScreen(order: SequoOrder, onBack: () -> Unit) {
    var selectedTab by remember { mutableStateOf(OrderDetailTab.Status) }
    val timelineEvents = orderTimelineEvents(order)

    OrderDetailAppBar(order = order, onBack = onBack)
    SequoIntroCard(
        eyebrow = "Order detail",
        title = "Order ${order.id}",
        subtitle = "${order.state.label} / ${order.dateLine}",
    )
    OrderDetailTabs(
        selectedTab = selectedTab,
        onTabSelected = { selectedTab = it },
    )
    when (selectedTab) {
        OrderDetailTab.Status -> {
            SequoSectionCard(title = "Timeline") {
                OrderTimeline(events = timelineEvents, timelineKey = order.id)
            }
            if (order.state.shouldShowPickupCode) {
                SequoSectionCard(title = "Pickup validation", action = order.pickupCode) {
                    PickupCodePanel(order)
                }
            }
            SequoSectionCard(title = "Next step", action = orderNextStepTag(order.state)) {
                RuleRow(orderNextStepTitle(order.state), orderNextStepDetail(order.state))
            }
            ReturnRequestPanel(order)
        }
        OrderDetailTab.Details -> {
            SequoSectionCard(title = "Receipt", action = order.state.label) {
                ValueRow("Amount", formatCfa(order.amountCfa), strong = true)
                ValueRow("Items", "${order.itemCount()} item${if (order.itemCount() == 1) "" else "s"}")
                ValueRow("Payment", order.paymentMethod)
                OrderStatusPill(order.state)
            }
            SequoSectionCard(title = "Sellers and items", action = "${order.itemCount()} items") {
                RuleRow("Seller${if (order.sellers.size == 1) "" else "s"}", order.sellers.joinToString(" + "))
                order.items.forEach { item ->
                    OrderItemDetailRow(item)
                }
            }
        }
    }
}

@Composable
private fun ReturnRequestPanel(order: SequoOrder) {
    if (order.state == SequoOrderState.Delivered || order.state in activeReturnStates) {
        Text(appText(Res.string.returns_open_orders))
    }
}

private enum class CustomerReturnStatus {
    Requested,
    DropoffPending,
    DroppedAtRelay,
    CollectedBySequo,
    UnderInspection,
    RefundProcessing,
    RefundCompleted,
    Rejected,
    Expired,
}

@Composable
private fun ReturnStatusTracker(order: SequoOrder, requestCreated: Boolean) {
    val statuses = remember(order.id, order.state, requestCreated, order.isInsideReturnWindow) {
        returnStatusesFor(order, requestCreated)
    }
    if (statuses.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            appText(Res.string.orders_return_status_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            appText(Res.string.orders_return_status_local_demo),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        statuses.forEachIndexed { index, status ->
            val isCurrent = index == statuses.lastIndex
            ReturnStatusRow(status = status, isCurrent = isCurrent)
        }
    }
}

@Composable
private fun ReturnStatusRow(status: CustomerReturnStatus, isCurrent: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(status.title(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(status.detail(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun returnStatusesFor(order: SequoOrder, requestCreated: Boolean): List<CustomerReturnStatus> =
    when (order.state) {
        SequoOrderState.ReturnRequested -> listOf(
            CustomerReturnStatus.Requested,
            CustomerReturnStatus.DropoffPending,
        )
        SequoOrderState.ReturnInInspection -> listOf(
            CustomerReturnStatus.Requested,
            CustomerReturnStatus.DropoffPending,
            CustomerReturnStatus.DroppedAtRelay,
            CustomerReturnStatus.CollectedBySequo,
            CustomerReturnStatus.UnderInspection,
        )
        SequoOrderState.RefundIssued -> listOf(
            CustomerReturnStatus.Requested,
            CustomerReturnStatus.DropoffPending,
            CustomerReturnStatus.DroppedAtRelay,
            CustomerReturnStatus.CollectedBySequo,
            CustomerReturnStatus.UnderInspection,
            CustomerReturnStatus.RefundProcessing,
            CustomerReturnStatus.RefundCompleted,
        )
        SequoOrderState.ReturnRejected -> listOf(
            CustomerReturnStatus.Requested,
            CustomerReturnStatus.DropoffPending,
            CustomerReturnStatus.DroppedAtRelay,
            CustomerReturnStatus.CollectedBySequo,
            CustomerReturnStatus.UnderInspection,
            CustomerReturnStatus.Rejected,
        )
        SequoOrderState.Delivered -> when {
            requestCreated -> listOf(CustomerReturnStatus.Requested, CustomerReturnStatus.DropoffPending)
            !order.isInsideReturnWindow -> listOf(CustomerReturnStatus.Expired)
            else -> emptyList()
        }
        else -> emptyList()
    }

@Composable
private fun CustomerReturnStatus.title(): String =
    when (this) {
        CustomerReturnStatus.Requested -> appText(Res.string.orders_return_status_requested)
        CustomerReturnStatus.DropoffPending -> appText(Res.string.orders_return_status_dropoff_pending)
        CustomerReturnStatus.DroppedAtRelay -> appText(Res.string.orders_return_status_dropped_relay)
        CustomerReturnStatus.CollectedBySequo -> appText(Res.string.orders_return_status_collected_sequo)
        CustomerReturnStatus.UnderInspection -> appText(Res.string.orders_return_status_under_inspection)
        CustomerReturnStatus.RefundProcessing -> appText(Res.string.orders_return_status_refund_processing)
        CustomerReturnStatus.RefundCompleted -> appText(Res.string.orders_return_status_refund_completed)
        CustomerReturnStatus.Rejected -> appText(Res.string.orders_return_status_rejected)
        CustomerReturnStatus.Expired -> appText(Res.string.orders_return_status_expired)
    }

@Composable
private fun CustomerReturnStatus.detail(): String =
    when (this) {
        CustomerReturnStatus.Requested -> appText(Res.string.orders_return_status_requested_detail)
        CustomerReturnStatus.DropoffPending -> appText(Res.string.orders_return_status_dropoff_pending_detail)
        CustomerReturnStatus.DroppedAtRelay -> appText(Res.string.orders_return_status_dropped_relay_detail)
        CustomerReturnStatus.CollectedBySequo -> appText(Res.string.orders_return_status_collected_sequo_detail)
        CustomerReturnStatus.UnderInspection -> appText(Res.string.orders_return_status_under_inspection_detail)
        CustomerReturnStatus.RefundProcessing -> appText(Res.string.orders_return_status_refund_processing_detail)
        CustomerReturnStatus.RefundCompleted -> appText(Res.string.orders_return_status_refund_completed_detail)
        CustomerReturnStatus.Rejected -> appText(Res.string.orders_return_status_rejected_detail)
        CustomerReturnStatus.Expired -> appText(Res.string.orders_return_status_expired_detail)
    }

private enum class ReturnReason {
    WrongProduct,
    Damaged,
    MissingItem,
    VariantIssue,
    NotDescribed,
}

@Composable
private fun ReturnReason.label(): String =
    when (this) {
        ReturnReason.WrongProduct -> appText(Res.string.orders_return_wrong_product)
        ReturnReason.Damaged -> appText(Res.string.orders_return_damaged)
        ReturnReason.MissingItem -> appText(Res.string.orders_return_missing_item)
        ReturnReason.VariantIssue -> appText(Res.string.orders_return_variant_issue)
        ReturnReason.NotDescribed -> appText(Res.string.orders_return_not_described)
    }

@Composable
private fun KkiapayOrderControls(
    checkoutId: String, sandbox: Boolean,
    start: suspend (String) -> dev.orestegabo.sequo.core.catalog.KkiapayPaymentLink,
    refreshPayment: suspend (String) -> dev.orestegabo.sequo.core.catalog.KkiapayPaymentStatus,
    onChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    var busy by remember(checkoutId) { mutableStateOf(false) }
    var message by remember(checkoutId) { mutableStateOf<org.jetbrains.compose.resources.StringResource?>(null) }
    Text(appText(if (sandbox) Res.string.payment_sandbox_detail else Res.string.payment_kkiapay_detail),
        style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(modifier = Modifier.weight(1f), enabled = !busy, onClick = {
            busy = true; message = null
            scope.launch {
                try {
                    uriHandler.openUri(start(checkoutId).url)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { message = Res.string.payment_retry_failed }
                finally { busy = false }
            }
        }) { Text(appText(Res.string.payment_continue)) }
        TextButton(modifier = Modifier.weight(1f), enabled = !busy, onClick = {
            busy = true; message = null
            scope.launch {
                try {
                    val result = refreshPayment(checkoutId)
                    if (result.status == "VERIFIED") onChanged() else message = Res.string.payment_still_pending
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { message = Res.string.payment_retry_failed }
                finally { busy = false }
            }
        }) { Text(appText(Res.string.payment_check)) }
    }
    message?.let { Text(appText(it), style = MaterialTheme.typography.bodySmall) }
}
