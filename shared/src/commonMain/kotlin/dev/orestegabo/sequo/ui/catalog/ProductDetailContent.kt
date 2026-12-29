package dev.orestegabo.sequo.ui.catalog

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.bargaining.*
import dev.orestegabo.sequo.core.catalog.CartLine
import dev.orestegabo.sequo.core.catalog.ProductPurchaseProblem
import dev.orestegabo.sequo.core.catalog.productPurchaseProblem
import dev.orestegabo.sequo.core.catalog.featuredColorGroups
import dev.orestegabo.sequo.data.*
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.domain.*
import dev.orestegabo.sequo.feature.settings.appCatalogText
import dev.orestegabo.sequo.feature.settings.appText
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
import dev.orestegabo.sequo.ui.orders.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import sequo.shared.generated.resources.*

@Composable
internal fun ProductDetailContent(
    listing: SequoProductListing?,
    notificationThread: BargainingThread?,
    loadProduct: suspend (String) -> SequoProduct?,
    loadShop: suspend (String) -> SequoShop?,
    onBargainingEligibilityChanged: () -> Unit,
    categoryTitles: Map<String, String>,
    previousCartLine: CartLine?,
    onCloseProduct: () -> Unit,
    onAddCustomized: suspend (String, List<ProductOptionSelection>, String?, Int) -> Int?,
    allShops: List<SequoShop>,
    onAddProduct: (String) -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
    bargainingRepository: BargainingRepository?,
    onSignInRequested: () -> Unit,
    onAddNegotiated: suspend (String, List<ProductOptionSelection>, String, String?) -> Int?,
    modifier: Modifier = Modifier,
    onCompareShops: ((SequoProductLibraryItem) -> Unit)? = null,
) {
    val productId = listing?.product?.id ?: requireNotNull(previousCartLine).product.id
    var availability by remember(productId) { mutableStateOf(ProductDetailAvailability.Checking) }
    var latestProduct by remember(productId) { mutableStateOf<SequoProduct?>(null) }
    var latestShop by remember(productId) { mutableStateOf<SequoShop?>(null) }
    var refresh by remember(productId) { mutableStateOf(0) }
    suspend fun refreshProduct() {
        val loaded = loadProduct(productId)
        val previouslyKnown = latestProduct ?: listing?.product
        latestProduct = loaded
        availability = when {
            loaded == null -> ProductDetailAvailability.Unavailable
            loaded.outOfStock -> ProductDetailAvailability.SoldOut
            loaded.requiredChoicesUnavailable -> ProductDetailAvailability.OptionsUnavailable
            loaded.canAcceptOrders == false && !loaded.hasKnownPrice -> ProductDetailAvailability.PriceUnavailable
            loaded.orderingMode == "REQUIRES_OPEN_STORE" -> ProductDetailAvailability.RequiresOpenStore
            loaded.orderingMode == "EXPRESS_ONLY" && loaded.canAcceptOrders == false -> ProductDetailAvailability.ExpressUnavailable
            loaded.canAcceptOrders == false -> ProductDetailAvailability.OrdersPaused
            else -> ProductDetailAvailability.Available
        }
        if (previouslyKnown != null && previouslyKnown.isNegotiable != (loaded?.isNegotiable == true)) {
            onBargainingEligibilityChanged()
        }
    }
    LaunchedEffect(productId, refresh) {
        try {
            refreshProduct()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            availability = ProductDetailAvailability.Failed
        }
    }
    val merchantId = latestProduct?.merchantId
    LaunchedEffect(merchantId, refresh) {
        if (merchantId != null) {
            latestShop = try {
                loadShop(merchantId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }
    fun applyPurchaseProblem(problem: ProductPurchaseProblem) {
        availability = when (problem) {
            ProductPurchaseProblem.OutOfStock -> ProductDetailAvailability.SoldOut
            ProductPurchaseProblem.OfferUnavailable -> ProductDetailAvailability.Unavailable
            ProductPurchaseProblem.SelectionUnavailable -> ProductDetailAvailability.OptionsChanged
            ProductPurchaseProblem.OrdersPaused -> ProductDetailAvailability.OrdersPaused
        }
    }
    fun checkAvailability() {
        availability = ProductDetailAvailability.Checking
        refresh++
    }
    val product = latestProduct ?: listing?.product
    val comparablePack = product?.productLibraryItem?.takeIf { it.status == "PUBLISHED" }
    val compareShops = if (comparablePack != null && onCompareShops != null) {
        { onCompareShops(comparablePack) }
    } else null
    if (product == null || availability == ProductDetailAvailability.Unavailable) {
        SequoCard(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (availability != ProductDetailAvailability.Unavailable) {
                    Text(previousCartLine?.product?.name.orEmpty(), style = MaterialTheme.typography.headlineSmall)
                }
                ProductAvailabilityNotice(availability, ::checkAvailability, onCloseProduct)
                if (compareShops != null) CompareShopsButton(compareShops)
            }
        }
        return
    }
    val cachedShop = listing?.shop ?: allShops.firstOrNull { it.id != null && it.id == product.merchantId }
    val shop = latestShop ?: if (availability == ProductDetailAvailability.OrdersPaused) cachedShop?.copy(openStatus = null) else cachedShop
    val categoryTitle = product.categoryKey?.let { categoryTitles[it] ?: it }
    val initialSelections = previousCartLine?.selections.orEmpty()
    var selectedOptions by remember(product.id, product.customizations, product.variantMatrix, product.imageUrl, initialSelections) {
        mutableStateOf(product.initialProductSelections(initialSelections))
    }
    val featuredColorGroups = remember(product.id, product.customizations) { product.featuredColorGroups() }
    var addingConfiguredProduct by remember(product.id) { mutableStateOf(false) }
    val detailHeader: @Composable () -> Unit = {
        ProductDetailHero(
            product = product,
            featuredColorGroups = featuredColorGroups,
            selected = selectedOptions,
            colorSelectionEnabled = availability == ProductDetailAvailability.Available && !addingConfiguredProduct,
            onSelectColor = { selectedOptions = product.compatibleVariantSelections(it) },
        )
    }
    val moreFromShop: @Composable () -> Unit = {
        if (shop != null) {
            val liveListing = SequoProductListing(shop, product)
            ProductSellerCard(shop = shop)
            ProductSuggestionsSection(
                current = liveListing,
                allShops = allShops,
                onAddProduct = onAddProduct,
                onProductSelected = onProductSelected,
            )
        }
    }
    ProductDetailPanels(
        product = product,
        categoryTitle = categoryTitle,
        availability = availability,
        previousCartLine = previousCartLine,
        selectedOptions = selectedOptions,
        onSelectOptions = { selectedOptions = product.compatibleVariantSelections(it) },
        featuredColorGroupIds = featuredColorGroups.map { it.id }.toSet(),
        addingConfiguredProduct = addingConfiguredProduct,
        onAddingConfiguredProductChange = { addingConfiguredProduct = it },
        onCheckAvailability = ::checkAvailability,
        onRefreshProduct = ::refreshProduct,
        onPurchaseProblem = ::applyPurchaseProblem,
        onCloseProduct = onCloseProduct,
        onAddCustomized = onAddCustomized,
        bargainingRepository = bargainingRepository,
        notificationThread = notificationThread?.takeIf { it.productId == productId },
        onSignInRequested = onSignInRequested,
        onAddNegotiated = onAddNegotiated,
        onCompareShops = compareShops,
        modifier = modifier,
        header = detailHeader,
        moreFromShop = moreFromShop,
    )
}

@Composable
private fun CompareShopsButton(onCompare: () -> Unit) {
    SequoSecondaryButton(appText(Res.string.exact_pack_compare_shops), onCompare, Modifier.fillMaxWidth())
}

private enum class ProductDetailAvailability {
    Checking, Available, SoldOut, Unavailable, OptionsUnavailable, OptionsChanged, OrdersPaused, RequiresOpenStore, ExpressUnavailable, PriceUnavailable, Failed,
}

@Composable
internal fun ProductAvailabilityLabel(product: SequoProduct, onDark: Boolean = false) {
    val label = when {
        product.outOfStock -> Res.string.catalog_product_sold_out
        product.requiredChoicesUnavailable -> Res.string.food_required_options_unavailable
        product.canAcceptOrders == false && !product.hasKnownPrice -> Res.string.home_price_unavailable
        product.orderingMode == "REQUIRES_OPEN_STORE" -> Res.string.catalog_product_requires_open
        product.orderingMode == "EXPRESS_ONLY" && product.canAcceptOrders == false -> Res.string.catalog_product_express_unavailable
        product.canAcceptOrders == false -> Res.string.catalog_shop_not_accepting_orders
        product.orderingMode == "SCHEDULED_ONLY" -> Res.string.catalog_product_scheduled_only
        product.orderingMode == "EXPRESS_ONLY" -> Res.string.catalog_product_express_only
        else -> return
    }
    Text(appText(label), style = MaterialTheme.typography.labelMedium,
        color = when {
            onDark -> Color.White
            product.availableForPurchase -> MaterialTheme.colorScheme.onSurfaceVariant
            else -> MaterialTheme.colorScheme.error
        },
    )
}

@Composable
private fun ProductAvailabilityNotice(
    availability: ProductDetailAvailability,
    onCheckAvailability: () -> Unit,
    onCloseProduct: () -> Unit,
    estimatedRestockDate: String? = null,
) {
    val message = when (availability) {
        ProductDetailAvailability.Checking -> Res.string.catalog_product_checking
        ProductDetailAvailability.SoldOut -> Res.string.catalog_product_sold_out
        ProductDetailAvailability.Unavailable -> Res.string.catalog_product_unavailable
        ProductDetailAvailability.OptionsUnavailable -> Res.string.food_required_options_unavailable
        ProductDetailAvailability.OptionsChanged -> Res.string.catalog_product_options_changed
        ProductDetailAvailability.OrdersPaused -> Res.string.catalog_shop_not_accepting_orders
        ProductDetailAvailability.RequiresOpenStore -> Res.string.catalog_product_requires_open
        ProductDetailAvailability.ExpressUnavailable -> Res.string.catalog_product_express_unavailable
        ProductDetailAvailability.PriceUnavailable -> Res.string.home_price_unavailable
        ProductDetailAvailability.Failed -> Res.string.catalog_product_check_failed
        ProductDetailAvailability.Available -> return
    }
    Text(
        appText(message),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (availability == ProductDetailAvailability.Checking) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.error,
    )
    if (availability == ProductDetailAvailability.SoldOut) ProductRestockDate(estimatedRestockDate)
    when (availability) {
        ProductDetailAvailability.Checking -> Unit
        ProductDetailAvailability.Unavailable -> TextButton(onClick = onCloseProduct) { Text(appText(Res.string.cd_back)) }
        else -> TextButton(onClick = onCheckAvailability) { Text(appText(Res.string.cart_refresh)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductDetailPanels(
    product: SequoProduct,
    categoryTitle: String?,
    availability: ProductDetailAvailability,
    previousCartLine: CartLine?,
    selectedOptions: Map<String, Set<String>>,
    onSelectOptions: (Map<String, Set<String>>) -> Unit,
    featuredColorGroupIds: Set<String>,
    addingConfiguredProduct: Boolean,
    onAddingConfiguredProductChange: (Boolean) -> Unit,
    onCheckAvailability: () -> Unit,
    onRefreshProduct: suspend () -> Unit,
    onPurchaseProblem: (ProductPurchaseProblem) -> Unit,
    onCloseProduct: () -> Unit,
    onAddCustomized: suspend (String, List<ProductOptionSelection>, String?, Int) -> Int?,
    bargainingRepository: BargainingRepository?,
    notificationThread: BargainingThread?,
    onSignInRequested: () -> Unit,
    onAddNegotiated: suspend (String, List<ProductOptionSelection>, String, String?) -> Int?,
    onCompareShops: (() -> Unit)?,
    modifier: Modifier,
    header: @Composable () -> Unit,
    moreFromShop: @Composable () -> Unit,
) {
    var acceptedThread by remember(product.id, bargainingRepository, notificationThread?.id) {
        mutableStateOf(notificationThread?.takeIf { it.accepted })
    }
    var adding by remember(product.id) { mutableStateOf(false) }
    var addFailed by remember(product.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val productConfirmed = availability != ProductDetailAvailability.Checking &&
        availability != ProductDetailAvailability.Failed
    val showPrice = availability == ProductDetailAvailability.Available || (productConfirmed && product.isNegotiable)
    val overview: @Composable () -> Unit = {
        SequoCard {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(product.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (!categoryTitle.isNullOrBlank()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Text(categoryTitle, Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val subcategory = appCatalogText(product.subcategoryTitle ?: product.subcategory, product.subcategoryTitleFr)
                        if (subcategory.isNotBlank() && !subcategory.equals(categoryTitle, ignoreCase = true)) {
                            Text(subcategory, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                product.publicReference?.let { reference ->
                    Text(appText(Res.string.catalog_product_reference).replace("{reference}", reference),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (showPrice) {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(formatProductPrice(product), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        product.originalPriceCfa?.takeIf { product.hasDiscount }?.let {
                            Text(formatCfa(it), style = MaterialTheme.typography.bodyMedium,
                                textDecoration = TextDecoration.LineThrough, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        ProductDiscountBadge(product)
                        val delivery = when (product.orderingMode.takeIf { availability == ProductDetailAvailability.Available }) {
                            "EXPRESS_ONLY" -> Res.string.catalog_product_express_only
                            "SCHEDULED_ONLY" -> Res.string.catalog_product_scheduled_only
                            else -> null
                        }
                        if (delivery != null) {
                            val express = product.orderingMode == "EXPRESS_ONLY"
                            val colors = MaterialTheme.colorScheme
                            Surface(shape = CircleShape, color = if (express) colors.tertiaryContainer else colors.primaryContainer,
                                contentColor = if (express) colors.onTertiaryContainer else colors.onPrimaryContainer) {
                                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(if (express) Icons.Filled.LocalShipping else Icons.Filled.CalendarMonth, null, Modifier.size(15.dp))
                                    Text(appText(delivery), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
                product.packQuantity?.takeIf { it > 1 }?.let { quantity ->
                    Text(appText(Res.string.catalog_product_pack_quantity).replace("{count}", quantity.toString()),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (product.detail.isNotBlank()) Text(product.detail, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (product.optionHint.isNotBlank()) Text(product.optionHint, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (availability != ProductDetailAvailability.Available) {
                    ProductAvailabilityNotice(availability, onCheckAvailability, onCloseProduct, product.estimatedRestockDate)
                }
                if (onCompareShops != null) CompareShopsButton(onCompareShops)
            }
        }
        if (productConfirmed && (product.isNegotiable || bargainingRepository != null)) {
            ProductBargainingPanel(
                product = product,
                repository = bargainingRepository,
                notificationThread = notificationThread,
                onSignInRequested = onSignInRequested,
                onRefreshProduct = onRefreshProduct,
                onAcceptedThreadChanged = { acceptedThread = it },
            )
        }
    }
    val scroll = rememberScrollState()
    val currentOverview = rememberUpdatedState(overview)
    val currentHeader = rememberUpdatedState(header)
    val sharedOverview = remember(product.id) { movableContentOf { currentOverview.value() } }
    val sharedHeader = remember(product.id) { movableContentOf { currentHeader.value() } }
    var quantity by rememberSaveable(product.id) { mutableIntStateOf(1) }
    val purchaseAvailable = availability == ProductDetailAvailability.Available
    if (!purchaseAvailable) {
        ProductDetailLayout(modifier, scroll, sharedHeader, sharedOverview, moreFromShop)
        return
    }
    val directPurchase = !product.needsDetailsBeforeAdding && acceptedThread == null && previousCartLine == null
    if (directPurchase) {
        ProductDetailLayout(modifier, scroll, sharedHeader, sharedOverview, moreFromShop, dock = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (addFailed) Text(appText(Res.string.product_option_error), color = MaterialTheme.colorScheme.error)
                ProductPurchaseRow(quantity, !adding, { quantity = it }) {
                    SequoPrimaryButton(
                        label = appText(Res.string.home_add) + " · " + formatCfa(product.priceCfa.toLong() * quantity),
                        modifier = Modifier.weight(1f),
                        enabled = !adding,
                        onClick = {
                            adding = true
                            addFailed = false
                            scope.launch {
                                try {
                                    onAddCustomized(product.id, emptyList(), null, quantity)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    val problem = error.productPurchaseProblem()
                                    if (problem == null) addFailed = true else onPurchaseProblem(problem)
                                } finally {
                                    adding = false
                                }
                            }
                        },
                    )
                }
            }
        })
        return
    }
    val quantityCanChange = product.customizations.isEmpty() && acceptedThread == null
    ProductOptionsPanel(
        product = product,
        negotiatedBasePriceCfa = acceptedThread?.acceptedPriceCfa,
        quantity = if (quantityCanChange) quantity else 1,
        onQuantityChange = if (quantityCanChange) ({ qty -> quantity = qty }) else null,
        selected = selectedOptions,
        onSelectOptions = onSelectOptions,
        featuredColorGroupIds = featuredColorGroupIds,
        busy = addingConfiguredProduct,
        onBusyChange = onAddingConfiguredProductChange,
        initialPreparationNote = previousCartLine?.preparationNote,
        onPurchaseProblem = onPurchaseProblem,
        present = { details, purchase ->
            val pinPurchase = product.customizations.isEmpty()
            ProductDetailLayout(modifier, scroll, sharedHeader, sharedOverview, moreFromShop, dock = purchase.takeIf { pinPurchase }) {
                SequoCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (previousCartLine != null) {
                            Text(appText(Res.string.cart_stale_options_new_line), style = MaterialTheme.typography.bodySmall)
                        }
                        details()
                        if (!pinPurchase) purchase()
                    }
                }
            }
        },
    ) { productId, selections, note ->
        val threadId = acceptedThread?.id
        if (threadId == null) onAddCustomized(productId, selections, note, if (quantityCanChange) quantity else 1)
        else onAddNegotiated(productId, selections, threadId, note)
    }
}

@Composable
internal fun ProductPurchaseRow(
    quantity: Int,
    enabled: Boolean,
    onQuantityChange: (Int) -> Unit,
    purchase: @Composable RowScope.() -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onQuantityChange(quantity - 1) }, enabled = enabled && quantity > 1, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.Remove, appText(Res.string.polish_decrease_quantity), Modifier.size(18.dp))
                }
                Text(quantity.toString(), style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = { onQuantityChange(quantity + 1) }, enabled = enabled && quantity < 99, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.Add, appText(Res.string.polish_increase_quantity), Modifier.size(18.dp))
                }
            }
        }
        purchase()
    }
}

@Composable
private fun ProductDetailLayout(
    modifier: Modifier,
    scroll: ScrollState,
    header: @Composable () -> Unit,
    overview: @Composable () -> Unit,
    moreFromShop: @Composable () -> Unit,
    dock: (@Composable () -> Unit)? = null,
    options: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(bottom = 16.dp)) {
            header()
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                overview()
                options?.invoke()
                moreFromShop()
            }
        }
        if (dock != null) {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp)) { dock() }
                }
            }
        }
    }
}

@Composable
private fun ProductConcernPanel(product: SequoProduct) {
    val isFood = product.isFoodOrGrocery()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.56f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f)),
    ) {
        Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isFood) Icons.Filled.Restaurant else Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    if (isFood) "Food notes" else "Product notes",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (isFood) {
                ProductNoteRow(Icons.AutoMirrored.Filled.MenuBook, "Recipe idea", product.recipeSuggestion())
                ProductNoteRow(Icons.Filled.AcUnit, "Storage", product.storageSuggestion())
                ProductNoteRow(Icons.Filled.Inventory2, "Packaging", "Sealed bag or tray; keep separate from household items.")
                ProductNoteRow(Icons.Filled.Schedule, "Use soon", "Best checked at pickup and used within the freshness window.")
            } else {
                ProductNoteRow(Icons.Filled.CheckCircle, "Check", "Confirm size, color, and condition before checkout.")
                ProductNoteRow(Icons.Filled.Inventory2, "Packaging", "Seller packaging shown before delivery when available.")
                ProductNoteRow(Icons.Filled.LocalOffer, "Price", if (product.isNegotiable) "Offers are available for this item." else "Listed as fixed price.")
            }
        }
    }
}

@Composable
private fun ProductNoteRow(icon: ImageVector, title: String, detail: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp).padding(top = 1.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProductSellerCard(shop: SequoShop) {
    SequoCard(shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SequoShoppingMark(Modifier.size(46.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(shop.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    listOfNotNull(shop.area, shop.kind).joinToString(" / ").takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                RatingMark(shop.rating)
            }
            ShopFacts(shop)
            RuleRow(marketShopOrdersLabel(shop), shop.consolidation)
        }
    }
}

private fun SequoProduct.isFoodOrGrocery(): Boolean {
    val text = "$name $detail $label $subcategory".lowercase()
    return listOf(
        "food",
        "grocery",
        "produce",
        "meat",
        "seafood",
        "milk",
        "lait",
        "boeuf",
        "tilapia",
        "saumon",
        "poivron",
        "tomate",
        "farine",
        "cajou",
        "coco",
        "soja",
    ).any { it in text }
}

private fun SequoProduct.recipeSuggestion(): String {
    val text = "$name $detail $label".lowercase()
    return when {
        "poivron" in text -> "Slice into sauces, omelets, fried rice, or grilled meat plates."
        "boeuf" in text || "beef" in text || "steak" in text -> "Works for skewers, quick stew, stir-fry, or pepper sauce."
        "tilapia" in text || "poisson" in text || "fish" in text -> "Good grilled, fried, or cooked in tomato-onion sauce."
        "saumon" in text || "salmon" in text -> "Pan-sear, oven-bake, or pair with rice and vegetables."
        "lait" in text || "milk" in text -> "Use for breakfast, smoothies, baking, or tea/coffee."
        "farine" in text || "flour" in text -> "Useful for bread, pancakes, fritters, and simple batters."
        "cajou" in text || "cashew" in text -> "Snack, blend into sauces, or add crunch to rice and salads."
        "coco" in text || "coconut" in text -> "Use fresh, grate into desserts, or add to rice and sauces."
        "soja" in text || "soy" in text -> "Soak before cooking; good for stews, milk, or protein-rich meals."
        else -> "Use in everyday meals; check freshness and quantity before checkout."
    }
}

private fun SequoProduct.storageSuggestion(): String {
    val text = "$name $detail $optionHint".lowercase()
    return when {
        "chilled" in text || "fresh milk" in text || "lait" in text -> "Keep cold and deliver quickly."
        "frozen" in text -> "Keep frozen until preparation."
        "meat" in text || "boeuf" in text || "fish" in text || "poisson" in text || "saumon" in text -> "Keep chilled; request sealed cold packaging."
        "dry" in text || "farine" in text || "soja" in text || "beans" in text -> "Store dry, sealed, and away from humidity."
        else -> "Keep cool, clean, and separate from cleaning products."
    }
}

@Composable
private fun ProductSuggestionsSection(
    current: SequoProductListing,
    allShops: List<SequoShop>,
    onAddProduct: (String) -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
) {
    val managedPack = current.product.exactLibraryPackId() != null
    var selectedTab by rememberSaveable(current.product.id, current.shop.id, current.product.name) {
        mutableStateOf(ProductSuggestionTab.SameShop)
    }
    val sameShopOptions = remember(current, allShops) { sameShopProductListings(current, allShops) }
    val otherShopOptions = remember(current, allShops) { otherShopProductListings(current, allShops) }
    val visibleSuggestions = when (selectedTab) {
        ProductSuggestionTab.SameShop -> sameShopOptions
        ProductSuggestionTab.OtherShops -> otherShopOptions
    }
    val colors = MaterialTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(SequoDesign.SectionGap)) {
        Text(appText(Res.string.polish_more_options), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Surface(
            shape = CircleShape,
            color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.45f)),
        ) {
            Row(
                Modifier.fillMaxWidth().selectableGroup().height(IntrinsicSize.Min).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ProductSuggestionTab.entries.forEach { tab ->
                    val count = when (tab) {
                        ProductSuggestionTab.SameShop -> sameShopOptions.size
                        ProductSuggestionTab.OtherShops -> otherShopOptions.size
                    }
                    val label = when {
                        tab == ProductSuggestionTab.SameShop -> Res.string.polish_same_shop
                        managedPack -> Res.string.exact_pack_alternatives_tab
                        else -> Res.string.polish_other_shops
                    }
                    val selected = selectedTab == tab
                    val fill by animateColorAsState(if (selected) colors.primary else Color.Transparent)
                    val ink by animateColorAsState(if (selected) colors.onPrimary else colors.onSurfaceVariant)
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .clip(CircleShape)
                            .background(fill)
                            .selectable(selected = selected, role = Role.Tab, onClick = { selectedTab = tab })
                            .heightIn(min = SequoDesign.ControlHeight)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${appText(label)} ($count)",
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                            color = ink,
                        )
                    }
                }
            }
        }
        if (visibleSuggestions.isEmpty()) {
            val label = when (selectedTab) {
                ProductSuggestionTab.SameShop -> Res.string.polish_no_same_shop
                ProductSuggestionTab.OtherShops -> Res.string.polish_no_other_shops
            }
            Text(appText(label), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        } else {
            if (managedPack) {
                Text(appText(Res.string.exact_pack_alternatives_note), style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant)
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                visibleSuggestions.forEach { suggestion ->
                    key(suggestion.shop.id, suggestion.product.id, suggestion.product.name) {
                        ProductSuggestionRow(
                            listing = suggestion,
                            reference = current.product.takeUnless { managedPack },
                            packSummary = suggestion.product.productLibraryItem?.takeIf { managedPack }?.let { exactPackUnitSummary(it) },
                            onAddProduct = onAddProduct,
                            onOpen = { onProductSelected(suggestion) },
                        )
                    }
                }
            }
        }
    }
}

