package dev.orestegabo.sequo.ui.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.ui.components.StatusTone
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

internal data class OrderListFilters(
    val status: StatusTone? = null,
    val oldestFirst: Boolean = false,
) {
    val isActive: Boolean get() = status != null || oldestFirst
}

private val statusOptions = listOf(
    null to Res.string.orders_filter_any_status,
    StatusTone.AwaitingPayment to Res.string.orders_awaiting_payment,
    StatusTone.InTransit to Res.string.orders_tracking_on_the_way,
    StatusTone.Delivered to Res.string.orders_delivered,
    StatusTone.Cancelled to Res.string.orders_tracking_cancelled,
    StatusTone.ReturnRequested to Res.string.orders_filter_returns_refunds,
    StatusTone.PaymentFailed to Res.string.orders_tile_payment_failed,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OrderFiltersSheet(
    current: OrderListFilters,
    onApply: (OrderListFilters) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(current) { mutableStateOf(current) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(appText(Res.string.orders_filter_status), style = MaterialTheme.typography.titleMedium)
            OrderFilterChoices(statusOptions, draft.status) { draft = draft.copy(status = it) }
            Text(appText(Res.string.orders_filter_sort), style = MaterialTheme.typography.titleMedium)
            OrderFilterChoices(
                listOf(false to Res.string.orders_filter_newest, true to Res.string.orders_filter_oldest),
                draft.oldestFirst,
            ) { draft = draft.copy(oldestFirst = it) }
            Button(onClick = { onApply(draft) }, modifier = Modifier.fillMaxWidth()) {
                Text(appText(Res.string.orders_filter_apply))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> OrderFilterChoices(options: List<Pair<T, StringResource>>, selected: T, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((key, label) in options) {
            FilterChip(selected = selected == key, onClick = { onSelect(key) }, label = { Text(appText(label)) })
        }
    }
}
