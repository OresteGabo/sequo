package dev.orestegabo.sequo.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.CatalogSnapshot
import dev.orestegabo.sequo.core.catalog.CategoryBrowseFilters
import dev.orestegabo.sequo.core.catalog.CategoryBrowseSort
import dev.orestegabo.sequo.core.catalog.categoryBrowseChoices
import dev.orestegabo.sequo.core.catalog.categoryListings
import dev.orestegabo.sequo.core.catalog.filterCategoryListings
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.appCatalogText
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.model.SequoSection
import dev.orestegabo.sequo.ui.catalog.ShopSummaryRow
import dev.orestegabo.sequo.ui.catalog.CatalogItems
import dev.orestegabo.sequo.ui.catalog.CatalogLoadMore
import dev.orestegabo.sequo.ui.catalog.CatalogPageSize
import dev.orestegabo.sequo.ui.catalog.CatalogPagingState
import dev.orestegabo.sequo.ui.catalog.rememberCatalogBatchSize
import dev.orestegabo.sequo.ui.components.EmptyStateVisual
import dev.orestegabo.sequo.ui.components.SequoEmptyState
import dev.orestegabo.sequo.ui.components.SequoErrorKind
import dev.orestegabo.sequo.ui.components.SequoErrorPanel
import kotlinx.coroutines.launch
import sequo.shared.generated.resources.*

private const val HomeCategoryItemIndex = 1

/** Keep the category and its scroll position when a product detail replaces Home. */
internal class HomeBrowseState(
    val listState: LazyListState,
    val resultsState: LazyListState,
    val railState: ScrollState,
) {
    var categoryKey by mutableStateOf<String?>(null)
    var filters by mutableStateOf(CategoryBrowseFilters())
    var sort by mutableStateOf(CategoryBrowseSort.Featured)
}

internal class HomeCategoryData {
    val featured = CatalogPagingState<SequoProductListing> { it.product.id }
    val complete = CatalogPagingState<SequoProductListing> { it.product.id }
    var detailsRequested by mutableStateOf(false)
        private set

