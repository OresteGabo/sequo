package dev.orestegabo.sequo.ui.markets

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import dev.orestegabo.sequo.core.catalog.CatalogSnapshot
import dev.orestegabo.sequo.core.catalog.MarketShopDirectorySort
import dev.orestegabo.sequo.core.catalog.WeeklyMarketRanking
import dev.orestegabo.sequo.core.catalog.marketDiscovery
import dev.orestegabo.sequo.core.catalog.marketShopDirectory
import dev.orestegabo.sequo.data.productSubcategoryKey
import dev.orestegabo.sequo.data.productSubcategoriesFor
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.feature.settings.appCatalogText
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.baseDelivery
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.model.SequoShop
import dev.orestegabo.sequo.ui.catalog.CatalogLoadMore
import dev.orestegabo.sequo.ui.catalog.CatalogPageSize
import dev.orestegabo.sequo.ui.catalog.SequoShopCard
import dev.orestegabo.sequo.ui.catalog.rememberCatalogBatchSize
import dev.orestegabo.sequo.ui.components.CatalogFilterMenu
import dev.orestegabo.sequo.ui.components.EmptyStateVisual
import dev.orestegabo.sequo.ui.components.SequoEmptyState
import sequo.shared.generated.resources.*

internal sealed interface MarketPage {
    data object Discovery : MarketPage
    data class Directory(val area: String? = null) : MarketPage
    data class Shop(val shopKey: String, val directory: Directory?) : MarketPage
}

internal val SequoShop.marketKey: String
    get() = id ?: products.firstNotNullOfOrNull { it.merchantId } ?: "$name|${area.orEmpty()}"

private fun List<SequoShop>.marketAreas(): List<String> =
    mapNotNull { it.area?.trim()?.takeIf(String::isNotBlank) }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

@Composable
internal fun marketDirectoryTitle(): String =
    if (LocalAppLanguage.current == AppLanguage.French) "Toutes les boutiques" else "All shops"

