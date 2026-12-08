package dev.orestegabo.sequo.ui.catalog

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import dev.orestegabo.sequo.core.catalog.catalogPhotoRequestUrl
import dev.orestegabo.sequo.core.network.createSequoHttpClient
import dev.orestegabo.sequo.model.SequoProduct
import io.ktor.client.request.accept
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.io.readByteArray
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.painterResource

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
    val bitmap = rememberCatalogPhoto(product.id, product.imageUrl).bitmap
    if (bitmap != null) {
        Image(bitmap, contentDescription, modifier, contentScale = contentScale)
    } else {
        Image(painterResource(productImageResource(product)), contentDescription, modifier, contentScale = contentScale)
    }
}

@Composable
internal fun rememberCatalogPhoto(productId: String, source: String?): CatalogPhotoState {
    val url = catalogPhotoRequestUrl(productId, source)
    val photo = remember(url) { mutableStateOf(CatalogPhotoState(loading = url != null)) }
    LaunchedEffect(url) {
        if (url != null) photo.value = CatalogPhotoState(fetchCatalogPhoto(url))
    }
    return photo.value
}

internal suspend fun loadCatalogPhoto(productId: String, source: String): ImageBitmap? =
    catalogPhotoRequestUrl(productId, source)?.let { fetchCatalogPhoto(it) }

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