    fun requestDetails() {
        if (detailsRequested) complete.loadMore() else detailsRequested = true
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeContent(
    catalog: CatalogSnapshot,
    browse: HomeBrowseState,
    categoryData: HomeCategoryData,
    loadCategoryPage: suspend (category: String, offset: Int) -> CatalogItems<SequoProductListing>,
    loadCompleteCategory: suspend (String) -> List<SequoProductListing>,
    onDestinationSelected: (SequoSection) -> Unit,
    onOpenMarketCategory: (String) -> Unit,
    onAddProduct: (String) -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
    categoryUsage: Map<String, Int>,
    pinnedCategoryKeys: List<String>,
    onCategoryUsed: (String) -> Unit,
    onToggleCategoryPinned: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val expandedCategory = browse.categoryKey?.takeIf { key -> catalog.categories.any { it.key == key } }
    val selectedTypeKey = expandedCategory ?: catalog.defaultCategoryKey
    val canPage = catalog.isPreview && expandedCategory != null
    val useFeaturedPages = canPage && browse.filters.activeCount == 0 && browse.sort == CategoryBrowseSort.Featured
    if (canPage) {
        val category = requireNotNull(expandedCategory)
        if (useFeaturedPages) {
            categoryData.featured.Load { offset -> loadCategoryPage(category, offset) }
        }
        if (categoryData.detailsRequested || !useFeaturedPages) {
            categoryData.complete.Load {
                val items = loadCompleteCategory(category)
                CatalogItems(items, items.size)
            }
        }
    }
    val page = categoryData.featured.page
    val complete = categoryData.complete.page
    val pending = when {
        useFeaturedPages -> categoryData.featured
        canPage -> categoryData.complete
        else -> null
    }
    val showFirstPageStatus = pending != null && pending.page == null
    val batchSize = rememberCatalogBatchSize(expandedCategory, browse.filters, browse.sort)
    // Record new usage for future visits without moving a category under the current tap.
    val usageAtEntry = remember { categoryUsage.toMap() }
    val orderedTypes = personalizedShopTypes(catalog.categories, usageAtEntry, pinnedCategoryKeys)
    val selectedType = catalog.categoryFor(selectedTypeKey)
    val scope = rememberCoroutineScope()

    fun scrollToCategory() {
        browse.resultsState.requestScrollToItem(0)
        scope.launch { browse.listState.animateScrollToItem(HomeCategoryItemIndex) }
    }

    BoxWithConstraints(modifier) {
        val columns = when {
            maxWidth >= 640.dp -> 3
            maxWidth < 350.dp -> 1
            else -> 2
        }
        val listings = remember(catalog, expandedCategory, canPage, complete) {
            if (canPage) complete?.items.orEmpty() else expandedCategory?.let(catalog::categoryListings).orEmpty()
        }
        val choices = remember(canPage, complete, listings) {
            if (canPage && complete == null) null else categoryBrowseChoices(listings)
        }
        val filtered = remember(listings, browse.filters, browse.sort) {
            filterCategoryListings(listings, browse.filters, browse.sort)
        }
        val visible = if (useFeaturedPages) page?.items.orEmpty() else filtered.take(batchSize.intValue)
        val resultCount = if (useFeaturedPages) page?.total else filtered.size.takeUnless { showFirstPageStatus }
        val rows = remember(visible, columns) { visible.chunked(columns) }
        val hasMore = if (useFeaturedPages) page?.nextOffset != null else visible.size < filtered.size
        val selectedShops = remember(catalog, selectedTypeKey, expandedCategory) {
            if (expandedCategory == null) catalog.shopsForCategory(selectedTypeKey) else emptyList()
        }
        val featuredProducts = remember(catalog, expandedCategory, selectedTypeKey, columns) {
            if (expandedCategory == null) catalog.featuredProductsFor(selectedTypeKey).take(columns) else emptyList()
        }

        val categoryControls: @Composable () -> Unit = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = SequoDesign.ScreenGutter, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MarketplaceCategorySection(
                        types = orderedTypes,
                        selectedTypeKey = selectedTypeKey,
                        pinnedCategoryKeys = pinnedCategoryKeys,
                        onTypeSelected = { key ->
                            if (browse.categoryKey != key) browse.filters = CategoryBrowseFilters()
                            browse.categoryKey = key
                            onCategoryUsed(key)
                            scrollToCategory()
                        },
                        onTogglePinned = onToggleCategoryPinned,
                        showTitle = expandedCategory == null,
                        scrollState = browse.railState,
                    )
                    if (expandedCategory != null) {
                        CategoryFilterControls(
                            choices = choices,
                            choicesFailed = canPage && categoryData.complete.failed,
                            onOpenFilters = { if (canPage) categoryData.requestDetails() },
                            filters = browse.filters,
                            sort = browse.sort,
                            onFiltersChanged = {
                                browse.filters = it
                                scrollToCategory()
                            },
                            onSortChanged = {
                                browse.sort = it
                                scrollToCategory()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        LazyColumn(
            state = browse.listState,
            contentPadding = PaddingValues(vertical = SequoDesign.SectionGap),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "promotions") {
                Box(Modifier.padding(horizontal = SequoDesign.ScreenGutter)) {
                    ProductPromoCarousel(
                        promos = catalog.promotions,
                        onAddProduct = onAddProduct,
                        onSeeAll = { onDestinationSelected(SequoSection.Markets) },
                        onProductSelected = onProductSelected,
                        onNegotiateClick = { product -> catalog.products.firstOrNull { it.product.id == product.id }?.shop?.let { onProductSelected(SequoProductListing(it, product)) } },
                    )
                }
            }
            if (expandedCategory != null) {
                item(key = "categories") {
                    // A short result list still gets the full space below the promotion carousel.
                    Column(Modifier.fillParentMaxHeight()) {
                        categoryControls()
                        CategoryResultGrid(
                            title = appCatalogText(selectedType.title, selectedType.titleFr),
                            rows = rows,
                            resultCount = resultCount,
                            columns = columns,
                            listState = browse.resultsState,
                            firstPagePending = showFirstPageStatus,
                            firstPageFailed = pending?.failed == true,
                            onRetry = { pending?.loadMore() },
                            hasFilters = browse.filters.activeCount > 0,
                            onEmptyAction = {
                                if (browse.filters.activeCount > 0) {
                                    browse.filters = CategoryBrowseFilters()
                                    scrollToCategory()
                                } else onDestinationSelected(SequoSection.Markets)
                            },
                            onAddProduct = onAddProduct,
                            onProductSelected = onProductSelected,
                            modifier = Modifier.weight(1f),
                            footer = if (hasMore && resultCount != null) {
                                {
                                    CatalogLoadMore(
                                        shown = visible.size,
                                        total = resultCount,
                                        loading = useFeaturedPages && categoryData.featured.loading,
                                        failed = useFeaturedPages && categoryData.featured.failed,
                                        onLoadMore = {
                                            if (useFeaturedPages) categoryData.featured.loadMore()
                                            else batchSize.intValue += CatalogPageSize
                                        },
                                        modifier = Modifier.padding(horizontal = SequoDesign.ScreenGutter),
                                    )
                                }
                            } else null,
                        )
                    }
                }
            } else {
                stickyHeader(key = "categories") { categoryControls() }
                item(key = "featured-products") {
                    Column(Modifier.padding(horizontal = SequoDesign.ScreenGutter)) {
                        if (featuredProducts.isEmpty()) {
                            SequoEmptyState(
                                visual = EmptyStateVisual.Catalog,
                                title = appText(Res.string.empty_filter_title),
                                detail = appText(Res.string.empty_filter_detail),
                                actionLabel = appText(Res.string.empty_browse_all),
                                onAction = { onDestinationSelected(SequoSection.Markets) },
                                compact = true,
                            )
                        } else HomeFeaturedProducts(
                            title = appText(Res.string.home_featured_products),
                            subtitle = appCatalogText(selectedType.supportLabel),
                            products = featuredProducts,
                            columns = columns,
                            onAddProduct = onAddProduct,
                            onSeeAll = { onOpenMarketCategory(selectedTypeKey) },
                            onProductSelected = onProductSelected,
                        )
                    }
                }
                if (selectedShops.isNotEmpty()) item(key = "category-shops") {
                    Column(
                        modifier = Modifier.padding(horizontal = SequoDesign.ScreenGutter),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MarketplaceSectionHeader(
                            title = appText(Res.string.home_category_shops),
                            action = appCatalogText(selectedType.supportLabel),
                            onAction = { onDestinationSelected(SequoSection.Markets) },
                        )
                        selectedShops.take(2).forEach { shop ->
                            ShopSummaryRow(shop = shop, showProductPhotos = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryResultGrid(
    title: String,
    rows: List<List<SequoProductListing>>,
    resultCount: Int?,
    columns: Int,
    listState: LazyListState,
    firstPagePending: Boolean,
    firstPageFailed: Boolean,
    onRetry: () -> Unit,
    hasFilters: Boolean,
    onEmptyAction: () -> Unit,
    onAddProduct: (String) -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
) {
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "category-summary") {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = SequoDesign.ScreenGutter),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (resultCount != null) Text(
                    title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    appText(if (resultCount == 1) Res.string.search_result_count_one else Res.string.search_result_count)
                        .replace("{count}", resultCount.toString()),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (firstPagePending) item(key = "category-page-status") {
            Box(Modifier.fillMaxWidth().padding(SequoDesign.ScreenGutter), contentAlignment = Alignment.Center) {
                if (firstPageFailed) SequoErrorPanel(SequoErrorKind.Server, onRetry = onRetry)
                else CircularProgressIndicator()
            }
        } else if (rows.isEmpty()) item(key = "category-empty") {
            Box(Modifier.padding(horizontal = SequoDesign.ScreenGutter)) {
                SequoEmptyState(
                    visual = EmptyStateVisual.Catalog,
                    title = appText(Res.string.empty_filter_title),
                    detail = appText(Res.string.empty_filter_detail),
                    actionLabel = appText(
                        if (hasFilters) Res.string.category_filter_reset else Res.string.empty_browse_all,
                    ),
                    onAction = onEmptyAction,
                    compact = true,
                )
            }
        }
        items(rows, key = { row -> "category-row-${row.first().product.id}" }) { row ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = SequoDesign.ScreenGutter),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.forEach { listing ->
                    FlashProductCard(
                        shop = listing.shop,
                        product = listing.product,
                        onAddProduct = onAddProduct,
                        onNegotiateClick = { onProductSelected(listing) },
                        onProductClick = { onProductSelected(listing) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (footer != null) item(key = "category-load-more") { footer() }
    }
}
