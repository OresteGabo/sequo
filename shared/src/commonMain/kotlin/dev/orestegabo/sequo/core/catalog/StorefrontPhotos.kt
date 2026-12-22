package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.model.SequoShop

private val shopIdPattern = Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")
private val photoIdPattern = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

internal enum class StorefrontPhotoKind(val path: String) { Logo("logo"), Cover("cover") }

internal fun SequoShop.storefrontPhotoUrl(kind: StorefrontPhotoKind, thumbnail: Boolean = false): String? {
    val shopId = id?.takeIf(shopIdPattern::matches) ?: return null
    val source = when (kind) {
        StorefrontPhotoKind.Logo -> logoUrl
        StorefrontPhotoKind.Cover -> coverUrl
    } ?: return null
    val prefix = "/api/catalog/merchant-images/$shopId/${kind.path}/"
    if (!source.startsWith(prefix) || !photoIdPattern.matches(source.removePrefix(prefix))) return null
    val smaller = when (kind) {
        StorefrontPhotoKind.Logo -> logoThumbnailUrl
        StorefrontPhotoKind.Cover -> coverThumbnailUrl
    }?.takeIf { thumbnail && it == "$source?variant=thumbnail" }
    return NetworkConfig.BaseUrl.trimEnd('/') + (smaller ?: source)
}