@Composable
internal fun MarketsContent(
    catalog: CatalogSnapshot,
    selectedTypeKey: String,
    browseMode: CatalogBrowseMode,
    ranking: WeeklyMarketRanking?,
    categoryScroll: ScrollState,
    onBrowseShops: (String?) -> Unit,
    onShopSelected: (SequoShop) -> Unit,
    onCategorySelected: (String) -> Unit,
    onResetFilters: () -> Unit,
    onRefreshCatalog: () -> Unit,
    onAddProduct: (String) -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
) {
    if (catalog.products.isEmpty()) {
        SequoEmptyState(
            visual = EmptyStateVisual.Catalog,
            title = appText(Res.string.empty_catalog_title), detail = appText(Res.string.empty_catalog_detail),
            actionLabel = appText(Res.string.cart_refresh), onAction = onRefreshCatalog,
        )
        return
    }
    if (selectedTypeKey.isBlank() && browseMode == CatalogBrowseMode.All) {
        val discovery = remember(catalog, ranking) { catalog.marketDiscovery(ranking) }
        val weekly = discovery.weeklyProducts.take(6).map { it.listing }
        MarketDiscoveryContent(
            featuredShops = discovery.featuredShops,
            onBrowseShops = { onBrowseShops(null) },
            onShopSelected = onShopSelected,
            categoryContent = { MarketCategoryRail(catalog, selectedTypeKey, categoryScroll, onCategorySelected) },
        )
        MarketRecommendations(
            products = weekly.ifEmpty { discovery.discoverableProducts },
            isWeekly = weekly.isNotEmpty(),
            onAddProduct = onAddProduct,
            onProductSelected = onProductSelected,
        )
        MarketNeighborhoods(remember(catalog.shops) { catalog.shops.marketAreas() }) { area ->
            onBrowseShops(area)
        }
        return
    }

    var selectedArea by remember { mutableStateOf("All Lome") }
    var selectedSubcategory by remember { mutableStateOf("All") }
    var selectedSort by remember { mutableStateOf("Nearby") }
    var areaFiltersExpanded by remember { mutableStateOf(false) }
    var subcategoryFiltersExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(selectedTypeKey, browseMode) {
        selectedSubcategory = "All"
        selectedArea = "All Lome"
        selectedSort = "Nearby"
        areaFiltersExpanded = false
        subcategoryFiltersExpanded = false
    }

    val selectedType = catalog.categoryFor(selectedTypeKey)
    val shopsByType = catalog.browseShops(selectedTypeKey, browseMode)
    val subcategories = productSubcategoriesFor(shopsByType.flatMap { it.products })
    val areaShops = if (selectedArea == "All Lome") {
        shopsByType
    } else {
        shopsByType.filter { shop ->
            shop.area?.contains(selectedArea) == true || shop.name.contains(selectedArea)
        }
    }
    val filteredShops = areaShops.filter { shop ->
        selectedSubcategory == "All" || shop.products.any { product ->
            productSubcategoryKey(product).equals(selectedSubcategory, ignoreCase = true)
        }
    }
    val visibleShops = when (selectedSort) {
        "Fastest" -> filteredShops.sortedBy { it.etaSortRank() }
        "Rating" -> filteredShops.sortedByDescending { it.rating?.toDoubleOrNull() ?: Double.NEGATIVE_INFINITY }
        "Delivery" -> filteredShops.sortedBy { it.distanceKm?.let(::baseDelivery) ?: Int.MAX_VALUE }
        else -> filteredShops.sortedBy { it.distanceKm ?: Double.POSITIVE_INFINITY }
    }
    val batchSize = rememberCatalogBatchSize(selectedTypeKey, browseMode, selectedArea, selectedSubcategory, selectedSort)
    val visibleBatch = visibleShops.take(batchSize.intValue)

    MarketCategoryRail(catalog, selectedTypeKey, categoryScroll, onCategorySelected)
    MarketSortBar(
        categoryTitle = if (selectedTypeKey.isBlank()) appText(Res.string.browse_all_categories) else appCatalogText(selectedType.title, selectedType.titleFr),
        visibleCount = visibleShops.size,
        selectedSort = selectedSort,
        onSortSelected = { selectedSort = it },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CatalogFilterMenu(
            title = appText(Res.string.browse_product_type),
            categories = listOf("All") + subcategories.map { it.key },
            labels = subcategories.associate { it.key to appCatalogText(it.title, it.titleFr) },
            selectedCategory = selectedSubcategory,
            onCategorySelected = { selectedSubcategory = it },
            expanded = subcategoryFiltersExpanded,
            onExpandedChange = { subcategoryFiltersExpanded = it; areaFiltersExpanded = false },
            modifier = Modifier.weight(1f),
        )
        CatalogFilterMenu(
            title = appText(Res.string.browse_shop_area),
            categories = listOf(
                "All Lome", "Tokoin", "Assigame", "Hedzranawoe", "Akodessewa",
                "Agbalepedo", "Be-Kpota", "Baguida", "Adidogome", "Nyekonakpoe",
                "Agoe", "Ablogame", "Kodjoviakope", "Be",
            ),
            selectedCategory = selectedArea,
            onCategorySelected = { selectedArea = it },
            expanded = areaFiltersExpanded,
            onExpandedChange = { areaFiltersExpanded = it; subcategoryFiltersExpanded = false },
            modifier = Modifier.weight(1f),
            icon = Icons.Filled.LocationOn,
        )
    }
    if (visibleShops.isEmpty()) {
        val title = when (browseMode) {
            CatalogBrowseMode.Offers -> Res.string.empty_offers_title
            CatalogBrowseMode.Negotiable -> Res.string.empty_negotiable_title
            CatalogBrowseMode.Nearby -> Res.string.empty_nearby_title
            CatalogBrowseMode.All -> Res.string.empty_filter_title
        }
        val detail = when (browseMode) {
            CatalogBrowseMode.Offers -> Res.string.empty_offers_detail
            CatalogBrowseMode.Negotiable -> Res.string.empty_negotiable_detail
            CatalogBrowseMode.Nearby -> Res.string.empty_nearby_detail
            CatalogBrowseMode.All -> Res.string.empty_filter_detail
        }
        SequoEmptyState(
            visual = EmptyStateVisual.Search,
            compact = true,
            title = appText(title), detail = appText(detail),
            actionLabel = appText(Res.string.empty_browse_all),
            onAction = {
                selectedArea = "All Lome"
                selectedSubcategory = "All"
                selectedSort = "Nearby"
                onResetFilters()
            },
        )
    }
    visibleBatch.forEach { shop ->
        SequoShopCard(
            shop = shop,
            selectedSubcategory = selectedSubcategory.takeUnless { it == "All" },
            onAddProduct = onAddProduct,
            onProductSelected = { product -> onProductSelected(SequoProductListing(shop, product)) },
            onNegotiateClick = { product -> onProductSelected(SequoProductListing(shop, product)) },
        )
    }
    CatalogLoadMore(visibleBatch.size, visibleShops.size, onLoadMore = { batchSize.intValue += CatalogPageSize })
}

