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
import dev.orestegabo.sequo.core.catalog.catalogPhotoSources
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
import org.jetbrains.compose.resources.imageResource
import org.jetbrains.compose.resources.painterResource
import sequo.shared.generated.resources.*
import org.jetbrains.compose.resources.DrawableResource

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
                SequoShoppingMark(Modifier.size(42.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(shop.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    listOfNotNull(shop.area, shop.kind?.let { appCatalogText(it) }).joinToString(" / ").takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    shop.openStatus?.let { Text(appCatalogText(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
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
internal fun ShopSummaryRow(shop: SequoShop) {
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
        Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                SequoShoppingMark(Modifier.size(42.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        shop.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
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
            }
            ShopFacts(shop)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (shop.openStatus != null) ShopStatusDot()
                Text(
                    shop.openStatus?.let { appCatalogText(it) }.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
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

@Composable
internal fun ShopStatusDot() {
    Box(
        modifier = Modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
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
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        NegotiablePrice(product, onNegotiateClick = onNegotiateClick)
                        ProductDiscountBadge(product)
                        SequoTinyButton(
                            appText(Res.string.home_add),
                            if (product.customizations.isEmpty()) ({ onAddProduct(product.id) }) else onProductClick,
                        )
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
                        ProductDiscountBadge(product = product, compact = true)
                    }
                    SequoTinyButton(appText(Res.string.home_add), if (product.customizations.isEmpty()) ({ onAddProduct(product.id) }) else onProductClick)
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
                contentDescription = "Sequo verified photo",
                tint = badgeColor,
                modifier = Modifier.size(if (compact) 12.dp else 14.dp),
            )
            if (!compact) {
                Text(
                    "Sequo verified",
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
    val photo = loadedPhoto ?: rememberCatalogPhoto(product.id, source)
    val image = photo.bitmap ?: if (source == null) imageResource(productImageResource(product)) else null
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
                    ProductPhotoPreview(product, source, photo, Modifier.fillMaxSize(), ContentScale.Fit)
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

internal fun productImageResource(product: SequoProduct): DrawableResource {
    val text = "${product.name} ${product.detail} ${product.label}".lowercase()
    return when {
        "attieke" in text || "poisson" in text -> Res.drawable.sequo_food_grilled_fish_plate
        "riz gras" in text || "poulet" in text -> Res.drawable.sequo_food_koklo_meme
        "pizza" in text -> Res.drawable.sequo_food_pizza
        "dumpling" in text -> Res.drawable.sequo_food_dumplings
        "brochette" in text -> Res.drawable.sequo_food_brochettes
        "yassa" in text -> Res.drawable.sequo_food_yassa
        "akara" in text -> Res.drawable.sequo_food_akara
        "grill" in text -> Res.drawable.sequo_food_grill_platter
        "salmon" in text || "saumon" in text -> if ("box" in text || "paves" in text) Res.drawable.sequo_grocery_salmon_box else Res.drawable.sequo_grocery_salmon_fresh
        "tilapia" in text -> if ("barquette" in text || "pack" in text) Res.drawable.sequo_grocery_tilapia_pack else Res.drawable.sequo_grocery_tilapia_pile
        "poisson blanc" in text || "white fish" in text -> Res.drawable.sequo_grocery_fresh_fish
        "steak" in text -> Res.drawable.sequo_grocery_beef_steak
        "boeuf" in text || "beef" in text -> Res.drawable.sequo_grocery_beef_cuts
        "colza" in text || "rapeseed" in text -> when {
            "bio" in text -> Res.drawable.sequo_grocery_bio_colza_oil
            "1l" in text -> Res.drawable.sequo_grocery_colza_oil
            else -> Res.drawable.sequo_grocery_rapeseed_oil
        }
        "lait" in text || "milk" in text -> Res.drawable.sequo_grocery_fresh_milk
        "manioc" in text || "cassava" in text -> Res.drawable.sequo_grocery_cassava_flour
        "artisanale" in text || "artisan" in text -> Res.drawable.sequo_grocery_artisan_flour
        "farine" in text || "flour" in text -> Res.drawable.sequo_grocery_wheat_flour
        "vrac" in text && ("cajou" in text || "cashew" in text) -> Res.drawable.sequo_grocery_cashews_bulk
        "cajou" in text || "cashew" in text -> Res.drawable.sequo_grocery_cashews_bowl
        "noix de coco" in text || "coconut" in text -> Res.drawable.sequo_grocery_coconut
        "haricots melanges" in text || "mixed dry beans" in text || "beans mix" in text -> Res.drawable.sequo_grocery_beans_mix
        "soja" in text || "soybean" in text -> Res.drawable.sequo_grocery_soybeans
        "mais" in text || "corn" in text -> Res.drawable.sequo_grocery_corn
        "sorgho" in text || "sorghum" in text -> Res.drawable.sequo_grocery_sorghum
        "petits pois" in text || "peas" in text -> Res.drawable.sequo_grocery_peas
        "haricots" in text || "green beans" in text -> Res.drawable.sequo_grocery_green_beans
        "taro" in text -> Res.drawable.sequo_grocery_taro
        "patate" in text || "sweet potato" in text -> Res.drawable.sequo_grocery_sweet_potato
        "pomme de terre" in text || "potato" in text -> Res.drawable.sequo_grocery_potatoes
        "carotte" in text || "carrot" in text -> Res.drawable.sequo_grocery_carrots
        "poivron" in text || "green pepper" in text -> Res.drawable.sequo_grocery_green_pepper
        "aubergine" in text || "eggplant" in text -> Res.drawable.sequo_grocery_eggplant
        "pagne" in text -> Res.drawable.sequo_fashion_floral_shorts
        "banana" in text -> Res.drawable.sequo_grocery_corn
        "cherry" in text -> Res.drawable.sequo_grocery_tomatoes_cluster
        "fruit" in text -> Res.drawable.sequo_grocery_tomatoes_vine
        "tomates" in text || "tomato" in text -> if ("grappe" in text || "vine" in text) Res.drawable.sequo_grocery_tomatoes_vine else Res.drawable.sequo_grocery_tomatoes_cluster
        "onion" in text || "fresh" in text -> Res.drawable.sequo_grocery_tomatoes_cluster
        "iphone" in text && "rose" in text -> Res.drawable.sequo_electronics_iphone_pink
        "iphone" in text -> Res.drawable.sequo_electronics_iphone_black
        "poco" in text || "tecno" in text || "phone" in text -> Res.drawable.sequo_electronics_poco_phone
        "dell" in text || "latitude" in text -> Res.drawable.sequo_electronics_laptop_pro
        "hp" in text || "laptop" in text -> Res.drawable.sequo_electronics_laptop_silver
        "charger" in text -> Res.drawable.sequo_electronics_poco_phone
        "hydrafizz" in text || "hydration" in text -> Res.drawable.sequo_pharmacy_hydrafizz
        "booster" in text -> Res.drawable.sequo_pharmacy_upsa_booster
        "vitamine" in text || "vitamin" in text -> Res.drawable.sequo_pharmacy_vitamin_c
        "paracetamol" in text -> Res.drawable.sequo_pharmacy_paracetamol
        "doliprane" in text -> Res.drawable.sequo_pharmacy_doliprane
        "pampers active" in text -> Res.drawable.sequo_baby_pampers_active_jpeg
        "pampers" in text -> Res.drawable.sequo_baby_pampers_newborn
        "toilet paper soft" in text || "papier toilette soft" in text -> Res.drawable.sequo_home_toilet_paper_soft
        "toilet paper classic" in text || "papier toilette classic" in text -> Res.drawable.sequo_home_toilet_paper_classic
        "bamboo" in text || "bambou" in text -> Res.drawable.sequo_home_toilet_paper_bamboo
        "campus" in text -> Res.drawable.sequo_fashion_green_sneaker
        "white running" in text -> Res.drawable.sequo_fashion_white_runner
        "monogram" in text -> Res.drawable.sequo_fashion_monogram_sneaker
        "slip-on" in text || "slipon" in text -> Res.drawable.sequo_fashion_canvas_slipon
        "tan low" in text -> Res.drawable.sequo_fashion_tan_sneaker
        "brown comfort" in text -> Res.drawable.sequo_fashion_brown_shoe
        "black leather sneaker" in text -> Res.drawable.sequo_fashion_black_sneaker
        "gray casual" in text -> Res.drawable.sequo_fashion_gray_sneaker
        "navy dress socks" in text -> Res.drawable.sequo_fashion_socks_navy
        "three-color socks" in text -> Res.drawable.sequo_fashion_socks_three_pack
        "office sock" in text -> Res.drawable.sequo_fashion_socks_mixed_pack
        "blue argyle socks" in text -> Res.drawable.sequo_fashion_socks_blue_argyle
        "black argyle socks" in text -> Res.drawable.sequo_fashion_socks_black_argyle
        "wool knit socks" in text -> Res.drawable.sequo_fashion_socks_wool
        "sport sock pack" in text -> Res.drawable.sequo_fashion_socks_sport_pack
        "white crew socks" in text -> Res.drawable.sequo_fashion_socks_white
        "brown striped socks" in text -> Res.drawable.sequo_fashion_socks_striped_brown
        "orange ribbed socks" in text -> Res.drawable.sequo_fashion_socks_orange
        "graphic black" in text -> Res.drawable.sequo_fashion_graphic_tee
        "mountain" in text -> Res.drawable.sequo_fashion_white_graphic_tee
        "plain black" in text -> Res.drawable.sequo_fashion_black_tee
        "plain white" in text -> Res.drawable.sequo_fashion_white_tee
        "green tee" in text -> Res.drawable.sequo_fashion_green_tee
        "blue office" in text -> Res.drawable.sequo_fashion_blue_shirt
        "striped shirt" in text -> Res.drawable.sequo_fashion_striped_shirt
        "red chino" in text -> Res.drawable.sequo_fashion_red_shorts
        "rose chino" in text -> Res.drawable.sequo_fashion_pink_shorts
        "floral shorts" in text -> Res.drawable.sequo_fashion_floral_shorts
        "denim shorts" in text -> Res.drawable.sequo_fashion_denim_shorts
        "blue straight" in text -> Res.drawable.sequo_fashion_blue_jeans
        "dark denim" in text -> Res.drawable.sequo_fashion_dark_jeans
        "light relaxed" in text -> Res.drawable.sequo_fashion_light_jeans
        "saint germain" in text -> Res.drawable.sequo_beauty_vanilla_perfume
        "blue heel" in text -> Res.drawable.sequo_beauty_blue_heel_perfume
        "dior homme" in text -> Res.drawable.sequo_beauty_dior_homme
        "sauvage" in text -> Res.drawable.sequo_beauty_sauvage
        "interdit" in text -> Res.drawable.sequo_beauty_red_perfume
        "nuxe" in text -> Res.drawable.sequo_beauty_nuxe_perfume
        "scandal" in text -> Res.drawable.sequo_beauty_scandal_perfume
        "aqua" in text -> Res.drawable.sequo_beauty_aqua_perfume
        "opera" in text -> Res.drawable.sequo_beauty_opera_perfume
        "coconut" in text -> Res.drawable.sequo_beauty_coconut_perfume
        "ace beaute" in text -> Res.drawable.sequo_beauty_concealer
        "lip palette" in text -> Res.drawable.sequo_beauty_lip_palette
        "gold concealer" in text -> Res.drawable.sequo_beauty_gold_concealer
        "nars" in text -> Res.drawable.sequo_beauty_nars_sticks
        "lifter" in text -> Res.drawable.sequo_beauty_lifter_glaze
        "liquid blush" in text -> Res.drawable.sequo_beauty_liquid_blush
        "chronograph" in text -> Res.drawable.sequo_accessory_chrono_watch
        "smart watch" in text -> Res.drawable.sequo_accessory_smart_watch
        "black quartz" in text -> Res.drawable.sequo_accessory_black_watch
        "casio" in text -> Res.drawable.sequo_accessory_casio_blue
        "manchester blue" in text -> Res.drawable.sequo_sports_manchester_blue
        "manchester light" in text -> Res.drawable.sequo_sports_manchester_light_blue
        "manchester black" in text -> Res.drawable.sequo_sports_manchester_black
        "chelsea blue" in text -> Res.drawable.sequo_sports_chelsea_blue
        "arsenal red" in text -> Res.drawable.sequo_sports_arsenal_red
        "arsenal yellow" in text -> Res.drawable.sequo_sports_arsenal_yellow
        "togo yellow" in text -> Res.drawable.sequo_sports_togo_yellow
        "japan volleyball" in text -> Res.drawable.sequo_sports_japan_volleyball
        "bal green" in text -> Res.drawable.sequo_sports_basket_green
        "bal black" in text -> Res.drawable.sequo_sports_basket_black
        "lakers" in text -> Res.drawable.sequo_sports_lakers_yellow
        "bulls" in text -> Res.drawable.sequo_sports_bulls_red
        "purple court" in text -> Res.drawable.sequo_sports_purple_basket_shoe
        "pink court" in text -> Res.drawable.sequo_sports_pink_basket_shoe
        "black court" in text -> Res.drawable.sequo_sports_black_basket_shoe
        "fifa football" in text -> Res.drawable.sequo_sports_football
        "volleyball" in text -> Res.drawable.sequo_sports_volleyball
        "american football" in text -> Res.drawable.sequo_sports_american_football
        "mir vaisselle" in text -> Res.drawable.sequo_home_dish_soap_mir
        "omo washing" in text -> Res.drawable.sequo_home_laundry_omo
        "ajax lavender" in text -> Res.drawable.sequo_home_floor_cleaner_ajax_lavender
        "sanytol disinfectant" in text -> Res.drawable.sequo_home_disinfectant_sanytol
        "ajax window" in text -> Res.drawable.sequo_home_window_cleaner_ajax
        "bathroom" in text -> Res.drawable.sequo_home_bathroom_sanytol
        "harpic" in text -> Res.drawable.sequo_home_toilet_cleaner_harpic
        "lot de 4" in text || "set of 4" in text -> Res.drawable.sequo_auto_tires_stack
        "pneu" in text || "tire" in text -> Res.drawable.sequo_auto_tire
        "roulement" in text || "bearing" in text -> Res.drawable.sequo_auto_bearing
        "demarreur" in text || "starter" in text -> Res.drawable.sequo_auto_starter
        "carrosserie" in text || "body" in text || "door" in text -> Res.drawable.sequo_auto_body_parts
        "water" in text || "eau" in text -> Res.drawable.sequo_home_dish_soap_mir
        "lampe" in text || "led" in text -> Res.drawable.sequo_home_window_cleaner_ajax
        "multiprise" in text || "socket" in text -> Res.drawable.sequo_electronics_laptop_silver
        "rangement" in text || "storage" in text -> Res.drawable.sequo_home_toilet_paper_bamboo
        "savon" in text || "papier" in text || "lessive" in text -> Res.drawable.sequo_home_laundry_omo
        else -> Res.drawable.sequo_grocery_tomatoes_cluster
    }
}
