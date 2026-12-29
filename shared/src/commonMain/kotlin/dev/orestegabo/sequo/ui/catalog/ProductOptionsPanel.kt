package dev.orestegabo.sequo.ui.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.ProductOptionsClient
import dev.orestegabo.sequo.core.catalog.ProductOptionsQuote
import dev.orestegabo.sequo.core.catalog.ProductPurchaseProblem
import dev.orestegabo.sequo.core.catalog.productPurchaseProblem
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.*
import dev.orestegabo.sequo.model.*
import dev.orestegabo.sequo.ui.components.SequoPrimaryButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import sequo.shared.generated.resources.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProductOptionsPanel(
    product: SequoProduct,
    negotiatedBasePriceCfa: Int? = null,
    quantity: Int = 1,
    onQuantityChange: ((Int) -> Unit)? = null,
    selected: Map<String, Set<String>>,
    onSelectOptions: (Map<String, Set<String>>) -> Unit,
    featuredColorGroupIds: Set<String>,
    busy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    initialPreparationNote: String? = null,
    onPurchaseProblem: (ProductPurchaseProblem) -> Unit,
    present: @Composable (details: @Composable () -> Unit, purchase: @Composable () -> Unit) -> Unit,
    onAdd: suspend (String, List<ProductOptionSelection>, String?) -> Int?,
) {
    var preparationNote by rememberSaveable(product.id, product.preparationNotesAllowed, initialPreparationNote) {
        mutableStateOf(initialPreparationNote.takeIf { product.preparationNotesAllowed }.orEmpty())
    }
    val noteValid = !product.preparationNotesAllowed || preparationNote.isValidPreparationNote()
    val complete = product.purchaseSelectionsComplete(selected)
    val requiredChoicesUnavailable = product.requiredChoicesUnavailable
    val selections = product.customizations.mapNotNull { group ->
        selected[group.id]?.takeIf { it.isNotEmpty() }?.let { ProductOptionSelection(group.id, it) }
    }
    var failed by remember(product.id, selections) { mutableStateOf(false) }
    var confirmedPrice by remember(product.id, selections) { mutableStateOf<Int?>(null) }
    var retry by remember(product.id, selections) { mutableStateOf(0) }
    var quote by remember(product.id, product.priceCfa, product.customizations, product.variantMatrix, selections, retry) {
        mutableStateOf<ProductOptionsQuote?>(null)
    }
    var quoteFailed by remember(product.id, product.priceCfa, product.customizations, product.variantMatrix, selections, retry) {
        mutableStateOf(false)
    }
    val quoting = complete && quote == null && !quoteFailed
    val negotiatedSelectionTotal = quote?.takeIf { it.measurementAmount == null }?.let { actual ->
        negotiatedBasePriceCfa?.let { it.toLong() + actual.optionPriceCfa }
    }
    val invalidNegotiatedTotal = negotiatedSelectionTotal != null && negotiatedSelectionTotal !in 1L..Int.MAX_VALUE.toLong()
    val client = remember { ProductOptionsClient() }
    DisposableEffect(client) { onDispose { client.close() } }
    LaunchedEffect(product.id, product.priceCfa, product.customizations, product.variantMatrix, selections, complete, retry) {
        if (complete) {
            try {
                quote = client.quote(product.id, selections)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val problem = error.productPurchaseProblem()
                if (problem == null) quoteFailed = true else onPurchaseProblem(problem)
            }
        }
    }
    val scope = rememberCoroutineScope()
    val details: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            product.customizations.filterNot { it.id in featuredColorGroupIds }.forEach { group ->
                val choices = selected[group.id].orEmpty()
                val max = group.availableChoiceLimit()
                val singleChoice = group.maxChoices == 1
                val sellingVariant = group.type in setOf("SIZE", "COLOR", "MEASURE")
                val unavailable = group.minChoices > max
                Text(group.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                val hint = when {
                    unavailable -> appText(Res.string.food_required_options_unavailable)
                    max == 0 -> appText(Res.string.food_optional_options_unavailable)
                    sellingVariant || (singleChoice && group.minChoices == 1) -> appText(Res.string.selling_choose_one)
                    group.minChoices == 0 -> appText(Res.string.food_optional_choice_limit).replace("{max}", max.toString())
                    else -> {
                        val count = if (group.minChoices == max) max.toString() else "${group.minChoices}–$max"
                        appText(Res.string.food_required_choice_limit).replace("{count}", count)
                    }
                }
                Text(hint, style = MaterialTheme.typography.bodySmall,
                    color = if (unavailable) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                fun select(option: ProductOption) {
                    val next = when {
                        option.id in choices -> choices - option.id
                        singleChoice -> setOf(option.id)
                        else -> choices + option.id
                    }
                    onSelectOptions(selected + (group.id to next))
                }
                val unavailableOptionLabel = appText(Res.string.product_option_unavailable)
                fun optionDetail(option: ProductOption): String? = when {
                    !product.variantChoiceAvailable(group, option, selected) -> unavailableOptionLabel
                    product.variantMatrix?.enforceCombinations == true && group.type in setOf("SIZE", "COLOR") -> null
                    option.priceDeltaCfa > 0 -> "+${formatCfa(option.priceDeltaCfa)}"
                    else -> null
                }
                if (sellingVariant) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        group.options.forEach { option ->
                            FilterChip(
                                selected = option.id in choices,
                                enabled = !busy && product.variantChoiceAvailable(group, option, selected),
                                onClick = { select(option) },
                                shape = RoundedCornerShape(9.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                ),
                                leadingIcon = if (option.id in choices) ({ Icon(Icons.Filled.Check, null, Modifier.size(15.dp)) }) else null,
                                label = {
                                    Text(listOfNotNull(option.displayLabel(group), optionDetail(option)).joinToString(" · "))
                                },
                            )
                        }
                    }
                    if (group.type == "MEASURE") Text(appText(Res.string.selling_portion_hint),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (group.type == "PREPARATION" && singleChoice) {
                    val colors = MaterialTheme.colorScheme
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        group.options.forEach { option ->
                            val checked = option.id in choices
                            Surface(
                                selected = checked,
                                onClick = { select(option) },
                                enabled = !busy && option.active,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .semantics { role = Role.RadioButton },
                                shape = MaterialTheme.shapes.medium,
                                color = if (checked) colors.secondaryContainer else colors.surface,
                                contentColor = when {
                                    !option.active || busy -> colors.onSurface.copy(alpha = 0.6f)
                                    checked -> colors.onSecondaryContainer
                                    else -> colors.onSurface
                                },
                                border = BorderStroke(
                                    if (checked) 2.dp else 1.dp,
                                    if (checked) colors.primary else colors.outlineVariant,
                                ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(option.name, style = MaterialTheme.typography.bodyMedium)
                                    optionDetail(option)?.let { detail ->
                                        Text(detail, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                } else group.options.forEach { option ->
                    val checked = option.id in choices
                    val enabled = !busy && option.active && max > 0 && (checked || singleChoice || choices.size < max)
                    Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled,
                        role = if (singleChoice) Role.RadioButton else Role.Checkbox,
                        onValueChange = { select(option) }).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (singleChoice) RadioButton(selected = checked, enabled = enabled, onClick = null)
                        else Checkbox(checked = checked, enabled = enabled, onCheckedChange = null)
                        Text(option.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        optionDetail(option)?.let { detail ->
                            Text(detail, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (!complete && !requiredChoicesUnavailable) Text(appText(Res.string.selling_required_choices),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (product.preparationNotesAllowed) {
                OutlinedTextField(
                    value = preparationNote,
                    onValueChange = { preparationNote = it; confirmedPrice = null; failed = false },
                    label = { Text(appText(Res.string.food_preparation_note_optional)) },
                    shape = RoundedCornerShape(10.dp),
                    supportingText = {
                        if (!noteValid) Text(appText(Res.string.food_preparation_note_invalid))
                        else if (preparationNote.isNotEmpty()) Text("${preparationNote.length}/$ProductPreparationNoteMaxLength")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !busy,
                    isError = !noteValid,
                )
            }
            if (quoting) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (quoteFailed) {
                Text(appText(Res.string.selling_price_error), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { retry++ }) { Text(appText(Res.string.cart_refresh)) }
            }
            if (invalidNegotiatedTotal) Text(appText(Res.string.bargain_selection_price_invalid),
                color = MaterialTheme.colorScheme.error)
            quote?.let { actual ->
                if (invalidNegotiatedTotal || (negotiatedBasePriceCfa != null && actual.measurementAmount != null)) return@let
                val label = if (negotiatedBasePriceCfa == null) Res.string.selling_selected_price
                    else Res.string.bargain_selected_price
                val price = negotiatedSelectionTotal?.toInt() ?: actual.unitPriceCfa
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(appText(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(formatCfa(price), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (failed) Text(appText(Res.string.product_option_error), color = MaterialTheme.colorScheme.error)
            confirmedPrice?.let { Text(appText(Res.string.product_option_added) + " · ${formatCfa(it)}") }
        }
    }
    val purchase: @Composable () -> Unit = {
        val label = if (product.customizations.isNotEmpty()) appText(Res.string.product_option_add)
            else {
                val price = (negotiatedSelectionTotal?.takeIf { !invalidNegotiatedTotal }?.toInt() ?: quote?.unitPriceCfa)
                listOfNotNull(appText(Res.string.home_add), price?.let { formatCfa(it.toLong() * quantity) }).joinToString(" · ")
            }
        val button: @Composable (Modifier) -> Unit = { buttonModifier ->
            SequoPrimaryButton(label = label,
                enabled = !busy && complete && noteValid && quote != null && !quoting && !invalidNegotiatedTotal,
                modifier = buttonModifier, onClick = {
                    onBusyChange(true)
                    failed = false
                    confirmedPrice = null
                    scope.launch {
                        val note = preparationNote.takeIf { product.preparationNotesAllowed }.normalizedPreparationNote()
                        try { confirmedPrice = onAdd(product.id, selections, note) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) {
                            val problem = error.productPurchaseProblem()
                            if (problem == null) failed = true else onPurchaseProblem(problem)
                        }
                        finally { onBusyChange(false) }
                    }
                })
        }
        if (onQuantityChange == null) button(Modifier.fillMaxWidth())
        else ProductPurchaseRow(quantity, !busy, onQuantityChange) { button(Modifier.weight(1f)) }
    }
    present(details, purchase)
}