@Composable
private fun MarketCategoryRail(
    catalog: CatalogSnapshot,
    selectedTypeKey: String,
    categoryScroll: ScrollState,
    onCategorySelected: (String) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(categoryScroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = selectedTypeKey.isBlank(), onClick = { onCategorySelected("") }, label = { Text(appText(Res.string.browse_all_categories)) })
        catalog.categories.forEach { category ->
            FilterChip(selected = selectedTypeKey == category.key, onClick = { onCategorySelected(category.key) },
                label = { Text(appCatalogText(category.title, category.titleFr)) })
        }
    }
}

@Composable
internal fun MarketShopDirectory(
    catalog: CatalogSnapshot,
    initialArea: String?,
    onRefresh: () -> Unit,
    onShopSelected: (SequoShop) -> Unit,
    modifier: Modifier = Modifier,
) {
    var area by rememberSaveable { mutableStateOf(initialArea) }
    var categoryKey by rememberSaveable { mutableStateOf<String?>(null) }
    var onlyOpen by rememberSaveable { mutableStateOf(false) }
    var sortName by rememberSaveable { mutableStateOf(MarketShopDirectorySort.Name.name) }
    var areaMenuOpen by remember { mutableStateOf(false) }
    var categoryMenuOpen by remember { mutableStateOf(false) }
    val sort = MarketShopDirectorySort.valueOf(sortName)
    val listState = rememberLazyListState()
    val areas = remember(catalog.shops) { catalog.shops.marketAreas() }
    val directory = remember(catalog, area, categoryKey, onlyOpen, sort) {
        catalog.marketShopDirectory(area, categoryKey, onlyOpen, sort)
    }
    val allCategoriesLabel = appText(Res.string.browse_all_categories)
    val categoryLabels = directory.categories.associate { it.key to appCatalogText(it.title, it.titleFr) } +
        ("" to allCategoriesLabel)
    val allAreasLabel = appText(Res.string.market_all_areas)
    val visible = directory.shops
    val batchSize = rememberCatalogBatchSize(area, categoryKey, onlyOpen, sort)
    val visibleBatch = visible.take(batchSize.intValue)
    val hasFilters = area != null || categoryKey != null || onlyOpen
    val resetFilters = {
        area = null
        categoryKey = null
        onlyOpen = false
        listState.requestScrollToItem(0)
    }

    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(horizontal = SequoDesign.ScreenGutter, vertical = SequoDesign.SectionGap),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val countLabel = appText(if (visible.size == 1) Res.string.browse_shop_one else Res.string.browse_shops_count)
                    Text(
                        "${visible.size} $countLabel",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    MarketDirectorySortMenu(sort) {
                        sortName = it.name
                        listState.requestScrollToItem(0)
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Filled.Refresh, contentDescription = appText(Res.string.cart_refresh))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (areas.isNotEmpty()) CatalogFilterMenu(
                        title = appText(Res.string.browse_shop_area),
                        categories = listOf("") + areas,
                        selectedCategory = area.orEmpty(),
                        onCategorySelected = {
                            area = it.ifBlank { null }
                            listState.requestScrollToItem(0)
                        },
                        expanded = areaMenuOpen,
                        onExpandedChange = { areaMenuOpen = it },
                        modifier = Modifier.weight(1f),
                        icon = Icons.Filled.LocationOn,
                        labels = mapOf("" to allAreasLabel),
                    )
                    if (directory.categories.isNotEmpty()) CatalogFilterMenu(
                        title = appText(Res.string.market_shop_category),
                        categories = listOf("") + directory.categories.map { it.key },
                        selectedCategory = categoryKey.orEmpty(),
                        onCategorySelected = {
                            categoryKey = it.ifBlank { null }
                            listState.requestScrollToItem(0)
                        },
                        expanded = categoryMenuOpen,
                        onExpandedChange = { categoryMenuOpen = it },
                        modifier = Modifier.weight(1f),
                        labels = categoryLabels,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = onlyOpen,
                        onClick = {
                            onlyOpen = !onlyOpen
                            listState.requestScrollToItem(0)
                        },
                        label = { Text(appText(Res.string.market_open_now)) },
                    )
                    if (hasFilters) TextButton(onClick = resetFilters) {
                        Text(appText(Res.string.category_filter_reset))
                    }
                }
            }
        }
        if (visible.isEmpty()) item {
            SequoEmptyState(
                visual = EmptyStateVisual.Search,
                compact = true,
                title = appText(if (hasFilters) Res.string.empty_filter_title else Res.string.empty_catalog_title),
                detail = appText(if (hasFilters) Res.string.empty_filter_detail else Res.string.empty_catalog_detail),
                actionLabel = if (hasFilters) appText(Res.string.category_filter_reset) else null,
                onAction = if (hasFilters) resetFilters else null,
            )
        }
        items(visibleBatch, key = { shop -> shop.marketKey }) { shop ->
            MarketStorefrontCard(shop = shop, onClick = { onShopSelected(shop) })
        }
        if (visibleBatch.size < visible.size) item(key = "directory-load-more") {
            CatalogLoadMore(visibleBatch.size, visible.size, onLoadMore = { batchSize.intValue += CatalogPageSize })
        }
    }
}

