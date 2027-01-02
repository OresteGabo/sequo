package dev.orestegabo.sequo.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.orestegabo.sequo.core.account.RecipientDeliveryInbox
import dev.orestegabo.sequo.core.account.RecipientDeliveryReply
import dev.orestegabo.sequo.core.account.RecipientDeliveryRequest
import dev.orestegabo.sequo.core.account.RecipientDeliveryRequestClient
import dev.orestegabo.sequo.core.auth.SavedDeliveryAddress
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.platform.DeliveryCoordinates
import dev.orestegabo.sequo.core.platform.deliveryPin
import dev.orestegabo.sequo.core.platform.isInTogo
import dev.orestegabo.sequo.core.platform.plainTextClipEntry
import dev.orestegabo.sequo.core.platform.rememberCurrentDeliveryLocation
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.ui.basket.DeliveryAddressPin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

internal class RecipientDeliveryRequests(
    private val client: RecipientDeliveryRequestClient,
    private val accessToken: suspend () -> String?,
) {
    var inbox by mutableStateOf<RecipientDeliveryInbox?>(null)
        private set
    var inboxOpen by mutableStateOf(false)
    var selected by mutableStateOf<RecipientDeliveryRequest?>(null)
    var refreshCount by mutableIntStateOf(0)
        private set
    private val prompted = mutableSetOf<String>()
    private val answered = mutableSetOf<String>()

    suspend fun refresh(): Boolean {
        val token = accessToken()?.takeIf(String::isNotBlank) ?: return false
        val received = client.inbox(token)
        inbox = received.copy(incoming = received.incoming.filter { it.status == "PENDING" && it.id !in answered })
        return true
    }

    fun openInbox() {
        inboxOpen = true
        refreshCount++
    }

    fun openRequest(request: RecipientDeliveryRequest) {
        prompted += request.id
        selected = request
    }

    fun promptIfIdle() {
        if (inboxOpen || selected != null) return
        inbox?.incoming?.firstOrNull { it.id !in prompted }?.let(::openRequest)
    }

    suspend fun reply(request: RecipientDeliveryRequest, reply: RecipientDeliveryReply) {
        val token = checkNotNull(accessToken()?.takeIf(String::isNotBlank))
        client.reply(token, request.id, reply)
        dismissAnswered(request)
    }

    fun dismissAnswered(request: RecipientDeliveryRequest) {
        answered += request.id
        inbox = inbox?.let { it.copy(incoming = it.incoming.filterNot { row -> row.id == request.id }) }
        if (selected?.id == request.id) selected = null
        refreshCount++
    }
}

@Composable
internal fun rememberRecipientDeliveryRequests(
    accountId: String?,
    accessToken: suspend () -> String?,
): RecipientDeliveryRequests? {
    val currentAccount by rememberUpdatedState(accountId)
    val currentAccessToken by rememberUpdatedState(accessToken)
    if (accountId == null) return null
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val client = remember(accountId) { RecipientDeliveryRequestClient() }
    DisposableEffect(client) { onDispose(client::close) }
    val requests = remember(client) {
        RecipientDeliveryRequests(client) {
            if (currentAccount != accountId) null
            else currentAccessToken()?.takeIf { currentAccount == accountId }
        }
    }
    LaunchedEffect(lifecycle, requests, requests.refreshCount) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val refreshed = try {
                    requests.refresh()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: SequoApiException) {
                    if (failure.statusCode in setOf(401, 403, 404)) awaitCancellation()
                    false
                } catch (_: Exception) {
                    false
                }
                delay(if (refreshed) 30_000 else 60_000)
            }
        }
    }
    return requests
}

