package dev.orestegabo.sequo.ui.home

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.data.*
import dev.orestegabo.sequo.domain.*
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.feature.settings.appCatalogText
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
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import sequo.shared.generated.resources.*

@Composable
internal fun LomeRouteCard() {
    SequoCard(shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(appText(Res.string.home_today_route), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(appText(Res.string.home_fees_visible), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                RouteStop("Tokoin", true, Modifier.weight(1f))
                RouteStop("Assigame", true, Modifier.weight(1f))
                RouteStop("Be", false, Modifier.weight(1f))
                RouteStop("Akodessewa", false, Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun RouteStop(label: String, active: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(
            modifier = Modifier
                .height(6.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (active) 0.82f else 0.52f), maxLines = 1)
    }
}

@Composable
internal fun SequoHeroCard(
    eyebrow: String,
    title: String,
    body: String,
    primaryLabel: String,
    secondaryLabel: String,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit,
) {
    SequoCard(shape = RoundedCornerShape(32.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            SequoSecondary.copy(alpha = 0.20f),
                            SequoAccent.copy(alpha = 0.16f),
                            SequoPrimary.copy(alpha = 0.08f),
                            Color.Transparent,
                        ),
                    ),
                )
                .padding(20.dp),
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(SequoSecondary.copy(alpha = 0.12f), radius = size.minDimension * 0.42f, center = Offset(size.width * 0.92f, size.height * 0.06f))
                drawCircle(SequoPrimary.copy(alpha = 0.10f), radius = size.minDimension * 0.30f, center = Offset(size.width * 0.10f, size.height * 0.84f))
            }
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)),
                        ) {
                            Text(
                                eyebrow,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            body,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                        )
                    }
                    Surface(
                        modifier = Modifier.padding(start = 12.dp),
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
                        border = BorderStroke(1.dp, SequoSecondary.copy(alpha = 0.22f)),
                    ) {
                        Box(modifier = Modifier.padding(16.dp), contentAlignment = Alignment.Center) {
                            SequoMonogram("SQ", SequoSecondary, Modifier.size(42.dp))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetaPill(appText(Res.string.home_nearby_fee), SequoPrimary)
                    MetaPill(appText(Res.string.home_product_view), SequoAccent)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SequoPrimaryButton(primaryLabel, onPrimary, Modifier.weight(1f))
                    SequoSecondaryButton(secondaryLabel, onSecondary, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun SequoMetricRow(
    leftValue: String,
    leftLabel: String,
    rightValue: String,
    rightLabel: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricCard(leftValue, leftLabel, Modifier.weight(1f))
        MetricCard(rightValue, rightLabel, Modifier.weight(1f))
    }
}

@Composable
internal fun MetricCard(value: String, label: String, modifier: Modifier = Modifier) {
    SequoCard(modifier = modifier, shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.64f))
        }
    }
}

@Composable
internal fun HomeSignalRow() {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HomeSignalPill(Icons.Filled.PhotoCamera, appText(Res.string.home_product_view), SequoPrimary, Modifier.weight(1f))
        HomeSignalPill(Icons.Filled.Payments, "Yas/Moov", SequoSecondary, Modifier.weight(1f))
        HomeSignalPill(Icons.Filled.CheckCircle, appText(Res.string.home_relay_72h), SequoAccent, Modifier.weight(1f))
    }
}

