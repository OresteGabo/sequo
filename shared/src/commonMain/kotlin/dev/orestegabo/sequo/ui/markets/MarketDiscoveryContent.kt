package dev.orestegabo.sequo.ui.markets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.orestegabo.sequo.core.catalog.marketShopIsOpen
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.feature.settings.appCatalogText
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoShop
import dev.orestegabo.sequo.ui.catalog.CatalogProductImage
import dev.orestegabo.sequo.ui.catalog.ShopLogo
import dev.orestegabo.sequo.ui.catalog.ShopProductPhotoStack
import dev.orestegabo.sequo.ui.catalog.shopPreviewPhotos
import sequo.shared.generated.resources.Res
import sequo.shared.generated.resources.home_see_all
import sequo.shared.generated.resources.catalog_shop_not_accepting_orders
import sequo.shared.generated.resources.catalog_shop_open_orders_unavailable
import sequo.shared.generated.resources.catalog_shop_paused
import sequo.shared.generated.resources.catalog_shop_special_closure
import sequo.shared.generated.resources.catalog_shop_temporarily_closed
import sequo.shared.generated.resources.catalog_shop_scheduled_only
import sequo.shared.generated.resources.market_open_now

@Composable
internal fun MarketDiscoveryContent(
    featuredShops: List<SequoShop>,
    onBrowseShops: () -> Unit,
    onShopSelected: (SequoShop) -> Unit,
    modifier: Modifier = Modifier,
    categoryContent: @Composable () -> Unit = {},
) {
    val french = LocalAppLanguage.current == AppLanguage.French
    val heroPhotos = remember(featuredShops) {
        val storefrontPhotos = featuredShops.map { shopPreviewPhotos(it.products) }
        (storefrontPhotos.mapNotNull { it.firstOrNull() } + storefrontPhotos.flatten())
            .distinctBy { it.imageUrl }
            .take(2)
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        MarketDiscoveryHero(heroPhotos, french, onBrowseShops)
        categoryContent()
        if (featuredShops.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (french) "Boutiques à découvrir" else "Featured shops",
                        modifier = Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(onClick = onBrowseShops) {
                        Text(appText(Res.string.home_see_all))
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
                    }
                }
                featuredShops.take(3).forEach { shop ->
                    MarketStorefrontCard(shop = shop, onClick = { onShopSelected(shop) })
                }
            }
        }
    }
}

@Composable
private fun MarketDiscoveryHero(
    photos: List<SequoProduct>,
    french: Boolean,
    onBrowseShops: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val warmGreen = lerp(colors.surface, colors.primaryContainer, .68f)
    val warmCream = lerp(colors.surface, colors.tertiaryContainer, .20f)
    val largeText = LocalDensity.current.fontScale >= 1.45f
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = warmGreen,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = .14f)),
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(warmCream, warmGreen))),
        ) {
            val showCollage = !largeText && maxWidth >= 280.dp && photos.isNotEmpty()
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.LocationOn, null, Modifier.size(15.dp), tint = colors.primary)
                            Text("Lomé", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                        }
                        Text(
                            if (french) "Le marché à deux pas" else "Shop close to home",
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (showCollage) MarketHeroCollage(photos)
                }
                Button(onClick = onBrowseShops, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (french) "Voir les boutiques" else "Browse shops")
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun MarketHeroCollage(photos: List<SequoProduct>) {
    Box(Modifier.size(width = 116.dp, height = 99.dp)) {
        photos.getOrNull(1)?.let { product ->
            MarketHeroPhoto(
                product,
                Modifier.align(Alignment.TopEnd).padding(end = 4.dp).size(73.dp).rotate(11f),
            )
        }
        MarketHeroPhoto(
            photos.first(),
            Modifier.align(Alignment.BottomStart).padding(start = 4.dp).size(79.dp).rotate(-10f).zIndex(1f),
        )
    }
}

@Composable
private fun MarketHeroPhoto(product: SequoProduct, modifier: Modifier) {
    val shape = RoundedCornerShape(17.dp)
    Box(
        modifier.shadow(5.dp, shape).clip(shape).background(MaterialTheme.colorScheme.surface)
            .padding(3.dp),
    ) {
        CatalogProductImage(
            product,
            Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)),
            ContentScale.Crop,
            contentDescription = null,
        )
    }
}