@Composable
internal fun RecipientDeliveryInboxEntry(requests: RecipientDeliveryRequests?) {
    if (requests?.inbox == null) return
    OutlinedButton(onClick = requests::openInbox, modifier = Modifier.fillMaxWidth()) {
        Text(appText(Res.string.recipient_delivery_requests))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecipientDeliveryRequestDialogs(
    requests: RecipientDeliveryRequests?,
    initialRecipientFirstName: String,
    initialRecipientLastName: String,
    loadSavedAddresses: suspend () -> List<SavedDeliveryAddress>,
    promptAllowed: Boolean,
) {
    if (requests == null) return
    LaunchedEffect(requests, requests.inbox?.incoming, promptAllowed) {
        if (promptAllowed) requests.promptIfIdle()
    }
    val selected = requests.selected
    if (selected != null) {
        key(selected.id) {
            RecipientDeliveryReplySheet(selected, initialRecipientFirstName, initialRecipientLastName, loadSavedAddresses, requests)
        }
    } else if (requests.inboxOpen) {
        val inbox = requests.inbox
        val clipboard = LocalClipboard.current
        val scope = rememberCoroutineScope()
        var copied by remember(inbox?.sequoId) { mutableStateOf(false) }
        RecipientDeliverySheet(onDismiss = { requests.inboxOpen = false }) {
            Text(appText(Res.string.recipient_delivery_requests), Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall)
            if (inbox == null) {
                Text(appText(Res.string.recipient_delivery_unavailable))
            } else {
                Text(appText(Res.string.recipient_delivery_share_id), style = MaterialTheme.typography.bodyMedium)
                Text(inbox.sequoId, style = MaterialTheme.typography.titleLarge)
                OutlinedButton(onClick = {
                    scope.launch {
                        clipboard.setClipEntry(plainTextClipEntry(inbox.sequoId))
                        copied = true
                    }
                }) {
                    Text(appText(if (copied) Res.string.recipient_delivery_copied else Res.string.recipient_delivery_copy))
                }
                if (inbox.incoming.isEmpty()) Text(appText(Res.string.recipient_delivery_empty))
                inbox.incoming.forEach { request ->
                    OutlinedButton(onClick = { requests.openRequest(request) }, modifier = Modifier.fillMaxWidth()) {
                        Text(request.senderLabel())
                    }
                }
            }
            TextButton(onClick = { requests.inboxOpen = false }) { Text(appText(Res.string.settings_close)) }
        }
    }
}

@Composable
private fun RecipientDeliveryReplySheet(
    request: RecipientDeliveryRequest,
    initialRecipientFirstName: String,
    initialRecipientLastName: String,
    loadSavedAddresses: suspend () -> List<SavedDeliveryAddress>,
    requests: RecipientDeliveryRequests,
) {
    var firstName by remember { mutableStateOf(initialRecipientFirstName.take(120)) }
    var lastName by remember { mutableStateOf(initialRecipientLastName.take(120)) }
    var phone by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var area by remember { mutableStateOf("") }
    var landmark by remember { mutableStateOf("") }
    var directions by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var savedAddresses by remember { mutableStateOf(emptyList<SavedDeliveryAddress>()) }
    var savedMenuOpen by remember { mutableStateOf(false) }
    var locationProblem by remember { mutableStateOf<StringResource?>(null) }
    var error by remember { mutableStateOf<StringResource?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val currentLocation = rememberCurrentDeliveryLocation()
    val coordinates = deliveryPin(pin)
    val pinOutsideTogo = coordinates != null && !coordinates.isInTogo()
    val compactPhone = phone.filterNot { it.isWhitespace() || it in "()-" }
    val recipientName = "${firstName.trim()} ${lastName.trim()}"
    val formComplete = firstName.isNotBlank() && lastName.isNotBlank() && recipientName.length <= 120 &&
        city.isNotBlank() && area.isNotBlank() && landmark.isNotBlank() && coordinates != null &&
        !pinOutsideTogo && TogoPhone.matches(compactPhone)
    val enabled = !busy && !locating && !unavailable

    LaunchedEffect(Unit) {
        try {
            savedAddresses = loadSavedAddresses().filter { it.coordinates()?.isInTogo() == true }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // GPS and pasted pins remain available when the address book cannot load.
        }
    }

    fun dismiss() {
        if (busy) return
        if (unavailable) requests.dismissAnswered(request) else requests.selected = null
    }

    fun locate() {
        if (!enabled) return
        locating = true
        locationProblem = null
        scope.launch {
            try {
                val point = currentLocation()
                when {
                    point == null || !point.valid() -> locationProblem = Res.string.cart_address_location_failed
                    !point.isInTogo() -> locationProblem = Res.string.cart_address_location_outside_togo
                    else -> pin = point.mapLink()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                locationProblem = Res.string.cart_address_location_failed
            } finally {
                locating = false
            }
        }
    }

    fun submit(reply: RecipientDeliveryReply) {
        if (!enabled) return
        busy = true
        error = null
        scope.launch {
            try {
                requests.reply(request, reply)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: SequoApiException) {
                unavailable = failure.statusCode in setOf(404, 409, 410)
                error = if (unavailable) Res.string.recipient_delivery_unavailable else Res.string.recipient_delivery_send_error
            } catch (_: Exception) {
                error = Res.string.recipient_delivery_send_error
            } finally {
                busy = false
            }
        }
    }

    RecipientDeliverySheet(onDismiss = ::dismiss, busy = busy) {
        Text(appText(Res.string.recipient_delivery_request), Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall)
        Text(request.senderLabel(), style = MaterialTheme.typography.titleMedium)
        Text(appText(Res.string.recipient_delivery_consent))
        if (error != null) {
            Text(appText(requireNotNull(error)), color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (!unavailable) {
            if (savedAddresses.isNotEmpty()) {
                OutlinedButton(onClick = { savedMenuOpen = true }, enabled = enabled) {
                    Text(appText(Res.string.recipient_delivery_saved))
                }
                DropdownMenu(expanded = savedMenuOpen, onDismissRequest = { savedMenuOpen = false }) {
                    savedAddresses.forEach { address ->
                        DropdownMenuItem(text = { Text(address.label) }, onClick = {
                            savedMenuOpen = false
                            phone = address.phoneNumber.take(32)
                            city = address.city.take(80)
                            area = address.area.orEmpty().take(100)
                            landmark = address.streetHint.orEmpty().take(180)
                            pin = address.coordinates()?.mapLink().orEmpty()
                            locationProblem = null
                        })
                    }
                }
            }
            ReplyField(firstName, Res.string.recipient_first_name, enabled) { firstName = it.take(120) }
            ReplyField(lastName, Res.string.recipient_last_name, enabled) { lastName = it.take(120) }
            if (recipientName.length > 120) {
                Text(appText(Res.string.recipient_name_too_long), color = MaterialTheme.colorScheme.error)
            }
            ReplyField(phone, Res.string.recipient_delivery_phone, enabled, KeyboardType.Phone) { phone = it.take(32) }
            ReplyField(city, Res.string.cart_address_city, enabled) { city = it.take(80) }
            ReplyField(area, Res.string.recipient_delivery_area, enabled) { area = it.take(100) }
            ReplyField(landmark, Res.string.recipient_delivery_landmark, enabled, singleLine = false) { landmark = it.take(180) }
            ReplyField(directions, Res.string.recipient_delivery_directions, enabled, singleLine = false) { directions = it.take(500) }
            DeliveryAddressPin(
                pin = pin,
                hasCoordinates = coordinates != null,
                pinOutsideTogo = pinOutsideTogo,
                enabled = !busy,
                locating = locating,
                locationProblem = locationProblem,
                onPinChanged = {
                    pin = it.take(2_000)
                    locationProblem = null
                },
                onLocate = ::locate,
            )
            if (!formComplete) {
                Text(appText(Res.string.recipient_delivery_required), style = MaterialTheme.typography.bodySmall)
            }
            Button(
                enabled = enabled && formComplete,
                onClick = {
                    val point = coordinates ?: return@Button
                    submit(RecipientDeliveryReply(
                        decision = "ACCEPT",
                        recipientName = recipientName,
                        firstName = firstName.trim(),
                        lastName = lastName.trim(),
                        phoneNumber = compactPhone,
                        latitude = point.latitude,
                        longitude = point.longitude,
                        area = area.trim(),
                        city = city.trim(),
                        landmark = landmark.trim(),
                        directions = directions.trim().ifBlank { null },
                    ))
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(appText(Res.string.recipient_delivery_share)) }
            OutlinedButton(onClick = { submit(RecipientDeliveryReply(decision = "DECLINE")) },
                enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text(appText(Res.string.recipient_delivery_decline))
            }
        }
        TextButton(onClick = ::dismiss, enabled = !busy) {
            Text(appText(if (unavailable) Res.string.settings_close else Res.string.recipient_delivery_later))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipientDeliverySheet(
    onDismiss: () -> Unit,
    busy: Boolean = false,
    content: @Composable () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !busy }),
        sheetGesturesEnabled = !busy,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = !busy,
            shouldDismissOnClickOutside = !busy,
        ),
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(
                start = SequoDesign.ScreenGutter,
                end = SequoDesign.ScreenGutter,
                bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

@Composable
private fun ReplyField(
    value: String,
    label: StringResource,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    onValueChange: (String) -> Unit,
) = OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(appText(label)) },
    enabled = enabled,
    singleLine = singleLine,
    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    modifier = Modifier.fillMaxWidth(),
)

@Composable
private fun RecipientDeliveryRequest.senderLabel(): String =
    requesterName?.takeIf(String::isNotBlank) ?: appText(Res.string.recipient_delivery_sender)

private fun SavedDeliveryAddress.coordinates(): DeliveryCoordinates? {
    val lat = latitude ?: return null
    val lon = longitude ?: return null
    return DeliveryCoordinates(lat, lon).takeIf(DeliveryCoordinates::valid)
}

private val TogoPhone = Regex("""(?:\+?228)?[0-9]{8}""")
