package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.model.SequoProduct
import kotlin.time.Instant

internal fun SequoProduct.catalogPhotoSources(): List<String> =
    (listOfNotNull(imageUrl) + imageUrls)
        .map(String::trim)
        .mapNotNull { source -> catalogPhotoRequestUrl(id, source)?.let { source to it } }
        .distinctBy { (_, requestUrl) -> requestUrl }
        .map { (source, _) -> source }

internal data class ProductColorSelection(
    val groupId: String,
    val optionId: String,
    val name: String,
    val imageSource: String?,
)

internal fun SequoProduct.selectedColor(selected: Map<String, Set<String>>): ProductColorSelection? {
    val colors = customizations.filter { it.type == "COLOR" }.mapNotNull { group ->
        val optionId = selected[group.id]?.singleOrNull() ?: return@mapNotNull null
        val option = group.options.singleOrNull { it.id == optionId && it.active } ?: return@mapNotNull null
        val source = option.imageUrl?.trim()?.takeIf { catalogPhotoRequestUrl(id, it) != null }
        ProductColorSelection(group.id, optionId, option.name, source)
    }
    return colors.firstOrNull { it.imageSource != null } ?: colors.firstOrNull()
}

internal val SequoProduct.catalogCameraVersion: Instant?
    get() = capturedAtLabel?.takeIf { isCameraVerified }?.let { label ->
        runCatching { Instant.parse(label) }.getOrNull()
    }

internal fun catalogPhotoRequestUrl(productId: String, source: String?, cameraVersion: Instant? = null): String? =
    when {
        source == "/api/catalog/products/$productId/image" -> {
            val url = NetworkConfig.BaseUrl.trimEnd('/') + source
            if (cameraVersion == null) url
            else "$url?v=${cameraVersion.epochSeconds}.${cameraVersion.nanosecondsOfSecond}"
        }
        source?.startsWith("https://") == true -> source
        else -> null
    }
