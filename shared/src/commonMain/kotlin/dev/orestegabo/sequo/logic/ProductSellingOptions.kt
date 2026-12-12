package dev.orestegabo.sequo.logic

import dev.orestegabo.sequo.model.*

internal fun productMeasureSymbol(unit: String?): String? = when (unit) {
    "KG" -> "kg"; "G" -> "g"; "L" -> "L"; "ML" -> "mL"; "M" -> "m"; "CM" -> "cm"; "UNIT" -> "pc"
    else -> null
}

internal fun ProductOption.displayLabel(group: ProductOptionGroup): String {
    val amount = measureAmount ?: return name
    val measured = "$amount ${productMeasureSymbol(group.unit) ?: return name}"
    return if (name.replace(" ", "").equals(measured.replace(" ", ""), ignoreCase = true)) measured else "$name ($measured)"
}

internal fun selectedProductOptionLabels(
    groups: List<ProductOptionGroup>,
    selections: List<ProductOptionSelection>,
): List<String> {
    val idsByGroup = selections.associate { it.groupId to it.optionIds }
    return groups.flatMap { group ->
        val ids = idsByGroup[group.id].orEmpty()
        group.options.filter { it.id in ids }.map { option ->
            when (group.type) {
                "MEASURE", "PREPARATION" -> option.displayLabel(group)
                else -> "${group.name}: ${option.name}"
            }
        }
    }
}

internal fun SequoProduct.priceUnitSuffix(): String = customizations.firstOrNull { it.type == "MEASURE" }
    ?.unit?.let(::productMeasureSymbol)?.let { " / $it" }.orEmpty()

internal fun formatProductPrice(product: SequoProduct, compact: Boolean = false): String =
    (if (compact) formatCompactCfa(product.priceCfa) else formatCfa(product.priceCfa)) + product.priceUnitSuffix()

internal fun ProductOptionGroup.availableChoiceLimit(): Int = minOf(maxChoices, options.count { it.active })

internal fun availableSelectionsForNewCartLine(
    groups: List<ProductOptionGroup>,
    previous: List<ProductOptionSelection>,
): Map<String, Set<String>> {
    val previousByGroup = previous.associate { it.groupId to it.optionIds }
    return groups.mapNotNull { group ->
        val selected = previousByGroup[group.id] ?: return@mapNotNull null
        val available = group.options.filter { it.active && it.id in selected }.map { it.id }.toSet()
        available.takeIf { it.isNotEmpty() && it.size <= group.availableChoiceLimit() }?.let { group.id to it }
    }.toMap()
}

internal const val ProductPreparationNoteMaxLength = 240

internal fun String.isValidPreparationNote(): Boolean = length <= ProductPreparationNoteMaxLength &&
    none { it in '\u0000'..'\u001f' || it in '\u007f'..'\u009f' || it == '\u2028' || it == '\u2029' }

internal fun String?.normalizedPreparationNote(): String? = this?.trim()?.takeIf(String::isNotEmpty)

internal fun productSelectionsComplete(groups: List<ProductOptionGroup>, selected: Map<String, Set<String>>): Boolean =
    groups.all { group ->
        val ids = selected[group.id].orEmpty()
        ids.size in group.minChoices..group.availableChoiceLimit() &&
            ids.all { id -> group.options.any { it.id == id && it.active } }
    }
