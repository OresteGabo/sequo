package dev.orestegabo.sequo.ui.basket

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.orestegabo.sequo.core.auth.SavedDeliveryAddress
import dev.orestegabo.sequo.core.catalog.CartLine
import dev.orestegabo.sequo.core.catalog.CartQuote
import dev.orestegabo.sequo.core.catalog.CartSnapshot
import dev.orestegabo.sequo.core.catalog.CatalogSnapshot
import dev.orestegabo.sequo.core.catalog.CheckoutProvider
import dev.orestegabo.sequo.core.catalog.CheckoutSummary
import dev.orestegabo.sequo.core.catalog.DeliveryAddressInput
import dev.orestegabo.sequo.core.catalog.DeliveryAddressOutsideZone
import dev.orestegabo.sequo.core.catalog.DeliveryModeRequired
import dev.orestegabo.sequo.core.catalog.DeliveryModeRestriction
import dev.orestegabo.sequo.core.catalog.DeliveryOptionUnavailable
import dev.orestegabo.sequo.core.catalog.FriendDeliveryRequest
import dev.orestegabo.sequo.core.catalog.LoyaltyBalance
import dev.orestegabo.sequo.core.catalog.CartBatchSaveUnavailable
import dev.orestegabo.sequo.core.catalog.CartItemBlock
import dev.orestegabo.sequo.core.catalog.CartItemsBlocked
import dev.orestegabo.sequo.core.catalog.RelayDestination
import dev.orestegabo.sequo.core.catalog.relayBlockReason
import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.platform.DeliveryCoordinates
import dev.orestegabo.sequo.core.platform.PlatformBackHandler
import dev.orestegabo.sequo.core.platform.isInTogo
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.design.SequoPanel
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.formatCfa
import dev.orestegabo.sequo.logic.selectedProductOptionLabels
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.ui.components.EmptyStateVisual
import dev.orestegabo.sequo.ui.components.SequoEmptyState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

