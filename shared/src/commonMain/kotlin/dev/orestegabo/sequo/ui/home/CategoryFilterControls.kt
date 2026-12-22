package dev.orestegabo.sequo.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.CategoryBrowseChoices
import dev.orestegabo.sequo.core.catalog.CategoryBrowseFilters
import dev.orestegabo.sequo.core.catalog.CategoryBrowseSort
import dev.orestegabo.sequo.feature.settings.appCatalogText
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.ui.components.SequoErrorKind
import dev.orestegabo.sequo.ui.components.SequoErrorPanel
import sequo.shared.generated.resources.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryFilterControls(
    choices: CategoryBrowseChoices?,
    choicesFailed: Boolean,
    onOpenFilters: () -> Unit,
    filters: CategoryBrowseFilters,
    sort: CategoryBrowseSort,
    onFiltersChanged: (CategoryBrowseFilters) -> Unit,
    onSortChanged: (CategoryBrowseSort) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showFilters by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    val filterLabel = appText(Res.string.category_filter_title)
    val filterCount = filters.activeCount
    val sortAction = appText(Res.string.category_sort_action)

    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                onOpenFilters()
                showFilters = true
            },
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (filterCount > 0) "$filterLabel ($filterCount)" else filterLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.weight(1f)) {
            OutlinedButton(
                onClick = { showSort = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = if (sort == CategoryBrowseSort.Featured) null else sortAction,
                    modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (sort == CategoryBrowseSort.Featured) sortAction else appText(sort.label()),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DropdownMenu(expanded = showSort, onDismissRequest = { showSort = false }) {
                CategoryBrowseSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(appText(option.label())) },
                        onClick = {
                            onSortChanged(option)
                            showSort = false
                        },
                        modifier = Modifier.semantics { selected = sort == option },
                        trailingIcon = { if (sort == option) Icon(Icons.Filled.Check, contentDescription = null) },
                    )
                }
            }
        }
    }

    if (showFilters && choices == null) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                if (choicesFailed) {
                    SequoErrorPanel(SequoErrorKind.Server, onRetry = onOpenFilters)
                } else CircularProgressIndicator()
            }
        }
    } else if (showFilters && choices != null) CategoryFilterSheet(
        choices = choices,
        filters = filters,
        onDismiss = { showFilters = false },
        onApply = {
            onFiltersChanged(it)
            showFilters = false
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CategoryFilterSheet(
    choices: CategoryBrowseChoices,
    filters: CategoryBrowseFilters,
    onDismiss: () -> Unit,
    onApply: (CategoryBrowseFilters) -> Unit,
) {
    var draft by remember { mutableStateOf(filters) }
    var minimum by remember { mutableStateOf(filters.minPriceCfa?.toString().orEmpty()) }
    var maximum by remember { mutableStateOf(filters.maxPriceCfa?.toString().orEmpty()) }

    val minPrice = minimum.parsePrice()
    val maxPrice = maximum.parsePrice()
    val invalidMin = minimum.isNotBlank() && minPrice == null
    val invalidMax = maximum.isNotBlank() && maxPrice == null
    val invalidRange = minPrice != null && maxPrice != null && minPrice > maxPrice

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(appText(Res.string.category_filter_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = appText(Res.string.settings_close))
                }
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val columns = if (maxWidth >= 320.dp * fontScale) 2 else 1
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = columns,
                        ) {
                            val field = Modifier.weight(1f)
                            FilterChoice(
                                appText(Res.string.browse_product_type), draft.productType,
                                choices.productTypes.map { key ->
                                    val label = choices.productTypeLabels[key]
                                    key to appCatalogText(label?.title ?: key, label?.titleFr)
                                }, field,
                            ) { draft = draft.copy(productType = it) }
                            FilterChoice(
                                appText(Res.string.category_filter_shop), draft.shopId,
                                choices.shops.map { it.id to it.name }, field,
                            ) { draft = draft.copy(shopId = it) }
                            FilterChoice(
                                appText(Res.string.browse_shop_area), draft.area,
                                choices.areas.map { it to it }, field,
                            ) { draft = draft.copy(area = it) }
                            FilterChoice(
                                appText(Res.string.category_filter_size), draft.size,
                                choices.sizes.map { it to appCatalogText(it) }, field,
                            ) { draft = draft.copy(size = it) }
                            FilterChoice(
                                appText(Res.string.category_filter_color), draft.color,
                                choices.colors.map { it to appCatalogText(it) }, field,
                            ) { draft = draft.copy(color = it) }
                        }

                        Text(appText(Res.string.category_filter_price), style = MaterialTheme.typography.titleSmall)
                        val priceFields: @Composable (Modifier) -> Unit = { fieldModifier ->
                            OutlinedTextField(
                                value = minimum,
                                onValueChange = { minimum = it },
                                modifier = fieldModifier,
                                label = { Text(appText(Res.string.category_filter_min_price)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                isError = invalidMin || invalidRange,
                            )
                            OutlinedTextField(
                                value = maximum,
                                onValueChange = { maximum = it },
                                modifier = fieldModifier,
                                label = { Text(appText(Res.string.category_filter_max_price)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                isError = invalidMax || invalidRange,
                            )
                        }
                        if (columns == 2) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                priceFields(Modifier.weight(1f))
                            }
                        } else {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                priceFields(Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                if (invalidMin || invalidMax || invalidRange) {
                    Text(
                        appText(if (invalidRange) Res.string.category_filter_price_range_error else Res.string.category_filter_price_error),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Column(Modifier.fillMaxWidth()) {
                    FilterToggle(appText(Res.string.category_filter_discounted), draft.onlyDiscounted) {
                        draft = draft.copy(onlyDiscounted = it)
                    }
                    FilterToggle(appText(Res.string.category_filter_negotiable), draft.onlyNegotiable) {
                        draft = draft.copy(onlyNegotiable = it)
                    }
                    if (choices.canFilterOpenShops || draft.onlyOpenShops) {
                        FilterToggle(appText(Res.string.category_filter_open), draft.onlyOpenShops) {
                            draft = draft.copy(onlyOpenShops = it)
                        }
                    }
                }
            }
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        draft = CategoryBrowseFilters()
                        minimum = ""
                        maximum = ""
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(appText(Res.string.category_filter_reset))
                }
                Button(
                    onClick = { onApply(draft.copy(minPriceCfa = minPrice, maxPriceCfa = maxPrice)) },
                    enabled = !invalidMin && !invalidMax && !invalidRange,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(appText(Res.string.category_filter_apply))
                }
            }
        }
    }
}

@Composable
private fun FilterChoice(
    label: String,
    selection: String?,
    choices: List<Pair<String, String>>,
    modifier: Modifier,
    onSelected: (String?) -> Unit,
) {
    if (choices.isEmpty() && selection == null) return
    var expanded by remember { mutableStateOf(false) }
    val allLabel = appText(Res.string.category_filter_any)
    val selectedLabel = choices.firstOrNull { it.first == selection }?.second ?: allLabel

    Box(modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(selectedLabel, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 320.dp),
        ) {
            DropdownMenuItem(
                text = { Text(allLabel) },
                onClick = {
                    onSelected(null)
                    expanded = false
                },
                modifier = Modifier.semantics { selected = selection == null },
                trailingIcon = { if (selection == null) Icon(Icons.Filled.Check, contentDescription = null) },
            )
            choices.forEach { (value, title) ->
                DropdownMenuItem(
                    text = { Text(title) },
                    onClick = {
                        onSelected(value)
                        expanded = false
                    },
                    modifier = Modifier.semantics { selected = selection == value },
                    trailingIcon = { if (selection == value) Icon(Icons.Filled.Check, contentDescription = null) },
                )
            }
        }
    }
}

@Composable
private fun FilterToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
}

private fun String.parsePrice(): Int? = filterNot { it.isWhitespace() }
    .takeIf { it.isNotEmpty() && it.all { digit -> digit in '0'..'9' } }
    ?.toIntOrNull()

private fun CategoryBrowseSort.label() = when (this) {
    CategoryBrowseSort.Featured -> Res.string.category_sort_featured
    CategoryBrowseSort.PriceLowToHigh -> Res.string.search_sort_price_low
    CategoryBrowseSort.PriceHighToLow -> Res.string.search_sort_price_high
    CategoryBrowseSort.Name -> Res.string.category_sort_name
    CategoryBrowseSort.Nearest -> Res.string.search_sort_nearest
    CategoryBrowseSort.TopRated -> Res.string.category_sort_rating
}
