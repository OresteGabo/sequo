package dev.orestegabo.sequo.ui.basket

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.auth.SavedDeliveryAddress
import dev.orestegabo.sequo.core.catalog.DeliveryAddressInput
import dev.orestegabo.sequo.core.platform.DeliveryCoordinates
import dev.orestegabo.sequo.core.platform.deliveryPin
import dev.orestegabo.sequo.core.platform.isInTogo
import dev.orestegabo.sequo.core.platform.rememberCurrentDeliveryLocation
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.appText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeliveryAddressEditor(
    initial: SavedDeliveryAddress?,
    onDismiss: () -> Unit,
    onSave: suspend (String?, DeliveryAddressInput) -> Unit,
) {
    var label by remember { mutableStateOf(initial?.label.orEmpty()) }
    var kind by remember { mutableStateOf(initial?.kind ?: "HOME") }
    var firstName by remember { mutableStateOf(initial?.firstName.orEmpty()) }
    var lastName by remember { mutableStateOf(initial?.lastName.orEmpty()) }
    val savedRecipient = initial?.recipientName?.takeIf {
        initial.firstName.isNullOrBlank() && initial.lastName.isNullOrBlank()
    }
    var phone by remember { mutableStateOf(initial?.phoneNumber.orEmpty()) }
    var city by remember { mutableStateOf(initial?.city.orEmpty()) }
    var area by remember { mutableStateOf(initial?.area.orEmpty()) }
    var street by remember { mutableStateOf(initial?.streetHint.orEmpty()) }
    var pin by remember {
        mutableStateOf(initial?.latitude?.let { latitude ->
            initial.longitude?.let { longitude -> DeliveryCoordinates(latitude, longitude).mapLink() }
        }.orEmpty())
    }
    var busy by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var locationProblem by remember { mutableStateOf<StringResource?>(null) }
    val currentLocation = rememberCurrentDeliveryLocation()
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val coordinates = deliveryPin(pin)
    val pinOutsideTogo = coordinates != null && !coordinates.isInTogo()
    val hasNameParts = firstName.isNotBlank() && lastName.isNotBlank()
    val recipientName = when {
        hasNameParts -> "${firstName.trim()} ${lastName.trim()}"
        firstName.isBlank() && lastName.isBlank() -> savedRecipient.orEmpty()
        else -> ""
    }
    val complete = label.isNotBlank() && recipientName.isNotBlank() && recipientName.length <= 180 &&
        phone.count(Char::isDigit) in 8..15 && city.isNotBlank() && coordinates != null && !pinOutsideTogo
    val canDismiss = !busy && !locating

    fun dismiss() {
        if (!busy && !locating) onDismiss()
    }

    fun useCurrentLocation() {
        if (busy || locating) return
        locating = true
        locationProblem = null
        scope.launch {
            try {
                val point = currentLocation()
                when {
                    point == null || !point.valid() -> locationProblem = Res.string.cart_address_location_failed
                    !point.isInTogo() -> locationProblem = Res.string.cart_address_location_outside_togo
                    else -> {
                        pin = point.mapLink()
                        failed = false
                    }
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

    fun save() {
        val point = coordinates ?: return
        if (!complete || busy || locating) return
        val address = DeliveryAddressInput(
            label = label.trim(),
            recipientName = recipientName,
            firstName = firstName.trim().takeIf(String::isNotEmpty),
            lastName = lastName.trim().takeIf(String::isNotEmpty),
            phoneNumber = phone.trim(),
            city = city.trim(),
            area = area.trim().ifBlank { null },
            streetHint = street.trim().ifBlank { null },
            latitude = point.latitude,
            longitude = point.longitude,
            kind = kind,
        )
        busy = true
        failed = false
        scope.launch {
            try {
                onSave(initial?.id, address)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = ::dismiss,
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || (!busy && !locating) },
        ),
        containerColor = colors.cartScreenBackground,
    ) {
        val scroll = rememberScrollState()
        BoxWithConstraints(Modifier.fillMaxWidth().imePadding()) {
            val pinSaveBar = maxHeight >= 360.dp
            Column(
                Modifier.fillMaxWidth().then(if (pinSaveBar) Modifier else Modifier.verticalScroll(scroll)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = SequoDesign.ScreenGutter, end = 12.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AddressEditorMark(Icons.Outlined.LocationOn)
                    Text(
                        text = appText(if (initial == null) Res.string.cart_add_address else Res.string.cart_edit_address),
                        modifier = Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(onClick = ::dismiss, enabled = canDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = appText(Res.string.cart_address_cancel),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(
                    modifier = (if (pinSaveBar) Modifier.weight(1f, fill = false).verticalScroll(scroll) else Modifier)
                        .fillMaxWidth().padding(horizontal = SequoDesign.ScreenGutter, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AddressEditorSection(appText(Res.string.cart_address_contact_section), Icons.Outlined.Person) {
                        if (!savedRecipient.isNullOrBlank()) {
                            Text(
                                "${appText(Res.string.cart_address_saved_recipient)} · $savedRecipient",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        AddressEditorField(firstName, appText(Res.string.recipient_first_name), enabled = !busy) {
                            firstName = it.take(180)
                            failed = false
                        }
                        AddressEditorField(lastName, appText(Res.string.recipient_last_name), enabled = !busy) {
                            lastName = it.take(180)
                            failed = false
                        }
                        if (recipientName.length > 180) {
                            Text(appText(Res.string.recipient_name_too_long), color = colors.error)
                        }
                        AddressEditorField(
                            value = phone,
                            label = appText(Res.string.cart_address_phone),
                            enabled = !busy,
                            keyboardType = KeyboardType.Phone,
                        ) {
                            phone = it.take(64)
                            failed = false
                        }
                    }
                    AddressEditorSection(appText(Res.string.cart_address_details_section), Icons.Outlined.Home) {
                        val labelPresets = listOf(
                            "HOME" to appText(Res.string.cart_address_label_home),
                            "WORK" to appText(Res.string.cart_address_label_work),
                            "OTHER" to appText(Res.string.cart_address_label_friend),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((presetKind, presetLabel) in labelPresets) {
                                AssistChip(
                                    onClick = {
                                        label = presetLabel
                                        kind = presetKind
                                        failed = false
                                    },
                                    enabled = !busy,
                                    label = { Text(presetLabel) },
                                )
                            }
                        }
                        AddressEditorField(label, appText(Res.string.cart_address_label), enabled = !busy) {
                            label = it.take(180)
                            failed = false
                        }
                        AddressEditorField(city, appText(Res.string.cart_address_city), enabled = !busy) {
                            city = it.take(120)
                            failed = false
                        }
                        AddressEditorField(area, appText(Res.string.cart_address_area), enabled = !busy) {
                            area = it.take(160)
                            failed = false
                        }
                        AddressEditorField(
                            value = street,
                            label = appText(Res.string.friend_delivery_landmark_directions),
                            enabled = !busy,
                            singleLine = false,
                        ) {
                            street = it.take(240)
                            failed = false
                        }
                    }
                    DeliveryAddressPin(
                        pin = pin,
                        hasCoordinates = coordinates != null,
                        pinOutsideTogo = pinOutsideTogo,
                        enabled = !busy,
                        locating = locating,
                        locationProblem = locationProblem,
                        onPinChanged = {
                            pin = it.take(2000)
                            failed = false
                            locationProblem = null
                        },
                        onLocate = ::useCurrentLocation,
                    )
                }
                Surface(color = colors.surface) {
                    Column {
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = SequoDesign.ScreenGutter, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (failed || !complete) {
                                Text(
                                    text = appText(if (failed) Res.string.cart_address_save_failed else Res.string.cart_address_required),
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (failed) colors.error else colors.onSurfaceVariant,
                                )
                            }
                            Button(
                                onClick = ::save,
                                enabled = complete && canDismiss,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                shape = SequoDesign.ControlShape,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (busy) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    }
                                    Text(appText(if (busy) Res.string.cart_address_saving else Res.string.cart_address_save))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddressEditorMark(icon: ImageVector) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun AddressEditorSection(
    title: String,
    icon: ImageVector,
    fields: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = SequoDesign.CardShape,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AddressEditorMark(icon)
                Text(
                    text = title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            fields()
        }
    }
}

@Composable
private fun AddressEditorField(
    value: String,
    label: String,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    onValueChange: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        shape = RoundedCornerShape(12.dp),
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 3,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            capitalization = KeyboardCapitalization.Words,
            imeAction = ImeAction.Next,
        ),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
    )
}
