package dev.orestegabo.sequo.ui.markets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.model.SequoShop
import dev.orestegabo.sequo.ui.catalog.ShopSummaryRow
import dev.orestegabo.sequo.ui.home.FlashProductCard

@Composable
internal fun MarketRecommendations(
    products: List<SequoProductListing>,
    isWeekly: Boolean,
    onAddProduct: (String) -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
) {
    if (products.isEmpty()) return

    val french = LocalAppLanguage.current == AppLanguage.French
    val largeText = LocalDensity.current.fontScale >= 1.45f
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MarketSectionTitle(
                when {
                    isWeekly && french -> "Les plus achetés"
                    isWeekly -> "Most purchased"
                    french -> "À découvrir"
                    else -> "Discover products"
                },
            )
            if (isWeekly) {
                Text(
                    if (french) "7 derniers jours" else "Last 7 days",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cardWidth = (maxWidth * if (largeText) .74f else .51f).coerceAtMost(220.dp)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(products.take(6), key = { it.product.id }) { listing ->
                    FlashProductCard(
                        shop = listing.shop,
                        product = listing.product,
                        onAddProduct = onAddProduct,
                        onNegotiateClick = { onProductSelected(listing) },
                        onProductClick = { onProductSelected(listing) },
                        modifier = Modifier.width(cardWidth),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MarketNeighborhoods(areas: List<String>, onAreaSelected: (String) -> Unit) {
    if (areas.isEmpty()) return

    val french = LocalAppLanguage.current == AppLanguage.French
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MarketSectionTitle(if (french) "Par quartier" else "By neighborhood")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(areas, key = { it }) { area ->
                OutlinedButton(
                    onClick = { onAreaSelected(area) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp),
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(area)
                }
            }
        }
    }
}

@Composable
internal fun MarketShopCatalog(
    shop: SequoShop,
    onAddProduct: (String) -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
    modifier: Modifier = Modifier,
) {
    val french = LocalAppLanguage.current == AppLanguage.French
    val count = shop.products.size
    val productCount = if (french) {
        if (count < 2) "$count produit" else "$count produits"
    } else {
        if (count == 1) "$count product" else "$count products"
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(154.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = SequoDesign.ScreenGutter, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            ShopSummaryRow(shop.copy(openStatus = shop.openStatus?.let { marketAvailability(it, french) }))
        }
        item(span = { GridItemSpan(maxLineSpan) }) { MarketSectionTitle(productCount) }
        items(shop.products, key = { it.id }) { product ->
            FlashProductCard(
                shop = shop,
                product = product,
                onAddProduct = onAddProduct,
                onNegotiateClick = { onProductSelected(SequoProductListing(shop, product)) },
                onProductClick = { onProductSelected(SequoProductListing(shop, product)) },
            )
        }
    }
}

@Composable
private fun MarketSectionTitle(title: String) {
    Text(
        title,
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
    )
}
