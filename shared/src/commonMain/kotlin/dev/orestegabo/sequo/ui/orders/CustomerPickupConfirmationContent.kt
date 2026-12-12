package dev.orestegabo.sequo.ui.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.catalog.CustomerPickupOutcome
import dev.orestegabo.sequo.design.SequoActionButton
import dev.orestegabo.sequo.feature.settings.appText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import sequo.shared.generated.resources.*
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
@Composable
internal fun CustomerPickupConfirmationContent(
    visible: Boolean,
    eligible: Boolean,
    confirm: suspend (String) -> CustomerPickupOutcome,
    check: suspend () -> CustomerPickupOutcome,
    onReadback: () -> Unit,
) {
    var operationId by rememberSaveable { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<CustomerPickupOutcome?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val result = outcome ?: operationId?.let { CustomerPickupOutcome.Unconfirmed }
    if (!visible || (!eligible && result == null)) return

    fun runAction(action: suspend () -> CustomerPickupOutcome) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                outcome = action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                outcome = CustomerPickupOutcome.Unconfirmed
            } finally {
                busy = false
            }
            onReadback()
        }
    }

    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val message = if (busy) Res.string.orders_customer_pickup_checking else when (result) {
            CustomerPickupOutcome.Confirmed -> Res.string.orders_customer_pickup_confirmed
            CustomerPickupOutcome.NoReceipt -> Res.string.orders_customer_pickup_no_receipt
            CustomerPickupOutcome.Unconfirmed -> Res.string.orders_customer_pickup_unconfirmed
            CustomerPickupOutcome.Changed -> Res.string.orders_customer_pickup_changed
            null -> null
        }
        message?.let { Text(appText(it), style = MaterialTheme.typography.bodyMedium) }
        if (!busy && result != null && result != CustomerPickupOutcome.Confirmed) {
            TextButton(onClick = { runAction(check) }) { Text(appText(Res.string.orders_customer_pickup_check)) }
        }
        if (eligible && !busy && (result == null || result == CustomerPickupOutcome.NoReceipt)) {
            SequoActionButton(onClick = { confirmOpen = true }, modifier = Modifier.fillMaxWidth()) {
                Text(appText(Res.string.orders_customer_pickup_confirm))
            }
        }
    }
    if (confirmOpen) AlertDialog(
        onDismissRequest = { confirmOpen = false },
        title = { Text(appText(Res.string.orders_customer_pickup_confirm)) },
        text = { Text(appText(Res.string.orders_customer_pickup_attestation)) },
        confirmButton = {
            TextButton(enabled = eligible && !busy, onClick = {
                confirmOpen = false
                val key = operationId ?: Uuid.random().toString().also { operationId = it }
                runAction { confirm(key) }
            }) { Text(appText(Res.string.orders_customer_pickup_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = { confirmOpen = false }) { Text(appText(Res.string.common_cancel)) }
        },
    )
}
