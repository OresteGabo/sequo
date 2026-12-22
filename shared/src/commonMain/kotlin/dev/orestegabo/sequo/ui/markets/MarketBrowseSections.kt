package dev.orestegabo.sequo.ui.markets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.model.SequoShop
import dev.orestegabo.sequo.ui.catalog.CatalogItems
import dev.orestegabo.sequo.ui.catalog.CatalogLoadMore
import dev.orestegabo.sequo.ui.catalog.CatalogPageSize
import dev.orestegabo.sequo.ui.catalog.CatalogPagingState
import dev.orestegabo.sequo.ui.catalog.ShopSummaryRow
import dev.orestegabo.sequo.ui.catalog.rememberCatalogBatchSize
import dev.orestegabo.sequo.ui.components.EmptyStateVisual
import dev.orestegabo.sequo.ui.components.SequoEmptyState
import dev.orestegabo.sequo.ui.components.SequoErrorKind
import dev.orestegabo.sequo.ui.components.SequoErrorPanel
import dev.orestegabo.sequo.ui.home.FlashProductCard
import sequo.shared.generated.resources.Res
import sequo.shared.generated.resources.cart_refresh
import sequo.shared.generated.resources.shop_report_action
import sequo.shared.generated.resources.catalog_shop_unavailable
import sequo.shared.generated.resources.catalog_shop_unavailable_detail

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
    cachedShop: SequoShop,
    pager: CatalogPagingState<SequoProductListing>,
    loadShop: suspend (String) -> SequoShop?,
    loadPage: (suspend (String, Int) -> CatalogItems<SequoProductListing>)?,
    onAddProduct: (String) -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
    onReload: () -> Unit,
    reportAccountId: String?,
    reportAccessToken: suspend () -> String?,
    onSignInToReport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shopId = cachedShop.id
    val serverPaged = shopId != null && loadPage != null
    val batchSize = rememberCatalogBatchSize(shopId)
    pager.Load { offset ->
        if (shopId != null && loadPage != null) {
            loadPage(shopId, offset)
        } else {
            val shop = if (shopId == null) cachedShop else loadShop(shopId)
            val listings = shop?.products.orEmpty().map { SequoProductListing(requireNotNull(shop), it) }
            CatalogItems(listings, listings.size)
        }
    }
    val page = pager.page
    val confirmedShop = page?.items?.firstOrNull()?.shop ?: cachedShop.takeIf { shopId == null }
    when {
        page == null && pager.loading -> {
            BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return
        }
        page == null && pager.failed -> {
            SequoErrorPanel(SequoErrorKind.Server, modifier.padding(SequoDesign.ScreenGutter), onRetry = pager::loadMore)
            return
        }
        confirmedShop == null -> {
            SequoEmptyState(visual = EmptyStateVisual.Catalog, title = appText(Res.string.catalog_shop_unavailable),
                detail = appText(Res.string.catalog_shop_unavailable_detail), actionLabel = appText(Res.string.cart_refresh), onAction = onReload)
            return
        }
    }
    val french = LocalAppLanguage.current == AppLanguage.French
    val count = page?.total ?: 0
    val listings = page?.items.orEmpty()
    val visible = if (serverPaged) listings else listings.take(batchSize.intValue)
    val hasMore = if (serverPaged) page?.nextOffset != null else visible.size < listings.size
    val productCount = if (french) {
        if (count < 2) "$count produit" else "$count produits"
    } else {
        if (count == 1) "$count product" else "$count products"
    }
    val reportMerchantId = confirmedShop.id?.takeIf { it == shopId && it.isNotBlank() }
    var reportOpen by rememberSaveable(reportMerchantId, reportAccountId) { mutableStateOf(false) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(154.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = SequoDesign.ScreenGutter, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                ShopSummaryRow(
                    shop = confirmedShop.copy(openStatus = marketShopOrdersLabel(confirmedShop)),
                    showPublicDetails = true,
                )
                if (reportMerchantId != null) {
                    TextButton(onClick = {
                        if (reportAccountId == null) onSignInToReport() else reportOpen = true
                    }, modifier = Modifier.heightIn(min = SequoDesign.ControlHeight)) {
                        Icon(Icons.Outlined.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(appText(Res.string.shop_report_action))
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                MarketSectionTitle(productCount, Modifier.weight(1f))
                IconButton(onClick = onReload) {
                    Icon(Icons.Filled.Refresh, contentDescription = appText(Res.string.cart_refresh))
                }
            }
        }
        items(visible, key = { it.product.id }) { listing ->
            FlashProductCard(
                shop = listing.shop,
                product = listing.product,
                onAddProduct = onAddProduct,
                onNegotiateClick = { onProductSelected(listing) },
                onProductClick = { onProductSelected(listing) },
            )
        }
        if (hasMore) item(key = "storefront-load-more", span = { GridItemSpan(maxLineSpan) }) {
            CatalogLoadMore(
                shown = visible.size,
                total = count,
                loading = pager.loading,
                failed = pager.failed,
                onLoadMore = {
                    if (serverPaged) pager.loadMore() else batchSize.intValue += CatalogPageSize
                },
            )
        }
    }
    if (reportOpen && reportMerchantId != null && reportAccountId != null) key(reportMerchantId, reportAccountId) {
        ShopReportSheet(
            merchantId = reportMerchantId,
            shopName = confirmedShop.name,
            accessToken = reportAccessToken,
            onSignInRequested = onSignInToReport,
            onClose = { reportOpen = false },
        )
    }
}

@Composable
private fun MarketSectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
    )
}
