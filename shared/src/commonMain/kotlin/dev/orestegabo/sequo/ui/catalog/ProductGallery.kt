package dev.orestegabo.sequo.ui.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.catalogCameraVersion
import dev.orestegabo.sequo.core.catalog.catalogPhotoRequestUrl
import dev.orestegabo.sequo.core.catalog.catalogPhotoSources
import dev.orestegabo.sequo.core.catalog.colorPhotoSource
import dev.orestegabo.sequo.core.catalog.selectColor
import dev.orestegabo.sequo.core.catalog.selectedColor
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.formatCfa
import dev.orestegabo.sequo.model.ProductOption
import dev.orestegabo.sequo.model.ProductOptionGroup
import dev.orestegabo.sequo.model.SequoProduct
import kotlinx.coroutines.launch
import sequo.shared.generated.resources.*

@Composable
internal fun ProductDetailHero(
    product: SequoProduct,
    imageColorGroups: List<ProductOptionGroup>,
    selected: Map<String, Set<String>>,
    colorSelectionEnabled: Boolean,
    onSelectColor: (Map<String, Set<String>>) -> Unit,
) {
    val sources = remember(product.id, product.imageUrl, product.imageUrls, imageColorGroups) {
        val optionSources = imageColorGroups.flatMap { group -> group.options.mapNotNull(product::colorPhotoSource) }
        (product.catalogPhotoSources() + optionSources).distinctBy { catalogPhotoRequestUrl(product.id, it) }
    }
    key(product.id, sources, product.catalogCameraVersion) {
        ProductGallery(product, sources, imageColorGroups, selected, colorSelectionEnabled, onSelectColor)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProductGallery(
    product: SequoProduct,
    sources: List<String>,
    imageColorGroups: List<ProductOptionGroup>,
    selected: Map<String, Set<String>>,
    colorSelectionEnabled: Boolean,
    onSelectColor: (Map<String, Set<String>>) -> Unit,
) {
    val pages: List<String?> = sources.ifEmpty { listOf(null) }
    val photos = remember { mutableStateMapOf<String, CatalogPhotoState>() }
    LaunchedEffect(sources) {
        sources.forEach { source ->
            launch { photos[source] = CatalogPhotoState(loadCatalogPhoto(product.id, source, product.catalogCameraVersion)) }
        }
    }
    fun photoAt(source: String?): CatalogPhotoState =
        source?.let { photos[it] ?: CatalogPhotoState(loading = true) } ?: CatalogPhotoState()

    val pageByUrl = remember(product.id, sources) {
        sources.mapIndexed { index, source -> catalogPhotoRequestUrl(product.id, source) to index }.toMap()
    }
    fun pageFor(source: String?): Int? = pageByUrl[catalogPhotoRequestUrl(product.id, source)]
    val colorOptionPages = imageColorGroups.flatMap { group ->
        group.options.mapNotNull { option -> pageFor(product.colorPhotoSource(option)) }
    }.toSet()
    val pagerState = rememberPagerState(
        initialPage = pageFor(product.selectedColor(selected)?.imageSource) ?: 0,
        pageCount = { pages.size },
    )
    val scope = rememberCoroutineScope()
    var zoomedPage by remember { mutableStateOf<Int?>(null) }
    val viewPhoto = appText(Res.string.polish_view_photo)
    val positionTemplate = appText(Res.string.photo_gallery_position)
    fun positionLabel(index: Int) = positionTemplate
        .replace("{index}", (index + 1).toString())
        .replace("{count}", pages.size.toString())

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(24.dp)),
            userScrollEnabled = pages.size > 1,
        ) { index ->
            val source = pages[index]
            val photo = photoAt(source)
            Box(
                Modifier.fillMaxSize().combinedClickable(
                    onClickLabel = if (pages.size > 1) "$viewPhoto, ${positionLabel(index)}" else viewPhoto,
                    onClick = { zoomedPage = index },
                    onLongClick = { zoomedPage = index },
                ),
            ) {
                val color = imageColorGroups.firstNotNullOfOrNull { group ->
                    group.options.firstOrNull { pageFor(product.colorPhotoSource(it)) == index }?.name
                }
                val description = listOfNotNull(product.name, color).joinToString(", ")
                ProductPhotoPreview(photo, Modifier.fillMaxSize(), ContentScale.Crop, description)
                if (source != null && source == product.imageUrl?.trim() && photo.bitmap != null) {
                    PhotoAuthenticityBadge(
                        product, onDark = true, modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = .45f),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp).size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.ZoomIn, null, tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                }
            }
        }
        imageColorGroups.forEach { group ->
            ImageColorChoices(
                group = group,
                selectedIds = selected[group.id].orEmpty(),
                enabled = colorSelectionEnabled,
                photoFor = { option ->
                    pageFor(product.colorPhotoSource(option))?.let { index -> photoAt(pages[index]) }
                },
                onSelect = { option ->
                    val nextSelection = group.selectColor(option.id, selected)
                    onSelectColor(nextSelection)
                    val selectedPage = pageFor(product.colorPhotoSource(option))
                        .takeIf { option.id in nextSelection[group.id].orEmpty() }
                    scope.launch { pagerState.scrollToPage(selectedPage ?: 0) }
                },
            )
        }
        val otherPhotoPages = pages.indices.filterNot { it in colorOptionPages }
        if (pages.size > 1 && otherPhotoPages == listOf(0)) {
            TextButton(
                onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                enabled = pagerState.currentPage != 0,
            ) {
                Text(appText(Res.string.photo_gallery_view_cover))
            }
        } else if (otherPhotoPages.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                otherPhotoPages.forEach { index ->
                    val source = pages[index]
                    val selected = pagerState.currentPage == index
                    val thumbnailLabel = positionLabel(index)
                    Surface(
                        modifier = Modifier.size(58.dp).clip(RoundedCornerShape(10.dp)).selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                        ).semantics { contentDescription = thumbnailLabel },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            if (selected) 2.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        ProductPhotoPreview(
                            photoAt(source), Modifier.fillMaxSize().padding(3.dp).clip(RoundedCornerShape(7.dp)),
                            ContentScale.Crop, description = null, compact = true,
                        )
                    }
                }
            }
        }
    }
    zoomedPage?.let { index ->
        val source = pages[index]
        ProductPhotoActionDialog(
            product = product,
            onDismiss = { zoomedPage = null },
            source = source,
            loadedPhoto = photoAt(source),
            photoNumber = (index + 1).takeIf { pages.size > 1 },
        )
    }
}

