package dev.orestegabo.sequo.ui.orders

import dev.orestegabo.sequo.core.catalog.searchText

/** Searches public display references and item names in the customer's order history. */
internal fun orderMatchesSearch(query: String, references: List<String>, itemNames: List<String>): Boolean {
    val terms = query.searchText().split(' ').filter(String::isNotBlank)
    if (terms.isEmpty()) return true

    val searchableReferences = references.map { it.searchText().replace(" ", "") }
    val searchableNames = itemNames.map { it.searchText() }
    return terms.all { term ->
        searchableReferences.any { it.contains(term) } || searchableNames.any { it.contains(term) }
    }
}
