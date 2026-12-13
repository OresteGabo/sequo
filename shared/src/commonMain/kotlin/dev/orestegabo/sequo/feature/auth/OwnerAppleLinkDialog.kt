package dev.orestegabo.sequo.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.orestegabo.sequo.feature.settings.appText
import sequo.shared.generated.resources.*

@Composable
internal fun OwnerAppleLinkDialog(
    submitting: Boolean,
    error: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    var editedSinceSubmit by remember { mutableStateOf(false) }
    val key = draft.trim()
    val validKey = OwnerAppleLinkKeyPattern.matches(key)
    val invalidKey = key.isNotEmpty() && !validKey

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !submitting, dismissOnClickOutside = false),
        title = { Text(appText(Res.string.auth_owner_apple_link_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(appText(Res.string.auth_owner_apple_link_instructions))
                Text(appText(Res.string.auth_owner_apple_link_share_email))
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = it.take(128)
                        editedSinceSubmit = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(appText(Res.string.auth_owner_apple_link_key)) },
                    singleLine = true,
                    enabled = !submitting,
                    isError = invalidKey,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    visualTransformation = PasswordVisualTransformation(),
                )
                val feedback = if (invalidKey) appText(Res.string.auth_owner_apple_link_invalid_key)
                    else error.takeUnless { editedSinceSubmit }
                feedback?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = validKey && !submitting,
                onClick = {
                    editedSinceSubmit = false
                    onConfirm(key)
                },
            ) {
                if (submitting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(appText(Res.string.auth_owner_apple_link_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) { Text(appText(Res.string.common_cancel)) }
        },
    )
}

private val OwnerAppleLinkKeyPattern = Regex("[A-Za-z0-9_-]{43}")
