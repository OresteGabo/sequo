package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.model.ProductOption
import dev.orestegabo.sequo.model.ProductOptionGroup
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoProductLibraryItem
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
    val thumbnailSource: String?,
)

internal fun SequoProduct.selectedColor(selected: Map<String, Set<String>>): ProductColorSelection? =
    selectedColor(id, customizations, selected)

internal fun SequoProduct.thumbnailFor(source: String?): String? =
    matchingProductThumbnail(id, source, thumbnailUrl)
        ?: customizations.asSequence().filter { it.type == "COLOR" }.flatMap { it.options.asSequence() }
            .firstNotNullOfOrNull { option ->
                if (option.imageUrl == source) matchingProductThumbnail(id, source, option.thumbnailUrl) else null
            }

internal fun CartLine.thumbnailPhotoSource(catalogProduct: SequoProduct?): String? {
    val color = selectedColor(product.id, product.customizations, selections.associate { it.groupId to it.optionIds })
    val source = color?.imageSource
        ?: (listOfNotNull(product.imageUrl) + product.imageUrls)
            .asSequence()
            .map(String::trim)
            .firstOrNull { catalogPhotoRequestUrl(product.id, it) != null }
        ?: catalogProduct?.catalogPhotoSources()?.firstOrNull()
    return color?.thumbnailSource
        ?: matchingProductThumbnail(product.id, source, product.thumbnailUrl)
        ?: catalogProduct?.thumbnailFor(source)
        ?: source
}

private fun matchingProductThumbnail(productId: String, source: String?, thumbnailUrl: String?): String? =
    thumbnailUrl?.takeIf { source != null && isManagedProductPhoto(productId, source) && it == "$source?variant=thumbnail" }

internal fun SequoProduct.featuredColorGroups(): List<ProductOptionGroup> =
    customizations.filter { group ->
        group.type == "COLOR" && group.maxChoices == 1 &&
            (group.options.size > 1 || group.options.any { colorPhotoSource(it) != null })
    }

internal fun SequoProduct.colorPhotoSource(option: ProductOption): String? = colorPhotoSource(id, option)

internal fun ProductOptionGroup.selectColor(
    optionId: String,
    selected: Map<String, Set<String>>,
): Map<String, Set<String>> {
    if (type != "COLOR" || maxChoices != 1 || options.none { it.id == optionId && it.active }) return selected
    val optionIds = if (minChoices == 0 && optionId in selected[id].orEmpty()) emptySet() else setOf(optionId)
    return selected + (id to optionIds)
}

private fun colorPhotoSource(productId: String, option: ProductOption): String? =
    option.imageUrl?.trim()?.takeIf { catalogPhotoRequestUrl(productId, it) != null }

private fun selectedColor(
    productId: String,
    customizations: List<ProductOptionGroup>,
    selected: Map<String, Set<String>>,
): ProductColorSelection? {
    val colors = customizations.filter { it.type == "COLOR" }.mapNotNull { group ->
        val optionId = selected[group.id]?.singleOrNull() ?: return@mapNotNull null
        val option = group.options.singleOrNull { it.id == optionId && it.active } ?: return@mapNotNull null
        val source = colorPhotoSource(productId, option)
        ProductColorSelection(group.id, optionId, option.name, source, matchingProductThumbnail(productId, source, option.thumbnailUrl))
    }
    return colors.firstOrNull { it.imageSource != null } ?: colors.firstOrNull()
}

internal val SequoProduct.catalogCameraVersion: Instant?
    get() = capturedAtLabel?.takeIf { isCameraVerified }?.let { label ->
        runCatching { Instant.parse(label) }.getOrNull()
    }

internal fun catalogPhotoRequestUrl(productId: String, source: String?, cameraVersion: Instant? = null): String? {
    if (source == null) return null
    val original = source.removeSuffix("?variant=thumbnail")
    return when {
        source == original && libraryPhotoId(productId, source) != null -> NetworkConfig.BaseUrl.trimEnd('/') + source
        isManagedProductPhoto(productId, original) -> {
            val url = NetworkConfig.BaseUrl.trimEnd('/') + source
            if (cameraVersion == null) url else {
                val separator = if (source == original) '?' else '&'
                "$url${separator}v=${cameraVersion.epochSeconds}.${cameraVersion.nanosecondsOfSecond}"
            }
        }
        source.startsWith("https://") -> source
        else -> null
    }
}

private val galleryImageRoute = Regex("/gallery/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/image")
private val catalogUuid = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
private val libraryImageRoute = Regex("/api/catalog/packaged-items/($catalogUuid)/images/($catalogUuid)")

private fun libraryPhotoId(itemId: String, source: String): String? = libraryImageRoute.matchEntire(source)
    ?.takeIf { it.groupValues[1] == itemId }?.groupValues?.get(2)

internal fun SequoProductLibraryItem.offerGallerySources(productId: String): List<String> =
    (listOfNotNull(imageUrl) + imageUrls).mapNotNull { source ->
        libraryPhotoId(id, source)?.let { imageId -> "/api/catalog/products/$productId/gallery/$imageId/image" }
    }.distinct()

private fun isManagedProductPhoto(productId: String, source: String): Boolean {
    val prefix = "/api/catalog/products/$productId"
    if (!source.startsWith(prefix)) return false
    val route = source.removePrefix(prefix)
    return route == "/image" || galleryImageRoute.matches(route)
}
