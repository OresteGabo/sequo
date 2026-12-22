package dev.orestegabo.sequo.ui.markets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.account.ShopReportClient
import dev.orestegabo.sequo.core.account.ShopReportDetailsLimit
import dev.orestegabo.sequo.core.account.ShopReportReason
import dev.orestegabo.sequo.core.account.ShopReportRequest
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.design.SequoActionButton
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.appText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalMaterial3Api::class, ExperimentalUuidApi::class)
@Composable
internal fun ShopReportSheet(
    merchantId: String,
    shopName: String,
    accessToken: suspend () -> String?,
    onSignInRequested: () -> Unit,
    onClose: () -> Unit,
) {
    val client = remember { ShopReportClient() }
    DisposableEffect(client) { onDispose(client::close) }
    val scope = rememberCoroutineScope()
    var reasonCode by rememberSaveable { mutableStateOf<String?>(null) }
    var details by rememberSaveable { mutableStateOf("") }
    var requestId by rememberSaveable { mutableStateOf<String?>(null) }
    var submittedReason by rememberSaveable { mutableStateOf<String?>(null) }
    var submittedDetails by rememberSaveable { mutableStateOf<String?>(null) }
    var sent by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<StringResource?>(null) }
    val reason = ShopReportReason.entries.firstOrNull { it.name == reasonCode }
    val cleanDetails = details.trim().takeIf(String::isNotEmpty)
    val canSend = reason != null && (reason != ShopReportReason.OTHER || cleanDetails != null)

    fun send(selected: ShopReportReason, reportDetails: String?) {
        if (saving) return
        val key = requestId.takeIf { submittedReason == selected.name && submittedDetails == reportDetails }
            ?: Uuid.random().toString()
        requestId = key
        submittedReason = selected.name
        submittedDetails = reportDetails
        saving = true
        error = null
        scope.launch {
            try {
                val token = accessToken()
                if (token.isNullOrBlank()) {
                    error = Res.string.shop_report_session
                } else {
                    client.send(token, ShopReportRequest(merchantId, selected, reportDetails, key))
                    sent = true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (rejected: SequoApiException) {
                error = when (rejected.statusCode) {
                    401 -> Res.string.shop_report_session
                    403 -> Res.string.shop_report_forbidden
                    404 -> Res.string.shop_report_unavailable
                    429 -> Res.string.shop_report_limit
                    else -> Res.string.shop_report_failed
                }
            } catch (_: Exception) {
                error = Res.string.shop_report_failed
            } finally {
                saving = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onClose() },
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !saving },
        ),
        sheetGesturesEnabled = !saving,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = !saving,
            shouldDismissOnClickOutside = !saving,
        ),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = SequoDesign.ScreenGutter, end = SequoDesign.ScreenGutter, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                appText(if (sent) Res.string.shop_report_received else Res.string.shop_report_action),
                Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
                style = MaterialTheme.typography.headlineSmall,
            )
            if (sent) {
                Text(appText(Res.string.shop_report_received_detail))
                SequoActionButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text(appText(Res.string.settings_close))
                }
            } else {
                Text(shopName, style = MaterialTheme.typography.titleMedium)
                Text(appText(Res.string.shop_report_choose_reason), style = MaterialTheme.typography.titleSmall)
                Column(Modifier.fillMaxWidth().selectableGroup()) {
                    ShopReportReason.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = SequoDesign.ControlHeight)
                                .selectable(
                                    selected = reason == option,
                                    enabled = !saving,
                                    role = Role.RadioButton,
                                    onClick = {
                                        reasonCode = option.name
                                        error = null
                                    },
                                ).padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = reason == option, onClick = null, enabled = !saving)
                            Text(appText(option.label), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                OutlinedTextField(
                    details,
                    {
                        details = it.take(ShopReportDetailsLimit)
                        error = null
                    },
                    Modifier.fillMaxWidth(),
                    enabled = !saving,
                    label = {
                        Text(appText(
                            if (reason == ShopReportReason.OTHER) Res.string.shop_report_details_required
                            else Res.string.shop_report_details_optional,
                        ))
                    },
                    minLines = 2,
                    maxLines = 4,
                )
                error?.let { message ->
                    Text(
                        appText(message),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (error == Res.string.shop_report_session) {
                    TextButton(onClick = {
                        onClose()
                        onSignInRequested()
                    }) {
                        Text(appText(Res.string.shop_report_sign_in))
                    }
                }
                SequoActionButton(
                    onClick = {
                        if (canSend && reason != null) send(reason, cleanDetails)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = canSend && !saving,
                ) {
                    Text(appText(if (saving) Res.string.shop_report_sending else Res.string.shop_report_submit))
                }
            }
        }
    }
}

private val ShopReportReason.label: StringResource
    get() = when (this) {
        ShopReportReason.MISLEADING_LISTING -> Res.string.shop_report_reason_listing
        ShopReportReason.ORDER_ISSUE -> Res.string.shop_report_reason_order
        ShopReportReason.UNSAFE_PRODUCT -> Res.string.shop_report_reason_safety
        ShopReportReason.INAPPROPRIATE_BEHAVIOR -> Res.string.shop_report_reason_behavior
        ShopReportReason.OTHER -> Res.string.shop_report_reason_other
    }
