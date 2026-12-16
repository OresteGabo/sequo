package dev.orestegabo.sequo.feature.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalMessage
import dev.orestegabo.sequo.core.auth.AdminLoginRequestSummary
import dev.orestegabo.sequo.core.platform.readPlainText
import dev.orestegabo.sequo.feature.settings.appText
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

@Composable
fun AdminLoginRequestsScreen(
    requests: List<AdminLoginRequestSummary>,
    isLoading: Boolean,
    hasError: Boolean,
    onScanQr: () -> Unit,
    onRefresh: () -> Unit,
    onApprove: (AdminLoginRequestSummary) -> Unit,
    onReject: (AdminLoginRequestSummary) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    busyRequestId: String? = null,
    feedback: AdminLoginApprovalMessage? = null,
) {
    val colors = MaterialTheme.colorScheme
    val canAct = !isLoading && busyRequestId == null
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val hasRequests = requests.isNotEmpty()
    val clock = produceState(Clock.System.now(), lifecycle, hasRequests) {
        if (hasRequests) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    value = Clock.System.now()
                    delay(1_000)
                }
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
        Column(modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, enabled = busyRequestId == null) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = appText(Res.string.cd_back))
                }
                Text(
                    appText(Res.string.admin_login_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
                if (isLoading) {
                    val loadingLabel = appText(Res.string.admin_login_loading)
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp).semantics { contentDescription = loadingLabel },
                            strokeWidth = 2.dp,
                        )
                    }
                } else {
                    IconButton(onClick = onRefresh, enabled = canAct) {
                        Icon(Icons.Filled.Refresh, contentDescription = appText(Res.string.admin_login_refresh))
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    AdminLoginScanPanel(onScanQr, enabled = busyRequestId == null)
                }
                if (hasError) {
                    item { ApprovalFeedback(Res.string.admin_login_error) }
                }
                feedback?.let { message ->
                    approvalFeedbackResource(message)?.let { resource ->
                        item {
                            ApprovalFeedback(
                                resource,
                                isError = message != AdminLoginApprovalMessage.RequestRejected &&
                                    message != AdminLoginApprovalMessage.RequestApproved,
                            )
                        }
                    }
                }
                if (!isLoading && !hasError && !hasRequests) {
                    item {
                        Text(
                            appText(Res.string.admin_login_empty),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                items(requests, key = { it.requestId }) { request ->
                    AdminLoginRequestCard(
                        request = request,
                        now = clock.value,
                        enabled = canAct,
                        onReview = { onApprove(request) },
                        onReject = { onReject(request) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminLoginScanPanel(onScanQr: () -> Unit, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    Icons.Filled.VerifiedUser,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.primary,
                )
                Text(
                    appText(Res.string.admin_login_warning),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Button(
                onClick = onScanQr,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                enabled = enabled,
            ) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(appText(Res.string.admin_login_scan_qr), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun AdminLoginRequestCard(
    request: AdminLoginRequestSummary,
    now: Instant,
    enabled: Boolean,
    onReview: () -> Unit,
    onReject: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val requestedAt = remember(request.requestedAt) { parseAdminRequestTime(request.requestedAt) }
    val expiresAt = remember(request.expiresAt) { parseAdminRequestTime(request.expiresAt) }
    val ageMinutes = adminRequestAgeMinutes(requestedAt, now)
    val remaining = adminRequestRemainingSeconds(expiresAt, now)
    val expired = remaining == 0L

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                ) {
                    Icon(Icons.Filled.Computer, contentDescription = null, modifier = Modifier.padding(11.dp).size(22.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        requestDeviceLabel(request),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (ageMinutes != null) {
                        Text(
                            requestAgeLabel(ageMinutes),
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val timerColor = when {
                    expired -> colors.error
                    remaining != null && remaining <= 30 -> colors.tertiary
                    else -> colors.onSurfaceVariant
                }
                Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(18.dp), tint = timerColor)
                Text(
                    appText(
                        when {
                            expired -> Res.string.admin_login_expired
                            remaining == null -> Res.string.admin_login_expiry_unknown
                            else -> Res.string.admin_login_expires
                        },
                    ),
                    modifier = Modifier.weight(1f),
                    color = timerColor,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (remaining != null && !expired) {
                    Text(
                        adminRequestCountdown(remaining),
                        color = if (remaining <= 30) timerColor else colors.onSurface,
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
            if (!expired) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onReview,
                        enabled = enabled,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(appText(Res.string.admin_login_review), textAlign = TextAlign.Center)
                    }
                    OutlinedButton(
                        onClick = onReject,
                        enabled = enabled,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(appText(Res.string.admin_login_reject), textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun requestAgeLabel(minutes: Long): String = when {
    minutes == 0L -> appText(Res.string.admin_login_requested_now)
    minutes < 60 -> appText(Res.string.admin_login_requested).replace("%1\$d", minutes.toString())
    minutes < 1_440 -> appText(Res.string.admin_login_requested_hours).replace("%1\$d", (minutes / 60).toString())
    else -> appText(Res.string.admin_login_requested_days).replace("%1\$d", (minutes / 1_440).toString())
}

@Composable
fun AdminLoginApprovalDialog(
    request: AdminLoginRequestSummary,
    submitting: Boolean,
    failure: AdminLoginApprovalMessage?,
    onConfirm: (String) -> Unit,
    onScanQr: () -> Unit,
    onDismiss: () -> Unit,
    startInCodeEntry: Boolean = false,
) {
    val keypad = remember(request.keypadKeys) { AdminLoginCodeInput.keypad(request.keypadKeys) }
    var codeEntryRequested by remember(request.requestId) { mutableStateOf(startInCodeEntry) }
    val showCodeEntry = !request.qrAvailable || codeEntryRequested
    var code by remember(request.requestId, keypad) { mutableStateOf("") }
    var submittedCode by remember(request.requestId, keypad) { mutableStateOf<String?>(null) }
    var invalidClipboard by remember(request.requestId, keypad) { mutableStateOf(false) }
    var pasting by remember(request.requestId, keypad) { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val normalizedCode = AdminLoginCodeInput.normalize(code)
    val codeToSubmit = normalizedCode?.takeIf { it.length == AdminLoginCodeInput.Length }
    val shownFailure = failure.takeUnless {
        it == AdminLoginApprovalMessage.IncorrectCode && (submittedCode == null || submittedCode != codeToSubmit)
    }
    val canRetry = shownFailure != AdminLoginApprovalMessage.RequestExpired &&
        shownFailure != AdminLoginApprovalMessage.RequestResolved &&
        shownFailure != AdminLoginApprovalMessage.NoEligibleSession
    val inputEnabled = !submitting && !pasting && canRetry
    val submitCode: () -> Unit = {
        if (inputEnabled && codeToSubmit != null) {
            submittedCode = codeToSubmit
            onConfirm(codeToSubmit)
        }
    }
    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !submitting, dismissOnClickOutside = false),
        title = { Text(appText(Res.string.admin_login_prompt_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    requestDeviceLabel(request),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showCodeEntry) {
                    OutlinedButton(onClick = onScanQr, enabled = !submitting) {
                        Text(appText(Res.string.admin_login_scan_qr))
                    }
                    Text(appText(Res.string.admin_login_prompt_detail))
                } else {
                    Text(appText(Res.string.admin_login_warning))
                    if (canRetry) TextButton(onClick = { codeEntryRequested = true }) {
                        Text(appText(Res.string.admin_login_enter_browser_code))
                    }
                }
                if (showCodeEntry && canRetry) {
                    if (keypad == null) {
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it.take(24) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(appText(Res.string.admin_login_code_label)) },
                            placeholder = { Text("ABC-234") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                            singleLine = true,
                            enabled = inputEnabled,
                            isError = normalizedCode == null || shownFailure == AdminLoginApprovalMessage.IncorrectCode,
                        )
                        if (normalizedCode == null) ApprovalFeedback(Res.string.admin_login_code_format)
                    } else {
                        AdminLoginCodeSlots(
                            code = code,
                            enabled = inputEnabled,
                            hasError = shownFailure == AdminLoginApprovalMessage.IncorrectCode,
                        )
                        if (invalidClipboard) ApprovalFeedback(Res.string.admin_login_keypad_clipboard_invalid)
                    }
                }
                shownFailure?.let { message ->
                    approvalFeedbackResource(message)?.let { ApprovalFeedback(it) }
                }
                if (showCodeEntry && canRetry && keypad != null) {
                    AdminLoginCodePad(
                        keypad = keypad,
                        enabled = inputEnabled,
                        submitting = submitting,
                        codeLength = code.length,
                        onKey = { key ->
                            if (code.length < AdminLoginCodeInput.Length) code += key
                            invalidClipboard = false
                        },
                        onBackspace = {
                            code = code.dropLast(1)
                            invalidClipboard = false
                        },
                        onApprove = submitCode,
                        onPaste = {
                            pasting = true
                            scope.launch {
                                try {
                                    val pasted = clipboard.getClipEntry()?.readPlainText()
                                        ?.let(AdminLoginCodeInput::normalize)
                                    invalidClipboard = pasted?.length != AdminLoginCodeInput.Length
                                    if (pasted != null && !invalidClipboard) code = pasted
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    invalidClipboard = true
                                } finally {
                                    pasting = false
                                }
                            }
                        },
                    )
                }
            }
        },
        confirmButton = {
            if (!showCodeEntry) {
                Button(onClick = onScanQr, enabled = !submitting) {
                    Text(appText(Res.string.admin_login_scan_qr))
                }
            } else if (keypad == null) {
                Button(onClick = submitCode, enabled = inputEnabled && codeToSubmit != null) {
                    Text(appText(if (submitting) Res.string.admin_login_approving else Res.string.admin_login_approve))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text(appText(Res.string.common_cancel))
            }
        },
    )
}

@Composable
internal fun ApprovalFeedback(resource: StringResource, isError: Boolean = true) {
    Text(
        appText(resource),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
internal fun adminLoginApprovalMessageText(message: AdminLoginApprovalMessage): String {
    val resource = approvalFeedbackResource(message) ?: return ""
    return appText(resource)
}

internal fun approvalFeedbackResource(message: AdminLoginApprovalMessage): StringResource? = when (message) {
    AdminLoginApprovalMessage.PendingRequestsLoaded -> null
    AdminLoginApprovalMessage.RequestApproved -> Res.string.admin_login_approved
    AdminLoginApprovalMessage.RequestRejected -> Res.string.admin_login_rejected
    AdminLoginApprovalMessage.IncorrectCode -> Res.string.admin_login_code_incorrect
    AdminLoginApprovalMessage.QrUnavailable -> Res.string.admin_login_qr_unavailable
    AdminLoginApprovalMessage.RequestExpired -> Res.string.admin_login_request_expired
    AdminLoginApprovalMessage.RequestResolved -> Res.string.admin_login_request_resolved
    AdminLoginApprovalMessage.TooManyAttempts -> Res.string.admin_login_too_many_attempts
    AdminLoginApprovalMessage.NoEligibleSession -> Res.string.admin_login_session_ineligible
    AdminLoginApprovalMessage.NetworkUnavailable -> Res.string.admin_login_network_unavailable
    AdminLoginApprovalMessage.ActionFailed -> Res.string.admin_login_action_failed
}

@Composable
internal fun requestDeviceLabel(request: AdminLoginRequestSummary): String {
    val details = remember(request.deviceLabel, request.browserInfo) {
        adminLoginDeviceDetails(request.deviceLabel, request.browserInfo)
    }
    val (browser, device) = details
    return when {
        browser != null && device != null -> appText(Res.string.admin_login_browser_on_device)
            .replace("%1\$s", browser)
            .replace("%2\$s", device)
        browser != null -> browser
        device != null -> device
        else -> appText(Res.string.admin_login_browser_fallback)
    }
}