@Composable
private fun MarketDirectorySortMenu(
    selectedSort: MarketShopDirectorySort,
    onSortSelected: (MarketShopDirectorySort) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(appText(Res.string.category_sort_action))
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            MarketShopDirectorySort.entries.forEach { sort ->
                val label: StringResource = when (sort) {
                    MarketShopDirectorySort.Name -> Res.string.category_sort_name
                    MarketShopDirectorySort.TopRated -> Res.string.category_sort_rating
                    MarketShopDirectorySort.Nearest -> Res.string.search_sort_nearest
                }
                DropdownMenuItem(
                    text = { Text(appText(label)) },
                    trailingIcon = { if (sort == selectedSort) Icon(Icons.Filled.Check, null) },
                    onClick = {
                        onSortSelected(sort)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun MarketSortBar(
    categoryTitle: String,
    visibleCount: Int,
    selectedSort: String,
    onSortSelected: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(categoryTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$visibleCount ${appText(if (visibleCount == 1) Res.string.browse_shop_one else Res.string.browse_shops_count)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            TextButton(onClick = { expanded = true }) {
                Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(appCatalogText(selectedSort))
                Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp))
            }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                listOf("Nearby", "Fastest", "Rating", "Delivery").forEach { sort ->
                    DropdownMenuItem(text = { Text(appCatalogText(sort)) },
                        trailingIcon = { if (sort == selectedSort) Icon(Icons.Filled.Check, null) },
                        onClick = { onSortSelected(sort); expanded = false })
                }
            }
        }
    }
}

private fun SequoShop.etaSortRank(): Int =
    when {
        eta == null -> Int.MAX_VALUE
        eta.contains("min", ignoreCase = true) -> eta.filter { it.isDigit() }.toIntOrNull() ?: 999
        eta.contains("today", ignoreCase = true) -> 240
        eta.contains("tomorrow", ignoreCase = true) -> 1440
        else -> 999
    }
