package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoShopType

internal data class HomeCategoryPreview(val category: SequoShopType, val product: SequoProduct)

internal fun CatalogSnapshot.homeCategoryPreviews(
    categories: List<SequoShopType>,
    excludingCategoryKey: String,
    limit: Int,
): List<HomeCategoryPreview> = categories.asSequence()
    .filter { it.key != excludingCategoryKey }
    .distinctBy { it.key }
    .mapNotNull { category ->
        products.firstOrNull { offer ->
            offer.category == category.key && offer.shop != null &&
                offer.product.id.isNotBlank() && offer.product.hasKnownPrice &&
                offer.product.catalogPhotoSources().isNotEmpty()
        }?.let { HomeCategoryPreview(category, it.product) }
    }
    .take(limit.coerceAtLeast(0))
    .toList()
