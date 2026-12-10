package dev.orestegabo.sequo.ui.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.orestegabo.sequo.core.catalog.catalogPhotoSources
import dev.orestegabo.sequo.model.SequoProduct

@Composable
internal fun ShopProductPhotoStack(photos: List<SequoProduct>, diameter: Dp, modifier: Modifier = Modifier) {
    if (photos.isEmpty()) return

    val stride = diameter * .55f
    val colors = MaterialTheme.colorScheme
    Box(modifier.width(diameter + stride * (photos.size - 1)).height(diameter)) {
        photos.forEachIndexed { index, product ->
            Box(
                Modifier.offset(x = stride * index).size(diameter).zIndex((photos.size - index).toFloat())
                    .shadow(3.dp, CircleShape).clip(CircleShape).background(colors.surface).padding(2.dp),
            ) {
                CatalogProductImage(product, Modifier.fillMaxSize().clip(CircleShape), ContentScale.Crop, contentDescription = null)
            }
        }
    }
}

internal fun shopPreviewPhotos(products: List<SequoProduct>): List<SequoProduct> {
    val sources = products.map { it to it.catalogPhotoSources() }
    val covers = sources.mapNotNull { (product, urls) -> urls.firstOrNull()?.let { product.copy(imageUrl = it) } }
    val otherViews = sources.flatMap { (product, urls) -> urls.drop(1).map { product.copy(imageUrl = it) } }
    return (covers + otherViews).distinctBy { it.imageUrl }.take(3)
}