@Composable
internal fun HomeSignalPill(icon: ImageVector, label: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(16.dp),
        color = color.copy(alpha = 0.13f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.18f)),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(17.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun HomeFeaturedProducts(
    title: String,
    subtitle: String,
    products: List<Pair<SequoShop, SequoProduct>>,
    columns: Int,
    onAddProduct: (String) -> Unit,
    onSeeAll: () -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = onSeeAll) { Text(appText(Res.string.home_see_all)) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            products.forEach { (shop, product) ->
                val listing = SequoProductListing(shop, product)
                FlashProductCard(
                    shop = shop,
                    product = product,
                    onAddProduct = onAddProduct,
                    onNegotiateClick = { onProductSelected(listing) },
                    onProductClick = { onProductSelected(listing) },
                    modifier = Modifier.weight(1f),
                )
            }
            repeat(columns - products.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun FlashProductCard(
    shop: SequoShop,
    product: SequoProduct,
    onAddProduct: (String) -> Unit,
    onNegotiateClick: () -> Unit = {},
    onProductClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    uniformHeight: Boolean = false,
) {
    val hasOptions = product.customizations.isNotEmpty()
    val favorites = LocalProductFavorites.current
    val favorite = favorites?.offerIds?.contains(product.id) == true
    val scope = rememberCoroutineScope()
    val french = LocalAppLanguage.current == AppLanguage.French
    val addLabel = appText(if (hasOptions) Res.string.home_choose_options else Res.string.home_add)
    val fontScale = LocalDensity.current.fontScale
    val colors = MaterialTheme.colorScheme
    var showPhotoActions by remember(product.id) { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().combinedClickable(
                role = Role.Button,
                onClick = onProductClick,
                onLongClickLabel = if (french) "Options de la photo" else "Photo options",
                onLongClick = { showPhotoActions = true },
            ),
        ) {
            val photoHeight = maxWidth * 0.92f
            val photoFrame = if (uniformHeight) Modifier.height(photoHeight) else Modifier.heightIn(min = photoHeight)
            val stackFooter = maxWidth < (138 * fontScale).dp
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().then(photoFrame)) {
                    CatalogProductImage(product, Modifier.matchParentSize(), ContentScale.Crop, contentDescription = null)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            ListingShopRating(shop, french)
                            if (product.hasDiscount || product.isCameraVerified) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    ProductDiscountBadge(product, compact = true)
                                    if (product.isCameraVerified) {
                                        Surface(shape = CircleShape, color = colors.surface) {
                                            PhotoAuthenticityBadge(product, compact = true)
                                        }
                                    }
                                }
                            }
                        }
                        if (favorites != null && product.id.isNotBlank()) {
                            val favoriteLabel = if (favorite) {
                                if (french) "Retirer des favoris" else "Remove from favorites"
                            } else {
                                if (french) "Ajouter aux favoris" else "Add to favorites"
                            }
                            IconToggleButton(
                                checked = favorite,
                                onCheckedChange = { scope.launch { favorites.toggle(product.id) } },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Box(
                                    modifier = Modifier.size(34.dp).background(colors.surface, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        if (favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        contentDescription = "$favoriteLabel · ${product.name}",
                                        modifier = Modifier.size(18.dp),
                                        tint = if (favorite) colors.primary else colors.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
                ListingProductFooter(
                    shop = shop,
                    product = product,
                    stackFooter = stackFooter,
                    uniformHeight = uniformHeight,
                    addLabel = addLabel,
                    onAddClick = { if (product.needsDetailsBeforeAdding) onProductClick() else onAddProduct(product.id) },
                    onNegotiateClick = onNegotiateClick,
                )
            }
        }
    }

    if (showPhotoActions) {
        ProductPhotoActionDialog(product, onDismiss = { showPhotoActions = false })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListingProductFooter(
    shop: SequoShop,
    product: SequoProduct,
    stackFooter: Boolean,
    uniformHeight: Boolean,
    addLabel: String,
    onAddClick: () -> Unit,
    onNegotiateClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val titleLines = if (uniformHeight) 2 else 1
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(start = 11.dp, top = 9.dp, end = 4.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End),
    ) {
        Column(
            modifier = (if (stackFooter) Modifier.fillMaxWidth() else Modifier.weight(1f))
                .align(Alignment.Bottom),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                product.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                minLines = titleLines,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                shop.name,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ListingPriceChip(product, onNegotiateClick, uniformHeight)
        }
        if (product.availableForPurchase) {
            IconButton(onClick = onAddClick, modifier = Modifier.size(48.dp).align(Alignment.Bottom)) {
                Box(
                    modifier = Modifier.size(34.dp).background(colors.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = "$addLabel ${product.name}",
                        modifier = Modifier.size(19.dp),
                        tint = colors.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun ListingShopRating(shop: SequoShop, french: Boolean) {
    val score = shop.rating?.trim()?.takeIf { it.replace(',', '.').toDoubleOrNull()?.let { score -> score in 0.0..5.0 } == true } ?: return
    val rating = if (french) score.replace('.', ',') else score.replace(',', '.')
    val label = if (french) "Note de la boutique ${shop.name}, $rating sur 5" else "Shop rating for ${shop.name}, $rating out of 5"

    Surface(
        modifier = Modifier.clearAndSetSemantics { contentDescription = label },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
            Text(
                if (french) "$rating · boutique" else "$rating · shop",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun ListingPriceChip(product: SequoProduct, onNegotiateClick: () -> Unit, uniformHeight: Boolean) {
    if (!product.availableForPurchase) {
        ProductAvailabilityLabel(product)
        if (!product.isNegotiable) return
    }
    val price = if (product.hasKnownPrice) formatProductPrice(product) else appText(Res.string.home_price_unavailable)
    val priceStyle = MaterialTheme.typography.labelLarge
    val minimumHeight = when {
        uniformHeight -> with(LocalDensity.current) { priceStyle.lineHeight.toDp() * 2 }.coerceAtLeast(48.dp)
        product.isNegotiable -> 48.dp
        else -> 0.dp
    }
    val interaction = if (product.isNegotiable) {
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(
            onClickLabel = appText(Res.string.home_make_offer) + " " + product.name,
            role = Role.Button,
            onClick = onNegotiateClick,
        )
    } else Modifier
    Row(
        modifier = Modifier.heightIn(min = minimumHeight).then(interaction),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (product.isNegotiable) {
            Icon(
                Icons.Filled.LocalOffer,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = price,
            color = MaterialTheme.colorScheme.primary,
            style = priceStyle,
            fontWeight = FontWeight.Bold,
            maxLines = if (uniformHeight) 2 else Int.MAX_VALUE,
            overflow = if (uniformHeight) TextOverflow.Ellipsis else TextOverflow.Clip,
        )
    }
}


internal fun productVisualIcon(product: SequoProduct): ImageVector =
    when {
        product.label.contains("Food", ignoreCase = true) || product.label.contains("Hot", ignoreCase = true) -> Icons.Filled.LocalDining
        product.label.contains("Fresh", ignoreCase = true) -> Icons.Filled.Storefront
        product.label.contains("Auto", ignoreCase = true) -> Icons.Filled.Build
        product.label.contains("Care", ignoreCase = true) -> Icons.Filled.MedicalServices
        product.label.contains("Bargain", ignoreCase = true) -> Icons.Filled.LocalOffer
        product.name.contains("charger", ignoreCase = true) || product.name.contains("case", ignoreCase = true) -> Icons.Filled.PhoneAndroid
        else -> Icons.Filled.ShoppingBasket
    }

@Composable
internal fun SequoIntroCard(eyebrow: String, title: String, subtitle: String) {
    SequoCard(shape = RoundedCornerShape(24.dp)) {
        Box(modifier = Modifier.fillMaxWidth()) {
            SequoMonogram(
                text = "SQ",
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 14.dp, end = 12.dp)
                    .size(72.dp),
            )
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(eyebrow, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.76f))
                }
            }
        }
    }
}
