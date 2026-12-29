package dev.orestegabo.sequo.ui.basket

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.orestegabo.sequo.core.catalog.FriendDeliveryRequest
import dev.orestegabo.sequo.core.platform.plainTextClipEntry
import dev.orestegabo.sequo.design.SequoPanel
import dev.orestegabo.sequo.feature.settings.appText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

@Composable
internal fun FriendDeliveryDestination(
    request: FriendDeliveryRequest?,
    loaded: Boolean,
    error: StringResource?,
    enabled: Boolean,
    onCreate: (String?) -> Unit,
    onCancel: () -> Unit,
    onRefresh: () -> Unit,
) {
    var sequoId by remember { mutableStateOf("") }
    val link = request?.link()
    var copied by remember(link) { mutableStateOf(false) }
    var copyFailed by remember(link) { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    SequoPanel {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!loaded && error == null) {
                Text(appText(Res.string.cart_loading))
            }
            error?.let {
                Text(
                    appText(it),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.error,
                )
            }
            when (request?.status) {
                "PENDING", "READY" -> {
                    Text(
                        appText(
                            if (request.status == "PENDING") Res.string.friend_delivery_waiting
                            else Res.string.friend_delivery_ready,
                        ),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    if (request.status == "READY") {
                        Text(
                            appText(Res.string.friend_delivery_handoff_code),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (link != null) {
                        Button(
                            onClick = {
                                scope.launch {
                                    try {
                                        clipboard.setClipEntry(plainTextClipEntry(link))
                                        copied = true
                                        copyFailed = false
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        copyFailed = true
                                    }
                                }
                            },
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(appText(if (copied) Res.string.friend_delivery_link_copied else Res.string.friend_delivery_copy_link))
                        }
                        if (copyFailed) Text(appText(Res.string.friend_delivery_copy_failed), color = colors.error)
                    }
                    TextButton(onClick = onCancel, enabled = enabled) {
                        Text(appText(Res.string.friend_delivery_cancel))
                    }
                }
                else -> if (loaded) {
                    val status = when (request?.status) {
                        "DECLINED" -> Res.string.friend_delivery_declined
                        "EXPIRED" -> Res.string.friend_delivery_expired
                        "CANCELLED" -> Res.string.friend_delivery_cancelled
                        else -> null
                    }
                    status?.let { Text(appText(it)) }
                    Text(appText(Res.string.friend_delivery_invite))
                    OutlinedTextField(
                        value = sequoId,
                        onValueChange = { sequoId = it.take(24) },
                        label = { Text(appText(Res.string.friend_delivery_id)) },
                        singleLine = true,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { onCreate(sequoId.trim()) },
                        enabled = enabled && sequoId.trim().matches(Regex("SQ-[0-9A-F]{16}", RegexOption.IGNORE_CASE)),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(appText(Res.string.friend_delivery_send))
                    }
                    OutlinedButton(
                        onClick = { onCreate(null) },
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(appText(Res.string.friend_delivery_create_link))
                    }
                }
            }
            if (request?.status == "PENDING" || error != null) {
                TextButton(onClick = onRefresh, enabled = enabled) {
                    Text(appText(Res.string.cart_refresh))
                }
            }
        }
    }
}

@Composable
internal fun rememberFriendDeliveryState(
    active: Boolean,
    load: suspend () -> List<FriendDeliveryRequest>,
    create: suspend (String?) -> FriendDeliveryRequest,
    cancel: suspend (String) -> FriendDeliveryRequest,
): FriendDeliveryState {
    val scope = rememberCoroutineScope()
    val currentLoad by rememberUpdatedState(load)
    val currentCreate by rememberUpdatedState(create)
    val currentCancel by rememberUpdatedState(cancel)
    val state = remember {
        FriendDeliveryState(scope, { currentLoad() }, { currentCreate(it) }, { currentCancel(it) })
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(active, state.refreshVersion, lifecycle) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                state.load()
                if (state.request?.active != true || state.error != null) break
                delay(15_000)
            } while (true)
        }
    }

    return state
}

internal class FriendDeliveryState(
    private val scope: CoroutineScope,
    private val loadRequests: suspend () -> List<FriendDeliveryRequest>,
    private val createRequest: suspend (String?) -> FriendDeliveryRequest,
    private val cancelRequest: suspend (String) -> FriendDeliveryRequest,
) {
    var request by mutableStateOf<FriendDeliveryRequest?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set
    var working by mutableStateOf(false)
        private set
    var error by mutableStateOf<StringResource?>(null)
        private set
    var refreshVersion by mutableIntStateOf(0)
        private set
    private var mutationVersion = 0

    val readyId: String? get() = request?.takeIf { it.status == "READY" && !working }?.id

    suspend fun load() {
        if (working) return
        val version = mutationVersion
        try {
            val requests = loadRequests()
            if (version != mutationVersion) return
            request = requests.firstOrNull { it.id == request?.id && it.active }
                ?: requests.firstOrNull { it.active }
                ?: requests.firstOrNull()
            loaded = true
            error = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (version == mutationVersion) error = Res.string.friend_delivery_failed
        }
    }

    fun create(sequoId: String?) = mutate {
        createRequest(sequoId)
    }

    fun cancel() {
        val id = request?.id ?: return
        mutate { cancelRequest(id) }
    }

    fun refresh() {
        refreshVersion++
    }

    private fun mutate(operation: suspend () -> FriendDeliveryRequest) {
        if (working || !loaded) return
        working = true
        mutationVersion++
        error = null
        scope.launch {
            try {
                request = operation()
                refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = Res.string.friend_delivery_failed
            } finally {
                working = false
            }
        }
    }
}
