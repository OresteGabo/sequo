package dev.orestegabo.sequo.ui.catalog

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.orestegabo.sequo.data.*
import dev.orestegabo.sequo.domain.*
import dev.orestegabo.sequo.logic.*
import dev.orestegabo.sequo.model.*
import dev.orestegabo.sequo.core.platform.*
import dev.orestegabo.sequo.core.catalog.StorefrontPhotoKind
import dev.orestegabo.sequo.core.catalog.catalogCameraVersion
import dev.orestegabo.sequo.core.catalog.catalogPhotoSources
import dev.orestegabo.sequo.core.catalog.marketShopIsOpen
import dev.orestegabo.sequo.core.catalog.storefrontPhotoUrl
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.feature.settings.appCatalogText
import dev.orestegabo.sequo.feature.settings.appText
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
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import sequo.shared.generated.resources.*

@Composable
internal fun SequoShopCard(
    shop: SequoShop,
    selectedSubcategory: String? = null,
    onAddProduct: (String) -> Unit,
    onNegotiateClick: (SequoProduct) -> Unit = {},
    onProductSelected: (SequoProduct) -> Unit = {},
) {
    val visibleProducts = if (selectedSubcategory == null) {
        shop.products
    } else {
        shop.products.filter { productSubcategory(it) == selectedSubcategory }
    }
    val displayProducts = visibleProducts.take(6)
    val remainingProductCount = visibleProducts.size - displayProducts.size
    SequoCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                ShopLogo(shop, Modifier.size(42.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(shop.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    listOfNotNull(shop.area, shop.kind?.let { appCatalogText(it) }).joinToString(" / ").takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    marketShopOrdersLabel(shop)?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = if (shop.marketShopIsOpen())
                            MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                RatingMark(shop.rating)
            }
            ShopFacts(shop)
            listOfNotNull(shop.photoStatus, shop.consolidation).filter { it.isNotBlank() }
                .takeIf { it.isNotEmpty() }?.let { facts ->
                    Text(facts.map { appCatalogText(it) }.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            displayProducts.forEach { product ->
                ProductLine(
                    product = product,
                    onAddProduct = onAddProduct,
                    onNegotiateClick = { onNegotiateClick(product) },
                    onProductClick = { onProductSelected(product) },
                )
            }
            if (remainingProductCount > 0) {
                Text(
                    "+$remainingProductCount ${appText(Res.string.polish_more_items)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun ShopLogo(shop: SequoShop, modifier: Modifier, showFallback: Boolean = true) {
    val url = shop.storefrontPhotoUrl(StorefrontPhotoKind.Logo)
    if (url == null && !showFallback) return
    val bitmap = rememberCatalogImage(url).bitmap
    if (bitmap == null) {
        SequoShoppingMark(modifier)
    } else {
        Image(bitmap, null, modifier.clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
    }
}

@Composable
internal fun ShopSummaryRow(shop: SequoShop, showProductPhotos: Boolean = false, showPublicDetails: Boolean = false) {
    val photos = if (showProductPhotos) remember(shop.products) { shopPreviewPhotos(shop.products) } else emptyList()
    val coverUrl = if (showPublicDetails) shop.storefrontPhotoUrl(StorefrontPhotoKind.Cover) else null
    val largeText = LocalDensity.current.fontScale >= 1.45f
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(13.dp)) {
            val stackPhotos = photos.isNotEmpty() && (largeText || maxWidth < 260.dp)
            val photoDiameter = when {
                stackPhotos -> 40.dp
                maxWidth < 300.dp -> 36.dp
                else -> 46.dp
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (coverUrl != null) {
                    ProductPhotoPreview(
                        photo = rememberCatalogImage(coverUrl),
                        modifier = Modifier.fillMaxWidth().aspectRatio(2.4f).clip(RoundedCornerShape(14.dp)),
                        contentScale = ContentScale.Crop,
                        description = null,
                        compact = true,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShopLogo(shop, Modifier.size(42.dp), showFallback = photos.isEmpty())
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            shop.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = if (showProductPhotos) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        shop.area?.let { area ->
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    area,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.64f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    RatingMark(shop.rating)
                    if (!stackPhotos) ShopProductPhotoStack(photos, photoDiameter)
                }
                if (stackPhotos) ShopProductPhotoStack(photos, photoDiameter, Modifier.align(Alignment.End))
                if (showPublicDetails) {
                    shop.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    shop.publicReference?.let { reference ->
                        Text(appText(Res.string.catalog_shop_reference).replace("{reference}", reference),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val contacts = listOfNotNull(
                        shop.contactPhone?.let { appText(Res.string.cart_address_phone) to it },
                        shop.contactEmail?.let { appText(Res.string.settings_email) to it },
                    )
                    contacts.forEach { (label, value) ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(value, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                ShopFacts(shop)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val status = marketShopOrdersLabel(shop)
                    val isOpen = shop.marketShopIsOpen()
                    if (status != null) ShopStatusDot(isOpen)
                    Text(
                        status.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        shop.kind?.let { appCatalogText(it) }.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShopStatusDot(isOpen: Boolean) {
    Box(
        modifier = Modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(if (isOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProductLine(
    product: SequoProduct,
    onAddProduct: (String) -> Unit,
    onNegotiateClick: () -> Unit = {},
    onProductClick: () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .35f))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val imageSize = (maxWidth * .38f).coerceAtMost(140.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ProductImage(product, onClick = onProductClick, modifier = Modifier.size(imageSize))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(product.name, modifier = Modifier.clickable(onClick = onProductClick),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(product.optionHint.takeIf { it.isNotBlank() } ?: appCatalogText(productSubcategory(product)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (!product.availableForPurchase) ProductAvailabilityLabel(product)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        NegotiablePrice(product, onNegotiateClick = onNegotiateClick)
                        if (product.availableForPurchase) {
                            ProductDiscountBadge(product)
                            SequoTinyButton(
                                appText(Res.string.home_add),
                                if (!product.needsDetailsBeforeAdding) ({ onAddProduct(product.id) }) else onProductClick,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ShopFacts(shop: SequoShop) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        shop.distanceKm?.let { ShopFact(Icons.Filled.NearMe, formatDistance(it)) }
        shop.eta?.let { ShopFact(Icons.Filled.Schedule, appCatalogText(it)) }
        shop.distanceKm?.let { ShopFact(Icons.Filled.LocalShipping, formatCfa(baseDelivery(it))) }
    }
}

@Composable
private fun ShopFact(icon: ImageVector, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun CompactProductCard(
    shop: SequoShop,
    product: SequoProduct,
    comparisonPriceCfa: Int? = null,
    relationLabel: String? = null,
    onAddProduct: (String) -> Unit,
    onNegotiateClick: () -> Unit = {},
    onProductClick: () -> Unit = {},
) {
    val comparisonContext = listOfNotNull(
        relationLabel?.let { "Similar $it" },
        priceComparisonLabel(product.priceCfa, comparisonPriceCfa),
    ).joinToString(" / ")

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.26f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.10f)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onProductClick)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProductImage(product = product, onClick = onProductClick, modifier = Modifier.size(52.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(product.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        listOfNotNull(shop.name, shop.area).joinToString(" / "),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.64f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (comparisonContext.isNotBlank()) {
                    Text(
                        comparisonContext,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!product.availableForPurchase) ProductAvailabilityLabel(product)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        NegotiablePrice(
                            product = product,
                            onNegotiateClick = onNegotiateClick,
                            compact = true,
                        )
                        if (product.availableForPurchase) ProductDiscountBadge(product = product, compact = true)
                    }
                    if (product.availableForPurchase) {
                        SequoTinyButton(appText(Res.string.home_add),
                            if (!product.needsDetailsBeforeAdding) ({ onAddProduct(product.id) }) else onProductClick)
                    }
                }
            }
        }
    }
}

private fun priceComparisonLabel(productPriceCfa: Int, comparisonPriceCfa: Int?): String? {
    comparisonPriceCfa ?: return null
    val delta = productPriceCfa - comparisonPriceCfa
    return when {
        delta < 0 -> "${formatCompactCfa(-delta)} cheaper"
        delta > 0 -> "${formatCompactCfa(delta)} more"
        else -> "Same price"
    }
}

@Composable
internal fun NegotiablePrice(
    product: SequoProduct,
    onNegotiateClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (!product.availableForPurchase && !product.isNegotiable) return
    val maxLines = if (compact) 1 else Int.MAX_VALUE
    if (product.isNegotiable) {
        Surface(
            onClick = onNegotiateClick,
            modifier = modifier,
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = if (compact) 0.10f else 0.12f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = if (compact) 7.dp else 9.dp, vertical = if (compact) 4.dp else 5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.LocalOffer,
                    contentDescription = appText(Res.string.home_make_offer),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(if (compact) 13.dp else 15.dp),
                )
                Text(
                    formatProductPrice(product, compact = true),
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        Text(
            formatProductPrice(product, compact = true),
            modifier = modifier,
            style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.labelLarge,
            color = if (compact) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.64f) else MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
@Composable
internal fun ProductDiscountBadge(
    product: SequoProduct,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onDark: Boolean = false,
) {
    if (!product.hasDiscount) return

    val original = product.originalPriceCfa?.takeIf { it > 0 } ?: return
    val percent = ((original - product.priceCfa).toDouble() / original * 100).roundToInt()
    Surface(modifier = modifier, shape = RoundedCornerShape(8.dp),
        color = if (onDark) Color(0xFF0B6B46) else MaterialTheme.colorScheme.primaryContainer) {
        Text("−$percent%", modifier = Modifier.padding(horizontal = if (compact) 5.dp else 7.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = if (onDark) Color.White else MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
internal fun PhotoAuthenticityBadge(
    product: SequoProduct,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onDark: Boolean = false,
) {
    if (!product.isCameraVerified) return

    val badgeColor = if (onDark) Color.White else MaterialTheme.colorScheme.primary
    val verifiedPhotoLabel = appText(Res.string.catalog_verified_photo)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = if (onDark) Color.Black.copy(alpha = 0.52f) else badgeColor.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = if (onDark) 0.42f else 0.20f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 4.dp else 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Verified,
                contentDescription = verifiedPhotoLabel.takeIf { compact },
                tint = badgeColor,
                modifier = Modifier.size(if (compact) 12.dp else 14.dp),
            )
            if (!compact) {
                Text(
                    verifiedPhotoLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun ProductImage(
    product: SequoProduct,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    var showPhotoActions by remember(product.id, product.name) { mutableStateOf(false) }

    Surface(
        modifier = modifier.pointerInput(product.id, onClick) {
            detectTapGestures(
                onTap = { onClick?.invoke() },
                onLongPress = { showPhotoActions = true },
            )
        },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)),
    ) {
        Box(Modifier.fillMaxSize()) {
            CatalogProductImage(
                product = product,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            PhotoAuthenticityBadge(
                product = product,
                compact = true,
                onDark = true,
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
            )
        }
    }

    if (showPhotoActions) {
        ProductPhotoActionDialog(
            product = product,
            onDismiss = { showPhotoActions = false },
        )
    }
}

@Composable
internal fun ProductPhotoActionDialog(
    product: SequoProduct,
    onDismiss: () -> Unit,
    source: String? = product.catalogPhotoSources().firstOrNull(),
    loadedPhoto: CatalogPhotoState? = null,
    photoNumber: Int? = null,
) {
    val exporter = rememberProductPhotoExporter()
    val scope = rememberCoroutineScope()
    val photo = loadedPhoto ?: rememberCatalogPhoto(product.id, source, product.catalogCameraVersion)
    val image = photo.bitmap
    val language = LocalAppLanguage.current
    var statusMessage by remember(product.id, source) { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(285.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 12.dp,
            ) {
                Box(Modifier.fillMaxSize()) {
                    ProductPhotoPreview(photo, Modifier.fillMaxSize(), ContentScale.Fit, product.name)
                    if (source != null && source == product.imageUrl?.trim() && photo.bitmap != null) {
                        PhotoAuthenticityBadge(
                            product = product,
                            onDark = true,
                            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                        )
                    }
                }
            }
            Surface(
                modifier = Modifier.widthIn(max = 340.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f)),
                shadowElevation = 18.dp,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    ProductPhotoActionRow(
                        label = "Post Photo",
                        icon = Icons.Filled.AddPhotoAlternate,
                        onClick = { statusMessage = appText(Res.string.photo_action_post_pending, language) },
                    )
                    ProductPhotoActionDivider()
                    ProductPhotoActionRow(
                        label = "Copy Photo",
                        icon = Icons.Filled.ContentCopy,
                        onClick = { statusMessage = appText(Res.string.photo_action_copy_pending, language) },
                    )
                    ProductPhotoActionDivider()
                    ProductPhotoActionRow(
                        label = "Save Photo",
                        icon = Icons.Filled.Download,
                        enabled = image != null,
                        onClick = {
                            image?.let { currentImage ->
                                scope.launch {
                                    statusMessage = appText(Res.string.photo_action_saving, language)
                                    statusMessage = exporter.saveWatermarkedPhoto(
                                        image = currentImage,
                                        fileName = product.photoExportFileName(photoNumber),
                                        productName = product.name,
                                    ).message.let { appText(it, language) }
                                }
                            }
                        },
                    )
                    ProductPhotoActionDivider()
                    ProductPhotoActionRow(
                        label = "Edit photo",
                        icon = Icons.Filled.Edit,
                        onClick = { statusMessage = appText(Res.string.photo_action_edit_pending, language) },
                    )
                    ProductPhotoActionDivider()
                    ProductPhotoActionRow(
                        label = "Share via...",
                        icon = Icons.Filled.Share,
                        enabled = image != null,
                        onClick = {
                            image?.let { currentImage ->
                                scope.launch {
                                    statusMessage = appText(Res.string.photo_action_preparing_share, language)
                                    statusMessage = exporter.sharePhoto(
                                        image = currentImage,
                                        fileName = product.photoExportFileName(photoNumber),
                                        productName = product.name,
                                    ).message.let { appText(it, language) }
                                }
                            }
                        },
                    )
                }
            }
            statusMessage?.let { message ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.70f),
                ) {
                    Text(
                        text = message,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductPhotoActionRow(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = Color.Transparent,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .38f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .38f),
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun ProductPhotoActionDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f))
}

private fun SequoProduct.photoExportFileName(photoNumber: Int?): String {
    val base = listOf(id, name)
        .firstOrNull { it.isNotBlank() }
        ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
        ?.trim('_')
        ?.ifBlank { null }
        ?: "sequo-photo"
    val suffix = photoNumber?.let { "_$it" }.orEmpty()
    return "sequo_$base$suffix.jpg"
}
