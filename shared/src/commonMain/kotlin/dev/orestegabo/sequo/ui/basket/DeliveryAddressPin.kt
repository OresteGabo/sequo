package dev.orestegabo.sequo.ui.basket

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.settings.appText
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

@Composable
internal fun DeliveryAddressPin(
    pin: String,
    hasCoordinates: Boolean,
    pinOutsideTogo: Boolean,
    enabled: Boolean,
    locating: Boolean,
    locationProblem: StringResource?,
    onPinChanged: (String) -> Unit,
    onLocate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val canEdit = enabled && !locating
    val invalidPin = pin.isNotBlank() && !hasCoordinates
    val pinReady = hasCoordinates && !pinOutsideTogo
    val uriHandler = LocalUriHandler.current
    var mapFailed by remember { mutableStateOf(false) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Place, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.primary)
                Text(
                    appText(Res.string.cart_address_pin_section),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() },
                )
            }
            FilledTonalButton(
                onClick = onLocate,
                enabled = canEdit,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = shape,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (locating) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Text(appText(if (locating) Res.string.cart_address_locating else Res.string.cart_address_current_location))
                }
            }
            TextButton(
                enabled = canEdit,
                onClick = {
                    mapFailed = runCatching {
                        uriHandler.openUri("https://www.openstreetmap.org/#map=14/6.175/1.23")
                    }.isFailure
                },
            ) {
                Text(appText(Res.string.friend_delivery_open_map))
            }
            if (mapFailed) {
                Text(appText(Res.string.friend_delivery_map_failed), color = colors.error)
            }
            if (locationProblem != null) {
                Text(
                    appText(locationProblem),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            OutlinedTextField(
                value = pin,
                onValueChange = onPinChanged,
                label = { Text(appText(Res.string.cart_address_pin)) },
                leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                trailingIcon = if (pin.isBlank()) null else {
                    {
                        IconButton(onClick = { onPinChanged("") }, enabled = canEdit) {
                            Icon(Icons.Outlined.Close, appText(Res.string.cart_address_clear_pin))
                        }
                    }
                },
                supportingText = if (pinReady) null else {
                    {
                        val message = when {
                            pinOutsideTogo -> Res.string.cart_address_pin_outside_togo
                            invalidPin -> Res.string.cart_address_pin_invalid
                            else -> Res.string.cart_address_pin_hint
                        }
                        Text(appText(message), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                },
                isError = invalidPin || pinOutsideTogo,
                singleLine = true,
                enabled = canEdit,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false,
                ),
                shape = shape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.surface,
                    unfocusedContainerColor = colors.surface,
                    unfocusedBorderColor = colors.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if (pinReady) {
                Row(
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.primary)
                    Text(appText(Res.string.cart_address_pin_ready), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                }
            }
        }
    }
}
