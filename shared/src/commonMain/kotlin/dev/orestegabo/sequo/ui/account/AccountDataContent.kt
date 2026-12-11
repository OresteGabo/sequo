package dev.orestegabo.sequo.ui.account

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.orestegabo.sequo.core.account.*
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.platform.*
import dev.orestegabo.sequo.design.sequoBrandSymbolPainter
import dev.orestegabo.sequo.feature.legal.LegalInitialTab
import dev.orestegabo.sequo.feature.settings.appText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import sequo.shared.generated.resources.*

@Composable
internal fun AboutSequoContent(onOpenLegal: (LegalInitialTab) -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .35f)) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(sequoBrandSymbolPainter(), contentDescription = null, modifier = Modifier.size(72.dp))
            Text("Sequo", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(appText(Res.string.settings_about_tagline), style = MaterialTheme.typography.titleMedium)
            Text(appText(Res.string.settings_version) + " " + appVersionLabel(), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Text(appText(Res.string.settings_about_description), style = MaterialTheme.typography.bodyLarge)
    TextButton(onClick = { onOpenLegal(LegalInitialTab.Privacy) }) { Text(appText(Res.string.settings_privacy)) }
    TextButton(onClick = { onOpenLegal(LegalInitialTab.Terms) }) { Text(appText(Res.string.settings_terms)) }
}

@Composable
internal fun AccountDataContent(
    accessToken: suspend () -> String?,
    preferences: Map<String, String>,
    deletion: Boolean,
    onDeletionSubmitting: (Boolean) -> Unit,
    onRequestAccountDeletion: suspend () -> Unit,
) {
    val client = remember { AccountDataClient() }
    DisposableEffect(client) { onDispose(client::close) }
    val saver = rememberAccountArchiveSaver()
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<StringResource?>(null) }
    var exportSaved by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var deletionFailed by remember { mutableStateOf(false) }
    val busy = exporting || submitting

    fun downloadData() {
        if (exporting || submitting) return
        exporting = true
        message = null
        scope.launch {
            try {
                val archive = client.archive(checkNotNull(accessToken()), preferences)
                message = when (saver.save(archive)) {
                    ArchiveSaveResult.Saved -> {
                        exportSaved = true
                        Res.string.settings_export_saved
                    }
                    ArchiveSaveResult.Cancelled -> Res.string.settings_export_cancelled
                    ArchiveSaveResult.Busy -> Res.string.settings_export_busy
                    ArchiveSaveResult.Failed -> Res.string.settings_export_failed
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: SequoApiException) {
                message = when (error.statusCode) {
                    413 -> Res.string.settings_export_too_large
                    429 -> Res.string.settings_export_rate_limit
                    else -> Res.string.settings_export_failed
                }
            } catch (_: Exception) {
                message = Res.string.settings_export_failed
            } finally {
                exporting = false
            }
        }
    }

    val downloadLabel: @Composable () -> Unit = {
        if (exporting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else Icon(if (exportSaved) Icons.Filled.CheckCircle else Icons.Filled.Download, contentDescription = null)
        Spacer(Modifier.width(10.dp))
        Text(appText(if (exporting) Res.string.settings_export_preparing else Res.string.settings_download_data))
    }

    if (deletion) {
        Text(appText(Res.string.settings_delete_explanation), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = {
                deletionFailed = false
                confirm = true
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
            Text(appText(Res.string.settings_request_deletion))
        }
        TextButton(
            onClick = ::downloadData,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { downloadLabel() }
    } else {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.FolderZip, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                Text(appText(Res.string.settings_export_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(appText(Res.string.settings_export_description), style = MaterialTheme.typography.bodyMedium)
                Text(appText(Res.string.settings_export_private), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(
                    onClick = ::downloadData,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                ) { downloadLabel() }
            }
        }
    }
    message?.let { Text(appText(it), style = MaterialTheme.typography.bodyMedium) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { if (!submitting) confirm = false },
            properties = DialogProperties(dismissOnBackPress = !submitting, dismissOnClickOutside = !submitting),
            icon = { Icon(Icons.Filled.PersonRemove, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(appText(Res.string.settings_delete_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(appText(Res.string.settings_delete_confirm_detail))
                    Text(appText(Res.string.settings_delete_retention), style = MaterialTheme.typography.bodySmall)
                    if (deletionFailed) {
                        Text(appText(Res.string.settings_delete_failed), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !submitting, onClick = { if (!submitting) confirm = false }) {
                    Text(appText(Res.string.common_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !submitting,
                    onClick = {
                        if (submitting || !confirm) return@TextButton
                        submitting = true
                        onDeletionSubmitting(true)
                        deletionFailed = false
                        scope.launch {
                            try {
                                onRequestAccountDeletion()
                                confirm = false
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                deletionFailed = true
                            } finally {
                                submitting = false
                                onDeletionSubmitting(false)
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    if (submitting) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text(appText(Res.string.settings_delete_confirm_action))
                }
            },
        )
    }
}
