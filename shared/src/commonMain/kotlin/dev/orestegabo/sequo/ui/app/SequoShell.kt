package dev.orestegabo.sequo.ui.app

import dev.orestegabo.sequo.core.platform.PlatformBackHandler

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.auth.CurrentUser
import dev.orestegabo.sequo.core.auth.SavedDeliveryAddress
import dev.orestegabo.sequo.core.notification.CustomerInboxClient
import dev.orestegabo.sequo.core.notification.CustomerInboxUnreadCount
import dev.orestegabo.sequo.core.notification.unreadSummary
import dev.orestegabo.sequo.core.catalog.CatalogApiClient
import dev.orestegabo.sequo.core.catalog.CatalogSnapshot
import dev.orestegabo.sequo.core.catalog.HomeShoppingCollection
import dev.orestegabo.sequo.core.catalog.HomeShoppingNeed
import dev.orestegabo.sequo.core.catalog.WeeklyMarketRanking
import dev.orestegabo.sequo.core.catalog.categoryListings
import dev.orestegabo.sequo.core.catalog.homeShoppingCollections
import dev.orestegabo.sequo.feature.auth.AdminLoginRequestsScreen
import dev.orestegabo.sequo.feature.auth.ForegroundAdminApprovalState
import dev.orestegabo.sequo.feature.auth.adminLoginApprovalMessageText
import dev.orestegabo.sequo.feature.legal.LegalInitialTab
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.AppThemePreference
import dev.orestegabo.sequo.feature.settings.appCatalogText
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.data.*
import dev.orestegabo.sequo.design.SequoDesign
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
import dev.orestegabo.sequo.ui.notifications.*
import dev.orestegabo.sequo.ui.orders.*
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import dev.orestegabo.sequo.core.bargaining.BargainingRepository
import dev.orestegabo.sequo.core.bargaining.BargainingThread
import dev.orestegabo.sequo.core.bargaining.NetworkBargainingRepository
import dev.orestegabo.sequo.core.catalog.CartApiClient
import dev.orestegabo.sequo.core.catalog.FriendDeliveryClient
import dev.orestegabo.sequo.core.catalog.CartLine
import dev.orestegabo.sequo.core.catalog.productPurchaseProblem
import dev.orestegabo.sequo.core.catalog.CustomerReferralClaim
import dev.orestegabo.sequo.core.catalog.LoyaltyBalance
import dev.orestegabo.sequo.core.catalog.CartSnapshot
import dev.orestegabo.sequo.core.catalog.CustomerBenefits
import org.jetbrains.compose.resources.painterResource
import sequo.shared.generated.resources.*

