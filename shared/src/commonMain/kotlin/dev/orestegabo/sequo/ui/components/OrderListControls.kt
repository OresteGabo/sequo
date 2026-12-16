package dev.orestegabo.sequo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.settings.appText
import sequo.shared.generated.resources.*

internal data class OrderFilterTab(val key: String, val label: String, val count: Int? = null)

private val OrderControlShape = RoundedCornerShape(16.dp)

@Composable
internal fun OrderSearchRow(
    query: String,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val placeholder = appText(Res.string.orders_search_placeholder)
    val keyboard = LocalSoftwareKeyboardController.current
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth().focusRequester(focusRequester)
            .semantics { contentDescription = placeholder },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        decorationBox = { input ->
            Row(
                Modifier.heightIn(min = 48.dp)
                    .background(colors.surface, OrderControlShape)
                    .border(1.dp, colors.outlineVariant, OrderControlShape)
                    .padding(start = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    if (query.isEmpty()) Text(
                        placeholder,
                        modifier = Modifier.clearAndSetSemantics {},
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                    )
                    input()
                }
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = appText(Res.string.orders_clear_search), modifier = Modifier.size(18.dp))
                    }
                } else Spacer(Modifier.width(8.dp))
            }
        },
    )
}

@Composable
internal fun OrderFiltersButton(
    onClick: () -> Unit,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val filterState = if (active) appText(Res.string.orders_filters_active) else null
    OutlinedIconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp).semantics { filterState?.let { stateDescription = it } },
        shape = OrderControlShape,
        colors = IconButtonDefaults.outlinedIconButtonColors(
            containerColor = if (active) colors.primaryContainer else colors.surface,
            contentColor = if (active) colors.onPrimaryContainer else colors.onSurface,
        ),
        border = BorderStroke(1.dp, if (active) colors.primary else colors.outlineVariant),
    ) {
        BadgedBox(badge = { if (active) Badge(containerColor = colors.primary) }) {
            Icon(Icons.Filled.Tune, contentDescription = appText(Res.string.orders_open_filters), modifier = Modifier.size(21.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OrderFilterBar(
    tabs: List<OrderFilterTab>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    onRefresh: () -> Unit,
    refreshing: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val selectedTab = remember { BringIntoViewRequester() }
    LaunchedEffect(selectedKey) {
        if (tabs.any { it.key == selectedKey }) selectedTab.bringIntoView()
    }
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val railWidth = maxWidth
            val leadingInset = 4.dp
            val trailingInset = 10.dp
            val minimumTabWidth = (railWidth - leadingInset - trailingInset).coerceAtLeast(0.dp) /
                tabs.size.coerceAtLeast(1)
            Box(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.matchParentSize()
                        .padding(vertical = 4.dp)
                        .background(colors.surfaceContainer, CircleShape)
                        .border(1.dp, colors.outlineVariant, CircleShape),
                )
                Row(
                    Modifier.fillMaxWidth()
                        .clip(CircleShape)
                        .horizontalScroll(rememberScrollState())
                        .widthIn(min = railWidth)
                        .padding(start = leadingInset, end = trailingInset)
                        .selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    for (tab in tabs) {
                        val selected = tab.key == selectedKey
                        OrderFilterChip(
                            tab, selected, minimumTabWidth, onClick = { onSelect(tab.key) },
                            modifier = if (selected) Modifier.bringIntoViewRequester(selectedTab) else Modifier,
                        )
                    }
                }
            }
        }
        OutlinedIconButton(
            onClick = onRefresh,
            enabled = !refreshing,
            modifier = Modifier.size(48.dp),
            shape = CircleShape,
            colors = IconButtonDefaults.outlinedIconButtonColors(containerColor = colors.surface, contentColor = colors.onSurface),
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            if (refreshing) {
                val refreshLabel = appText(Res.string.orders_refreshing)
                CircularProgressIndicator(Modifier.size(18.dp).semantics { contentDescription = refreshLabel }, strokeWidth = 2.dp)
            } else {
                Icon(Icons.Filled.Refresh, contentDescription = appText(Res.string.cart_refresh), modifier = Modifier.size(21.dp))
            }
        }
    }
}

@Composable
private fun OrderFilterChip(
    tab: OrderFilterTab,
    selected: Boolean,
    minimumWidth: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val labelColor = if (selected) colors.onPrimary else lerp(colors.onSurfaceVariant, colors.onSurface, 0.1f)
    Box(
        modifier.heightIn(min = 48.dp).clip(CircleShape)
            .selectable(selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(min = minimumWidth),
            shape = CircleShape,
            color = if (selected) colors.primary else Color.Transparent,
            contentColor = labelColor,
        ) {
            Row(
                Modifier.heightIn(min = 32.dp).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            ) {
                Text(
                    tab.label,
                    maxLines = 1,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                )
                tab.count?.let { count ->
                    Surface(
                        shape = CircleShape,
                        color = if (selected) labelColor.copy(alpha = 0.18f) else colors.primaryContainer,
                        contentColor = if (selected) labelColor else colors.onPrimaryContainer,
                    ) {
                        Box(
                            Modifier.defaultMinSize(minWidth = 20.dp, minHeight = 20.dp).padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(count.toString(), maxLines = 1, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
