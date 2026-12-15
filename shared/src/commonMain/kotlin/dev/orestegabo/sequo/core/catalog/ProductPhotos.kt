package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.model.ProductOption
import dev.orestegabo.sequo.model.ProductOptionGroup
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

internal fun SequoProduct.selectedColor(selected: Map<String, Set<String>>): ProductColorSelection? =
    selectedColor(id, customizations, selected)

internal fun CartLine.thumbnailPhotoSource(catalogProduct: SequoProduct?): String? =
    selectedColor(product.id, product.customizations, selections.associate { it.groupId to it.optionIds })?.imageSource
        ?: (listOfNotNull(product.imageUrl) + product.imageUrls)
            .asSequence()
            .map(String::trim)
            .firstOrNull { catalogPhotoRequestUrl(product.id, it) != null }
        ?: catalogProduct?.catalogPhotoSources()?.firstOrNull()

internal fun SequoProduct.imageColorGroups(): List<ProductOptionGroup> =
    customizations.filter { group ->
        group.type == "COLOR" && group.maxChoices == 1 && group.options.any { colorPhotoSource(it) != null }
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
        ProductColorSelection(group.id, optionId, option.name, colorPhotoSource(productId, option))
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
