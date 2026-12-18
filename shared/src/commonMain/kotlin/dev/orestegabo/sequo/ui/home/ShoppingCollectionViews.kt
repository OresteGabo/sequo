package dev.orestegabo.sequo.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.HomeShoppingCollection
import dev.orestegabo.sequo.core.catalog.HomeShoppingNeed
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.ui.catalog.CatalogLoadMore
import dev.orestegabo.sequo.ui.catalog.CatalogPageSize
import dev.orestegabo.sequo.ui.catalog.rememberCatalogBatchSize
import dev.orestegabo.sequo.ui.components.EmptyStateVisual
import dev.orestegabo.sequo.ui.components.SequoEmptyState
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.Res
import sequo.shared.generated.resources.empty_browse_all
import sequo.shared.generated.resources.home_need_back_to_school
import sequo.shared.generated.resources.home_need_cook_a_meal
import sequo.shared.generated.resources.home_need_empty_detail
import sequo.shared.generated.resources.home_need_empty_title
import sequo.shared.generated.resources.home_need_get_active
import sequo.shared.generated.resources.home_need_gifts_and_celebrations
import sequo.shared.generated.resources.home_need_set_up_home
import sequo.shared.generated.resources.home_need_welcome_baby
import sequo.shared.generated.resources.home_need_work_from_home
import sequo.shared.generated.resources.search_result_count
import sequo.shared.generated.resources.search_result_count_one

internal fun HomeShoppingNeed.titleResource(): StringResource = when (this) {
    HomeShoppingNeed.BackToSchool -> Res.string.home_need_back_to_school
    HomeShoppingNeed.SetUpHome -> Res.string.home_need_set_up_home
    HomeShoppingNeed.WorkFromHome -> Res.string.home_need_work_from_home
    HomeShoppingNeed.WelcomeBaby -> Res.string.home_need_welcome_baby
    HomeShoppingNeed.GiftsAndCelebrations -> Res.string.home_need_gifts_and_celebrations
    HomeShoppingNeed.CookAMeal -> Res.string.home_need_cook_a_meal
    HomeShoppingNeed.GetActive -> Res.string.home_need_get_active
}

@Composable
internal fun ShoppingCollectionDrawerItems(
    collections: List<HomeShoppingCollection>,
    selectedNeed: HomeShoppingNeed?,
    onCollectionSelected: (HomeShoppingNeed) -> Unit,
) {
    if (collections.isEmpty()) return

    val minimumRowHeight = (56.dp * (LocalDensity.current.fontScale / 1.4f)).coerceAtLeast(56.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        collections.forEach { collection ->
            key(collection.need) {
                NavigationDrawerItem(
                    label = {
                        Text(
                            appText(collection.need.titleResource()),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    selected = selectedNeed == collection.need,
                    onClick = { onCollectionSelected(collection.need) },
                    modifier = Modifier.heightIn(min = minimumRowHeight),
                    shape = RoundedCornerShape(14.dp),
                    icon = {
                        Icon(
                            collection.need.drawerIcon(),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                )
            }
        }
    }
}

@Composable
internal fun HomeShoppingCollectionResults(
    listings: List<SequoProductListing>,
    onAddProduct: (String) -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
    onBrowse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var batchSize by rememberCatalogBatchSize()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(154.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
        modifier = modifier.fillMaxSize(),
        state = rememberLazyGridState(),
        contentPadding = PaddingValues(SequoDesign.ScreenGutter),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (listings.isEmpty()) {
            item(key = "collection-empty", span = { GridItemSpan(maxLineSpan) }) {
                SequoEmptyState(
                    visual = EmptyStateVisual.Catalog,
                    title = appText(Res.string.home_need_empty_title),
                    detail = appText(Res.string.home_need_empty_detail),
                    actionLabel = appText(Res.string.empty_browse_all),
                    onAction = onBrowse,
                )
            }
        } else {
            item(key = "collection-count", span = { GridItemSpan(maxLineSpan) }) {
                val count = listings.size
                Text(
                    appText(if (count == 1) Res.string.search_result_count_one else Res.string.search_result_count)
                        .replace("{count}", count.toString()),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(listings.take(batchSize), key = { it.product.id }) { listing ->
                FlashProductCard(
                    shop = listing.shop,
                    product = listing.product,
                    onAddProduct = onAddProduct,
                    onNegotiateClick = { onProductSelected(listing) },
                    onProductClick = { onProductSelected(listing) },
                )
            }
            if (batchSize < listings.size) {
                item(key = "collection-load-more", span = { GridItemSpan(maxLineSpan) }) {
                    CatalogLoadMore(
                        shown = batchSize,
                        total = listings.size,
                        onLoadMore = { batchSize += CatalogPageSize },
                    )
                }
            }
        }
    }
}