private val CheckoutProgressGap = 22.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BasketContent(
    cart: CartSnapshot?,
    catalog: CatalogSnapshot?,
    busy: Boolean,
    pendingLineIds: Set<String>,
    failedLineIds: Set<String>,
    failed: Boolean,
    onRefresh: () -> Unit,
    onQuantity: (String, Int) -> Unit,
    onRemove: (String) -> Unit,
    onChooseOptions: (CartLine, SequoProductListing?) -> Unit,
    onSetAside: (String, Boolean) -> Unit,
    onSetAsideBatch: suspend (List<String>, Boolean) -> Unit,
    loadAddresses: suspend () -> List<SavedDeliveryAddress>,
    saveAddress: suspend (String?, DeliveryAddressInput) -> SavedDeliveryAddress,
    loadQuote: suspend (String?, String?, String?, Boolean, String?) -> CartQuote,
    loadFriendRequests: suspend () -> List<FriendDeliveryRequest>,
    createFriendRequest: suspend (String?) -> FriendDeliveryRequest,
    cancelFriendRequest: suspend (String) -> FriendDeliveryRequest,
    loadLoyalty: suspend () -> LoyaltyBalance?,
    loadRelayPoints: suspend () -> List<RelayDestination>,
    loadPaymentProviders: suspend () -> List<CheckoutProvider>,
    submitCheckout: suspend (CartQuote, String) -> CheckoutSummary,
    onOpenOrders: () -> Unit,
    onBrowse: () -> Unit,
    allowSystemBack: Boolean,
    checkoutBackRequest: Int = 0,
    modifier: Modifier = Modifier,
    onProgressChanged: (CheckoutStep, Boolean) -> Unit = { _, _ -> },
    onApplyPromoCode: suspend (String) -> CartPromoCodeResult = { CartPromoCodeResult.Unavailable },
) {
    var requestedStep by remember { mutableStateOf(CheckoutStep.Cart) }
    var submitting by remember { mutableStateOf(false) }
    var checkoutError by remember { mutableStateOf<CheckoutError?>(null) }
    var promoCode by remember { mutableStateOf("") }
    var promoResult by remember { mutableStateOf<CartPromoCodeResult?>(null) }
    var applyingPromo by remember { mutableStateOf(false) }
    var splitting by remember { mutableStateOf(false) }
    var splitError by remember { mutableStateOf<StringResource?>(null) }
    var splitLineIds by remember { mutableStateOf(emptySet<String>()) }
    val scope = rememberCoroutineScope()
    val updating = busy || pendingLineIds.isNotEmpty() || splitting
    val editingEnabled = !updating && !submitting && !applyingPromo
    val cartAvailable = !failed && cart?.items?.isNotEmpty() == true && cart.items.all { it.available }
    val step = if (cartAvailable) requestedStep else CheckoutStep.Cart
    LaunchedEffect(cartAvailable) {
        if (!cartAvailable) requestedStep = CheckoutStep.Cart
    }

    fun applyPromoCode() {
        val code = promoCode.trim()
        if (applyingPromo || !editingEnabled || code.isEmpty()) return
        applyingPromo = true
        promoResult = null
        scope.launch {
            try {
                val result = onApplyPromoCode(code)
                promoResult = result
                if (result == CartPromoCodeResult.Applied) onRefresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                promoResult = CartPromoCodeResult.Failed
            } finally {
                applyingPromo = false
            }
        }
    }

    if (cart == null || (cart.items.isEmpty() && cart.savedItems.isEmpty())) {
        LaunchedEffect(Unit) { onProgressChanged(CheckoutStep.Cart, false) }
        Column(
            modifier.fillMaxSize().background(MaterialTheme.colorScheme.cartScreenBackground)
                .verticalScroll(rememberScrollState()).padding(SequoDesign.ScreenGutter),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                failed -> {
                    CheckoutMessage(appText(Res.string.cart_load_failed), error = true)
                    OutlinedButton(onClick = onRefresh, enabled = editingEnabled) {
                        Text(appText(Res.string.cart_refresh))
                    }
                }
                busy || cart == null -> {
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    CheckoutMessage(appText(Res.string.cart_loading))
                    if (editingEnabled) OutlinedButton(onClick = onRefresh) { Text(appText(Res.string.cart_refresh)) }
                }
                else -> SequoEmptyState(
                    visual = EmptyStateVisual.Cart,
                    title = appText(Res.string.empty_cart_title),
                    detail = appText(Res.string.empty_cart_detail),
                    actionLabel = appText(Res.string.empty_explore),
                    onAction = onBrowse,
                )
            }
        }
        return
    }

    val checkoutOpen = step != CheckoutStep.Cart
    val hasUnavailableItems = (cart.items + cart.savedItems).any { !it.available }
    val cartRelayRestrictions = remember(cart.items) { relayRestrictionsByLine(cart.items) }
    val cartBlocksRelay = cartRelayRestrictions.isNotEmpty() || cart.items.any { !it.available }
    val itemsFromSplit = cart.savedItems.filter { it.id in splitLineIds }
    var addresses by remember { mutableStateOf<List<SavedDeliveryAddress>?>(null) }
    var addressesFailed by remember { mutableStateOf(false) }
    var addressId by remember { mutableStateOf<String?>(null) }
    var addressRevision by remember { mutableIntStateOf(0) }
    var editAddressRequested by remember { mutableStateOf(false) }
    var relayPickup by remember { mutableStateOf(false) }
    var friendDelivery by remember { mutableStateOf(false) }
    val friend = rememberFriendDeliveryState(
        active = checkoutOpen && friendDelivery,
        load = loadFriendRequests,
        create = createFriendRequest,
        cancel = cancelFriendRequest,
    )
    val deliveryRequestId = friend.readyId.takeIf { friendDelivery }
    var relayPointId by remember { mutableStateOf<String?>(null) }
    var relayPoints by remember { mutableStateOf<List<RelayDestination>?>(null) }
    var relaysFailed by remember { mutableStateOf(false) }
    var deliveryMode by remember { mutableStateOf<String?>(null) }
    var deliveryModeChanged by remember { mutableStateOf(false) }
    var loyalty by remember { mutableStateOf<LoyaltyBalance?>(null) }
    var redeemLoyaltyPoints by remember { mutableStateOf(false) }
    var quoteRefresh by remember { mutableIntStateOf(0) }
    fun canUsePoints() = loyalty?.let { it.enabled && it.availablePoints > 0 } == true
    val canRedeem = canUsePoints()
    val usePoints = canRedeem && redeemLoyaltyPoints

    LaunchedEffect(checkoutOpen, busy, relayPickup, friendDelivery, quoteRefresh) {
        if (!checkoutOpen || busy || relayPickup || friendDelivery) return@LaunchedEffect
        addressesFailed = false
        val revisionAtLoad = addressRevision
        try {
            val loadedAddresses = loadAddresses().filter { it.id.isNotBlank() }
            if (revisionAtLoad != addressRevision) return@LaunchedEffect
            addresses = loadedAddresses
            addressId = addressId?.takeIf { id -> loadedAddresses.any { it.id == id } }
                ?: loadedAddresses.firstOrNull()?.id
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (revisionAtLoad != addressRevision) return@LaunchedEffect
            addresses = null
            addressesFailed = true
        }
    }

    LaunchedEffect(checkoutOpen, relayPickup, updating, cart.items, quoteRefresh) {
        if (!checkoutOpen || !relayPickup || updating || cartBlocksRelay) return@LaunchedEffect
        relayPoints = null
        relaysFailed = false
        try {
            relayPoints = loadRelayPoints()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            relayPoints = null
            relaysFailed = true
        }
    }
    LaunchedEffect(checkoutOpen, busy, quoteRefresh) {
        if (!checkoutOpen || busy) return@LaunchedEffect
        loyalty = try {
            loadLoyalty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    val quoteAddressId = addressId.takeUnless { relayPickup || friendDelivery }
    val selectedAddress = addresses?.firstOrNull { it.id == quoteAddressId }
    val selectedAddressAvailable = when {
        friendDelivery -> deliveryRequestId != null
        relayPickup -> true
        else -> !addressesFailed && selectedAddress != null
    }
    val addressPinProblem = selectedAddress?.let { address ->
        val coordinates = if (address.latitude != null && address.longitude != null) {
            DeliveryCoordinates(address.latitude, address.longitude).takeIf { it.valid() }
        } else null
        when {
            coordinates == null -> CheckoutDeliveryIssue.MissingPin
            !coordinates.isInTogo() -> CheckoutDeliveryIssue.OutsideTogo
            else -> null
        }
    }
    val selectedRelayAvailable = !relayPickup ||
        (!cartBlocksRelay && !relaysFailed && relayPoints.orEmpty().any { it.id == relayPointId })
    var quote by remember(cart.items, selectedAddress, addressRevision, relayPointId, relayPickup, friendDelivery, deliveryRequestId, deliveryMode, usePoints, quoteRefresh) {
        mutableStateOf<CartQuote?>(null)
    }
    var deliveryChoices by remember(cart.items, selectedAddress, addressRevision, relayPointId, relayPickup, friendDelivery, deliveryRequestId) {
        mutableStateOf<CartQuote?>(null)
    }
    var quoteFailure by remember(cart.items, selectedAddress, addressRevision, relayPointId, relayPickup, friendDelivery, deliveryRequestId, deliveryMode, usePoints, quoteRefresh) {
        mutableStateOf<QuoteFailure?>(null)
    }
    val quoteFailed = quoteFailure != null
    var quoteLoading by remember { mutableStateOf(false) }
    LaunchedEffect(
        checkoutOpen, cart.items, selectedAddress, addressRevision, relayPointId, relayPickup, deliveryMode,
        selectedAddressAvailable, selectedRelayAvailable, updating, quoteRefresh, usePoints, deliveryRequestId,
    ) {
        if (!checkoutOpen || updating || !selectedAddressAvailable || addressPinProblem != null ||
            (relayPickup && (cartBlocksRelay || relayPointId == null))
        ) return@LaunchedEffect
        if (!selectedRelayAvailable) {
            quoteFailure = QuoteFailure.Unavailable
            return@LaunchedEffect
        }
        quote = null
        quoteLoading = true
        quoteFailure = null
        try {
            val refreshed = loadQuote(quoteAddressId, relayPointId, deliveryMode, usePoints, deliveryRequestId)
            if (refreshed.testOrderAvailable) redeemLoyaltyPoints = false
            quote = refreshed
            deliveryChoices = refreshed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: DeliveryAddressOutsideZone) {
            deliveryChoices = null
            quoteFailure = QuoteFailure.OutsideZone
            requestedStep = CheckoutStep.Delivery
        } catch (_: DeliveryOptionUnavailable) {
            if (deliveryMode != null) {
                deliveryModeChanged = true
                deliveryChoices = null
                deliveryMode = null
                checkoutError = null
                requestedStep = CheckoutStep.Delivery
            } else {
                quoteFailure = QuoteFailure.Unavailable
            }
        } catch (problem: CartItemsBlocked) {
            deliveryChoices = null
            val items = problem.items.ifEmpty {
                cart.items.filter { it.id in problem.cartItemIds || it.product.id == problem.productId }
                    .map { CartItemBlock(it.id, it.product.name, problem.code) }
            }
            quoteFailure = QuoteFailure.BlockedItems(items, problem.code)
            requestedStep = CheckoutStep.Delivery
        } catch (problem: DeliveryModeRequired) {
            deliveryChoices = null
            deliveryModeChanged = false
            quoteFailure = QuoteFailure.IncompatibleModes(problem.unavailableModes)
            requestedStep = CheckoutStep.Delivery
        } catch (_: Exception) {
            deliveryChoices = null
            quoteFailure = QuoteFailure.Unavailable
        } finally {
            quoteLoading = false
        }
    }
    val currentQuote = quote?.takeIf {
        !updating && !quoteLoading && !quoteFailed && selectedAddressAvailable && selectedRelayAvailable &&
            addressPinProblem == null &&
            it.addressId == quoteAddressId && it.relayPointId == relayPointId && it.deliveryRequestId == deliveryRequestId &&
            relayPickup == (it.fulfillmentMode == "RELAY") && it.redeemLoyaltyPoints == usePoints &&
            (deliveryMode == null || it.deliveryOption?.id == deliveryMode)
    }
    val cartQuoteBlock = quoteFailure as? QuoteFailure.BlockedItems
    val isRelayQuoteBlock = relayPickup && cartQuoteBlock?.code == "relay_items_not_supported"
    val relayRestrictions = if (isRelayQuoteBlock) {
        relayRestrictionsByLine(cart.items, cartQuoteBlock.items)
    } else cartRelayRestrictions
    val relayBlocked = cartBlocksRelay || relayRestrictions.isNotEmpty()

    val destinationMessage = if (friendDelivery) {
        Res.string.friend_delivery_checkout_waiting.takeUnless { selectedAddressAvailable }
    } else if (relayPickup) {
        when {
            relayBlocked -> Res.string.cart_relay_home_only_title
            relaysFailed -> Res.string.cart_load_failed
            relayPoints == null -> Res.string.cart_loading
            relayPoints.orEmpty().isEmpty() -> Res.string.cart_relay_unavailable
            relayPointId == null -> Res.string.cart_choose_relay
            else -> null
        }
    } else {
        when {
            addressesFailed -> Res.string.cart_load_failed
            addresses == null -> Res.string.cart_loading
            addresses.orEmpty().isEmpty() -> Res.string.cart_no_addresses
            !selectedAddressAvailable -> Res.string.cart_choose_address
            else -> null
        }
    }
    val deliveryIssue = when {
        addressPinProblem != null -> addressPinProblem
        !friendDelivery && !relayPickup && addressesFailed -> CheckoutDeliveryIssue.AddressesUnavailable
        relayPickup && !relayBlocked && relaysFailed -> CheckoutDeliveryIssue.RelaysUnavailable
        relayPickup && !relayBlocked && relayPoints?.isEmpty() == true -> CheckoutDeliveryIssue.NoRelays
        quoteFailure == QuoteFailure.OutsideZone && friendDelivery -> CheckoutDeliveryIssue.RecipientOutsideCoverage
        quoteFailure == QuoteFailure.OutsideZone && !relayPickup -> CheckoutDeliveryIssue.OutsideCoverage
        quoteFailure == QuoteFailure.Unavailable || quoteFailure == QuoteFailure.OutsideZone -> CheckoutDeliveryIssue.QuoteUnavailable
        else -> null
    }
    val blockedArticles = if (isRelayQuoteBlock && relayRestrictions.isNotEmpty()) emptyList()
        else cartQuoteBlock?.items.orEmpty()
    val incompatibleModes = (quoteFailure as? QuoteFailure.IncompatibleModes)?.modes
    val quoteFailureMessage = when {
        (quoteFailure as? QuoteFailure.BlockedItems)?.code == "merchant_not_accepting_orders" -> Res.string.cart_merchant_not_accepting_orders
        quoteFailure is QuoteFailure.BlockedItems -> Res.string.cart_review_unavailable
        incompatibleModes != null -> Res.string.checkout_delivery_no_compatible_mode
        else -> null
    }
    val deliveryMessage = deliveryIssue?.body ?: destinationMessage ?: when {
        quoteFailed -> quoteFailureMessage
        currentQuote == null -> Res.string.cart_updating_totals
        currentQuote.availableDeliveryModes.isNotEmpty() && currentQuote.deliveryOption == null ->
            Res.string.checkout_delivery_choose_mode
        else -> null
    }

    var providers by remember { mutableStateOf<List<CheckoutProvider>?>(null) }
    var providersFailed by remember { mutableStateOf(false) }
    var providerRefresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(checkoutOpen, providerRefresh) {
        if (!checkoutOpen) return@LaunchedEffect
        providers = null
        providersFailed = false
        try {
            providers = loadPaymentProviders()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            providersFailed = true
        }
    }
    val testOrder = currentQuote?.testOrderAvailable == true
    val payment = selectCheckoutPayment(testOrder, providers, NetworkConfig.Environment)

    fun resetDeliveryMode() {
        deliveryMode = null
        deliveryChoices = null
        deliveryModeChanged = false
        checkoutError = null
    }

    fun selectFulfillment(pickup: Boolean, forFriend: Boolean = false) {
        splitError = null
        friendDelivery = forFriend
        relayPickup = pickup
        relayPointId = null
        resetDeliveryMode()
    }

    fun updateSplit(lineIds: List<String>, savedForLater: Boolean, pickupAfter: Boolean) {
        if (lineIds.isEmpty() || splitting || !editingEnabled) return
        splitting = true
        splitError = null
        scope.launch {
            try {
                onSetAsideBatch(lineIds, savedForLater)
                splitLineIds = if (savedForLater) lineIds.toSet() else emptySet()
                selectFulfillment(pickupAfter)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: CartBatchSaveUnavailable) {
                splitError = Res.string.cart_relay_split_individual
            } catch (_: Exception) {
                splitError = Res.string.cart_relay_split_failed
            } finally {
                splitting = false
            }
        }
    }

    fun goBack() {
        if (submitting) return
        requestedStep = if (step == CheckoutStep.Payment) CheckoutStep.Delivery else CheckoutStep.Cart
        checkoutError = null
    }

    fun retryQuote() {
        quote = null
        quoteRefresh++
        if (friendDelivery) friend.refresh()
        onRefresh()
    }

    fun placeOrder() {
        if (submitting || requestedStep != CheckoutStep.Payment) return
        val reviewedQuote = currentQuote ?: return
        if (!editingEnabled || !payment.available || deliveryMessage != null ||
            reviewedQuote.welcomeCreditPending || reviewedQuote.addressId != quoteAddressId ||
            reviewedQuote.deliveryRequestId != deliveryRequestId ||
            reviewedQuote.relayPointId != relayPointId ||
            reviewedQuote.redeemLoyaltyPoints != (canUsePoints() && redeemLoyaltyPoints) ||
            relayPickup != (reviewedQuote.fulfillmentMode == "RELAY")
        ) return
        submitting = true
        checkoutError = null
        scope.launch {
            try {
                submitCheckout(reviewedQuote, payment.method.providerId)
                onOpenOrders()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: SequoApiException) {
                when (error.statusCode) {
                    409 -> {
                        checkoutError = CheckoutError.PriceChanged
                        deliveryMode = reviewedQuote.deliveryOption?.id
                        retryQuote()
                    }
                    422 -> checkoutError = CheckoutError.Rejected
                    else -> checkoutError = CheckoutError.SubmitFailed
                }
            } catch (_: Exception) {
                checkoutError = CheckoutError.SubmitFailed
            } finally {
                submitting = false
            }
        }
    }

    LaunchedEffect(checkoutBackRequest) {
        if (checkoutBackRequest != 0 && checkoutOpen) goBack()
    }
    PlatformBackHandler(enabled = checkoutOpen && allowSystemBack, onBack = ::goBack)
    val deliveryIssueContent: @Composable () -> Unit = {
        deliveryIssue?.let { issue ->
            val canTryRelay = !relayPickup && !relayBlocked
            val alternativeLabel = if (canTryRelay) Res.string.checkout_quote_try_relay else Res.string.checkout_quote_try_home
            val switchDestination = {
                requestedStep = CheckoutStep.Delivery
                selectFulfillment(pickup = canTryRelay)
            }
            val primaryLabel = when (issue.recovery) {
                DeliveryRecovery.EditPin -> Res.string.checkout_quote_update_pin
                DeliveryRecovery.ReloadAddresses, DeliveryRecovery.ReloadRelays -> Res.string.checkout_quote_try_again
                DeliveryRecovery.RefreshQuote -> Res.string.checkout_quote_refresh
                DeliveryRecovery.SwitchDestination -> alternativeLabel
            }
            CheckoutDeliveryIssueCard(
                issue = issue,
                primaryLabel = primaryLabel,
                onPrimary = {
                    requestedStep = CheckoutStep.Delivery
                    when (issue.recovery) {
                        DeliveryRecovery.EditPin -> editAddressRequested = true
                        DeliveryRecovery.SwitchDestination -> switchDestination()
                        else -> retryQuote()
                    }
                },
                secondaryLabel = alternativeLabel.takeIf {
                    issue.recovery != DeliveryRecovery.SwitchDestination && (relayPickup || canTryRelay)
                },
                onSecondary = switchDestination,
                enabled = editingEnabled,
            )
        }
    }
    val labels = checkoutStepLabels()
    val description = step.progressDescription(labels)
    val detailsById = remember(catalog) {
        catalog?.products.orEmpty().mapNotNull { record ->
            record.shop?.let { record.product.id to SequoProductListing(it, record.product) }
        }.toMap()
    }
    val lineContent: @Composable (CartLine, Boolean) -> Unit = { line, saved ->
        val listing = detailsById[line.product.id]
        CartLineCard(
            line = line,
            listing = listing,
            enabled = editingEnabled,
            pending = line.id in pendingLineIds,
            updateFailed = line.id in failedLineIds,
            savedForLater = saved,
            onQuantity = { delta -> onQuantity(line.id, delta) },
            onRemove = { onRemove(line.id) },
            onChooseOptions = { onChooseOptions(line, listing) },
            onSetAside = { onSetAside(line.id, !saved) },
        )
    }

    val stepScroll = key(step) { rememberLazyListState() }
    val progressGapPx = with(LocalDensity.current) { CheckoutProgressGap.roundToPx() }
    val compactProgress by remember(stepScroll, progressGapPx) {
        derivedStateOf {
            val layout = stepScroll.layoutInfo
            val progress = layout.visibleItemsInfo.firstOrNull { it.index == 0 }
            if (progress == null) stepScroll.firstVisibleItemIndex > 0
            else progress.offset + progress.size - progressGapPx <= layout.viewportStartOffset
        }
    }
    LaunchedEffect(step, compactProgress) { onProgressChanged(step, compactProgress) }

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.cartScreenBackground)) {
        PullToRefreshBox(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            isRefreshing = step == CheckoutStep.Cart && busy && pendingLineIds.isEmpty(),
            onRefresh = onRefresh,
            enabled = step == CheckoutStep.Cart && editingEnabled,
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = stepScroll,
                contentPadding = PaddingValues(
                    start = SequoDesign.ScreenGutter, end = SequoDesign.ScreenGutter, top = 8.dp, bottom = 14.dp,
                ),
            ) {
                item(key = "checkout-progress") {
                    CheckoutProgress(
                        currentStep = step,
                        labels = labels,
                        stepDescription = description,
                        modifier = Modifier.padding(bottom = CheckoutProgressGap),
                    )
                }
                when (step) {
                    CheckoutStep.Cart -> {
                        item {
                            val refresh = appText(Res.string.cart_refresh)
                            Column(
                                Modifier.fillMaxWidth().padding(bottom = 12.dp).semantics {
                                    if (editingEnabled) customActions = listOf(CustomAccessibilityAction(refresh) { onRefresh(); true })
                                },
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                CheckoutHeading(appText(Res.string.cart_your_items), compact = true)
                                Text(cartCountLabel(cart.totalItems), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (failed || !cartAvailable || hasUnavailableItems) item {
                            val message = when {
                                failed -> Res.string.cart_load_failed
                                cart.items.isEmpty() -> Res.string.cart_saved_only
                                !cartAvailable -> Res.string.cart_review_unavailable
                                else -> null
                            }
                            Column(Modifier.padding(bottom = 8.dp)) {
                                message?.let {
                                    CheckoutMessage(appText(it), error = failed || cart.items.isNotEmpty())
                                }
                                if (failed || hasUnavailableItems) TextButton(onClick = onRefresh, enabled = editingEnabled) {
                                    Text(appText(Res.string.cart_refresh))
                                }
                            }
                        }
                        cartLineItems(cart.items, savedForLater = false, content = lineContent)
                        if (cart.items.isNotEmpty()) item {
                            Box(Modifier.padding(top = 10.dp)) {
                                CartPromoCodeCard(
                                    code = promoCode,
                                    result = promoResult,
                                    enabled = editingEnabled,
                                    applying = applyingPromo,
                                    onCodeChange = { promoCode = it.take(64); promoResult = null },
                                    onApply = ::applyPromoCode,
                                )
                            }
                        }
                        if (cart.savedItems.isNotEmpty()) {
                            item {
                                Box(Modifier.padding(top = 20.dp, bottom = 8.dp)) {
                                    CheckoutHeading(
                                        appText(Res.string.cart_saved_section),
                                        count = cartCountLabel(cart.savedItems.sumOf { it.quantity }),
                                        compact = true,
                                    )
                                }
                            }
                            cartLineItems(cart.savedItems, savedForLater = true, content = lineContent)
                        }
                    }
                    CheckoutStep.Delivery -> item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (itemsFromSplit.isNotEmpty()) {
                                SplitDeliveryNotice(
                                    enabled = editingEnabled,
                                    onUndo = { updateSplit(itemsFromSplit.map { it.id }, savedForLater = false, pickupAfter = true) },
                                )
                            }
                            splitError?.let { CheckoutMessage(appText(it), error = true) }
                            CheckoutDeliveryContent(
                                addresses = addresses,
                                addressesFailed = addressesFailed,
                                addressId = addressId,
                                editAddressRequested = editAddressRequested,
                                onAddressEditRequestHandled = { editAddressRequested = false },
                                destinationIssue = deliveryIssueContent,
                                activeLines = cart.items,
                                relayRestrictions = relayRestrictions,
                                relayPickup = relayPickup,
                                friendDelivery = friendDelivery,
                                friendDestination = {
                                    FriendDeliveryDestination(
                                        request = friend.request,
                                        loaded = friend.loaded,
                                        error = friend.error,
                                        enabled = editingEnabled && !friend.working,
                                        onCreate = friend::create,
                                        onCancel = friend::cancel,
                                        onRefresh = friend::refresh,
                                    )
                                },
                                relayPoints = relayPoints,
                                relaysFailed = relaysFailed,
                                relayPointId = relayPointId,
                                deliveryChoices = deliveryChoices,
                                incompatibleModes = incompatibleModes,
                                blockedArticles = blockedArticles,
                                selectedModeId = deliveryMode ?: deliveryChoices?.deliveryOption?.id,
                                deliveryModeChanged = deliveryModeChanged,
                                enabled = editingEnabled,
                                splitPending = splitting,
                                onSaveForLater = { lineIds ->
                                    updateSplit(lineIds, savedForLater = true, pickupAfter = relayPickup)
                                },
                                onSplitForHomeDelivery = {
                                    val pickupLineIds = cart.items.filter { it.available && it.id !in relayRestrictions }.map { it.id }
                                    updateSplit(pickupLineIds, savedForLater = true, pickupAfter = false)
                                },
                                onFulfillmentChanged = { pickup ->
                                    if (relayPickup != pickup || friendDelivery) selectFulfillment(pickup)
                                },
                                onFriendSelected = {
                                    if (!friendDelivery) selectFulfillment(pickup = false, forFriend = true)
                                },
                                onAddressSelected = { id ->
                                    if (addressId != id) {
                                        addressId = id
                                        resetDeliveryMode()
                                    }
                                },
                                onRelaySelected = { id ->
                                    if (relayPointId != id) {
                                        relayPointId = id
                                        resetDeliveryMode()
                                    }
                                },
                                onModeSelected = { id ->
                                    deliveryMode = id
                                    deliveryModeChanged = false
                                    checkoutError = null
                                },
                                onReviewCart = ::goBack,
                                saveAddress = saveAddress,
                                onAddressSaved = { saved ->
                                    addresses = addresses.orEmpty().filterNot { it.id == saved.id } + saved
                                    addressesFailed = false
                                    addressId = saved.id
                                    addressRevision++
                                    resetDeliveryMode()
                                },
                            )
                            if (canRedeem && quote?.testOrderAvailable != true) {
                                SequoPanel {
                                    Row(
                                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                            .toggleable(
                                                value = redeemLoyaltyPoints,
                                                enabled = editingEnabled,
                                                role = Role.Checkbox,
                                                onValueChange = { redeemLoyaltyPoints = it; checkoutError = null },
                                            ).padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Checkbox(checked = redeemLoyaltyPoints, onCheckedChange = null, enabled = editingEnabled)
                                        Text(appText(Res.string.benefits_use_points))
                                    }
                                }
                            }
                            if (deliveryIssue == null && deliveryMessage != null &&
                                (deliveryMessage == Res.string.cart_updating_totals ||
                                    deliveryMessage == Res.string.checkout_delivery_choose_mode ||
                                    (deliveryMessage == quoteFailureMessage && blockedArticles.isEmpty() && incompatibleModes == null))
                            ) {
                                CheckoutMessage(appText(deliveryMessage), error = quoteFailed)
                            }
                        }
                    }
                    CheckoutStep.Payment -> item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            checkoutError?.let { error ->
                                CheckoutMessage(appText(error.message), error = true)
                                if (error != CheckoutError.PriceChanged) {
                                    TextButton(onClick = onOpenOrders, enabled = !submitting) {
                                        Text(appText(Res.string.checkout_view_orders))
                                    }
                                }
                            }
                            if (currentQuote == null) {
                                if (deliveryIssue != null) {
                                    deliveryIssueContent()
                                } else if (deliveryMessage != null) {
                                    CheckoutMessage(appText(deliveryMessage), error = quoteFailed)
                                }
                            } else {
                                CheckoutHeading(appText(Res.string.cart_order_summary))
                                val destination = when {
                                    friendDelivery -> appText(Res.string.friend_delivery_payment_destination)
                                    relayPickup -> relayPoints.orEmpty().firstOrNull { it.id == relayPointId }?.name
                                    else -> addresses.orEmpty().firstOrNull { it.id == addressId }?.label
                                }
                                CheckoutOrderSummary(currentQuote, cart, usePoints, destination)
                                if (currentQuote.welcomeCreditPending) {
                                    TextButton(onClick = onOpenOrders, enabled = editingEnabled) {
                                        Text(appText(Res.string.checkout_view_orders))
                                    }
                                }
                                if (NetworkConfig.Environment == "DEMO") {
                                    CheckoutMessage(appText(Res.string.cart_demo_payment))
                                }
                                CheckoutHeading(appText(Res.string.basket_payment_section_title))
                                CheckoutPaymentCard(
                                    testOrder = testOrder,
                                    payment = payment,
                                    providersLoading = providers == null && !providersFailed,
                                    providersFailed = providersFailed,
                                )
                                if (payment.sandboxNeedsTestBasket) {
                                    TextButton(onClick = { requestedStep = CheckoutStep.Cart }, enabled = editingEnabled) {
                                        Text(appText(Res.string.checkout_delivery_review_cart))
                                    }
                                } else if (providersFailed || (providers != null && !payment.available)) {
                                    TextButton(onClick = { providerRefresh++ }, enabled = editingEnabled) {
                                        Text(appText(Res.string.checkout_payment_check_availability))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        val actionLabel = when (step) {
            CheckoutStep.Cart -> appText(Res.string.cart_continue_delivery) + " • " + formatCfa(cart.subtotalCfa)
            CheckoutStep.Delivery -> appText(when {
                deliveryIssue?.recovery == DeliveryRecovery.EditPin -> Res.string.checkout_quote_fix_address_to_continue
                deliveryIssue == CheckoutDeliveryIssue.RecipientOutsideCoverage -> Res.string.checkout_quote_new_destination_required
                deliveryIssue == CheckoutDeliveryIssue.NoRelays -> Res.string.checkout_quote_new_destination_required
                relayPickup && (relayBlocked || blockedArticles.isNotEmpty()) -> Res.string.checkout_relay_review_items
                friendDelivery && deliveryRequestId == null -> Res.string.checkout_quote_waiting_for_recipient
                else -> Res.string.cart_continue_payment
            })
            CheckoutStep.Payment -> appText(when {
                submitting -> Res.string.checkout_submitting
                payment.method == CheckoutPaymentMethod.LocalSimulation -> Res.string.cart_test_proceed
                else -> Res.string.cart_continue_wallet
            })
        }
        if (cart.items.isNotEmpty() || checkoutOpen) CheckoutActionDock(
            amount = if (step == CheckoutStep.Cart) cart.subtotalCfa else currentQuote?.totalCfa,
            step = step,
            actionLabel = actionLabel,
            sandboxPayment = step == CheckoutStep.Payment && testOrder &&
                payment.available && payment.method == CheckoutPaymentMethod.KkiaPay,
            enabled = editingEnabled && when (step) {
                CheckoutStep.Cart -> cartAvailable
                CheckoutStep.Delivery -> deliveryMessage == null
                CheckoutStep.Payment -> currentQuote != null && payment.available && !currentQuote.welcomeCreditPending && deliveryMessage == null
            },
            submitting = submitting,
            onBack = if (checkoutOpen) ::goBack else null,
            onNext = {
                if (editingEnabled) when (step) {
                    CheckoutStep.Cart -> if (cartAvailable) requestedStep = CheckoutStep.Delivery
                    CheckoutStep.Delivery -> if (deliveryMessage == null) {
                        deliveryModeChanged = false
                        requestedStep = CheckoutStep.Payment
                    }
                    CheckoutStep.Payment -> placeOrder()
                }
            },
        )
    }
}

private fun LazyListScope.cartLineItems(
    lines: List<CartLine>,
    savedForLater: Boolean,
    content: @Composable (CartLine, Boolean) -> Unit,
) {
    items(lines, key = { it.id }, contentType = { "cart-line" }) { line ->
        val colors = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier.animateItem().fillMaxWidth().padding(bottom = 10.dp),
            shape = RoundedCornerShape(16.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.62f)),
            shadowElevation = if (savedForLater) 0.dp else 2.dp,
        ) {
            content(line, savedForLater)
        }
    }
}

@Composable
private fun cartCountLabel(count: Int): String =
    appText(if (count == 1) Res.string.cart_item_count_one else Res.string.cart_item_count)
        .replace("%1\$d", count.toString())

@Composable
private fun CheckoutHeading(text: String, count: String? = null, compact: Boolean = false) {
    val countColor = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text = buildAnnotatedString {
            append(text)
            if (count != null) withStyle(SpanStyle(color = countColor, fontWeight = FontWeight.Normal)) {
                append(" ($count)")
            }
        },
        modifier = Modifier.semantics { heading() },
        style = if (compact) MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp)
            else MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun CheckoutMessage(text: String, error: Boolean = false) {
    Text(
        text = text,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SplitDeliveryNotice(enabled: Boolean, onUndo: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.primaryContainer.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.BookmarkBorder, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.primary)
                CheckoutMessage(appText(Res.string.cart_relay_split_saved))
            }
            TextButton(onClick = onUndo, enabled = enabled) { Text(appText(Res.string.cart_relay_split_undo)) }
        }
    }
}

@Composable
private fun CheckoutActionDock(
    amount: Int?,
    step: CheckoutStep,
    actionLabel: String,
    sandboxPayment: Boolean,
    enabled: Boolean,
    submitting: Boolean,
    onBack: (() -> Unit)?,
    onNext: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val cartSummary = step == CheckoutStep.Cart
    Surface(
        color = colors.surface,
        shape = if (cartSummary) RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp) else RectangleShape,
        shadowElevation = if (cartSummary) 3.dp else 0.dp,
    ) {
        Column {
            if (!cartSummary) HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
            Column(
                Modifier.fillMaxWidth().padding(horizontal = SequoDesign.ScreenGutter, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (amount != null) {
                    if (cartSummary) CheckoutCartSummary(amount)
                    else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                appText(Res.string.basket_payment_total),
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (sandboxPayment) {
                                Text(
                                    appText(Res.string.checkout_payment_sandbox_badge),
                                    color = colors.primary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Text(formatCfa(amount), style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold, color = colors.onSurface)
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onBack != null) {
                        OutlinedIconButton(
                            onClick = onBack,
                            enabled = !submitting,
                            modifier = Modifier.size(48.dp),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, appText(Res.string.cd_back))
                        }
                    }
                    Button(
                        onClick = onNext,
                        enabled = enabled,
                        shape = if (cartSummary) RoundedCornerShape(11.dp) else CircleShape,
                        colors = if (cartSummary) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
                            disabledContainerColor = colors.primary.copy(alpha = 0.13f),
                            disabledContentColor = colors.onSurfaceVariant,
                        ),
                        modifier = Modifier.weight(1f).heightIn(min = if (cartSummary) 48.dp else 52.dp),
                    ) {
                        Text(
                            actionLabel,
                            modifier = Modifier.weight(1f, fill = !cartSummary),
                            textAlign = if (cartSummary) TextAlign.Center else TextAlign.Start,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.width(8.dp))
                        if (submitting) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckoutCartSummary(subtotal: Int) {
    val colors = MaterialTheme.colorScheme
    val amount = formatCfa(subtotal)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        CheckoutSummaryRow(appText(Res.string.cart_items_subtotal), amount, monetary = true)
        CheckoutSummaryRow(appText(Res.string.cart_summary_delivery), appText(Res.string.cart_delivery_fee_next))
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
        CheckoutSummaryRow(appText(Res.string.cart_summary_total), amount, monetary = true, strong = true)
    }
}

@Composable
private fun CheckoutSummaryRow(label: String, value: String, monetary: Boolean = false, strong: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall
    val weight = if (strong) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = style, fontWeight = weight,
            color = if (strong) colors.onSurface else colors.onSurfaceVariant)
        Text(value, Modifier.weight(1f), color = if (monetary) colors.primary else colors.onSurfaceVariant,
            style = style, fontWeight = if (monetary && !strong) FontWeight.SemiBold else weight, textAlign = TextAlign.End)
    }
}

@Composable
private fun CheckoutPaymentCard(
    testOrder: Boolean,
    payment: CheckoutPaymentSelection,
    providersLoading: Boolean,
    providersFailed: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val manualTest = payment.method == CheckoutPaymentMethod.LocalSimulation
    val detail = when {
        manualTest -> Res.string.payment_test_manual_detail
        providersFailed -> Res.string.checkout_provider_status_failed
        providersLoading -> Res.string.cart_loading
        payment.sandboxNeedsTestBasket -> Res.string.checkout_payment_sandbox_needs_test_basket
        payment.available && testOrder -> Res.string.checkout_payment_sandbox_flow
        payment.available -> Res.string.checkout_payment_live_flow
        testOrder -> Res.string.checkout_payment_sandbox_unavailable
        else -> Res.string.payment_unavailable
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = SequoDesign.CardShape,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(shape = CircleShape, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    appText(if (manualTest) Res.string.payment_test_manual else Res.string.checkout_payment_kkiapay_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    appText(detail),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CheckoutOrderSummary(quote: CartQuote, cart: CartSnapshot, usePoints: Boolean, destination: String?) {
    val colors = MaterialTheme.colorScheme
    SequoPanel {
        Column(Modifier.padding(SequoDesign.CardPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!destination.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(appText(Res.string.cart_relay_title), style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant)
                    Text(destination, style = MaterialTheme.typography.titleSmall)
                }
            }
            quote.deliveryOption?.let { mode ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = SequoDesign.ControlShape,
                    color = colors.surfaceContainerHigh,
                ) {
                    Row(
                        Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(deliveryModeIcon(mode.id), contentDescription = null, tint = colors.primary)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(appText(deliveryModeName(mode.id)), style = MaterialTheme.typography.titleSmall)
                            Text(checkoutDeliveryEstimate(mode), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
            if (!destination.isNullOrBlank() || quote.deliveryOption != null) {
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.4f))
            }
            for (line in cart.items) {
                val note = line.preparationNote?.takeIf(String::isNotBlank) ?: continue
                val options = selectedProductOptionLabels(line.product.customizations, line.selections)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("${line.quantity} × ${line.product.name}", style = MaterialTheme.typography.titleSmall)
                    if (options.isNotEmpty()) Text(options.joinToString(), style = MaterialTheme.typography.bodySmall)
                    Text(appText(Res.string.food_preparation_note_summary).replace("{note}", note),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            CartAmount(appText(Res.string.basket_payment_items), quote.productTotalCfa)
            if (quote.optionTotalCfa != 0) CartAmount(appText(Res.string.cart_options), quote.optionTotalCfa)
            CartAmount(appText(Res.string.cart_service_fee), quote.serviceFeeCfa)
            val hasDeliveryBenefits = quote.subscriptionDiscountCfa > 0 || quote.loyaltyDiscountCfa > 0 ||
                quote.referralCreditAppliedCfa > 0 || quote.loyaltyPointsApplied > 0
            if (hasDeliveryBenefits) {
                CartAmount(appText(Res.string.benefits_delivery_base), quote.deliveryBaseFeeCfa ?: quote.deliveryFeeCfa)
                if (quote.subscriptionDiscountCfa > 0) CartAmount(appText(Res.string.benefits_subscription_discount), -quote.subscriptionDiscountCfa)
                if (quote.loyaltyDiscountCfa > 0) CartAmount(appText(Res.string.benefits_loyalty_discount), -quote.loyaltyDiscountCfa)
                if (quote.referralCreditAppliedCfa > 0) CartAmount(appText(Res.string.benefits_referral_credit), -quote.referralCreditAppliedCfa)
            }
            if (usePoints) Text(appText(
                if (quote.loyaltyPointsApplied > 0) Res.string.benefits_points_applied else Res.string.benefits_no_points_applied
            ), style = MaterialTheme.typography.bodySmall)
            CartAmount(appText(if (hasDeliveryBenefits) Res.string.benefits_delivery_final else Res.string.basket_delivery), quote.deliveryFeeCfa)
            quote.deliveryOption?.scheduledPricing?.let { charges ->
                if (charges.weightFeeCfa > 0 || charges.specialItems.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = SequoDesign.ControlShape,
                        color = colors.surfaceContainerLow,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                appText(Res.string.checkout_delivery_price_breakdown),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            if (charges.distanceFeeCfa > 0) CartAmount(appText(Res.string.benefits_distance_fee), charges.distanceFeeCfa)
                            if (charges.weightFeeCfa > 0) CartAmount(appText(Res.string.benefits_weight_fee), charges.weightFeeCfa)
                            if (charges.specialItems.isNotEmpty()) Text(appText(Res.string.benefits_special_delivery), style = MaterialTheme.typography.labelMedium)
                            for (charge in charges.specialItems) {
                                val name = cart.items.firstOrNull { line -> line.id == charge.cartItemId }?.product?.name
                                    ?: appText(Res.string.benefits_special_item_fee)
                                CartAmount("${charge.quantity} × $name", charge.quantity * charge.unitFeeCfa)
                            }
                        }
                    }
                }
            }
            if (quote.welcomeCreditAppliedCfa > 0) CartAmount(appText(Res.string.benefits_welcome_credit), -quote.welcomeCreditAppliedCfa)
            if (quote.welcomeCreditPending) Text(appText(Res.string.benefits_welcome_pending), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f))
            CartAmount(appText(Res.string.basket_payment_total), quote.totalCfa, strong = true)
        }
    }
}

internal fun relayRestrictionsByLine(
    lines: List<CartLine>,
    quoteBlocks: List<CartItemBlock> = emptyList(),
): Map<String, String> {
    val quoteReasons = quoteBlocks.associate { it.cartItemId to it.reason }
    return lines.filter { it.available }.mapNotNull { line ->
        (quoteReasons[line.id] ?: line.relayBlockReason)?.let { line.id to it }
    }.toMap()
}

private sealed interface QuoteFailure {
    data object Unavailable : QuoteFailure
    data object OutsideZone : QuoteFailure
    data class BlockedItems(val items: List<CartItemBlock>, val code: String) : QuoteFailure
    data class IncompatibleModes(val modes: List<DeliveryModeRestriction>) : QuoteFailure
}

private enum class CheckoutError(val message: StringResource) {
    PriceChanged(Res.string.checkout_price_changed),
    Rejected(Res.string.checkout_rejected),
    SubmitFailed(Res.string.checkout_submit_failed),
}

@Composable
private fun CartAmount(label: String, amount: Int, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatCfa(amount), style = if (strong) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
            color = if (strong) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (strong) FontWeight.Bold else FontWeight.Medium)
    }
}

internal fun deliveryModeName(id: String) = when (id) {
    "CLASSIC" -> Res.string.delivery_mode_classic
    "DEFERRED" -> Res.string.delivery_mode_deferred
    "EXPRESS" -> Res.string.delivery_mode_express
    else -> Res.string.basket_delivery
}