@Composable
internal fun MarketStorefrontCard(
    shop: SequoShop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val french = LocalAppLanguage.current == AppLanguage.French
    val largeText = LocalDensity.current.fontScale >= 1.45f
    val photos = remember(shop.products) { shopPreviewPhotos(shop.products) }
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(21.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .60f)),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(13.dp)) {
            val compact = maxWidth < 300.dp
            if (largeText && photos.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ShopLogo(shop, Modifier.size(36.dp), showFallback = false)
                        MarketStorefrontInfo(shop, french, Modifier.weight(1f))
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ShopProductPhotoStack(photos, 40.dp)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.primary)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShopLogo(shop, Modifier.size(36.dp), showFallback = false)
                    MarketStorefrontInfo(shop, french, Modifier.weight(1f))
                    if (photos.isNotEmpty()) ShopProductPhotoStack(photos, if (compact) 36.dp else 46.dp)
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.primary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketStorefrontInfo(shop: SequoShop, french: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val location = shop.area?.trim()?.takeIf(String::isNotEmpty)
    val availability = marketShopOrdersLabel(shop)
    val rating = shop.rating?.trim()?.replace(',', '.')
        ?.takeIf { it.toDoubleOrNull()?.let { value -> value in 0.0..5.0 } == true }
        ?.let { if (french) it.replace('.', ',') else it }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            shop.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        location?.let {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocationOn, null, Modifier.size(14.dp), tint = colors.primary)
                Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (availability != null || rating != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                rating?.let {
                    val ratingLabel = if (french) "Note de $it sur 5" else "Rating $it out of 5"
                    Row(
                        modifier = Modifier.clearAndSetSemantics { contentDescription = ratingLabel },
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Star, null, Modifier.size(14.dp), tint = colors.tertiary)
                        Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
                availability?.let {
                    val statusColor = if (shop.marketShopIsOpen()) colors.primary else colors.onSurfaceVariant
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(5.dp).background(statusColor, CircleShape))
                        Text(
                            it,
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor,
                        )
                    }
                }
            }
        }
    }
}

private val ClosedShopStatuses = setOf("closed", "closed now", "fermé", "ferme")

@Composable
internal fun marketShopOrdersLabel(shop: SequoShop): String? {
    if (shop.scheduledDeliveryOnly) return appText(Res.string.catalog_shop_scheduled_only)
    when (shop.orderingStatus) {
        "PAUSED", "NOT_ACCEPTING_ORDERS" -> return appText(Res.string.catalog_shop_paused)
        "TEMPORARILY_CLOSED" -> return appText(Res.string.catalog_shop_temporarily_closed)
        "CLOSED_BY_EXCEPTION" -> return appText(Res.string.catalog_shop_special_closure)
        "OPEN" -> if (shop.canAcceptOrders == false) return appText(Res.string.catalog_shop_open_orders_unavailable)
    }
    val french = LocalAppLanguage.current == AppLanguage.French
    val status = shop.openStatus?.trim()?.takeIf(String::isNotEmpty)
    return when (shop.canAcceptOrders) {
        false -> if (status != null && status.lowercase() in ClosedShopStatuses) {
            marketAvailability(status, french)
        } else appText(Res.string.catalog_shop_not_accepting_orders)
        true -> status?.takeIf { shop.copy(canAcceptOrders = null).marketShopIsOpen() }
            ?.let { marketAvailability(it, french) } ?: appText(Res.string.market_open_now)
        null -> status?.let { marketAvailability(it, french) }
    }
}

internal fun marketAvailability(status: String, french: Boolean): String {
    val normalized = status.lowercase()
    return when {
        normalized in setOf("open", "open now", "ouvert", "ouvert maintenant") ->
            if (french) "Ouvert" else "Open now"
        normalized in ClosedShopStatuses -> if (french) "Fermé" else "Closed"
        normalized.startsWith("open until ") && french -> "Ouvert jusqu’à ${status.drop(11)}"
        normalized.startsWith("opens at ") && french -> "Ouvre à ${status.drop(9)}"
        normalized == "closing soon" && french -> "Ferme bientôt"
        normalized == "ships today" && french -> "Expédition aujourd’hui"
        else -> appCatalogText(status, if (french) AppLanguage.French else AppLanguage.English)
    }
}
