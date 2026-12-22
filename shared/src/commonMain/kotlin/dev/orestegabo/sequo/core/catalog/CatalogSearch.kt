package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.reference.HumanReference
import dev.orestegabo.sequo.reference.PublicReferenceKind

/** Searches only the current server catalog and retains its product and seller identity. */
internal fun CatalogSnapshot.searchProducts(query: String): List<SequoProductListing> {
    val terms = query.searchText().split(' ').filter(String::isNotBlank)
    if (terms.isEmpty()) return emptyList()
    val reference = catalogPublicReference(query)
    return products.mapNotNull { record ->
        val shop = record.shop ?: return@mapNotNull null
        if (record.product.id.isBlank()) return@mapNotNull null
        if (reference != null) {
            return@mapNotNull if (record.product.publicReference == reference || shop.publicReference == reference) {
                SequoProductListing(shop, record.product)
            } else null
        }
        val category = categories.firstOrNull { it.key == record.category }
        val subcategory = category?.subcategories?.firstOrNull { it.key == record.subcategory }
        val pack = record.product.productLibraryItem
        val searchable = listOfNotNull(
            record.product.name, record.product.detail, record.product.label,
            record.product.productReference?.name, record.product.productReference?.aliases?.joinToString(" "),
            record.product.optionHint, record.subcategory, record.category,
            category?.title, category?.titleFr, category?.aliases?.joinToString(" "),
            subcategory?.title, subcategory?.titleFr, subcategory?.aliases?.joinToString(" "),
            pack?.nameFr, pack?.brand, pack?.variant, pack?.packSummary, pack?.aliases?.joinToString(" "),
            shop.name, shop.area, shop.kind,
        ).joinToString(" ").searchText()
        if (terms.all(searchable::contains)) SequoProductListing(shop, record.product) else null
    }.distinctBy { it.product.id }
}

internal fun catalogPublicReference(input: String): String? = HumanReference.normalize(input)
    ?.takeIf { it.first() == PublicReferenceKind.PRODUCT.prefix || it.first() == PublicReferenceKind.MERCHANT.prefix }

internal fun String.searchText(): String = buildString {
    this@searchText.lowercase().forEach { character ->
        when (character) {
            'à', 'â', 'ä', 'á', 'ã', 'å' -> append('a')
            'ç' -> append('c')
            'é', 'è', 'ê', 'ë' -> append('e')
            'î', 'ï', 'í', 'ì' -> append('i')
            'ô', 'ö', 'ó', 'ò', 'õ' -> append('o')
            'ù', 'û', 'ü', 'ú' -> append('u')
            'ÿ', 'ý' -> append('y')
            'œ' -> append("oe")
            'æ' -> append("ae")
            in '\u0300'..'\u036f' -> Unit
            else -> append(if (character.isLetterOrDigit()) character else ' ')
        }
    }
}

/** Group related offers for browsing; preserve every shop's purchasable listing ID. */
internal fun List<SequoProductListing>.sharedProductGroups(): List<List<SequoProductListing>> =
    groupBy { it.product.productReference?.id }.let { groups ->
        val shared = groups.filter { (id, offers) -> id != null && offers.map { it.product.merchantId ?: it.shop.name }.distinct().size > 1 }.keys
        groupBy { it.product.productReference?.id?.takeIf(shared::contains) }.values.toList()
    }
