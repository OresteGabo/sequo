package dev.orestegabo.sequo.ui.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.catalogPhotoSources
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.model.SequoProduct
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import sequo.shared.generated.resources.*

@Composable
internal fun ProductDetailHero(product: SequoProduct) {
    val sources = remember(product.id, product.imageUrl, product.imageUrls) { product.catalogPhotoSources() }
    key(product.id, sources) {
        ProductGallery(product, sources)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProductGallery(product: SequoProduct, sources: List<String>) {
    val pages: List<String?> = sources.ifEmpty { listOf(null) }
    val photos = remember { mutableStateMapOf<String, CatalogPhotoState>() }
    LaunchedEffect(sources) {
        sources.forEach { source ->
            launch { photos[source] = CatalogPhotoState(loadCatalogPhoto(product.id, source)) }
        }
    }
    fun photoAt(source: String?): CatalogPhotoState =
        source?.let { photos[it] ?: CatalogPhotoState(loading = true) } ?: CatalogPhotoState()

    val pagerState = rememberPagerState(pageCount = { pages.size })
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
                ProductPhotoPreview(product, source, photo, Modifier.fillMaxSize(), ContentScale.Crop)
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
        if (pages.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pages.forEachIndexed { index, source ->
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
                            product, source, photoAt(source), Modifier.fillMaxSize().padding(3.dp).clip(RoundedCornerShape(7.dp)),
                            ContentScale.Crop, thumbnail = true, description = null,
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
internal fun ProductPhotoPreview(
    product: SequoProduct,
    source: String?,
    photo: CatalogPhotoState,
    modifier: Modifier,
    contentScale: ContentScale,
    thumbnail: Boolean = false,
    description: String? = product.name,
) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Box(contentAlignment = Alignment.Center) {
            when {
                photo.bitmap != null ->
                    Image(photo.bitmap, description, Modifier.fillMaxSize(), contentScale = contentScale)
                source == null ->
                    Image(painterResource(productImageResource(product)), description, Modifier.fillMaxSize(), contentScale = contentScale)
                photo.loading -> CircularProgressIndicator(Modifier.size(if (thumbnail) 16.dp else 28.dp))
                thumbnail -> Icon(Icons.Filled.ImageNotSupported, description, Modifier.size(18.dp))
                else -> Text(appText(Res.string.photo_gallery_unavailable), Modifier.padding(12.dp))
            }
        }
    }
}
