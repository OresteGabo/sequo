package dev.orestegabo.sequo.ui.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.outlined.ImageNotSupported
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.catalogCameraVersion
import dev.orestegabo.sequo.core.catalog.catalogPhotoRequestUrl
import dev.orestegabo.sequo.core.catalog.catalogPhotoSources
import dev.orestegabo.sequo.core.catalog.colorPhotoSource
import dev.orestegabo.sequo.core.catalog.selectColor
import dev.orestegabo.sequo.core.catalog.selectedColor
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.formatCfa
import dev.orestegabo.sequo.logic.initialProductSelections
import dev.orestegabo.sequo.logic.variantChoiceAvailable
import dev.orestegabo.sequo.model.ProductOption
import dev.orestegabo.sequo.model.ProductOptionGroup
import dev.orestegabo.sequo.model.SequoProduct
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import sequo.shared.generated.resources.*

@Composable
internal fun ProductDetailHero(
    product: SequoProduct,
    featuredColorGroups: List<ProductOptionGroup>,
    selected: Map<String, Set<String>>,
    colorSelectionEnabled: Boolean,
    onSelectColor: (Map<String, Set<String>>) -> Unit,
) {
    val sources = remember(product.id, product.imageUrl, product.imageUrls, featuredColorGroups) {
        val optionSources = featuredColorGroups.flatMap { group -> group.options.mapNotNull(product::colorPhotoSource) }
        (product.catalogPhotoSources() + optionSources).distinctBy { catalogPhotoRequestUrl(product.id, it) }
    }
    key(product.id, sources, product.catalogCameraVersion) {
        ProductGallery(product, sources, featuredColorGroups, selected, colorSelectionEnabled, onSelectColor)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProductGallery(
    product: SequoProduct,
    sources: List<String>,
    featuredColorGroups: List<ProductOptionGroup>,
    selected: Map<String, Set<String>>,
    colorSelectionEnabled: Boolean,
    onSelectColor: (Map<String, Set<String>>) -> Unit,
) {
    val pageByUrl = remember(product.id, sources) {
        sources.mapIndexed { index, source -> catalogPhotoRequestUrl(product.id, source) to index }.toMap()
    }
    fun pageFor(source: String?): Int? = pageByUrl[catalogPhotoRequestUrl(product.id, source)]
    val colorOptionPages = featuredColorGroups.flatMap { group ->
        group.options.mapNotNull { option -> pageFor(product.colorPhotoSource(option)) }
    }.toSet()
    val defaultSelections = remember(product) { product.initialProductSelections(emptyList()) }
    val selectedColor = product.selectedColor(selected)
    val selectedPage = pageFor(selectedColor?.imageSource) ?: 0
    val pagerState = rememberPagerState(
        initialPage = selectedPage,
        pageCount = { sources.size },
    )
    LaunchedEffect(selectedColor?.optionId, selectedPage) {
        if (pagerState.currentPage != selectedPage) pagerState.scrollToPage(selectedPage)
    }
    val currentSource = sources.getOrNull(pagerState.currentPage)
    val currentPhoto = rememberCatalogPhoto(product.id, currentSource, product.catalogCameraVersion)
    val scope = rememberCoroutineScope()
    var zoomedPage by remember { mutableStateOf<Int?>(null) }
    val viewPhoto = appText(Res.string.polish_view_photo)
    val positionTemplate = appText(Res.string.photo_gallery_position)
    fun positionLabel(index: Int) = positionTemplate
        .replace("{index}", (index + 1).toString())
        .replace("{count}", sources.size.toString())

    Column(
        Modifier.fillMaxWidth().padding(horizontal = SequoDesign.ScreenGutter).padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val colors = MaterialTheme.colorScheme
        if (sources.isEmpty()) {
            ProductPhotoPlaceholder(product)
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = SequoDesign.CardShape,
                color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant),
                shadowElevation = 2.dp,
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1.38f),
                    userScrollEnabled = sources.size > 1,
                ) { index ->
                    val source = sources[index]
                    val photo = if (index == pagerState.currentPage) currentPhoto else rememberCatalogThumbnail(product, source)
                    val accessibilityLabel = if (sources.size > 1) "$viewPhoto, ${positionLabel(index)}" else viewPhoto
                    val canZoom = photo.bitmap != null && index == pagerState.currentPage
                    Box(
                        Modifier.fillMaxSize().then(
                            if (canZoom) Modifier.combinedClickable(
                                onClickLabel = accessibilityLabel,
                                onClick = { zoomedPage = index },
                                onLongClick = { zoomedPage = index },
                            ) else Modifier,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        val photoColor = featuredColorGroups.firstNotNullOfOrNull { group ->
                            group.options.firstOrNull { pageFor(product.colorPhotoSource(it)) == index }?.name
                        }
                        val description = listOfNotNull(product.name, photoColor).joinToString(", ")
                        when {
                            photo.bitmap != null -> Image(
                                photo.bitmap,
                                description,
                                Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                            photo.loading -> CircularProgressIndicator(Modifier.size(28.dp))
                            else -> Text(
                                appText(Res.string.photo_gallery_unavailable),
                                Modifier.padding(16.dp),
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (source == product.imageUrl?.trim() && photo.bitmap != null) {
                            PhotoAuthenticityBadge(
                                product, onPhoto = true, modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                            )
                        }
                        if (sources.size > 1) {
                            Surface(
                                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)
                                    .semantics { contentDescription = positionLabel(index) },
                                shape = CircleShape,
                                color = colors.surface,
                            ) {
                                Text(
                                    "${index + 1} / ${sources.size}",
                                    Modifier.padding(horizontal = 10.dp, vertical = 5.dp).clearAndSetSemantics {},
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        if (canZoom) {
                            FilledTonalIconButton(
                                onClick = { zoomedPage = index },
                                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(48.dp),
                            ) {
                                Icon(Icons.Filled.ZoomIn, accessibilityLabel)
                            }
                        }
                    }
                }
            }
        }
        val otherPhotoPages = if (sources.size > 1 || featuredColorGroups.isNotEmpty()) {
            sources.indices.filterNot { it in colorOptionPages }
        } else {
            emptyList()
        }
        if (featuredColorGroups.isNotEmpty() || otherPhotoPages.isNotEmpty()) {
            val colorGroup = featuredColorGroups.singleOrNull()
            if (featuredColorGroups.isNotEmpty()) {
                val groupName = colorGroup?.name ?: appText(Res.string.category_filter_color)
                val colorName = selectedColor?.takeIf { it.groupId == colorGroup?.id }?.name
                Text(listOfNotNull(groupName, colorName).joinToString(" · "), style = MaterialTheme.typography.titleSmall)
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                featuredColorGroups.forEach { group ->
                    key(group.id) {
                        ImageColorChoices(
                            group = group,
                            defaultOptionId = defaultSelections[group.id]?.singleOrNull(),
                            selectedIds = selected[group.id].orEmpty(),
                            enabled = colorSelectionEnabled,
                            showGroupName = featuredColorGroups.size > 1,
                            optionAvailable = { product.variantChoiceAvailable(group, it, selected) },
                            showOptionPrice = product.variantMatrix?.enforceCombinations != true,
                            photoFor = { option ->
                                pageFor(product.colorPhotoSource(option))?.let { rememberCatalogThumbnail(product, sources[it]) }
                            },
                            onSelect = { option ->
                                val nextSelection = group.selectColor(option.id, selected)
                                onSelectColor(nextSelection)
                                val targetPage = pageFor(product.colorPhotoSource(option))
                                    .takeIf { option.id in nextSelection[group.id].orEmpty() }
                                if (sources.isNotEmpty()) scope.launch { pagerState.scrollToPage(targetPage ?: 0) }
                            },
                        )
                    }
                }
                otherPhotoPages.forEach { index ->
                    val source = sources[index]
                    key(source) {
                        val label = if (index == 0 && source == product.imageUrl?.trim()) {
                            appText(Res.string.photo_gallery_cover)
                        } else {
                            appText(Res.string.photo_gallery_thumbnail).replace("{index}", (index + 1).toString())
                        }
                        GalleryPhotoTile(
                            photo = rememberCatalogThumbnail(product, source),
                            label = label,
                            showing = pagerState.currentPage == index,
                            onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                        )
                    }
                }
            }
        }
    }
    zoomedPage?.let { index ->
        val source = sources[index]
        ProductPhotoActionDialog(
            product = product,
            onDismiss = { zoomedPage = null },
            source = source,
            loadedPhoto = currentPhoto.takeIf { source == currentSource },
            photoNumber = (index + 1).takeIf { sources.size > 1 },
        )
    }
}

@Composable
private fun ProductPhotoPlaceholder(product: SequoProduct) {
    val colors = MaterialTheme.colorScheme
    val isElectronics = product.categoryKey.equals("electronics", ignoreCase = true)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = SequoDesign.CardShape,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(colors.surface, lerp(colors.surface, colors.primaryContainer, .16f))))
                .heightIn(min = 216.dp)
                .padding(12.dp),
        ) {
            if (product.isStandardProduct) {
                Surface(
                    modifier = Modifier.align(Alignment.End),
                    shape = CircleShape,
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ) {
                    Row(
                        Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (isElectronics) Icons.Outlined.LaptopMac else Icons.Outlined.Inventory2,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(appText(Res.string.photo_gallery_standard_product), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = if (product.isStandardProduct) 164.dp else 192.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                if (isElectronics) {
                    Image(
                        painterResource(Res.drawable.category_electronics),
                        contentDescription = null,
                        modifier = Modifier.size(108.dp),
                    )
                } else {
                    Surface(Modifier.padding(bottom = 8.dp).size(78.dp), CircleShape, colors.primaryContainer) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.ImageNotSupported, null, Modifier.size(36.dp), tint = colors.onPrimaryContainer)
                        }
                    }
                }
                Text(
                    appText(Res.string.photo_gallery_missing),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                product.detail.trim().takeIf(String::isNotEmpty)?.let { detail ->
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun GalleryPhotoTile(photo: CatalogPhotoState, label: String, showing: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val showingLabel = appText(Res.string.photo_gallery_showing)
    Column(
        Modifier.width(72.dp).clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (showing) stateDescription = showingLabel },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().height(64.dp),
            shape = RoundedCornerShape(10.dp),
            color = colors.surface,
            border = BorderStroke(
                if (showing) 2.dp else 1.dp,
                if (showing) colors.outline else colors.outlineVariant,
            ),
        ) {
            ProductPhotoPreview(
                photo, Modifier.fillMaxSize().padding(3.dp).clip(RoundedCornerShape(7.dp)),
                ContentScale.Fit, description = null, compact = true,
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (showing) FontWeight.SemiBold else FontWeight.Normal,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ImageColorChoices(
    group: ProductOptionGroup,
    defaultOptionId: String?,
    selectedIds: Set<String>,
    enabled: Boolean,
    showGroupName: Boolean,
    optionAvailable: (ProductOption) -> Boolean,
    showOptionPrice: Boolean,
    photoFor: @Composable (ProductOption) -> CatalogPhotoState?,
    onSelect: (ProductOption) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val unavailableLabel = appText(Res.string.product_option_unavailable)
    val displayedOptions = remember(group.options, defaultOptionId) {
        group.options.sortedBy { it.id != defaultOptionId }
    }
    Row(
        Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        displayedOptions.forEach { option ->
            val selected = option.id in selectedIds
            val available = optionAvailable(option)
            val photo = photoFor(option)
            val label = if (showGroupName) "${group.name} · ${option.name}" else option.name
            Column(
                Modifier.width(72.dp).clip(RoundedCornerShape(10.dp)).selectable(
                    selected = selected,
                    enabled = enabled && available,
                    role = Role.RadioButton,
                    onClick = { onSelect(option) },
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth().then(
                        if (photo != null) Modifier.height(64.dp) else Modifier.heightIn(min = 48.dp),
                    ),
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) colors.secondaryContainer else colors.surface,
                    border = BorderStroke(
                        if (selected) 2.dp else 1.dp,
                        if (selected) colors.primary else colors.outlineVariant,
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (photo != null) {
                            ProductPhotoPreview(
                                photo, Modifier.fillMaxSize().padding(3.dp).clip(RoundedCornerShape(7.dp)),
                                ContentScale.Fit, description = null, compact = true,
                            )
                        } else {
                            Text(label, Modifier.fillMaxWidth().padding(7.dp), textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelMedium)
                        }
                        if (selected && photo != null) {
                            Surface(
                                modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(20.dp),
                                color = colors.primary,
                                contentColor = colors.onPrimary,
                                shape = CircleShape,
                            ) {
                                Icon(Icons.Default.Check, null, Modifier.padding(3.dp))
                            }
                        }
                    }
                }
                if (photo != null) {
                    Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                }
                val detail = when {
                    !available -> unavailableLabel
                    showOptionPrice && option.priceDeltaCfa > 0 -> "+${formatCfa(option.priceDeltaCfa)}"
                    else -> null
                }
                detail?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center)
                }
            }
        }
    }
}
