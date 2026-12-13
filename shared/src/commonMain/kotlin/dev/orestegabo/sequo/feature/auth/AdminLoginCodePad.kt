package dev.orestegabo.sequo.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.settings.appText
import sequo.shared.generated.resources.*

@Composable
internal fun AdminLoginCodeSlots(code: String, enabled: Boolean, hasError: Boolean) {
    val label = appText(Res.string.admin_login_code_label)
    val count = AdminLoginCodeInput.Length
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = label
            stateDescription = "${code.length}/$count"
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            if (index == count / 2) Text("–", color = colors.onSurfaceVariant)
            val active = enabled && index == code.length
            val border = when {
                hasError -> colors.error
                active -> colors.primary
                else -> colors.outlineVariant
            }
            Box(
                modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                    .background(if (active) colors.primaryContainer else colors.surface, shape)
                    .border(if (active) 2.dp else 1.dp, border, shape),
                contentAlignment = Alignment.Center,
            ) {
                code.getOrNull(index)?.let { Text(it.toString(), style = MaterialTheme.typography.titleLarge) }
            }
        }
    }
}

@Composable
internal fun AdminLoginCodePad(
    keypad: AdminLoginCodeInput.Keypad,
    enabled: Boolean,
    submitting: Boolean,
    codeLength: Int,
    onKey: (Char) -> Unit,
    onBackspace: () -> Unit,
    onApprove: () -> Unit,
    onPaste: () -> Unit,
) {
    val canAdd = enabled && codeLength < AdminLoginCodeInput.Length
    val canApprove = enabled && codeLength == AdminLoginCodeInput.Length
    Column {
        TextButton(onClick = onPaste, enabled = enabled) {
            Text(appText(Res.string.admin_login_keypad_paste))
        }
        Spacer(Modifier.height(6.dp))
        AdminLoginKeyRows(keypad.letters, canAdd, onKey)
        Spacer(Modifier.height(18.dp))
        Column {
            AdminLoginKeyRows(keypad.digits.dropLast(1), canAdd, onKey)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBackspace,
                    modifier = Modifier.weight(1f),
                    enabled = enabled && codeLength > 0,
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Backspace, appText(Res.string.admin_login_keypad_backspace))
                }
                AdminLoginCharacterKey(keypad.digits.last(), canAdd, onKey)
                IconButton(
                    onClick = onApprove,
                    modifier = Modifier.weight(1f),
                    enabled = canApprove,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                ) {
                    if (submitting) {
                        val label = appText(Res.string.admin_login_approving)
                        CircularProgressIndicator(
                            Modifier.size(20.dp).semantics { contentDescription = label },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(Icons.Filled.Check, appText(Res.string.admin_login_approve))
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminLoginKeyRows(keys: List<Char>, enabled: Boolean, onKey: (Char) -> Unit) {
    Column {
        keys.chunked(3).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key -> AdminLoginCharacterKey(key, enabled, onKey) }
            }
        }
    }
}

@Composable
private fun RowScope.AdminLoginCharacterKey(key: Char, enabled: Boolean, onKey: (Char) -> Unit) {
    OutlinedButton(
        onClick = { onKey(key) },
        modifier = Modifier.weight(1f),
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        Text(key.toString(), style = MaterialTheme.typography.titleMedium)
    }
}