@Composable
private fun ImageColorChoices(
    group: ProductOptionGroup,
    selectedIds: Set<String>,
    enabled: Boolean,
    photoFor: (ProductOption) -> CatalogPhotoState?,
    onSelect: (ProductOption) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val unavailableLabel = appText(Res.string.product_option_unavailable)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(group.name, style = MaterialTheme.typography.titleSmall)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            group.options.forEach { option ->
                val selected = option.id in selectedIds
                val photo = photoFor(option)
                Column(
                    Modifier.width(76.dp).clip(RoundedCornerShape(10.dp)).selectable(
                        selected = selected,
                        enabled = enabled && option.active,
                        role = Role.RadioButton,
                        onClick = { onSelect(option) },
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().height(64.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) colors.secondaryContainer else colors.surface,
                        border = BorderStroke(
                            if (selected) 2.dp else 1.dp,
                            if (selected) colors.primary else colors.outlineVariant,
                        ),
                    ) {
                        Box(Modifier.fillMaxSize().padding(3.dp), contentAlignment = Alignment.Center) {
                            if (photo != null) {
                                ProductPhotoPreview(
                                    photo, Modifier.fillMaxSize().clip(RoundedCornerShape(7.dp)),
                                    ContentScale.Fit, description = null, compact = true,
                                )
                            } else {
                                Text(option.name, Modifier.padding(4.dp), textAlign = TextAlign.Center,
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
                        Text(option.name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                    }
                    val detail = when {
                        !option.active -> unavailableLabel
                        option.priceDeltaCfa > 0 -> "+${formatCfa(option.priceDeltaCfa)}"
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
}