@Composable
internal fun SequoShell(
    currentUser: CurrentUser?,
    adminLoginApproval: ForegroundAdminApprovalState?,
    onScanAdminLoginQr: () -> Unit,
    cartAccessToken: suspend () -> String?,
    loadSavedAddresses: suspend () -> List<SavedDeliveryAddress>,
    isGuest: Boolean,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    themePreference: AppThemePreference,
    onThemePreferenceChange: (AppThemePreference) -> Unit,
    onOpenLegal: (LegalInitialTab) -> Unit,
    onHomeEntered: () -> Unit,
    openNotificationsRequest: Int,
    onSignInRequested: () -> Unit,
    onSwitchAccount: () -> Unit,
    onLogout: () -> Unit,
    onUpdateDisplayEmail: suspend (String) -> Unit,
    onRequestAccountDeletion: suspend () -> Unit,
    initialDestination: SequoSection = SequoSection.Home,
) {
    var currentDestination by remember { mutableStateOf(initialDestination) }
    var ordersInitialTab by remember(currentUser?.id) { mutableStateOf(OrderHistoryTab.All) }
    var notificationBackDestination by remember { mutableStateOf<SequoSection?>(null) }
    val cartClient = remember { CartApiClient() }
    DisposableEffect(cartClient) { onDispose(cartClient::close) }
    val bargainingRepository = remember(currentUser?.id, isGuest) {
        if (isGuest || currentUser == null) null else NetworkBargainingRepository(cartAccessToken)
    }
    DisposableEffect(bargainingRepository) { onDispose { bargainingRepository?.close() } }
    val cartOwner = currentUser?.id?.takeUnless { isGuest }
    val friendDeliveryClient = remember(cartOwner) { FriendDeliveryClient() }
    DisposableEffect(friendDeliveryClient) { onDispose(friendDeliveryClient::close) }
    val recipientDeliveryRequests = rememberRecipientDeliveryRequests(cartOwner, cartAccessToken)
    val latestCartOwner by rememberUpdatedState(cartOwner)
    var cart by remember(currentUser?.id, isGuest) { mutableStateOf<CartSnapshot?>(null) }
    var cartOperations by remember(currentUser?.id, isGuest) { mutableStateOf(0) }
    var cartSubmissions by remember(cartOwner) { mutableIntStateOf(0) }
    val cartBusy = cartOperations > 0
    val cartLineOperations = remember(currentUser?.id, isGuest) { mutableStateMapOf<String, Int>() }
    val cartLineErrors = remember(currentUser?.id, isGuest) { mutableStateMapOf<String, Boolean>() }
    val cartMutations = remember(currentUser?.id, isGuest) { Mutex() }
    var cartFailed by remember(currentUser?.id, isGuest) { mutableStateOf(false) }
    var searchVisible by remember { mutableStateOf(false) }
    var favoritesVisible by remember { mutableStateOf(false) }
    var shoppingPage by remember { mutableStateOf<ShoppingCollectionPage?>(null) }
    var selectedMarketTypeKey by remember { mutableStateOf("") }
    var browseMode by remember { mutableStateOf(CatalogBrowseMode.All) }
    var marketPage by remember { mutableStateOf<MarketPage>(MarketPage.Discovery) }
    var marketRanking by remember { mutableStateOf<WeeklyMarketRanking?>(null) }
    var selectedProductListing by remember { mutableStateOf<SequoProductListing?>(null) }
    var comparisonPack by remember { mutableStateOf<SequoProductLibraryItem?>(null) }
    var notificationThread by remember(cartOwner) { mutableStateOf<BargainingThread?>(null) }
    var cartLineToRechoose by remember(cartOwner) { mutableStateOf<CartLine?>(null) }
    var homeCatalogState by remember { mutableStateOf<CatalogUiState>(CatalogUiState.Loading) }
    var loadedCatalogState by remember { mutableStateOf<CatalogUiState?>(null) }
    var catalogReload by remember { mutableStateOf<Job?>(null) }
    val latestInboxToken by rememberUpdatedState(cartAccessToken)
    val inboxClient = remember(cartOwner) {
        cartOwner?.let { CustomerInboxClient(it, { latestInboxToken() }, { latestCartOwner }) }
    }
    DisposableEffect(inboxClient) { onDispose { inboxClient?.close() } }
    var notificationUnreadCount by remember(inboxClient) { mutableStateOf<CustomerInboxUnreadCount?>(null) }
    var inboxReadAttempted by remember(inboxClient) { mutableStateOf(false) }
    val inboxVisible = currentDestination == SequoSection.Notifications
    LaunchedEffect(inboxClient, inboxVisible) {
        if (inboxClient == null || inboxVisible || inboxReadAttempted) return@LaunchedEffect
        inboxReadAttempted = true
        notificationUnreadCount = try {
            inboxClient.inbox().unreadSummary()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    val catalogClient = remember { CatalogApiClient() }
    val categoryUsage = remember { mutableStateMapOf<String, Int>() }
    val pinnedCategoryKeys = remember { mutableStateListOf("food") }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val basketCount = cart?.totalItems ?: 0
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val tapFeedback = dev.orestegabo.sequo.feature.settings.LocalShoppingPreferences.current.value.tapFeedback
    val catalogLoadError = appText(Res.string.home_catalog_load_error)
    val productOpen = selectedProductListing != null || cartLineToRechoose != null
    val adminRequests = adminLoginApproval?.state?.collectAsState()?.value
    var adminLoginRequestsOpen by remember(adminLoginApproval) { mutableStateOf(false) }
    val adminApprovalSnackbar = remember(adminLoginApproval) { SnackbarHostState() }
    val adminFeedback = adminRequests?.feedback?.let { adminLoginApprovalMessageText(it) }
    LaunchedEffect(adminFeedback, adminLoginRequestsOpen) {
        if (!adminLoginRequestsOpen && !adminFeedback.isNullOrBlank()) {
            adminApprovalSnackbar.showSnackbar(adminFeedback)
            adminLoginApproval.clearFeedback()
        }
    }

    fun closeAdminLoginRequests() {
        if (adminRequests?.isSubmitting != true) {
            adminLoginApproval?.clearFeedback()
            adminLoginRequestsOpen = false
        }
    }

    fun closeProductDetails() {
        selectedProductListing = null
        comparisonPack = null
        notificationThread = null
        cartLineToRechoose = null
    }

    fun openProductDetails(listing: SequoProductListing) {
        comparisonPack = null
        notificationThread = null
        cartLineToRechoose = null
        selectedProductListing = listing
        searchVisible = false
    }

    suspend fun changeCart(lineId: String? = null, change: suspend (String) -> CartSnapshot): CartSnapshot {
        if (lineId == null) cartOperations++ else {
            cartLineOperations[lineId] = (cartLineOperations[lineId] ?: 0) + 1
            cartLineErrors.remove(lineId)
        }
        try {
            return cartMutations.withLock {
                if (cartOwner == null || latestCartOwner != cartOwner) throw CancellationException("Cart session changed.")
                cartFailed = false
                val token = checkNotNull(cartAccessToken())
                if (latestCartOwner != cartOwner) throw CancellationException("Cart session changed.")
                change(token).also {
                    if (latestCartOwner != cartOwner) throw CancellationException("Cart session changed.")
                    cart = it
                    cartFailed = false
                }
            }
        } finally {
            if (lineId == null) cartOperations-- else {
                val remaining = (cartLineOperations[lineId] ?: 1) - 1
                if (remaining == 0) cartLineOperations.remove(lineId) else cartLineOperations[lineId] = remaining
            }
        }
    }

    fun updateCart(
        lineId: String? = null,
        revealCartOnFailure: Boolean = true,
        onProductUnavailable: (suspend () -> Boolean)? = null,
        change: suspend (String) -> CartSnapshot,
    ) {
        scope.launch {
            try {
                changeCart(lineId, change)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val purchaseProblem = error.productPurchaseProblem()
                if (purchaseProblem != null && lineId != null) {
                    try {
                        changeCart(lineId, cartClient::cart)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        cartLineErrors[lineId] = true
                    }
                } else if (lineId != null) {
                    cartLineErrors[lineId] = true
                } else {
                    if (purchaseProblem != null && onProductUnavailable?.invoke() == true) return@launch
                    if (latestCartOwner != cartOwner) return@launch
                    cartFailed = true
                    if (revealCartOnFailure) {
                        closeProductDetails()
                        currentDestination = SequoSection.Basket
                    }
                }
            }
        }
    }

    suspend fun saveProduct(
        token: String,
        productId: String,
        selections: List<ProductOptionSelection>,
        bargainingThreadId: String? = null,
        preparationNote: String? = null,
        addedQuantity: Int = 1,
    ): CartSnapshot {
        val saved = cartClient.cart(token)
        val quantity = saved.findLine(productId, selections, bargainingThreadId, includeSaved = true, preparationNote = preparationNote)?.quantity ?: 0
        return cartClient.put(token, productId, quantity + addedQuantity, selections, bargainingThreadId, preparationNote).also {
            if (tapFeedback) runCatching { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
        }
    }

    suspend fun addConfiguredProduct(productId: String, selections: List<ProductOptionSelection>, preparationNote: String?, quantity: Int): Int? {
        if (isGuest) {
            onSignInRequested()
            return null
        }
        val saved = checkNotNull(changeCart { saveProduct(it, productId, selections, preparationNote = preparationNote, addedQuantity = quantity) })
        val line = checkNotNull(saved.findLine(productId, selections, preparationNote = preparationNote))
        return checkNotNull(line.lineTotalCfa) / line.quantity
    }

    suspend fun addNegotiatedProduct(productId: String, selections: List<ProductOptionSelection>, threadId: String, preparationNote: String?): Int? {
        if (isGuest) { onSignInRequested(); return null }
        val saved = checkNotNull(changeCart { saveProduct(it, productId, selections, threadId, preparationNote) })
        val line = checkNotNull(saved.findLine(productId, selections, threadId, preparationNote = preparationNote))
        return checkNotNull(line.lineTotalCfa) / line.quantity
    }

    LaunchedEffect(currentUser?.id, isGuest, currentDestination) {
        if (!isGuest && currentUser != null && (cart == null || currentDestination == SequoSection.Basket)) {
            updateCart(change = cartClient::cart)
        }
    }

    val activeShoppingNeed = shoppingPage?.takeIf { it.origin == currentDestination }?.need
    val needsCompleteCatalog = searchVisible || favoritesVisible || activeShoppingNeed != null ||
        currentDestination == SequoSection.Markets
    val homeSnapshot = (homeCatalogState as? CatalogUiState.Ready)?.snapshot
    val supportsCatalogPaging = homeSnapshot?.isPreview == true
    val completeCatalogState = if (supportsCatalogPaging) {
        loadedCatalogState ?: CatalogUiState.Loading
    } else homeCatalogState
    val catalogState = if (needsCompleteCatalog) completeCatalogState else homeCatalogState
    val catalogContext = (completeCatalogState as? CatalogUiState.Ready)?.snapshot ?: homeSnapshot
    val shouldLoadCompleteCatalog = needsCompleteCatalog || productOpen ||
        drawerState.targetValue == DrawerValue.Open ||
        (!isGuest && currentDestination in listOf(SequoSection.Basket, SequoSection.Notifications))

    fun reloadCatalog() {
        catalogReload?.cancel()
        catalogReload = scope.launch {
            homeCatalogState = CatalogUiState.Loading
            loadedCatalogState = null
            homeCatalogState = try {
                val snapshot = catalogClient.homePreview()
                if (selectedMarketTypeKey.isNotBlank() && snapshot.categories.none { it.key == selectedMarketTypeKey }) {
                    selectedMarketTypeKey = ""
                }
                CatalogUiState.Ready(snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                CatalogUiState.Failed(catalogLoadError)
            }
        }
    }

    fun openCatalogSearch() {
        searchVisible = true
    }

    LaunchedEffect(Unit) {
        reloadCatalog()
    }

    LaunchedEffect(homeCatalogState, shouldLoadCompleteCatalog) {
        if (!supportsCatalogPaging || !shouldLoadCompleteCatalog || loadedCatalogState != null) return@LaunchedEffect
        loadedCatalogState = try {
            CatalogUiState.Ready(catalogClient.home())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CatalogUiState.Failed(catalogLoadError)
        }
    }

    LaunchedEffect(currentDestination, completeCatalogState) {
        val snapshot = (completeCatalogState as? CatalogUiState.Ready)?.snapshot ?: return@LaunchedEffect
        if (currentDestination != SequoSection.Markets) return@LaunchedEffect
        val shopPage = marketPage as? MarketPage.Shop
        if (shopPage != null && snapshot.shops.none { it.marketKey == shopPage.shopKey }) {
            marketPage = shopPage.directory ?: MarketPage.Discovery
        }
        marketRanking = try {
            catalogClient.weeklyRanking()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    LaunchedEffect(currentDestination, productOpen) {
        if (currentDestination == SequoSection.Home && !productOpen) {
            onHomeEntered()
        }
    }

    LaunchedEffect(openNotificationsRequest) {
        if (openNotificationsRequest > 0) {
            favoritesVisible = false
            notificationBackDestination = SequoSection.Home
            currentDestination = SequoSection.Notifications
            searchVisible = false
            closeProductDetails()
        }
    }

    val ordersUseLocalHeader = currentDestination == SequoSection.Orders && !isGuest && currentUser != null &&
        !searchVisible && !favoritesVisible && !productOpen && activeShoppingNeed == null
    val cartPageVisible = currentDestination == SequoSection.Basket &&
        !searchVisible && !favoritesVisible && activeShoppingNeed == null && !productOpen
    var cartStep by remember(cartOwner, cartPageVisible) { mutableStateOf(CheckoutStep.Cart) }
    var compactCartProgress by remember(cartOwner, cartPageVisible) { mutableStateOf(false) }
    var checkoutBackRequest by remember(cartOwner, cartPageVisible) { mutableIntStateOf(0) }
    val activeCheckoutStep = cartStep.takeIf { cartPageVisible && it != CheckoutStep.Cart }
    fun canClearCartNow() = cartPageVisible && cartOwner != null && latestCartOwner == cartOwner &&
        cartStep == CheckoutStep.Cart && cart?.items?.isNotEmpty() == true && !cartFailed &&
        cartOperations == 0 && cartLineOperations.isEmpty() && cartSubmissions == 0

    val canClearCart = canClearCartNow()
    var clearCartDialogOpen by remember(cartOwner, canClearCart) { mutableStateOf(false) }
    if (clearCartDialogOpen && canClearCart) {
        AlertDialog(
            onDismissRequest = { clearCartDialogOpen = false },
            title = { Text(appText(Res.string.cart_clear_title)) },
            text = { Text(appText(Res.string.cart_clear_detail)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (clearCartDialogOpen && canClearCartNow()) {
                            clearCartDialogOpen = false
                            updateCart(revealCartOnFailure = false, change = cartClient::clear)
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(appText(Res.string.cart_clear_all))
                }
            },
            dismissButton = {
                TextButton(onClick = { clearCartDialogOpen = false }) {
                    Text(appText(Res.string.common_cancel))
                }
            },
        )
    }

    val shoppingCollections = remember(completeCatalogState) {
        (completeCatalogState as? CatalogUiState.Ready)?.snapshot?.homeShoppingCollections().orEmpty()
    }
    val productsById = remember(catalogContext) {
        catalogContext?.products.orEmpty().associate { it.product.id to it.product }
    }
    val marketPageOpen = currentDestination == SequoSection.Markets && marketPage != MarketPage.Discovery
    val activeMarketShop = (marketPage as? MarketPage.Shop)?.let { page ->
        (catalogState as? CatalogUiState.Ready)?.snapshot?.shops?.firstOrNull { it.marketKey == page.shopKey }
    }
    val backAction = customerBackAction(
        drawerOpen = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open,
        searchOpen = searchVisible,
        productOpen = productOpen,
        hasNotificationOrigin = currentDestination == SequoSection.Notifications && notificationBackDestination != null,
        isHome = currentDestination == SequoSection.Home,
        marketPageOpen = marketPageOpen,
        favoritesOpen = favoritesVisible,
        shoppingCollectionOpen = activeShoppingNeed != null,
    )
    fun handleBack() {
        when (backAction) {
            CustomerBackAction.CloseDrawer -> { scope.launch { drawerState.close() } }
            CustomerBackAction.CloseSearch -> { searchVisible = false }
            CustomerBackAction.CloseProduct -> { closeProductDetails() }
            CustomerBackAction.CloseFavorites -> { favoritesVisible = false }
            CustomerBackAction.NotificationOrigin -> {
                currentDestination = notificationBackDestination ?: SequoSection.Home
                notificationBackDestination = null
                closeProductDetails()
                searchVisible = false
            }
            CustomerBackAction.CloseMarketPage -> {
                marketPage = (marketPage as? MarketPage.Shop)?.directory ?: MarketPage.Discovery
            }
            CustomerBackAction.CloseShoppingCollection -> { shoppingPage = null }
            CustomerBackAction.Home -> {
                currentDestination = SequoSection.Home
                notificationBackDestination = null
                closeProductDetails()
                searchVisible = false
            }
            CustomerBackAction.None -> Unit
        }
    }
    // Child Material dialogs/drawers retain their own native Back handling.
    PlatformBackHandler(enabled = adminLoginRequestsOpen || backAction != CustomerBackAction.None) {
        if (adminLoginRequestsOpen) closeAdminLoginRequests() else handleBack()
    }

    if (adminLoginRequestsOpen && adminLoginApproval != null && adminRequests != null) {
        AdminLoginRequestsScreen(
            requests = adminRequests.requests,
            isLoading = adminRequests.isLoading,
            hasError = adminRequests.hasError,
            onScanQr = onScanAdminLoginQr,
            onRefresh = adminLoginApproval::refresh,
            onApprove = { adminLoginApproval.openRequest(it.requestId) },
            onReject = { adminLoginApproval.reject(it.requestId) },
            onBack = ::closeAdminLoginRequests,
            busyRequestId = adminRequests.busyRequestId,
            feedback = adminRequests.feedback,
            modifier = Modifier.statusBarsPadding().navigationBarsPadding(),
        )
        return
    }

    fun openCatalog(categoryKey: String = "", mode: CatalogBrowseMode = CatalogBrowseMode.All) {
        favoritesVisible = false
        shoppingPage = null
        selectedMarketTypeKey = categoryKey
        browseMode = mode
        marketPage = MarketPage.Discovery
        currentDestination = SequoSection.Markets
        notificationBackDestination = null
        searchVisible = false
        closeProductDetails()
        scope.launch { drawerState.close() }
    }

    fun navigateTo(destination: SequoSection) {
        favoritesVisible = false
        if (destination == SequoSection.Orders) ordersInitialTab = OrderHistoryTab.All
        if (destination == SequoSection.Markets) {
            openCatalog()
        } else {
            shoppingPage = null
            currentDestination = destination
            notificationBackDestination = null
            searchVisible = false
            closeProductDetails()
        }
    }
    val uriHandler = LocalUriHandler.current

    RecipientDeliveryRequestDialogs(
        requests = recipientDeliveryRequests,
        initialRecipientFirstName = currentUser?.firstName.orEmpty(),
        initialRecipientLastName = currentUser?.lastName.orEmpty(),
        loadSavedAddresses = loadSavedAddresses,
        promptAllowed = !cartPageVisible && currentDestination != SequoSection.Orders &&
            !adminLoginRequestsOpen && !productOpen && !drawerState.isOpen && !searchVisible,
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            SequoNavigationDrawer(
                drawerState = drawerState,
                catalogState = completeCatalogState,
                shoppingCollections = shoppingCollections,
                selectedNeed = activeShoppingNeed,
                onShoppingNeedSelected = { need ->
                    shoppingPage = ShoppingCollectionPage(need, currentDestination)
                    favoritesVisible = false
                    searchVisible = false
                    closeProductDetails()
                    scope.launch { drawerState.close() }
                },
                onClose = { scope.launch { drawerState.close() } },
                selectedBrowseMode = browseMode.takeIf { currentDestination == SequoSection.Markets },
                onShortcutSelected = { openCatalog(mode = it) },
                onReloadCatalog = ::reloadCatalog,
                onOpenHelp = { uriHandler.openUri(sequoHelpUrl(language)) },
            )
        },
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(adminApprovalSnackbar) },
            topBar = {
                if (ordersUseLocalHeader) {
                    Spacer(Modifier.fillMaxWidth().statusBarsPadding())
                } else SequoTopAppBar(
                    currentDestination = currentDestination,
                    sectionTitle = when {
                        favoritesVisible -> savedProductsTitle()
                        activeShoppingNeed != null -> appText(Res.string.home_shop_by_need)
                        currentDestination == SequoSection.Markets -> when {
                            activeMarketShop != null -> activeMarketShop.name
                            marketPage is MarketPage.Directory -> marketDirectoryTitle()
                            browseMode != CatalogBrowseMode.All -> appText(browseMode.titleResource())
                            else -> null
                        }
                        else -> null
                    },
                    sectionSubtitle = when {
                        favoritesVisible -> savedProductsSubtitle()
                        activeShoppingNeed != null -> appText(activeShoppingNeed.titleResource())
                        currentDestination == SequoSection.Markets -> when {
                            activeMarketShop != null -> activeMarketShop.area ?: activeMarketShop.kind
                            browseMode != CatalogBrowseMode.All -> appText(browseMode.detailResource())
                            else -> null
                        }
                        else -> null
                    },
                    onMenuClick = { scope.launch { drawerState.open() } },
                    onSearchClick = { if (searchVisible) searchVisible = false else openCatalogSearch() },
                    onFavoritesClick = if (!favoritesVisible && (currentDestination == SequoSection.Home || currentDestination == SequoSection.Markets)) {
                        { favoritesVisible = true; searchVisible = false }
                    } else null,
                    onNotificationsClick = {
                        favoritesVisible = false
                        notificationBackDestination = if (currentDestination == SequoSection.Notifications) {
                            SequoSection.Home
                        } else {
                            currentDestination
                        }
                        currentDestination = SequoSection.Notifications
                        searchVisible = false
                        closeProductDetails()
                    },
                    notificationUnreadCount = notificationUnreadCount,
                    showNotificationCount = inboxClient != null,
                    productListing = selectedProductListing,
                    fallbackProductTitle = cartLineToRechoose?.product?.name,
                    showBackButton = favoritesVisible || marketPageOpen || activeShoppingNeed != null ||
                        (notificationBackDestination != null && currentDestination == SequoSection.Notifications),
                    onBackClick = { if (activeCheckoutStep != null) checkoutBackRequest++ else handleBack() },
                    cartPageVisible = cartPageVisible,
                    checkoutStep = activeCheckoutStep,
                    checkoutBackEnabled = cartSubmissions == 0,
                    compactCheckoutStep = cartStep.takeIf { cartPageVisible && compactCartProgress },
                    cartItemCount = cart?.totalItems?.takeIf { cartStep == CheckoutStep.Cart },
                    onClearCart = if (canClearCart) {
                        { if (canClearCartNow()) clearCartDialogOpen = true }
                    } else null,
                    modifier = if (cartPageVisible) {
                        Modifier.background(MaterialTheme.colorScheme.cartScreenBackground).statusBarsPadding()
                    } else Modifier.statusBarsPadding(),
                )
            },
            bottomBar = {
                SequoBottomBar(
                    currentDestination = currentDestination,
                    onDestinationSelected = ::navigateTo,
                    pendingBasketCount = basketCount,
                    notificationBadge = notificationUnreadCount?.badge ?: "—".takeIf { inboxClient != null && notificationUnreadCount == null },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface).navigationBarsPadding(),
                )
            },
        ) { contentPadding ->
            Box(Modifier.fillMaxSize().padding(contentPadding).consumeWindowInsets(contentPadding)) {
                if (!ordersUseLocalHeader) SequoAmbientBackground(modifier = Modifier.fillMaxSize())
                SequoContentStage(
                    currentDestination = currentDestination,
                    onDestinationSelected = ::navigateTo,
                    selectedProductListing = selectedProductListing,
                    notificationThread = notificationThread,
                    catalogClient = catalogClient,
                    catalogContext = catalogContext,
                    homeSnapshot = homeSnapshot,
                    previousCartLine = cartLineToRechoose,
                    onProductSelected = ::openProductDetails,
                    onComparePack = { comparisonPack = it },
                    onCloseProduct = ::closeProductDetails,
                    cartContent = { cartModifier ->
                        key(cartOwner) {
                            BasketContent(
                                onBrowse = { openCatalog() },
                                cart = cart,
                                catalog = catalogContext,
                                busy = cartBusy,
                                pendingLineIds = cartLineOperations.keys.toSet(),
                                failedLineIds = cartLineErrors.keys.toSet(),
                                failed = cartFailed,
                                onRefresh = { updateCart(change = cartClient::cart) },
                                onQuantity = { lineId, delta ->
                                    updateCart(lineId = lineId, change = { token ->
                                        val quantity = cart?.quantityAfter(lineId, delta)
                                        if (quantity == null) cartClient.cart(token)
                                        else cartClient.setQuantity(token, lineId, quantity)
                                    })
                                },
                                onRemove = { lineId -> updateCart(lineId = lineId, change = { token -> cartClient.remove(token, lineId) }) },
                                onChooseOptions = { line, listing ->
                                    cartLineToRechoose = line
                                    selectedProductListing = listing
                                    searchVisible = false
                                },
                                onSetAside = { lineId, savedForLater ->
                                    updateCart(lineId) { token -> cartClient.setSavedForLater(token, lineId, savedForLater) }
                                },
                                onSetAsideBatch = { lineIds, savedForLater ->
                                    changeCart { token -> cartClient.setSavedForLater(token, lineIds, savedForLater) }
                                },
                                loadAddresses = loadSavedAddresses,
                                saveAddress = { id, address -> cartClient.saveAddress(checkNotNull(cartAccessToken()), id, address) },
                                loadFriendRequests = { friendDeliveryClient.outgoing(checkNotNull(cartAccessToken())) },
                                createFriendRequest = { sequoId -> friendDeliveryClient.create(checkNotNull(cartAccessToken()), sequoId) },
                                cancelFriendRequest = { id -> friendDeliveryClient.cancel(checkNotNull(cartAccessToken()), id) },
                                loadQuote = { addressId, relayPointId, mode, usePoints, deliveryRequestId ->
                                    cartClient.quote(
                                        token = checkNotNull(cartAccessToken()),
                                        addressId = addressId,
                                        relayPointId = relayPointId,
                                        deliveryMode = mode,
                                        redeemLoyaltyPoints = usePoints,
                                        deliveryRequestId = deliveryRequestId,
                                    )
                                },
                                loadLoyalty = { cartClient.loyalty(checkNotNull(cartAccessToken())) },
                                loadRelayPoints = { cartClient.relayPoints(checkNotNull(cartAccessToken())) },
                                loadPaymentProviders = cartClient::paymentProviders,
                                submitCheckout = { quote, provider ->
                                    cartSubmissions++
                                    try {
                                        val (token, checkout) = cartMutations.withLock {
                                            if (cartOwner == null || latestCartOwner != cartOwner) throw CancellationException("Cart session changed.")
                                            val token = checkNotNull(cartAccessToken())
                                            if (latestCartOwner != cartOwner) throw CancellationException("Cart session changed.")
                                            val result = cartClient.checkout(token, quote, provider)
                                            if (latestCartOwner != cartOwner) throw CancellationException("Cart session changed.")
                                            if (result.status != "FAILED") {
                                                cart = cart?.copy(items = emptyList(), totalItems = 0, subtotalCfa = 0)
                                            }
                                            token to result
                                        }
                                        scope.launch {
                                            try {
                                                changeCart(change = cartClient::cart)
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (_: Exception) {
                                                // Entering Cart reloads the snapshot again.
                                            }
                                        }
                                        // Orders retains a resumable payment even if the browser or session request fails.
                                        if (checkout.paymentProvider == "kkiapay" && checkout.status == "AWAITING_WEBHOOK") {
                                            try {
                                                val link = cartClient.kkiapaySession(token, checkout.checkoutId)
                                                uriHandler.openUri(link.url)
                                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                            catch (_: Exception) { /* Resume from Orders. */ }
                                        }
                                        checkout
                                    } finally {
                                        cartSubmissions--
                                    }
                                },
                                onOpenOrders = { navigateTo(SequoSection.Orders) },
                                onProgressChanged = { step, compact ->
                                    cartStep = step
                                    compactCartProgress = compact
                                },
                                allowSystemBack = !drawerState.isOpen && drawerState.targetValue != DrawerValue.Open,
                                checkoutBackRequest = checkoutBackRequest,
                                modifier = cartModifier,
                            )
                        }
                    },
                    ordersContent = { ordersModifier ->
                        OrdersContent(
                            onBrowse = { openCatalog() },
                            loadCheckouts = { cartClient.checkouts(checkNotNull(cartAccessToken())) },
                            loadOrders = { cartClient.orders(checkNotNull(cartAccessToken())) },
                            sessionKey = currentUser?.id,
                            startKkiapayPayment = { id -> cartClient.kkiapaySession(checkNotNull(cartAccessToken()), id) },
                            refreshKkiapayPayment = { id -> cartClient.refreshKkiapay(checkNotNull(cartAccessToken()), id) },
                            confirmTestPayment = {id->cartClient.confirmTestPayment(checkNotNull(cartAccessToken()),id)},
                            loadTestDispatch = {id->cartClient.testDispatch(checkNotNull(cartAccessToken()),id)},
                            assignTestRider = {id,rider->cartClient.assignTestRider(checkNotNull(cartAccessToken()),id,rider)},
                            loadDemoJourney = { id -> cartClient.demoJourney(checkNotNull(cartAccessToken()), id) },
                            advanceDemoJourney = { id, action, rider -> cartClient.advanceDemo(checkNotNull(cartAccessToken()), id, action, rider) },
                            loadDeliveryPin = { orderId, deliveryCode ->
                                cartClient.deliveryPin(checkNotNull(cartAccessToken()), orderId, deliveryCode)
                            },
                            loadRelayPickups = { orderId -> cartClient.relayPickups(checkNotNull(cartAccessToken()), orderId) },
                            renewRelayPickup = { orderId, parcelId -> cartClient.renewRelayPickup(checkNotNull(cartAccessToken()), orderId, parcelId) },
                            confirmCustomerPickup = { orderId, operation ->
                                cartClient.confirmCustomerPickup(checkNotNull(cartAccessToken()), orderId, operation)
                            },
                            checkCustomerPickup = { orderId -> cartClient.checkCustomerPickup(checkNotNull(cartAccessToken()), orderId) },
                            loadReturnEligibility = { orderId -> cartClient.returnEligibility(checkNotNull(cartAccessToken()), orderId) },
                            loadReturns = { orderId -> cartClient.returns(checkNotNull(cartAccessToken()), orderId) },
                            submitReturn = { orderId, returnId, reason -> cartClient.requestReturn(checkNotNull(cartAccessToken()), orderId, returnId, reason) },
                            modifier = ordersModifier,
                            allowSystemBack = !drawerState.isOpen && drawerState.targetValue != DrawerValue.Open,
                            initialTab = ordersInitialTab,
                            productsById = productsById,
                        )
                    },
                    onOpenOrderTab = { tab ->
                        navigateTo(SequoSection.Orders)
                        ordersInitialTab = tab
                    },
                    notificationsContent = {
                        if (inboxClient == null || currentUser == null) NotificationsContent(
                            onSignInRequested = onSignInRequested,
                            onOpenOrders = { navigateTo(SequoSection.Orders) },
                            onOpenPrivacy = { onOpenLegal(LegalInitialTab.Privacy) },
                            onOpenTerms = { onOpenLegal(LegalInitialTab.Terms) },
                        ) else LiveCustomerNotificationsContent(
                            client = inboxClient,
                            deliveryRequests = recipientDeliveryRequests,
                            onUnreadCountChanged = {
                                inboxReadAttempted = true
                                notificationUnreadCount = it
                            },
                            onSignInRequested = onSignInRequested,
                            onOpenOrders = { navigateTo(SequoSection.Orders) },
                            onOpenBargaining = { thread ->
                                val product = checkNotNull(catalogClient.product(thread.productId))
                                val shop = checkNotNull(catalogClient.shop(checkNotNull(product.merchantId)))
                                if (latestCartOwner != currentUser.id) throw CancellationException("Inbox account changed")
                                notificationThread = thread
                                cartLineToRechoose = null
                                selectedProductListing = SequoProductListing(shop, product)
                            },
                        )
                    },
                    searchVisible = searchVisible,
                    favoritesVisible = favoritesVisible,
                    onCloseSearch = { searchVisible = false },
                    selectedMarketTypeKey = selectedMarketTypeKey,
                    browseMode = browseMode,
                    marketPage = marketPage,
                    marketRanking = marketRanking,
                    onMarketPageChanged = { marketPage = it },
                    onBrowseCategorySelected = {
                        selectedMarketTypeKey = it
                        if (it.isBlank()) browseMode = CatalogBrowseMode.All
                    },
                    onResetBrowse = { openCatalog() },
                    onOpenMarketCategory = { categoryKey -> openCatalog(categoryKey) },
                    shoppingNeed = activeShoppingNeed,
                    shoppingCollections = shoppingCollections,
                    language = language,
                    onLanguageChange = onLanguageChange,
                    themePreference = themePreference,
                    onThemePreferenceChange = onThemePreferenceChange,
                    categoryUsage = categoryUsage,
                    pinnedCategoryKeys = pinnedCategoryKeys,
                    onCategoryUsed = { typeKey ->
                        categoryUsage[typeKey] = (categoryUsage[typeKey] ?: 0) + 1
                    },
                    onToggleCategoryPinned = { typeKey ->
                        if (typeKey in pinnedCategoryKeys) {
                            pinnedCategoryKeys.remove(typeKey)
                        } else if (pinnedCategoryKeys.size < 3) {
                            pinnedCategoryKeys.add(typeKey)
                        }
                    },
                    onAddProduct = { productId ->
                        if (isGuest) onSignInRequested()
                        else {
                            val record = catalogContext?.products?.firstOrNull { it.product.id == productId }
                            val cachedListing = record?.shop?.let { SequoProductListing(it, record.product) }
                            updateCart(onProductUnavailable = {
                                val listing = cachedListing ?: if (supportsCatalogPaging) {
                                    try {
                                        val product = catalogClient.product(productId)
                                        val shop = product?.merchantId?.let { catalogClient.shop(it) }
                                        if (product != null && shop != null) SequoProductListing(shop, product) else null
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        null
                                    }
                                } else null
                                if (listing != null && latestCartOwner == cartOwner) {
                                    cartLineToRechoose = null
                                    selectedProductListing = listing
                                    searchVisible = false
                                    true
                                } else {
                                    false
                                }
                            }) { saveProduct(it, productId, emptyList()) }
                        }
                    },
                    onAddCustomized = ::addConfiguredProduct,
                    onAddNegotiated = ::addNegotiatedProduct,
                    bargainingRepository = bargainingRepository,
                    catalogState = catalogState,
                    onReloadCatalog = ::reloadCatalog,
                    currentUser = currentUser,
                    accountAccessToken = cartAccessToken,
                    loadSavedAddresses = loadSavedAddresses,
                    loadBenefits = { cartClient.benefits(checkNotNull(cartAccessToken())) },
                    loadLoyalty = { cartClient.loyalty(checkNotNull(cartAccessToken())) },
                    loadReferralCode = { cartClient.referralCode(checkNotNull(cartAccessToken())) },
                    claimReferral = { code -> cartClient.claimReferral(checkNotNull(cartAccessToken()), code) },
                    isGuest = isGuest,
                    onOpenLegal = onOpenLegal,
                    onSignInRequested = onSignInRequested,
                    onSwitchAccount = onSwitchAccount,
                    onLogout = onLogout,
                    onUpdateDisplayEmail = onUpdateDisplayEmail,
                    onRequestAccountDeletion = onRequestAccountDeletion,
                    pendingAdminLoginRequestCount = adminRequests?.requests?.size,
                    onAdminLoginRequestsClick = { adminLoginRequestsOpen = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
    comparisonPack?.let { pack ->
        ExactPackComparisonSheet(
            item = pack,
            loadOffers = { page -> catalogClient.exactPackOffers(pack.id, page) },
            onDismiss = { comparisonPack = null },
            onOpenOffer = ::openProductDetails,
            onAddOffer = { listing -> addConfiguredProduct(listing.product.id, emptyList(), null, 1) },
        )
    }
}

@Composable
internal fun SequoContentStage(
    currentDestination: SequoSection,
    onDestinationSelected: (SequoSection) -> Unit,
    selectedProductListing: SequoProductListing?,
    notificationThread: BargainingThread?,
    catalogClient: CatalogApiClient,
    catalogContext: CatalogSnapshot?,
    homeSnapshot: CatalogSnapshot?,
    previousCartLine: CartLine?,
    onProductSelected: (SequoProductListing) -> Unit,
    onComparePack: (SequoProductLibraryItem) -> Unit,
    onCloseProduct: () -> Unit,
    cartContent: @Composable (Modifier) -> Unit,
    ordersContent: @Composable (Modifier) -> Unit,
    onOpenOrderTab: (OrderHistoryTab) -> Unit,
    notificationsContent: @Composable () -> Unit,
    searchVisible: Boolean,
    favoritesVisible: Boolean,
    onCloseSearch: () -> Unit,
    selectedMarketTypeKey: String,
    browseMode: CatalogBrowseMode,
    marketPage: MarketPage,
    marketRanking: WeeklyMarketRanking?,
    onMarketPageChanged: (MarketPage) -> Unit,
    onBrowseCategorySelected: (String) -> Unit,
    onResetBrowse: () -> Unit,
    onOpenMarketCategory: (String) -> Unit,
    shoppingNeed: HomeShoppingNeed?,
    shoppingCollections: List<HomeShoppingCollection>,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    themePreference: AppThemePreference,
    onThemePreferenceChange: (AppThemePreference) -> Unit,
    categoryUsage: Map<String, Int>,
    pinnedCategoryKeys: List<String>,
    onCategoryUsed: (String) -> Unit,
    onToggleCategoryPinned: (String) -> Unit,
    onAddProduct: (String) -> Unit,
    onAddCustomized: suspend (String, List<ProductOptionSelection>, String?, Int) -> Int?,
    onAddNegotiated: suspend (String, List<ProductOptionSelection>, String, String?) -> Int?,
    bargainingRepository: BargainingRepository?,
    catalogState: CatalogUiState,
    onReloadCatalog: () -> Unit,
    currentUser: CurrentUser?,
    accountAccessToken: suspend () -> String?,
    loadSavedAddresses: suspend () -> List<SavedDeliveryAddress>,
    loadBenefits: suspend () -> CustomerBenefits,
    loadLoyalty: suspend () -> LoyaltyBalance?,
    loadReferralCode: suspend () -> String?,
    claimReferral: suspend (String) -> CustomerReferralClaim,
    isGuest: Boolean,
    onOpenLegal: (LegalInitialTab) -> Unit,
    onSignInRequested: () -> Unit,
    onSwitchAccount: () -> Unit,
    onLogout: () -> Unit,
    onUpdateDisplayEmail: suspend (String) -> Unit,
    onRequestAccountDeletion: suspend () -> Unit,
    pendingAdminLoginRequestCount: Int?,
    onAdminLoginRequestsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    val homeListState = rememberLazyListState()
    val homeResultsState = rememberLazyListState()
    val homeRailState = rememberScrollState()
    val marketLandingScroll = rememberScrollState()
    val marketCategoryScroll = rememberScrollState()
    val browseScrollStates = rememberSaveableStateHolder()
    val homeBrowse = remember(homeListState, homeResultsState, homeRailState) {
        HomeBrowseState(homeListState, homeResultsState, homeRailState)
    }
    val homeCategory = remember(homeSnapshot, homeBrowse.categoryKey) { HomeCategoryData() }
    val marketShopKey = (marketPage as? MarketPage.Shop)?.shopKey
    val storefrontPager = remember(homeSnapshot, marketShopKey) {
        CatalogPagingState<SequoProductListing> { it.product.id }
    }
    val catalog = (catalogState as? CatalogUiState.Ready)?.snapshot
    val needsCatalog = favoritesVisible || shoppingNeed != null ||
        currentDestination == SequoSection.Home || currentDestination == SequoSection.Markets
    if (searchVisible) {
        SequoScreenColumn(modifier = modifier) {
            SequoSearchCard(query = searchQuery, onQueryChange = { searchQuery = it }, onClose = onCloseSearch)
            CatalogSearchContent(
                query = searchQuery,
                catalog = catalog,
                loading = catalogState is CatalogUiState.Loading,
                failed = catalogState is CatalogUiState.Failed,
                onReload = onReloadCatalog,
                onAddProduct = onAddProduct,
                loadOffersByReference = catalogClient::offersByPublicReference,
                loadPublishedPacks = catalogClient::findPublishedPacks,
                onComparePack = onComparePack,
                onProductSelected = onProductSelected,
                onClearQuery = { searchQuery = "" },
                onBrowse = { onCloseSearch(); onDestinationSelected(SequoSection.Markets) },
            )
        }
    } else if (selectedProductListing != null || previousCartLine != null) {
        ProductDetailContent(
            listing = selectedProductListing,
            notificationThread = notificationThread,
            loadProduct = catalogClient::product,
            loadShop = catalogClient::shop,
            onBargainingEligibilityChanged = onReloadCatalog,
            categoryTitles = catalogContext?.categories.orEmpty().associate { it.key to appCatalogText(it.title, it.titleFr) },
            previousCartLine = previousCartLine,
            onCloseProduct = onCloseProduct,
            onAddCustomized = onAddCustomized,
            allShops = catalogContext?.shops.orEmpty(),
            onAddProduct = onAddProduct,
            onProductSelected = onProductSelected,
            bargainingRepository = bargainingRepository,
            onSignInRequested = onSignInRequested,
            onAddNegotiated = onAddNegotiated,
            onCompareShops = onComparePack,
            modifier = modifier,
        )
    } else if (needsCatalog && catalogState is CatalogUiState.Loading) {
        SequoScreenColumn(modifier = modifier) {
            SequoCatalogLoadingSkeleton()
        }
    } else if (needsCatalog && catalogState is CatalogUiState.Failed) {
        SequoScreenColumn(modifier = modifier) {
            SequoErrorPanel(
                kind = SequoErrorKind.Server,
                onRetry = onReloadCatalog,
            )
        }
    } else if (favoritesVisible && catalog != null) {
        browseScrollStates.SaveableStateProvider("favorites") {
            SavedProductsContent(
                catalog = catalog,
                onAddProduct = onAddProduct,
                onProductSelected = onProductSelected,
                onBrowse = { onDestinationSelected(SequoSection.Markets) },
                modifier = modifier,
            )
        }
    } else if (shoppingNeed != null && catalog != null) {
        browseScrollStates.SaveableStateProvider("shopping-collection:${shoppingNeed.name}") {
            HomeShoppingCollectionResults(
                listings = shoppingCollections.firstOrNull { it.need == shoppingNeed }?.listings.orEmpty(),
                onAddProduct = onAddProduct,
                onProductSelected = onProductSelected,
                onBrowse = { onDestinationSelected(SequoSection.Markets) },
                modifier = modifier,
            )
        }
    } else if (currentDestination == SequoSection.Markets && catalog != null && marketPage is MarketPage.Directory) {
        browseScrollStates.SaveableStateProvider("market-directory") {
            MarketShopDirectory(
                catalog = catalog,
                initialArea = marketPage.area,
                onRefresh = onReloadCatalog,
                onShopSelected = { onMarketPageChanged(MarketPage.Shop(it.marketKey, marketPage)) },
                modifier = modifier,
            )
        }
    } else if (currentDestination == SequoSection.Markets && catalog != null && marketPage is MarketPage.Shop) {
        val shop = catalog.shops.firstOrNull { it.marketKey == marketPage.shopKey }
        if (shop != null) browseScrollStates.SaveableStateProvider("market-store:${shop.marketKey}") {
            MarketShopCatalog(
                cachedShop = shop,
                pager = storefrontPager,
                loadShop = catalogClient::shop,
                loadPage = if (homeSnapshot?.isPreview == true) {
                    { id, offset -> catalogClient.productPage(CatalogPageSize, offset, merchantId = id).toPagedListings() }
                } else null,
                onAddProduct = onAddProduct,
                onProductSelected = onProductSelected,
                onReload = onReloadCatalog,
                reportAccountId = currentUser?.id?.takeUnless { isGuest }?.takeIf(String::isNotBlank),
                reportAccessToken = accountAccessToken,
                onSignInToReport = onSignInRequested,
                modifier = modifier,
            )
        }
    } else if (currentDestination == SequoSection.Home && catalog != null && (catalog.isPreview || catalog.products.isNotEmpty())) {
        browseScrollStates.SaveableStateProvider("home") {
            HomeContent(
                catalog = catalog,
                browse = homeBrowse,
                categoryData = homeCategory,
                loadCategoryPage = { category, offset ->
                    catalogClient.productPage(CatalogPageSize, offset, category = category).toPagedListings()
                },
                loadCompleteCategory = { category -> catalogClient.home(category = category).categoryListings(category) },
                modifier = modifier,
                onDestinationSelected = onDestinationSelected,
                onOpenMarketCategory = onOpenMarketCategory,
                onAddProduct = onAddProduct,
                onProductSelected = onProductSelected,
                categoryUsage = categoryUsage,
                pinnedCategoryKeys = pinnedCategoryKeys,
                onCategoryUsed = onCategoryUsed,
                onToggleCategoryPinned = onToggleCategoryPinned,
            )
        }
    } else if (currentDestination == SequoSection.Basket && !isGuest) {
        cartContent(modifier)
    } else if (currentDestination == SequoSection.Orders && !isGuest) {
        ordersContent(modifier)
    } else {
        key(currentDestination, selectedMarketTypeKey, browseMode) {
            val marketLanding = currentDestination == SequoSection.Markets &&
                selectedMarketTypeKey.isBlank() && browseMode == CatalogBrowseMode.All
            SequoScreenColumn(modifier = modifier, scrollState = if (marketLanding) marketLandingScroll else rememberScrollState()) {
                when (currentDestination) {
                    SequoSection.Home -> if (catalog?.products?.isEmpty() == true) {
                        SequoEmptyState(
                            visual = EmptyStateVisual.Catalog,
                            title = appText(Res.string.empty_catalog_title), detail = appText(Res.string.empty_catalog_detail),
                            actionLabel = appText(Res.string.cart_refresh), onAction = onReloadCatalog,
                        )
                    }
                    SequoSection.Markets -> MarketsContent(
                        catalog = requireNotNull(catalog),
                        selectedTypeKey = selectedMarketTypeKey,
                        browseMode = browseMode,
                        ranking = marketRanking,
                        categoryScroll = marketCategoryScroll,
                        onBrowseShops = { area ->
                            browseScrollStates.removeState("market-directory")
                            onMarketPageChanged(MarketPage.Directory(area))
                        },
                        onShopSelected = { onMarketPageChanged(MarketPage.Shop(it.marketKey, directory = null)) },
                        onCategorySelected = onBrowseCategorySelected,
                        onResetFilters = onResetBrowse,
                        onRefreshCatalog = onReloadCatalog,
                        onAddProduct = onAddProduct,
                        onProductSelected = onProductSelected,
                    )
                    SequoSection.Basket -> GuestSignInPanel(
                        visual = EmptyStateVisual.Cart,
                        title = appText(Res.string.guest_basket_title),
                        detail = appText(Res.string.guest_basket_detail),
                        onSignIn = onSignInRequested,
                        onBrowse = { onDestinationSelected(SequoSection.Markets) },
                    )
                    SequoSection.Orders -> GuestSignInPanel(
                        visual = EmptyStateVisual.Orders,
                        title = appText(Res.string.guest_orders_title),
                        detail = appText(Res.string.guest_orders_detail),
                        onSignIn = onSignInRequested,
                        onBrowse = { onDestinationSelected(SequoSection.Markets) },
                    )
                    SequoSection.Notifications -> notificationsContent()
                    SequoSection.Settings -> AccountContent(
                        currentUser = currentUser,
                        accountAccessToken = accountAccessToken,
                        exportPreferences = mapOf(
                            "language" to language.name,
                            "theme" to themePreference.name,
                            "largerText" to dev.orestegabo.sequo.feature.settings.LocalShoppingPreferences.current.value.largerText.toString(),
                            "tapFeedback" to dev.orestegabo.sequo.feature.settings.LocalShoppingPreferences.current.value.tapFeedback.toString(),
                            "pinnedCategories" to pinnedCategoryKeys.joinToString(","),
                            "categoryUsage" to categoryUsage.toString(),
                        ),
                        language = language,
                        onLanguageChange = onLanguageChange,
                        themePreference = themePreference,
                        onThemePreferenceChange = onThemePreferenceChange,
                        onOpenLegal = onOpenLegal,
                        loadSavedAddresses = loadSavedAddresses,
                        loadBenefits = loadBenefits,
                        loadLoyalty = loadLoyalty,
                        loadReferralCode = loadReferralCode,
                        claimReferral = claimReferral,
                        isGuest = isGuest,
                        onSignInRequested = onSignInRequested,
                        onSwitchAccount = onSwitchAccount,
                        onLogout = onLogout,
                        onUpdateDisplayEmail = onUpdateDisplayEmail,
                        onRequestAccountDeletion = onRequestAccountDeletion,
                        pendingAdminLoginRequestCount = pendingAdminLoginRequestCount,
                        onAdminLoginRequestsClick = onAdminLoginRequestsClick,
                        onOpenOrderTab = onOpenOrderTab,
                    )
                }
            }
        }
    }
}

private fun CatalogSnapshot.toPagedListings(): CatalogItems<SequoProductListing> {
    val page = checkNotNull(productPage)
    val listings = products.mapNotNull { record -> record.shop?.let { SequoProductListing(it, record.product) } }
    return CatalogItems(listings, page.total, page.nextOffset)
}

@Composable
private fun GuestSignInPanel(
    visual: EmptyStateVisual,
    title: String,
    detail: String,
    onSignIn: () -> Unit,
    onBrowse: () -> Unit,
) {
    SequoEmptyState(
        visual = visual, title = title, detail = detail, signInRequired = true,
        actionLabel = appText(Res.string.account_sign_in_create), onAction = onSignIn,
        secondaryLabel = appText(Res.string.empty_explore), onSecondaryAction = onBrowse,
    )
}

@Composable
internal fun SequoScreenColumn(
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(horizontal = SequoDesign.ScreenGutter, vertical = SequoDesign.SectionGap),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

private data class ShoppingCollectionPage(val need: HomeShoppingNeed, val origin: SequoSection)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SequoNavigationDrawer(
    drawerState: DrawerState,
    catalogState: CatalogUiState,
    shoppingCollections: List<HomeShoppingCollection>,
    selectedNeed: HomeShoppingNeed?,
    onShoppingNeedSelected: (HomeShoppingNeed) -> Unit,
    selectedBrowseMode: CatalogBrowseMode?,
    onShortcutSelected: (CatalogBrowseMode) -> Unit,
    onReloadCatalog: () -> Unit,
    onOpenHelp: () -> Unit,
    onClose: () -> Unit,
) {
    ModalDrawerSheet(
        drawerState = drawerState,
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        drawerContentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.width(324.dp),
    ) {
        Column(Modifier.fillMaxHeight()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SequoShoppingMark(Modifier.size(40.dp))
                Text(
                    appText(Res.string.home_shop_by_need),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = appText(Res.string.settings_close))
                }
            }
            HorizontalDivider()
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (catalogState) {
                    CatalogUiState.Loading -> Text(appText(Res.string.drawer_catalog_loading), modifier = Modifier.padding(12.dp))
                    is CatalogUiState.Failed -> {
                        Text(appText(Res.string.home_catalog_load_error), modifier = Modifier.padding(horizontal = 12.dp),
                            style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onReloadCatalog) { Text(appText(Res.string.cart_refresh)) }
                    }
                    is CatalogUiState.Ready -> if (shoppingCollections.isEmpty()) {
                        Text(appText(Res.string.home_need_empty_title), modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall)
                    } else {
                        ShoppingCollectionDrawerItems(shoppingCollections, selectedNeed, onShoppingNeedSelected)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                DrawerSectionLabel(appText(Res.string.drawer_shortcuts))
                listOf(CatalogBrowseMode.Nearby, CatalogBrowseMode.Offers, CatalogBrowseMode.Negotiable).forEach { mode ->
                    NavigationDrawerItem(
                        label = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(appText(mode.titleResource()), style = MaterialTheme.typography.titleSmall)
                                Text(appText(mode.detailResource()), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        },
                        selected = selectedBrowseMode == mode,
                        onClick = { onShortcutSelected(mode) },
                        icon = { Icon(mode.icon(), contentDescription = null) },
                        shape = RoundedCornerShape(16.dp),
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                Surface(onClick = onOpenHelp, shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.SupportAgent, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(appText(Res.string.drawer_help), style = MaterialTheme.typography.titleSmall)
                            Text(appText(Res.string.drawer_help_detail), style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerSectionLabel(text: String) {
    Text(text, modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal sealed interface CatalogUiState {
    data object Loading : CatalogUiState
    data class Ready(val snapshot: CatalogSnapshot) : CatalogUiState
    data class Failed(val message: String) : CatalogUiState
}

@Composable
private fun SequoCatalogLoadingSkeleton() {
    val shimmer = rememberSequoShimmerBrush()
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SequoSkeletonPromo(shimmer)
        SequoSkeletonCategoryRow(shimmer)
        SequoSkeletonProductSection(shimmer)
        SequoSkeletonShopSection(shimmer)
    }
}

@Composable
private fun rememberSequoShimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "catalogShimmer")
    val shimmerOffset by transition.animateFloat(
        initialValue = -420f,
        targetValue = 920f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "catalogShimmerOffset",
    )
    val base = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
    val glow = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    val edge = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f)
    return Brush.linearGradient(
        colors = listOf(base, glow, edge),
        start = Offset(shimmerOffset, 0f),
        end = Offset(shimmerOffset + 360f, 260f),
    )
}

@Composable
private fun SequoSkeletonPromo(shimmer: Brush) {
    SequoCard(shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .padding(18.dp),
        ) {
            Column(
                modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth(0.58f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ShimmerBlock(shimmer, widthFraction = 0.38f, height = 14.dp, shape = RoundedCornerShape(999.dp))
                ShimmerBlock(shimmer, widthFraction = 0.94f, height = 24.dp, shape = RoundedCornerShape(10.dp))
                ShimmerBlock(shimmer, widthFraction = 0.72f, height = 14.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShimmerBlock(shimmer, modifier = Modifier.width(78.dp), height = 32.dp, shape = RoundedCornerShape(999.dp))
                    ShimmerBlock(shimmer, modifier = Modifier.width(58.dp), height = 32.dp, shape = RoundedCornerShape(999.dp))
                }
            }
            ShimmerBlock(
                shimmer = shimmer,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(118.dp),
                shape = RoundedCornerShape(32.dp),
            )
        }
    }
}

@Composable
private fun SequoSkeletonCategoryRow(shimmer: Brush) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ShimmerBlock(shimmer, widthFraction = 0.34f, height = 18.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(4) { index ->
                Surface(
                    modifier = Modifier.weight(1f).height(74.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.20f)),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        ShimmerBlock(shimmer, modifier = Modifier.size(28.dp), shape = RoundedCornerShape(10.dp))
                        ShimmerBlock(shimmer, widthFraction = if (index % 2 == 0) 0.78f else 0.58f, height = 10.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SequoSkeletonProductSection(shimmer: Brush) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ShimmerSectionHeader(shimmer)
        repeat(2) {
            SequoCard(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.76f)) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShimmerBlock(shimmer, modifier = Modifier.size(74.dp), shape = RoundedCornerShape(18.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShimmerBlock(shimmer, widthFraction = 0.88f, height = 14.dp)
                        ShimmerBlock(shimmer, widthFraction = 0.56f, height = 11.dp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShimmerBlock(shimmer, modifier = Modifier.width(68.dp), height = 24.dp, shape = RoundedCornerShape(999.dp))
                            ShimmerBlock(shimmer, modifier = Modifier.width(48.dp), height = 24.dp, shape = RoundedCornerShape(999.dp))
                        }
                    }
                    ShimmerBlock(shimmer, modifier = Modifier.size(34.dp), shape = RoundedCornerShape(12.dp))
                }
            }
        }
    }
}

@Composable
private fun SequoSkeletonShopSection(shimmer: Brush) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ShimmerSectionHeader(shimmer)
        repeat(2) {
            SequoCard(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.76f)) {
                Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        ShimmerBlock(shimmer, modifier = Modifier.size(42.dp), shape = RoundedCornerShape(14.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            ShimmerBlock(shimmer, widthFraction = 0.74f, height = 14.dp)
                            ShimmerBlock(shimmer, widthFraction = 0.46f, height = 10.dp)
                        }
                        ShimmerBlock(shimmer, modifier = Modifier.width(42.dp), height = 22.dp, shape = RoundedCornerShape(999.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShimmerBlock(shimmer, modifier = Modifier.width(64.dp), height = 24.dp, shape = RoundedCornerShape(999.dp))
                        ShimmerBlock(shimmer, modifier = Modifier.width(74.dp), height = 24.dp, shape = RoundedCornerShape(999.dp))
                        ShimmerBlock(shimmer, modifier = Modifier.width(54.dp), height = 24.dp, shape = RoundedCornerShape(999.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShimmerSectionHeader(shimmer: Brush) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShimmerBlock(shimmer, widthFraction = 0.36f, height = 18.dp)
        ShimmerBlock(shimmer, modifier = Modifier.width(72.dp), height = 24.dp, shape = RoundedCornerShape(999.dp))
    }
}

@Composable
private fun ShimmerBlock(
    shimmer: Brush,
    modifier: Modifier = Modifier,
    widthFraction: Float? = null,
    height: Dp? = null,
    shape: RoundedCornerShape = RoundedCornerShape(8.dp),
) {
    val sizedModifier = when {
        widthFraction != null && height != null -> modifier.fillMaxWidth(widthFraction).height(height)
        height != null -> modifier.height(height)
        else -> modifier
    }
    Box(
        modifier = sizedModifier
            .clip(shape)
            .background(shimmer),
    )
}