private enum class ProductSuggestionTab { SameShop, OtherShops }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductSuggestionRow(
    listing: SequoProductListing,
    reference: SequoProduct?,
    packSummary: String?,
    onAddProduct: (String) -> Unit,
    onOpen: () -> Unit,
) {
    val (shop, product) = listing
    val colors = MaterialTheme.colorScheme
    val comparison = if (product.availableForPurchase && product.hasKnownPrice &&
        reference?.hasKnownPrice == true && product.priceUnitSuffix() == reference.priceUnitSuffix()
    ) {
        val difference = product.priceCfa.toLong() - reference.priceCfa
        when {
            difference > 0 -> appText(Res.string.discovery_price_more).replace("{price}", formatCfa(difference))
            difference < 0 -> appText(Res.string.discovery_price_less).replace("{price}", formatCfa(-difference))
            else -> null
        }
    } else null
    val inStock = product.availableForPurchase && product.canAcceptOrders == true
    val rating = shop.rating?.takeIf { it.toDoubleOrNull()?.let { score -> score in 1.0..5.0 } == true }
    val stockLabel = appText(Res.string.exact_pack_in_stock).takeIf { inStock }
    val badge = packSummary ?: comparison ?: listOfNotNull(rating, stockLabel).joinToString(" · ")
    val showRating = packSummary == null && comparison == null && rating != null
    val cardShape = RoundedCornerShape(12.dp)

    SequoCard(modifier = Modifier.shadow(1.dp, cardShape), shape = cardShape) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProductImage(product = product, modifier = Modifier.size(56.dp), onClick = onOpen)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(product.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(shop.name, shop.area?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    itemVerticalAlignment = Alignment.Bottom,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (badge.isNotBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer,
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (showRating) {
                                        Icon(Icons.Filled.Star, appText(Res.string.discovery_shop_rating), Modifier.size(12.dp))
                                    }
                                    Text(badge, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        ProductAvailabilityLabel(product)
                        if (product.hasKnownPrice) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (product.isNegotiable) {
                                    NegotiablePrice(product, onOpen, compact = true)
                                } else {
                                    Text(formatProductPrice(product), style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold)
                                }
                                if (product.availableForPurchase) ProductDiscountBadge(product, compact = true)
                            }
                        }
                    }
                    if (product.availableForPurchase && (product.hasKnownPrice || product.needsDetailsBeforeAdding)) {
                        val needsDetails = product.needsDetailsBeforeAdding
                        Button(
                            onClick = { if (needsDetails) onOpen() else onAddProduct(product.id) },
                            shape = MaterialTheme.shapes.small,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(if (needsDetails) Icons.Filled.Tune else Icons.Filled.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(appText(if (needsDetails) Res.string.discovery_options else Res.string.home_add))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailChip(icon: ImageVector, label: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.White.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, Color.Black.copy(alpha = 0.08f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
        }
    }
}

private fun SequoProduct.exactLibraryPackId(): String? = productLibraryItemId ?: productLibraryItem?.id

private fun SequoShop.matchesMerchant(other: SequoShop): Boolean =
    if (id != null && other.id != null) id == other.id else name == other.name

private fun otherShopProductListings(current: SequoProductListing, allShops: List<SequoShop>): List<SequoProductListing> {
    val currentRelationKey = productRelationKey(current.product)
    val currentSubcategory = normalizedProductSubcategory(current.product)
    val exactPack = current.product.exactLibraryPackId()
    val family = if (exactPack != null) current.product.productLibraryItem?.familyId ?: current.product.productReference?.id else null
    fun sameFamily(product: SequoProduct): Boolean = family != null &&
        family == (product.productLibraryItem?.familyId ?: product.productReference?.id)
    return allShops
        .filterNot { it.matchesMerchant(current.shop) }
        .flatMap { shop -> shop.products.map { product -> SequoProductListing(shop, product) } }
        .filterNot { exactPack != null && it.product.exactLibraryPackId() == exactPack }
        .filter { listing ->
            val product = listing.product
            sameFamily(product) || productRelationKey(product) == currentRelationKey ||
                normalizedProductSubcategory(product) == currentSubcategory ||
                product.label == current.product.label ||
                listing.shop.kind != null && listing.shop.kind == current.shop.kind
        }
        .sortedWith(
            compareByDescending<SequoProductListing> { listing ->
                when {
                    sameFamily(listing.product) -> 5
                    productRelationKey(listing.product) == currentRelationKey -> 4
                    normalizedProductSubcategory(listing.product) == currentSubcategory -> 3
                    listing.product.label == current.product.label -> 2
                    listing.shop.kind != null && listing.shop.kind == current.shop.kind -> 1
                    else -> 0
                }
            }.thenBy { listing ->
                abs(listing.product.priceCfa - current.product.priceCfa)
            }.thenBy { listing ->
                listing.shop.distanceKm ?: Double.POSITIVE_INFINITY
            },
        )
        .take(6)
}

private fun sameShopProductListings(current: SequoProductListing, allShops: List<SequoShop>): List<SequoProductListing> {
    val currentRelationKey = productRelationKey(current.product)
    val currentSubcategory = normalizedProductSubcategory(current.product)
    val shopProducts = current.shop.products.ifEmpty {
        allShops.firstOrNull { it.matchesMerchant(current.shop) }?.products.orEmpty()
    }
    val exactPack = current.product.exactLibraryPackId()
    return shopProducts
        .filterNot { product ->
            if (exactPack != null) product.exactLibraryPackId() == exactPack || product.id == current.product.id
            else product.name == current.product.name
        }
        .sortedWith(
            compareByDescending<SequoProduct> { product ->
                when {
                    productRelationKey(product) == currentRelationKey -> 4
                    normalizedProductSubcategory(product) == currentSubcategory -> 3
                    product.label == current.product.label -> 2
                    else -> 1
                }
            }.thenBy { product ->
                abs(product.priceCfa - current.product.priceCfa)
            },
        )
        .map { product -> SequoProductListing(current.shop, product) }
        .take(6)
}

private fun suggestionExplainer(tab: ProductSuggestionTab, current: SequoProductListing): String {
    val relation = productRelationLabel(current.product).lowercase()
    return when (tab) {
        ProductSuggestionTab.SameShop -> "More from ${current.shop.name}; closest $relation alternatives stay first."
        ProductSuggestionTab.OtherShops -> "Similar $relation options from other sellers, sorted by closest match and price."
    }
}

private fun productRelationLabel(product: SequoProduct): String =
    when (productRelationKey(product)) {
        "smartphones" -> "smartphone"
        "laptops" -> "laptop"
        "jollof-rice" -> "jollof plate"
        "attieke-fish" -> "attieke fish plate"
        "grilled-food" -> "grilled food"
        "rice-bag" -> "rice bag"
        "cooking-oil" -> "cooking oil"
        "power-bank" -> "power bank"
        "earbuds" -> "earbuds"
        "t-shirt" -> "T-shirt"
        "sanitizer" -> "sanitizer"
        "pastry" -> "pastry"
        else -> productSubcategory(product)
    }

private fun productRelationKey(product: SequoProduct): String {
    val text = "${product.name} ${product.detail} ${product.label} ${product.subcategory} ${product.optionHint}".lowercase()
    return when {
        "iphone" in text || "smartphone" in text || "poco" in text -> "smartphones"
        ("laptop" in text || "ordinateur" in text) && "sleeve" !in text -> "laptops"
        "jollof" in text || "riz gras" in text -> "jollof-rice"
        "attieke" in text && ("fish" in text || "tilapia" in text || "poisson" in text) -> "attieke-fish"
        "grill" in text || "brochette" in text || "shawarma" in text || "kebab" in text -> "grilled-food"
        "rice bag" in text || "local rice" in text -> "rice-bag"
        "vegetable oil" in text || "palm oil" in text || "huile" in text -> "cooking-oil"
        "power bank" in text -> "power-bank"
        "earbuds" in text || "headset" in text -> "earbuds"
        "tee" in text || "t-shirt" in text -> "t-shirt"
        "sanitizer" in text -> "sanitizer"
        "croissant" in text || "pastry" in text || "pain au lait" in text -> "pastry"
        else -> normalizedProductSubcategory(product)
    }
}

private fun normalizedProductSubcategory(product: SequoProduct): String =
    productSubcategory(product).lowercase().trim()
