package dev.orestegabo.sequo.ui.basket

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.CartLine
import dev.orestegabo.sequo.core.catalog.CartProduct
import dev.orestegabo.sequo.core.catalog.catalogCameraVersion
import dev.orestegabo.sequo.core.catalog.catalogPhotoRequestUrl
import dev.orestegabo.sequo.core.catalog.catalogPhotoSources
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.selectedProductOptionLabels
import dev.orestegabo.sequo.logic.formatCfa
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.ui.catalog.ProductPhotoPreview
import dev.orestegabo.sequo.ui.catalog.rememberCatalogPhoto
import kotlinx.coroutines.launch
import sequo.shared.generated.resources.*
import kotlin.math.roundToInt

private enum class CartLineReveal { Closed, SetAside, Remove }

private val CartActionWidth = 116.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CartLineCard(
    line: CartLine,
    listing: SequoProductListing?,
    enabled: Boolean,
    pending: Boolean,
    updateFailed: Boolean,
    savedForLater: Boolean,
    onQuantity: (Int) -> Unit,
    onRemove: () -> Unit,
    onChooseOptions: () -> Unit,
    onSetAside: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val canEdit = enabled && !pending
    val canChooseOptions = line.unavailabilityCode == "SELECTION_UNAVAILABLE" &&
        line.product.customizations.none { group -> group.options.count { it.active } < group.minChoices }
    val options = selectedProductOptionLabels(line.product.customizations, line.selections).joinToString()
    val metadata = listOfNotNull(listing?.shop?.name, options).filter(String::isNotBlank).joinToString(" • ")
    val itemDescription = listOf(line.product.name, options).filter(String::isNotBlank).joinToString(" · ")
    val amount = line.lineTotalCfa?.takeIf { line.available }
    val unitPrice = amount?.takeIf { line.quantity > 0 && it % line.quantity == 0 }?.div(line.quantity)
    val removeLabel = appText(Res.string.cart_remove)
    val setAsideLabel = appText(if (savedForLater) Res.string.cart_move_to_cart else Res.string.cart_save_for_later)
    val setAsideIcon = if (savedForLater) Icons.Outlined.ShoppingCart else Icons.Outlined.BookmarkBorder
    val actionWidthPx = with(LocalDensity.current) { CartActionWidth.toPx() }
    val canSetAside = !savedForLater || line.available
    val anchors = remember(actionWidthPx, canSetAside) {
        DraggableAnchors {
            CartLineReveal.Closed at 0f
            if (canSetAside) CartLineReveal.SetAside at -actionWidthPx
            CartLineReveal.Remove at actionWidthPx
        }
    }
    val swipe = remember(line.id, savedForLater, canEdit, anchors) {
        AnchoredDraggableState(CartLineReveal.Closed, anchors)
    }
    val revealDirection by remember(swipe) {
        derivedStateOf { swipe.requireOffset().compareTo(0f) }
    }
    val scope = rememberCoroutineScope()

    fun performAction(action: () -> Unit) {
        scope.launch { swipe.animateTo(CartLineReveal.Closed) }
        action()
    }

    Box(
        Modifier.fillMaxWidth().clipToBounds()
            .anchoredDraggable(swipe, Orientation.Horizontal, enabled = canEdit),
    ) {
        if (revealDirection != 0) {
            val removing = revealDirection > 0
            val revealedAction = if (removing) CartLineReveal.Remove else CartLineReveal.SetAside
            Box(Modifier.matchParentSize().padding(vertical = 3.dp)) {
                CartSwipeAction(
                    label = if (removing) removeLabel else setAsideLabel,
                    itemDescription = itemDescription,
                    icon = if (removing) Icons.Outlined.Delete else setAsideIcon,
                    background = if (removing) colors.errorContainer else colors.primaryContainer,
                    foreground = if (removing) colors.onErrorContainer else colors.onPrimaryContainer,
                    enabled = canEdit && swipe.settledValue == revealedAction,
                    onClick = { performAction(if (removing) onRemove else onSetAside) },
                    modifier = Modifier.align(if (removing) Alignment.CenterStart else Alignment.CenterEnd),
                )
            }
        }
        Box(
            modifier = Modifier.fillMaxWidth()
                .offset { IntOffset(swipe.requireOffset().roundToInt(), 0) }
                .background(colors.surface),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    CartLineThumbnail(line.product, listing?.product, savedForLater)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                                .padding(end = if (savedForLater || !line.available) 0.dp else 36.dp)
                                .semantics(mergeDescendants = true) {
                                    if (!savedForLater && canEdit) {
                                        customActions = listOf(CustomAccessibilityAction(setAsideLabel) {
                                            performAction(onSetAside)
                                            true
                                        })
                                    }
                                },
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = line.product.name,
                                style = if (savedForLater) typography.titleSmall else typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            if (metadata.isNotBlank()) {
                                Text(metadata, style = typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            line.preparationNote?.takeIf(String::isNotBlank)?.let { note ->
                                Text(appText(Res.string.food_preparation_note_summary).replace("{note}", note),
                                    style = typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            maxItemsInEachRow = 2,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                if (!savedForLater && unitPrice != null) {
                                    Text(
                                        appText(Res.string.cart_unit_price_each).replace("%1\$s", formatCfa(unitPrice)),
                                        style = typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                                if (amount != null) {
                                    Text(
                                        formatCfa(amount),
                                        style = typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.primary,
                                    )
                                }
                                if (savedForLater && line.quantity > 1) {
                                    Text("×${line.quantity}", style = typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                            }
                            if (savedForLater && line.available) {
                                SavedCartLineActions(
                                    moveLabel = setAsideLabel,
                                    removeLabel = "$removeLabel · $itemDescription",
                                    enabled = canEdit,
                                    pending = pending,
                                    onMove = { performAction(onSetAside) },
                                    onRemove = { performAction(onRemove) },
                                )
                            } else if (!savedForLater) {
                                CartLineQuantity(
                                    quantity = line.quantity,
                                    itemDescription = itemDescription,
                                    enabled = canEdit && line.available,
                                    pending = pending,
                                    onQuantity = onQuantity,
                                )
                            }
                        }
                    }
                }

                if (line.product.customizations.any { it.type == "MEASURE" }) {
                    Text(
                        appText(Res.string.selling_portion_hint),
                        style = typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                line.negotiatedUnitPriceCfa?.let {
                    Text(
                        appText(Res.string.bargain_locked_price) + " · " + formatCfa(it),
                        style = typography.labelMedium,
                        color = colors.primary,
                    )
                }
                line.negotiatedPriceExpiresAt?.let {
                    Text(
                        appText(Res.string.bargain_expires) + " " + it,
                        style = typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (amount == null) {
                    val message = when (line.unavailabilityCode) {
                        "OUT_OF_STOCK" -> Res.string.catalog_product_sold_out
                        "OFFER_UNAVAILABLE" -> Res.string.catalog_product_unavailable
                        "SELECTION_UNAVAILABLE" -> Res.string.cart_stale_options
                        else -> Res.string.cart_item_unavailable
                    }
                    Text(appText(message), style = typography.bodySmall, color = colors.error)
                    val unavailableChoices = line.product.customizations.flatMap { group ->
                        group.options.filter { it.id in line.unavailableOptionIds }.map { it.name }
                    }
                    if (unavailableChoices.isNotEmpty()) {
                        Text(unavailableChoices.joinToString(), style = typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    if (!line.available) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { performAction(onRemove) }, enabled = canEdit) { Text(removeLabel) }
                            if (canChooseOptions) {
                                TextButton(onClick = onChooseOptions, enabled = canEdit) {
                                    Text(appText(Res.string.cart_choose_other_options))
                                }
                            }
                        }
                    }
                }
                if (!savedForLater && !line.available && line.bargainingThreadId != null) {
                    Text(
                        appText(Res.string.bargain_review_cart),
                        style = typography.bodySmall,
                        color = colors.error,
                    )
                }
                if (updateFailed) {
                    Text(
                        appText(Res.string.cart_item_update_failed),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = typography.bodySmall,
                        color = colors.error,
                    )
                }
            }
            if (!savedForLater && line.available) {
                IconButton(
                    onClick = { performAction(onRemove) },
                    enabled = canEdit,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 3.dp).size(48.dp),
                    colors = IconButtonDefaults.iconButtonColors(contentColor = colors.onSurfaceVariant),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "$removeLabel · $itemDescription",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CartSwipeAction(
    label: String,
    itemDescription: String,
    icon: ImageVector,
    background: Color,
    foreground: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.width(CartActionWidth).fillMaxHeight(),
        shape = RoundedCornerShape(14.dp),
        color = background,
        contentColor = foreground,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp)
                    .clearAndSetSemantics { contentDescription = "$label · $itemDescription" },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(21.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun CartLineThumbnail(product: CartProduct, catalogProduct: SequoProduct?, savedForLater: Boolean) {
    val colors = MaterialTheme.colorScheme
    val source = (listOfNotNull(product.imageUrl) + product.imageUrls)
        .asSequence()
        .map(String::trim)
        .firstOrNull { catalogPhotoRequestUrl(product.id, it) != null }
        ?: catalogProduct?.catalogPhotoSources()?.firstOrNull()
    Box(
        modifier = Modifier.size(if (savedForLater) 68.dp else 80.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (source != null) {
            ProductPhotoPreview(
                photo = rememberCatalogPhoto(product.id, source, catalogProduct?.catalogCameraVersion),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                description = null,
                compact = true,
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.ShoppingBag,
                contentDescription = null,
                modifier = Modifier.size(23.dp),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SavedCartLineActions(
    moveLabel: String,
    removeLabel: String,
    enabled: Boolean,
    pending: Boolean,
    onMove: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    val border = BorderStroke(1.dp, colors.outlineVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(
            onClick = onMove,
            enabled = enabled,
            modifier = Modifier.weight(1f, fill = false).heightIn(min = 48.dp),
            shape = shape,
            border = border,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            if (pending) CartLineProgress()
            else Icon(Icons.Outlined.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(moveLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
        OutlinedIconButton(
            onClick = onRemove,
            enabled = enabled,
            modifier = Modifier.size(48.dp),
            shape = shape,
            border = border,
            colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = colors.primary),
        ) {
            Icon(Icons.Outlined.BookmarkRemove, contentDescription = removeLabel, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun CartLineQuantity(
    quantity: Int,
    itemDescription: String,
    enabled: Boolean,
    pending: Boolean,
    onQuantity: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    Box {
        Spacer(
            Modifier.matchParentSize().padding(vertical = 5.dp)
                .background(colors.surfaceContainerLow, shape)
                .border(1.dp, colors.outlineVariant.copy(alpha = 0.6f), shape),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onQuantity(-1) },
                enabled = enabled && quantity > 1,
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.iconButtonColors(contentColor = colors.onSurfaceVariant),
            ) {
                Icon(
                    Icons.Filled.Remove,
                    contentDescription = appText(Res.string.polish_decrease_quantity) + " · " + itemDescription,
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(
                modifier = Modifier.widthIn(min = 19.dp).heightIn(min = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (pending) {
                    CartLineProgress()
                } else {
                    Text(
                        text = quantity.toString(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            IconButton(
                onClick = { onQuantity(1) },
                enabled = enabled && quantity < 99,
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.iconButtonColors(contentColor = colors.primary),
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = appText(Res.string.polish_increase_quantity) + " · " + itemDescription,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun CartLineProgress(modifier: Modifier = Modifier) {
    val updating = appText(Res.string.cart_loading)
    CircularProgressIndicator(
        modifier = modifier.size(18.dp).semantics { contentDescription = updating },
        strokeWidth = 2.dp,
    )
}
