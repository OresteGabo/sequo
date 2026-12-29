package dev.orestegabo.sequo.ui.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.ExactPackOffersPage
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.design.SequoActionButton
import dev.orestegabo.sequo.design.SequoOutlineButton
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.feature.settings.appCatalogText
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.formatCfa
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoProductLibraryItem
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.ui.components.EmptyStateVisual
import dev.orestegabo.sequo.ui.components.SequoCard
import dev.orestegabo.sequo.ui.components.SequoEmptyState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import sequo.shared.generated.resources.*

private data class ExactPackPageRequest(val page: Int = 0, val attempt: Int = 0)

private enum class ExactPackLoadFailure { Retryable, PackUnavailable }
private enum class ExactPackAddFeedback { Added, CheckOffer }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExactPackComparisonSheet(
    item: SequoProductLibraryItem,
    loadOffers: suspend (page: Int) -> ExactPackOffersPage,
    onDismiss: () -> Unit,
    onOpenOffer: (SequoProductListing) -> Unit,
    onAddOffer: suspend (SequoProductListing) -> Int?,
) {
    val scope = rememberCoroutineScope()
    val load by rememberUpdatedState(loadOffers)
    val addOffer by rememberUpdatedState(onAddOffer)
    var pack by remember(item.id) { mutableStateOf(item) }
    var offers by remember(item.id) { mutableStateOf<List<SequoProductListing>>(emptyList()) }
    var request by remember(item.id) { mutableStateOf(ExactPackPageRequest()) }
    var hasMore by remember(item.id) { mutableStateOf(false) }
    var loading by remember(item.id) { mutableStateOf(true) }
    var failure by remember(item.id) { mutableStateOf<ExactPackLoadFailure?>(null) }
    var addingOfferId by remember(item.id) { mutableStateOf<String?>(null) }
    var feedback by remember(item.id) { mutableStateOf<ExactPackAddFeedback?>(null) }

    fun requestPage(page: Int) {
        if (loading || addingOfferId != null) return
        loading = true
        failure = null
        request = ExactPackPageRequest(page, request.attempt + 1)
    }

    LaunchedEffect(item.id, request) {
        try {
            val result = load(request.page)
            check(result.item.id == item.id && result.page == request.page)
            pack = result.item
            val previous = if (request.page == 0) emptyList() else offers
            offers = (previous + result.items).associateBy { it.product.id }.values.toList()
            hasMore = result.hasMore
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (error is SequoApiException && error.statusCode == 404) {
                offers = emptyList()
                hasMore = false
                failure = ExactPackLoadFailure.PackUnavailable
            } else {
                failure = ExactPackLoadFailure.Retryable
            }
        } finally {
            loading = false
        }
    }

    fun order(offer: SequoProductListing) {
        if (loading || addingOfferId != null || !offer.product.canAddExactPackOffer()) return
        addingOfferId = offer.product.id
        feedback = null
        scope.launch {
            var refreshNeeded = false
            try {
                addOffer(offer)?.let { confirmedUnitPrice ->
                    feedback = ExactPackAddFeedback.Added
                    refreshNeeded = confirmedUnitPrice != offer.product.priceCfa
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                feedback = ExactPackAddFeedback.CheckOffer
                refreshNeeded = true
            } finally {
                addingOfferId = null
            }
            if (refreshNeeded) requestPage(0)
        }
    }

    val pageGutter = Modifier.padding(horizontal = 20.dp)
    val unavailable = failure == ExactPackLoadFailure.PackUnavailable
    val firstPageFailed = request.page == 0 && failure == ExactPackLoadFailure.Retryable
    val empty = !loading && failure == null && !hasMore && offers.none { it.product.canAddExactPackOffer() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.95f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(pageGutter.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    appText(Res.string.exact_pack_compare_shops),
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = { requestPage(0) }, enabled = !loading && addingOfferId == null) {
                    Icon(Icons.Filled.Refresh, appText(Res.string.exact_pack_refresh))
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, appText(Res.string.settings_close))
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "pack-details") { ExactPackDescription(pack, pageGutter) }
                if (!unavailable && (!pack.imageUrl.isNullOrBlank() || pack.imageUrls.isNotEmpty())) {
                    item(key = "pack-images") { ExactPackPhotos(pack) }
                }
                feedback?.let { result ->
                    item(key = "feedback") {
                        Text(
                            appText(if (result == ExactPackAddFeedback.Added) Res.string.exact_pack_added else Res.string.exact_pack_add_failed),
                            pageGutter.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (result == ExactPackAddFeedback.Added) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (firstPageFailed) {
                    item(key = "refresh-failed") { ExactPackRetryMessage(pageGutter) { requestPage(0) } }
                }
                if (offers.isNotEmpty()) {
                    item(key = "offer-heading") {
                        Column(pageGutter, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(appText(Res.string.exact_pack_offer_heading), Modifier.semantics { heading() },
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(appText(Res.string.exact_pack_delivery_quote), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                items(offers, key = { it.product.id }) { listing ->
                    ExactPackOfferCard(
                        listing = listing,
                        modifier = pageGutter,
                        allowAdd = !loading && !firstPageFailed && addingOfferId == null,
                        adding = addingOfferId == listing.product.id,
                        onOpen = { onOpenOffer(listing) },
                        onAdd = { order(listing) },
                    )
                }
                if (loading) item(key = "loading") {
                    Row(pageGutter.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(appText(Res.string.exact_pack_loading), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                when {
                    unavailable -> item(key = "pack-unavailable") {
                        ExactPackEmptyState(
                            title = appText(Res.string.exact_pack_unavailable_title),
                            detail = appText(Res.string.exact_pack_unavailable_detail),
                            modifier = pageGutter,
                            onDismiss = onDismiss,
                        )
                    }
                    failure == ExactPackLoadFailure.Retryable && !firstPageFailed -> item(key = "load-failed") {
                        ExactPackRetryMessage(pageGutter) { requestPage(request.page) }
                    }
                    empty -> item(key = "no-eligible") {
                        ExactPackEmptyState(
                            title = appText(Res.string.exact_pack_empty_title),
                            detail = appText(Res.string.exact_pack_empty_detail),
                            modifier = pageGutter,
                            onDismiss = onDismiss,
                            onRefresh = { requestPage(0) },
                        )
                    }
                    hasMore && !loading -> item(key = "page-more") {
                        SequoOutlineButton(onClick = { requestPage(request.page + 1) }, modifier = pageGutter.fillMaxWidth(),
                            enabled = addingOfferId == null) {
                            Text(appText(Res.string.exact_pack_more_offers))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExactPackRetryMessage(modifier: Modifier, onRetry: () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(appText(Res.string.exact_pack_refresh_failed), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        SequoOutlineButton(onClick = onRetry) { Text(appText(Res.string.exact_pack_retry)) }
    }
}

@Composable
private fun ExactPackDescription(item: SequoProductLibraryItem, modifier: Modifier) {
    val name = appCatalogText(item.name, item.nameFr)
    val summary = exactPackUnitSummary(item)
    val details = listOfNotNull(item.brand, item.variant, summary).filter(String::isNotBlank).distinct()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (details.isNotEmpty()) {
            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ExactPackPhotos(item: SequoProductLibraryItem) {
    val name = appCatalogText(item.name, item.nameFr)
    val gallery = remember(item, name) {
        SequoProduct(id = item.id, name = name, imageUrl = item.imageUrl, imageUrls = item.imageUrls,
            detail = "", priceCfa = 0, hasKnownPrice = false, label = "", optionHint = "")
    }
    ProductDetailHero(gallery, emptyList(), emptyMap(), colorSelectionEnabled = false, onSelectColor = {})
}

@Composable
internal fun exactPackUnitSummary(item: SequoProductLibraryItem): String? {
    val unitCount = if (item.netQuantity == 1.0) appText(Res.string.exact_pack_unit) else appText(Res.string.exact_pack_units)
    val amount = item.packSummary?.takeIf(String::isNotBlank)?.replace(Regex("\\bunit\\b"), unitCount)
        ?: item.netQuantity?.let { quantity ->
            val unit = when (item.netUnit) {
                "ML" -> "mL"
                "L" -> "L"
                "G" -> "g"
                "KG" -> "kg"
                "UNIT" -> unitCount
                else -> null
            }
            val perPack = listOfNotNull(quantity.toString().removeSuffix(".0"), unit).joinToString(" ")
            item.packCount?.takeIf { it > 1 }?.let { "$it × $perPack" } ?: perPack
        }
    val localizedAmount = if (LocalAppLanguage.current == AppLanguage.French) {
        amount?.replace(Regex("([0-9])\\.([0-9])")) { "${it.groupValues[1]},${it.groupValues[2]}" }
    } else amount
    val form = when (item.packType) {
        "BOTTLE" -> Res.string.exact_pack_form_bottle
        "CAN" -> Res.string.exact_pack_form_can
        "BAG" -> Res.string.exact_pack_form_bag
        "BOX" -> Res.string.exact_pack_form_box
        "JAR" -> Res.string.exact_pack_form_jar
        "POUCH" -> Res.string.exact_pack_form_pouch
        "CARTON" -> Res.string.exact_pack_form_carton
        "TUB" -> Res.string.exact_pack_form_tub
        "SACHET" -> Res.string.exact_pack_form_sachet
        "PACK" -> Res.string.exact_pack_form_pack
        "TIN" -> Res.string.exact_pack_form_tin
        "TUBE" -> Res.string.exact_pack_form_tube
        else -> null
    }?.let { appText(it) }
    return listOfNotNull(localizedAmount, form).joinToString(" · ").takeIf(String::isNotBlank)
}

internal fun SequoProduct.canAddExactPackOffer(): Boolean =
    id.isNotBlank() && hasKnownPrice && priceCfa > 0 && canAcceptOrders == true &&
        availableForPurchase && orderingMode != "REQUIRES_OPEN_STORE"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExactPackOfferCard(
    listing: SequoProductListing,
    modifier: Modifier,
    allowAdd: Boolean,
    adding: Boolean,
    onOpen: () -> Unit,
    onAdd: () -> Unit,
) {
    val product = listing.product
    val shop = listing.shop
    val orderable = product.canAddExactPackOffer()
    SequoCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(shop.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    shop.area?.takeIf(String::isNotBlank)?.let { area ->
                        Text(area, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (product.hasKnownPrice) {
                    Text(formatCfa(product.priceCfa), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                } else Text(appText(Res.string.home_price_unavailable), Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                val stock = when {
                    product.outOfStock -> Res.string.catalog_product_sold_out
                    orderable -> Res.string.exact_pack_in_stock
                    else -> null
                }
                stock?.let { label ->
                    Surface(shape = MaterialTheme.shapes.small,
                        color = if (product.outOfStock) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (product.outOfStock) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer) {
                        Text(appText(label), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (!product.outOfStock) {
                    if (product.canAcceptOrders == null && product.hasKnownPrice) {
                        Text(appText(Res.string.exact_pack_availability_unknown), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (product.hasKnownPrice) {
                        ProductAvailabilityLabel(product)
                    }
                }
            }
            if (product.outOfStock) ProductRestockDate(product.estimatedRestockDate)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                if (orderable) {
                    SequoActionButton(onClick = onAdd, enabled = allowAdd && !adding) {
                        Text(appText(if (adding) Res.string.exact_pack_adding else Res.string.exact_pack_add))
                    }
                }
                TextButton(onClick = onOpen, enabled = !adding) { Text(appText(Res.string.exact_pack_view_offer)) }
            }
        }
    }
}

@Composable
private fun ExactPackEmptyState(title: String, detail: String, modifier: Modifier, onDismiss: () -> Unit, onRefresh: (() -> Unit)? = null) {
    SequoEmptyState(
        visual = EmptyStateVisual.Search,
        title = title,
        detail = detail,
        modifier = modifier,
        actionLabel = if (onRefresh == null) appText(Res.string.settings_close) else appText(Res.string.exact_pack_refresh),
        onAction = onRefresh ?: onDismiss,
        secondaryLabel = if (onRefresh != null) appText(Res.string.settings_close) else null,
        onSecondaryAction = onDismiss.takeIf { onRefresh != null },
        compact = true,
    )
}
