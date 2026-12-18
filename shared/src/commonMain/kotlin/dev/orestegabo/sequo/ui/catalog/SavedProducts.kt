package dev.orestegabo.sequo.ui.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.CatalogSnapshot
import dev.orestegabo.sequo.core.catalog.ProductFavorites
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.ui.components.EmptyStateVisual
import dev.orestegabo.sequo.ui.components.SequoEmptyState
import dev.orestegabo.sequo.ui.home.FlashProductCard

internal val LocalProductFavorites = staticCompositionLocalOf<ProductFavorites?> { null }

@Composable
internal fun savedProductsTitle(): String =
    if (LocalAppLanguage.current == AppLanguage.French) "Favoris" else "Favorites"

@Composable
internal fun savedProductsSubtitle(): String =
    if (LocalAppLanguage.current == AppLanguage.French) "Vos produits enregistrés" else "Your saved products"

@Composable
internal fun SavedProductsContent(
    catalog: CatalogSnapshot,
    onAddProduct: (String) -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
    onBrowse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var batchSize by rememberCatalogBatchSize()
    val offerIds = LocalProductFavorites.current?.offerIds.orEmpty()
    val products = remember(catalog, offerIds) {
        val available = catalog.products.associateBy { it.product.id }
        offerIds.toList().asReversed().mapNotNull { id ->
            val listing = available[id] ?: return@mapNotNull null
            listing.shop?.let { SequoProductListing(it, listing.product) }
        }
    }
    if (products.isEmpty()) {
        val french = LocalAppLanguage.current == AppLanguage.French
        Column(modifier.padding(SequoDesign.ScreenGutter)) {
            SequoEmptyState(
                visual = EmptyStateVisual.Catalog,
                title = if (french) "Aucun favori pour le moment" else "No favorites yet",
                detail = if (french) "Appuyez sur le cœur d’un produit pour le retrouver ici."
                    else "Tap the heart on a product to find it here later.",
                actionLabel = if (french) "Voir les marchés" else "Browse markets",
                onAction = onBrowse,
            )
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(154.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(SequoDesign.ScreenGutter),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(products.take(batchSize), key = { it.product.id }) { listing ->
            FlashProductCard(
                shop = listing.shop,
                product = listing.product,
                onAddProduct = onAddProduct,
                onNegotiateClick = { onProductSelected(listing) },
                onProductClick = { onProductSelected(listing) },
                uniformHeight = true,
            )
        }
        if (batchSize < products.size) {
            item(key = "favorites-load-more", span = { GridItemSpan(maxLineSpan) }) {
                CatalogLoadMore(
                    shown = batchSize,
                    total = products.size,
                    onLoadMore = { batchSize += CatalogPageSize },
                )
            }
        }
    }
}
