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
