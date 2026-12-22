package dev.orestegabo.sequo.ui.catalog

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.catalogCameraVersion
import dev.orestegabo.sequo.core.catalog.catalogPhotoSources
import dev.orestegabo.sequo.core.catalog.thumbnailFor
import dev.orestegabo.sequo.core.catalog.catalogPhotoRequestUrl
import dev.orestegabo.sequo.core.network.createSequoHttpClient
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.model.SequoProduct
import io.ktor.client.request.accept
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.io.readByteArray
import kotlin.time.Instant
import org.jetbrains.compose.resources.decodeToImageBitmap
import sequo.shared.generated.resources.Res
import sequo.shared.generated.resources.photo_gallery_unavailable

private const val MaxImageBytes = 8 * 1024 * 1024
private val catalogImages by lazy { createSequoHttpClient() }

internal data class CatalogPhotoState(val bitmap: ImageBitmap? = null, val loading: Boolean = false)

@Composable
internal fun CatalogProductImage(
    product: SequoProduct,
    modifier: Modifier,
    contentScale: ContentScale,
    contentDescription: String? = product.name,
) {
    val source = remember(product.id, product.imageUrl, product.imageUrls) {
        product.catalogPhotoSources().firstOrNull()
    }
    ProductPhotoPreview(
        photo = rememberCatalogThumbnail(product, source),
        modifier = modifier,
        contentScale = contentScale,
        description = contentDescription,
        compact = true,
    )
}

@Composable
internal fun ProductPhotoPreview(
    photo: CatalogPhotoState,
    modifier: Modifier,
    contentScale: ContentScale,
    description: String?,
    compact: Boolean = false,
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        when {
            photo.bitmap != null ->
                Image(photo.bitmap, description, Modifier.fillMaxSize(), contentScale = contentScale)
            compact ->
                Icon(
                    Icons.Outlined.Image,
                    description,
                    Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                )
            photo.loading -> CircularProgressIndicator(Modifier.size(28.dp))
            else -> Text(appText(Res.string.photo_gallery_unavailable), Modifier.padding(12.dp))
        }
    }
}

@Composable
internal fun rememberCatalogPhoto(productId: String, source: String?, cameraVersion: Instant? = null): CatalogPhotoState =
    rememberCatalogImage(catalogPhotoRequestUrl(productId, source, cameraVersion))

@Composable
internal fun rememberCatalogThumbnail(product: SequoProduct, source: String?): CatalogPhotoState {
    val original = catalogPhotoRequestUrl(product.id, source, product.catalogCameraVersion)
    val thumbnail = catalogPhotoRequestUrl(product.id, product.thumbnailFor(source), product.catalogCameraVersion)
    return rememberCatalogImage(thumbnail ?: original, original)
}

@Composable
internal fun rememberCatalogImage(url: String?, fallback: String? = null): CatalogPhotoState {
    val photo = remember(url, fallback) { mutableStateOf(CatalogPhotoState(loading = url != null)) }
    LaunchedEffect(url, fallback) {
        if (url != null) {
            val bitmap = fetchCatalogPhoto(url) ?: fallback?.takeUnless { it == url }?.let { fetchCatalogPhoto(it) }
            photo.value = CatalogPhotoState(bitmap)
        }
    }
    return photo.value
}

private suspend fun fetchCatalogPhoto(url: String): ImageBitmap? = try {
    catalogImages.prepareGet(url) { accept(ContentType.Image.Any) }.execute { response ->
        val bytes = response.bodyAsChannel().readRemaining(MaxImageBytes.toLong() + 1).readByteArray()
        if (bytes.size in 1..MaxImageBytes) bytes.decodeToImageBitmap() else null
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}
