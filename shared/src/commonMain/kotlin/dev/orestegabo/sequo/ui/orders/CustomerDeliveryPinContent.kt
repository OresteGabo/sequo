package dev.orestegabo.sequo.ui.orders

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.orestegabo.sequo.core.catalog.CustomerDeliveryPin
import dev.orestegabo.sequo.core.catalog.CustomerDeliveryPinUnavailable
import dev.orestegabo.sequo.feature.settings.appText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*
import kotlin.time.Clock
import kotlin.time.Instant

@Composable
internal fun CustomerDeliveryPinContent(load: suspend () -> CustomerDeliveryPin) {
    var credential by remember { mutableStateOf<CustomerDeliveryPin?>(null) }
    var issue by remember { mutableStateOf<StringResource?>(null) }
    var loading by remember { mutableStateOf(false) }
    var request by remember { mutableStateOf<Job?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                awaitCancellation()
            } finally {
                request?.cancel()
                credential = null
                issue = null
            }
        }
    }
    LaunchedEffect(credential) {
        credential?.let {
            delay((Instant.parse(it.expiresAt) - Clock.System.now()).inWholeMilliseconds.coerceAtLeast(0))
            credential = null
            issue = Res.string.delivery_pin_expired
        }
    }

    TextButton(enabled = !loading, onClick = {
        if (credential != null) {
            credential = null
        } else if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            loading = true
            issue = null
            request = scope.launch {
                try {
                    val issued = load()
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
                    if (Instant.parse(issued.expiresAt) > Clock.System.now()) credential = issued
                    else issue = Res.string.delivery_pin_expired
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (unavailable: CustomerDeliveryPinUnavailable) {
                    issue = if (unavailable.supportRequired) Res.string.delivery_pin_support else Res.string.delivery_pin_unavailable
                } catch (_: Exception) {
                    issue = Res.string.delivery_pin_load_failed
                } finally {
                    loading = false
                }
            }
        }
    }) {
        Text(appText(when {
            loading -> Res.string.delivery_pin_loading
            credential != null -> Res.string.delivery_pin_hide
            else -> Res.string.delivery_pin_show
        }))
    }
    credential?.let {
        Text(it.pin, style = MaterialTheme.typography.headlineMedium)
        Text(appText(Res.string.delivery_pin_instructions), style = MaterialTheme.typography.bodySmall)
    }
    issue?.let { Text(appText(it), color = MaterialTheme.colorScheme.onSurfaceVariant) }
}
