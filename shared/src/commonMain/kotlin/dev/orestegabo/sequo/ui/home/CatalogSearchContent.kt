package dev.orestegabo.sequo.ui.home

import dev.orestegabo.sequo.ui.components.SequoEmptyState
import dev.orestegabo.sequo.ui.components.EmptyStateVisual
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import dev.orestegabo.sequo.core.catalog.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.appCatalogText
import dev.orestegabo.sequo.feature.settings.appText
import sequo.shared.generated.resources.*
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.model.SequoProductLibraryItem
import dev.orestegabo.sequo.ui.catalog.CatalogLoadMore
import dev.orestegabo.sequo.ui.catalog.CatalogPageSize
import dev.orestegabo.sequo.ui.catalog.exactPackUnitSummary
import dev.orestegabo.sequo.ui.catalog.rememberCatalogBatchSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogSearchContent(
    query: String, catalog: CatalogSnapshot?, loading: Boolean, failed: Boolean,
    onReload: () -> Unit, onAddProduct: (String) -> Unit,
    loadOffersByReference: suspend (String) -> List<SequoProductListing>,
    loadPublishedPacks: suspend (String) -> List<SequoProductLibraryItem>,
    onComparePack: (SequoProductLibraryItem) -> Unit,
    onProductSelected: (SequoProductListing) -> Unit,
    onClearQuery: () -> Unit,
    onBrowse: () -> Unit,
) {
    val french = LocalAppLanguage.current == AppLanguage.French
    var filter by remember { mutableStateOf(SearchOfferFilter.All) }
    var sort by remember { mutableStateOf(SearchResultSort.Relevance) }
    var sortMenu by remember { mutableStateOf(false) }
    val reference = remember(query) { catalogPublicReference(query) }
    var referenceMatches by remember(reference) { mutableStateOf<List<SequoProductListing>?>(null) }
    var referenceFailed by remember(reference) { mutableStateOf(false) }
    var referenceRetry by remember(reference) { mutableStateOf(0) }
    val packQuery = query.trim().takeIf { reference == null && filter == SearchOfferFilter.All && it.length >= 2 }
    var publishedPacks by remember(packQuery) { mutableStateOf<List<SequoProductLibraryItem>>(emptyList()) }
    val findPacks by rememberUpdatedState(loadPublishedPacks)
    LaunchedEffect(packQuery) {
        if (packQuery == null) return@LaunchedEffect
        delay(300)
        publishedPacks = try {
            findPacks(packQuery)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Seller search is still usable if the supplementary Product Library call fails.
            emptyList()
        }
    }
    LaunchedEffect(reference, referenceRetry) {
        if (reference == null) return@LaunchedEffect
        try {
            referenceMatches = loadOffersByReference(reference)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            referenceFailed = true
        }
    }
    val searching = if (reference == null) loading else referenceMatches == null && !referenceFailed
    val searchFailed = if (reference == null) failed || catalog == null else referenceFailed
    val rawMatches = if (reference != null) referenceMatches.orEmpty()
        else remember(catalog, query) { catalog?.searchProducts(query).orEmpty() }
    val hasDistances = rawMatches.any { it.searchDistance() != null }
    val effectiveSort = if (sort == SearchResultSort.Nearest && !hasDistances) SearchResultSort.Relevance else sort
    val matches = remember(rawMatches, query, filter, effectiveSort) { rawMatches.refineSearchResults(query, filter, effectiveSort) }
    var batchSize by rememberCatalogBatchSize(query, filter, effectiveSort)
    if (publishedPacks.isNotEmpty()) {
        PublishedPackSearchResults(publishedPacks, onComparePack)
    }
    if (!searching && !searchFailed && rawMatches.isNotEmpty()) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SearchOfferFilter.entries.forEachIndexed { index, option ->
                SegmentedButton(selected = filter == option, onClick = { filter = option },
                    shape = SegmentedButtonDefaults.itemShape(index, SearchOfferFilter.entries.size), icon = {}) {
                    Text(appText(option.label()), maxLines = 1)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(appText(if (matches.size == 1) Res.string.search_result_count_one else Res.string.search_result_count).replace("{count}", matches.size.toString()),
                modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box {
                TextButton(onClick = { sortMenu = true }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(appText(effectiveSort.label()))
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    SearchResultSort.entries.filter { it != SearchResultSort.Nearest || hasDistances }.forEach { option ->
                        DropdownMenuItem(text = { Text(appText(option.label())) },
                            onClick = { sort = option; sortMenu = false },
                            trailingIcon = { if (effectiveSort == option) Text("✓") })
                    }
                }
            }
        }
    }
    when {
        searching -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp))
            Text(if (french) "Chargement du catalogue…" else "Loading the catalog…")
        }
        searchFailed -> {
            SearchMessage(if (french) "Catalogue indisponible" else "Catalog unavailable",
                if (french) "Actualisez pour rechercher les produits disponibles." else "Refresh to search available products.")
            OutlinedButton(onClick = {
                if (reference == null) onReload() else {
                    referenceMatches = null
                    referenceFailed = false
                    referenceRetry++
                }
            }) { Text(appText(Res.string.cart_refresh)) }
        }
        matches.isEmpty() && publishedPacks.isNotEmpty() -> Unit
        reference == null && catalog?.products?.isEmpty() == true -> SequoEmptyState(
            visual = EmptyStateVisual.Catalog,
            title = appText(Res.string.empty_catalog_title), detail = appText(Res.string.empty_catalog_detail),
            actionLabel = appText(Res.string.cart_refresh), onAction = onReload,
        )
        query.isBlank() -> SequoEmptyState(
            visual = EmptyStateVisual.Search,
            compact = true,
            title = appText(Res.string.empty_search_title), detail = appText(Res.string.empty_search_detail),
            actionLabel = appText(Res.string.empty_explore), onAction = onBrowse,
        )
        matches.isEmpty() && rawMatches.isNotEmpty() -> SequoEmptyState(
            visual = EmptyStateVisual.Search, compact = true,
            title = appText(Res.string.search_filtered_empty_title), detail = appText(Res.string.search_filtered_empty_detail),
            actionLabel = appText(Res.string.search_reset_filters), onAction = { filter = SearchOfferFilter.All },
        )
        matches.isEmpty() -> SequoEmptyState(
            visual = EmptyStateVisual.Search,
            compact = true,
            title = appText(Res.string.empty_search_none_title), detail = appText(Res.string.empty_search_none_detail),
            actionLabel = appText(Res.string.empty_clear_search), onAction = onClearQuery,
            secondaryLabel = appText(Res.string.empty_explore), onSecondaryAction = onBrowse,
        )
        else -> {
            // Global price/distance order must not be rearranged by cross-shop family grouping.
            val groups = remember(matches, effectiveSort) {
                if (effectiveSort == SearchResultSort.Relevance) matches.sharedProductGroups() else listOf(matches)
            }
            var remaining = batchSize
            for (group in groups) {
                if (remaining == 0) break
                val visibleGroup = group.take(remaining)
                remaining -= visibleGroup.size
                val shops = group.map { it.product.merchantId ?: it.shop.name }.distinct().size
                if (shops > 1 && group.first().product.productReference != null && group.all { it.product.productReference?.id == group.first().product.productReference?.id }) {
                    Text(group.first().product.productReference!!.name + " · " + shops + if (french) " boutiques" else " shops",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                visibleGroup.chunked(2).forEach { row ->
                    key(row.first().product.id) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { listing ->
                                FlashProductCard(
                                    shop = listing.shop, product = listing.product,
                                    onAddProduct = onAddProduct,
                                    onNegotiateClick = { onProductSelected(listing) },
                                    onProductClick = { onProductSelected(listing) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            CatalogLoadMore(
                shown = batchSize.coerceAtMost(matches.size),
                total = matches.size,
                onLoadMore = { batchSize += CatalogPageSize },
            )
        }
    }
}

@Composable
private fun PublishedPackSearchResults(items: List<SequoProductLibraryItem>, onComparePack: (SequoProductLibraryItem) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(appText(Res.string.catalog_search_published_packs), style = MaterialTheme.typography.titleMedium)
        items.forEach { pack ->
            val name = appCatalogText(pack.name, pack.nameFr)
            val brand = pack.brand?.takeUnless { name.contains(it, ignoreCase = true) }
            val variant = pack.variant?.takeUnless { name.contains(it, ignoreCase = true) }
            OutlinedButton(onClick = { onComparePack(pack) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(listOfNotNull(brand, name, variant).joinToString(" "), style = MaterialTheme.typography.titleSmall)
                    exactPackUnitSummary(pack)?.let { summary ->
                        Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(appText(Res.string.exact_pack_compare_shops), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun SearchMessage(title: String, detail: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = .6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun SearchOfferFilter.label() = when (this) {
    SearchOfferFilter.All -> Res.string.search_filter_all
    SearchOfferFilter.Deals -> Res.string.search_filter_deals
    SearchOfferFilter.Negotiable -> Res.string.search_filter_negotiable
}

private fun SearchResultSort.label() = when (this) {
    SearchResultSort.Relevance -> Res.string.search_sort_relevance
    SearchResultSort.PriceAscending -> Res.string.search_sort_price_low
    SearchResultSort.PriceDescending -> Res.string.search_sort_price_high
    SearchResultSort.Nearest -> Res.string.search_sort_nearest
}
