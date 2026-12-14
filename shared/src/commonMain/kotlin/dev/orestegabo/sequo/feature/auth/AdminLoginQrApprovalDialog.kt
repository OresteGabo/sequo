package dev.orestegabo.sequo.feature.auth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalApiClient
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalException
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalMessage
import dev.orestegabo.sequo.core.auth.AdminLoginApprovalStatus
import dev.orestegabo.sequo.core.auth.AdminLoginRequestSummary
import dev.orestegabo.sequo.feature.settings.appText
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

private val AdminQrPayload = Regex("SQ1\\.([A-Za-z0-9_-]{43})")
private val ScannerBackdrop = Color(0xFF101A16)
private val ScannerPanelColor = Color(0xEE192722)
private val ScannerBorder = Color.White.copy(alpha = 0.18f)
private val ScannerText = Color(0xFFF1FAF5)
private val ScannerSecondaryText = Color(0xFFBED1C6)
private val ScannerMint = Color(0xFF71E1AB)
private val ScannerAmber = Color(0xFFFFCB9F)
private val ScannerPanelShape = RoundedCornerShape(22.dp)

internal fun adminLoginQrToken(scanned: String): String? =
    AdminQrPayload.matchEntire(scanned)?.groupValues?.get(1)

@Composable
internal fun AdminLoginQrApprovalDialog(
    client: AdminLoginApprovalApiClient,
    onApproved: (String) -> Unit,
    onDismiss: () -> Unit,
    onUseBrowserCode: (() -> Unit)?,
) {
    var scan by remember { mutableStateOf<AdminQrScan?>(null) }
    var cameraUnavailable by remember { mutableStateOf(false) }
    var torchAvailable by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<AdminLoginApprovalMessage?>(null) }
    var loading by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var approved by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val preview = scan
    val error = failure
    val scanning = !loading && preview == null && !cameraUnavailable && error == null && !approved
    val retryScan = cameraUnavailable || error == AdminLoginApprovalMessage.QrUnavailable ||
        (error != null && preview == null)
    val canApprove = preview != null && !retryScan
    val onScan: (String) -> Unit = onScan@{ value ->
        if (loading || scan != null || failure != null || cameraUnavailable) return@onScan
        val token = adminLoginQrToken(value) ?: return@onScan
        torchEnabled = false
        torchAvailable = false
        loading = true
        scope.launch {
            try {
                client.previewQrLoginRequest(token).fold(
                    onSuccess = { scan = AdminQrScan(token, it) },
                    onFailure = { failure = it.qrMessage() },
                )
            } finally {
                loading = false
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !submitting,
            dismissOnClickOutside = false,
        ),
    ) {
        Box(Modifier.fillMaxSize().background(ScannerBackdrop)) {
            if (scanning) {
                AdminSignInQrCamera(
                    modifier = Modifier.matchParentSize().clipToBounds(),
                    torchEnabled = torchEnabled,
                    onTorchAvailable = {
                        torchAvailable = it
                        if (!it) torchEnabled = false
                    },
                    onScan = onScan,
                    onUnavailable = {
                        if (!loading) cameraUnavailable = true
                        torchAvailable = false
                        torchEnabled = false
                    },
                )
                Box(
                    Modifier.matchParentSize().background(
                        Brush.verticalGradient(
                            0f to ScannerBackdrop.copy(alpha = 0.91f),
                            0.27f to ScannerBackdrop.copy(alpha = 0.16f),
                            0.63f to Color.Transparent,
                            1f to ScannerBackdrop.copy(alpha = 0.92f),
                        ),
                    ),
                )
            }

            Column(
                Modifier.align(Alignment.TopCenter).widthIn(max = 540.dp).fillMaxSize()
                    .safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ScannerHeader(
                    onClose = onDismiss,
                    canClose = !submitting,
                    showTorch = scanning && torchAvailable,
                    torchEnabled = torchEnabled,
                    onTorchChanged = { torchEnabled = it },
                )
                if (!approved) ScannerSafetyNote()
                if (scanning) {
                    ScannerViewfinder(Modifier.weight(1f).fillMaxWidth())
                } else {
                    Box(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        ScannerRequestDetails(
                            loading = loading,
                            approved = approved,
                            cameraUnavailable = cameraUnavailable,
                            preview = preview?.request?.takeUnless { retryScan },
                            failure = error,
                        )
                    }
                }
                if (scanning || approved || retryScan || canApprove || (!loading && onUseBrowserCode != null)) {
                    ScannerPanel(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (scanning) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.QrCodeScanner, null, Modifier.size(20.dp), tint = ScannerMint)
                                Text(
                                    appText(Res.string.admin_login_qr_waiting),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ScannerText,
                                )
                            }
                        }
                        when {
                            approved -> ScannerButton(Res.string.common_ok, onClick = onDismiss)
                            retryScan -> ScannerButton(Res.string.admin_login_qr_scan_again) {
                                scan = null
                                failure = null
                                cameraUnavailable = false
                            }
                            canApprove -> ScannerButton(
                                label = if (submitting) Res.string.admin_login_approving else Res.string.admin_login_approve,
                                enabled = !submitting,
                                onClick = {
                                    if (!submitting) {
                                        failure = null
                                        submitting = true
                                        scope.launch {
                                            try {
                                                val result = client.approveQrLoginRequest(preview.token)
                                                if (result.getOrNull()?.status == AdminLoginApprovalStatus.Approved) {
                                                    approved = true
                                                    scan = null
                                                    onApproved(preview.request.requestId)
                                                } else {
                                                    failure = result.exceptionOrNull()?.qrMessage()
                                                        ?: AdminLoginApprovalMessage.ActionFailed
                                                }
                                            } finally {
                                                submitting = false
                                            }
                                        }
                                    }
                                },
                            )
                        }
                        if (!approved && !canApprove && !loading && onUseBrowserCode != null) {
                            TextButton(onClick = onUseBrowserCode, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text(appText(Res.string.admin_login_enter_browser_code), color = ScannerMint)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerHeader(
    onClose: () -> Unit,
    canClose: Boolean,
    showTorch: Boolean,
    torchEnabled: Boolean,
    onTorchChanged: (Boolean) -> Unit,
) {
    val actionModifier = Modifier.size(48.dp)
        .background(ScannerPanelColor, CircleShape)
        .border(1.dp, ScannerBorder, CircleShape)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose, modifier = actionModifier, enabled = canClose) {
            Icon(
                Icons.Filled.Close,
                contentDescription = appText(Res.string.settings_close),
                tint = ScannerText.copy(alpha = if (canClose) 1f else 0.4f),
            )
        }
        Text(
            appText(Res.string.admin_login_qr_title),
            modifier = Modifier.weight(1f),
            color = ScannerText,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        if (showTorch) {
            IconToggleButton(checked = torchEnabled, onCheckedChange = onTorchChanged, modifier = actionModifier) {
                Icon(
                    if (torchEnabled) Icons.Filled.FlashlightOff else Icons.Filled.FlashlightOn,
                    contentDescription = appText(
                        if (torchEnabled) Res.string.admin_login_qr_torch_off else Res.string.admin_login_qr_torch_on,
                    ),
                    tint = if (torchEnabled) ScannerMint else ScannerText,
                )
            }
        } else {
            Spacer(Modifier.size(48.dp))
        }
    }
}

@Composable
private fun ScannerSafetyNote() {
    ScannerPanel(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.WarningAmber, null, Modifier.size(22.dp), tint = ScannerAmber)
            Text(
                appText(Res.string.admin_login_warning),
                color = ScannerText,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun ScannerViewfinder(modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val frameSize = minOf(maxWidth * 0.91f, maxHeight - 62.dp, 344.dp).coerceAtLeast(0.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Canvas(Modifier.size(frameSize)) {
                if (size.minDimension == 0f) return@Canvas
                val radius = 24.dp.toPx().coerceAtMost(size.minDimension / 8)
                val arm = size.minDimension * 0.20f
                val inset = 3.dp.toPx()
                drawRoundRect(Color.White.copy(alpha = 0.45f), cornerRadius = CornerRadius(radius), style = Stroke(1.dp.toPx()))
                val corner = Path().apply {
                    moveTo(inset, arm)
                    lineTo(inset, radius)
                    quadraticTo(inset, inset, radius, inset)
                    lineTo(arm, inset)
                }
                repeat(4) { quadrant ->
                    rotate(quadrant * 90f) {
                        drawPath(corner, ScannerMint, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
                val lineStart = Offset(inset * 3, center.y)
                val lineEnd = Offset(size.width - inset * 3, center.y)
                drawLine(
                    Brush.horizontalGradient(listOf(Color.Transparent, ScannerMint, Color.Transparent)),
                    lineStart,
                    lineEnd,
                    strokeWidth = 2.dp.toPx(),
                )
            }
            Text(
                appText(Res.string.admin_login_qr_mark),
                modifier = Modifier.background(ScannerPanelColor, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                color = ScannerText,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ScannerRequestDetails(
    loading: Boolean,
    approved: Boolean,
    cameraUnavailable: Boolean,
    preview: AdminLoginRequestSummary?,
    failure: AdminLoginApprovalMessage?,
) {
    ScannerPanel(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(28.dp), color = ScannerMint, strokeWidth = 3.dp)
        } else {
            val icon = when {
                approved -> Icons.Filled.CheckCircle
                preview != null -> Icons.Filled.Computer
                else -> Icons.Filled.WarningAmber
            }
            Icon(
                icon, null, Modifier.size(48.dp).background(ScannerBackdrop, CircleShape).padding(10.dp),
                tint = if (approved || preview != null) ScannerMint else ScannerAmber,
            )
        }
        val message = when {
            loading -> appText(Res.string.admin_login_qr_verifying)
            approved -> appText(Res.string.admin_login_approved)
            cameraUnavailable -> appText(Res.string.admin_login_qr_camera_unavailable)
            preview != null -> appText(Res.string.admin_login_qr_confirm_browser)
            failure != null -> adminLoginApprovalMessageText(failure)
            else -> ""
        }
        Text(message, textAlign = TextAlign.Center, color = ScannerText, style = MaterialTheme.typography.titleMedium)
        if (preview != null) {
            Text(requestDeviceLabel(preview), textAlign = TextAlign.Center, color = ScannerSecondaryText)
            failure?.let {
                Text(adminLoginApprovalMessageText(it), textAlign = TextAlign.Center, color = ScannerAmber)
            }
        }
    }
}

@Composable
private fun ScannerPanel(
    modifier: Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.background(ScannerPanelColor, ScannerPanelShape)
            .border(1.dp, ScannerBorder, ScannerPanelShape).padding(16.dp),
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        content = content,
    )
}

@Composable
private fun ScannerButton(
    label: StringResource,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = ScannerMint,
            contentColor = ScannerBackdrop,
            disabledContainerColor = ScannerBorder,
            disabledContentColor = ScannerSecondaryText,
        ),
    ) { Text(appText(label)) }
}

// The proof lives only while the confirmation screen is open.
private class AdminQrScan(val token: String, val request: AdminLoginRequestSummary)

private fun Throwable.qrMessage(): AdminLoginApprovalMessage =
    if (this is AdminLoginApprovalException) messageKey else AdminLoginApprovalMessage.ActionFailed
