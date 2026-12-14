package dev.orestegabo.sequo.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalMessage
import dev.orestegabo.sequo.core.auth.AdminLoginRequestSummary
import dev.orestegabo.sequo.core.platform.readPlainText
import dev.orestegabo.sequo.feature.settings.appText
import kotlinx.coroutines.CancellationException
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
    val canAct = !isLoading && busyRequestId == null
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, enabled = busyRequestId == null) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = appText(Res.string.cd_back))
            }
            Text(appText(Res.string.admin_login_title), style = MaterialTheme.typography.titleLarge)
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(appText(Res.string.admin_login_warning), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (hasError) {
                        ApprovalFeedback(Res.string.admin_login_error)
                    }
                    feedback?.let { message ->
                        approvalFeedbackResource(message)?.let { resource ->
                            ApprovalFeedback(resource, isError = message != AdminLoginApprovalMessage.RequestRejected &&
                                message != AdminLoginApprovalMessage.RequestApproved)
                        }
                    }
                    Button(onClick = onScanQr, enabled = busyRequestId == null) {
                        Text(appText(Res.string.admin_login_scan_qr))
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(onClick = onRefresh, enabled = canAct) {
                            Text(appText(Res.string.admin_login_refresh))
                        }
                        if (isLoading) CircularProgressIndicator(Modifier.size(20.dp))
                    }
                }
            }

            if (!isLoading && !hasError && requests.isEmpty()) {
                item {
                    Text(
                        text = appText(Res.string.admin_login_empty),
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            items(requests, key = { it.requestId }) { request ->
                AdminLoginRequestCard(
                    request = request,
                    enabled = canAct,
                    onApprove = { onApprove(request) },
                    onReject = { onReject(request) },
                )
            }
        }
    }
}

@Composable
private fun AdminLoginRequestCard(
    request: AdminLoginRequestSummary,
    enabled: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                requestDeviceLabel(request),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${appText(Res.string.admin_login_requested)} ${request.requestedAt}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "${appText(Res.string.admin_login_expires)} ${request.expiresAt}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onApprove, enabled = enabled) { Text(appText(Res.string.admin_login_approve)) }
                OutlinedButton(onClick = onReject, enabled = enabled) { Text(appText(Res.string.admin_login_reject)) }
            }
        }
    }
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
    val labels = listOfNotNull(safeDeviceLabel(request.deviceLabel), knownBrowserName(request.browserInfo))
        .distinctBy { it.lowercase() }
    return if (labels.isEmpty()) appText(Res.string.admin_login_browser_fallback) else labels.joinToString(" · ")
}

private fun safeDeviceLabel(value: String?): String? = value?.asSequence()
    ?.filter { it.isLetterOrDigit() || it == ' ' || it in "-_()." }
    ?.take(72)
    ?.joinToString("")
    ?.trim()
    ?.takeIf { it.any(Char::isLetter) }

private fun knownBrowserName(value: String?): String? {
    val agent = value?.take(255)?.lowercase() ?: return null
    return when {
        "edg/" in agent || "edga/" in agent || "edgios/" in agent -> "Edge"
        "opr/" in agent || "opera/" in agent -> "Opera"
        "firefox/" in agent || "fxios/" in agent -> "Firefox"
        "samsungbrowser/" in agent -> "Samsung Internet"
        "chrome/" in agent || "crios/" in agent -> "Chrome"
        "safari/" in agent -> "Safari"
        else -> null
    }
}
