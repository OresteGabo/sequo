package dev.orestegabo.sequo.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.settings.appText
import sequo.shared.generated.resources.*

@Composable
internal fun AccountSwitchConfirmationDialog(
    currentAccountLabel: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accountLabel = safeAccountSwitchLabel(currentAccountLabel)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Filled.SwitchAccount, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        title = { Text(appText(Res.string.auth_switch_account_confirm_title)) },
        text = {
            Text(
                if (accountLabel == null) appText(Res.string.auth_switch_account_confirm_detail)
                else appText(Res.string.auth_switch_account_confirm_named).replace("%1\$s", accountLabel),
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text(appText(Res.string.account_switch)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(appText(Res.string.common_cancel)) }
        },
    )
}

@Composable
internal fun SavedAccountBeforeGoogleDialog(
    accountLabel: String?,
    onContinue: () -> Unit,
    onUseAnother: () -> Unit,
    onDismiss: () -> Unit,
) {
    val safeLabel = safeAccountSwitchLabel(accountLabel)
    val continueLabel = if (safeLabel == null) {
        appText(Res.string.auth_continue_saved_account)
    } else {
        appText(Res.string.auth_continue_as).replace("%1\$s", safeLabel)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Filled.SwitchAccount, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        title = { Text(appText(Res.string.auth_choose_account), textAlign = TextAlign.Center) },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
                    Text(continueLabel, textAlign = TextAlign.Center)
                }
                OutlinedButton(onClick = onUseAnother, modifier = Modifier.fillMaxWidth()) {
                    Text(appText(Res.string.auth_use_another_google_account), textAlign = TextAlign.Center)
                }
                TextButton(onClick = onDismiss) { Text(appText(Res.string.common_cancel)) }
            }
        },
    )
}

internal fun safeAccountSwitchLabel(value: String?): String? =
    value?.trim()?.takeIf { label ->
        label.any(Char::isLetter) && label.count(Char::isDigit) < 8 && '@' !in label &&
            label.none { it.isISOControl() }
    }?.take(72)
