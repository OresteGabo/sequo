package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.model.SequoProduct

internal fun SequoProduct.catalogPhotoSources(): List<String> =
    (listOfNotNull(imageUrl) + imageUrls)
        .map(String::trim)
        .mapNotNull { source -> catalogPhotoRequestUrl(id, source)?.let { source to it } }
        .distinctBy { (_, requestUrl) -> requestUrl }
        .map { (source, _) -> source }

internal fun catalogPhotoRequestUrl(productId: String, source: String?): String? =
    when {
        source == "/api/catalog/products/$productId/image" -> NetworkConfig.BaseUrl.trimEnd('/') + source
        source?.startsWith("https://") == true -> source
        else -> null
    }
