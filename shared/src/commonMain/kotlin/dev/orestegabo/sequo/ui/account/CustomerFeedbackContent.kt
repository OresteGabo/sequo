package dev.orestegabo.sequo.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.account.CustomerFeedbackApiClient
import dev.orestegabo.sequo.core.account.CustomerOrderFeedback
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.ui.components.SequoCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import sequo.shared.generated.resources.*

@Composable
internal fun CustomerFeedbackContent(accessToken: suspend () -> String?) {
    val client = remember { CustomerFeedbackApiClient() }
    DisposableEffect(client) { onDispose(client::close) }
    val getToken by rememberUpdatedState(accessToken)
    val scope = rememberCoroutineScope()
    var feedback by remember { mutableStateOf<List<CustomerOrderFeedback>?>(null) }
    var editing by remember { mutableStateOf<CustomerOrderFeedback?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    suspend fun readFeedback(token: String): List<CustomerOrderFeedback> =
        client.list(token).filter { it.kind == "MERCHANT" || it.kind == "COURIER" }

    LaunchedEffect(refresh) {
        loading = true
        loadFailed = false
        try {
            feedback = readFeedback(checkNotNull(getToken()))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadFailed = true
        } finally {
            loading = false
        }
    }

    Text(appText(Res.string.settings_feedback_privacy), style = MaterialTheme.typography.bodyMedium)
    val rows = feedback
    if (loadFailed) {
        FeedbackError(appText(Res.string.settings_feedback_load_failed))
        TextButton(onClick = {
            if (!loading && !saving) {
                loading = true
                refresh++
            }
        }, enabled = !loading && !saving) { Text(appText(Res.string.cart_refresh)) }
    } else if (rows == null) {
        Text(appText(Res.string.settings_feedback_loading),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    if (rows.isNullOrEmpty()) {
        if (rows != null && !loadFailed) Text(appText(Res.string.settings_feedback_empty))
        return
    }

    val (pending, submitted) = rows.partition { it.rating == null }
    if (pending.isNotEmpty()) Text(appText(Res.string.settings_feedback_pending), style = MaterialTheme.typography.titleMedium)
    pending.forEach { row ->
        key(row.orderId, row.kind, row.targetId) {
            FeedbackCard(row) {
                if (editing?.matches(row) == true) {
                    FeedbackEditor(saving || loading, saveFailed, onCancel = { editing = null }, onSubmit = { rating, comment ->
                        if (!saving && !loading) {
                            saving = true
                            saveFailed = false
                            scope.launch {
                                try {
                                    val token = checkNotNull(getToken())
                                    try {
                                        val saved = client.rate(token, row, rating, comment)
                                        feedback = feedback?.map { if (it.matches(saved)) saved else it }
                                        editing = null
                                    } catch (failure: SequoApiException) {
                                        if (failure.statusCode != 404 && failure.statusCode != 409) throw failure
                                        val currentRows = readFeedback(token)
                                        feedback = currentRows
                                        if (currentRows.any { it.matches(row) && it.rating == null }) throw failure
                                        editing = null
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    saveFailed = true
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    })
                } else {
                    TextButton(onClick = { saveFailed = false; editing = row }, enabled = !saving && !loading) {
                        Text(appText(Res.string.settings_feedback_rate))
                    }
                }
            }
        }
    }

    if (submitted.isNotEmpty()) Text(appText(Res.string.settings_feedback_submitted), style = MaterialTheme.typography.titleMedium)
    submitted.forEach { row ->
        key(row.orderId, row.kind, row.targetId) {
            FeedbackCard(row) {
                row.rating?.let { Text(feedbackScoreLabel(it), color = MaterialTheme.colorScheme.primary) }
                row.comment?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@Composable
private fun FeedbackCard(row: CustomerOrderFeedback, actions: @Composable () -> Unit) {
    val kind = appText(if (row.kind == "MERCHANT") Res.string.settings_feedback_shop else Res.string.settings_feedback_courier)
    SequoCard {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(row.targetLabel.ifBlank { kind }, style = MaterialTheme.typography.titleSmall)
            Text(listOfNotNull(kind, row.orderReference?.takeIf(String::isNotBlank)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            actions()
        }
    }
}

@Composable
private fun FeedbackEditor(
    saving: Boolean,
    failed: Boolean,
    onCancel: () -> Unit,
    onSubmit: (Int, String) -> Unit,
) {
    var rating by remember { mutableIntStateOf(0) }
    var comment by remember { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (score in 1..5) {
            val label = feedbackScoreLabel(score)
            Surface(
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(rating == score, enabled = !saving, role = Role.RadioButton, onClick = { rating = score })
                    .semantics { contentDescription = label },
                shape = MaterialTheme.shapes.small,
                color = if (rating == score) colors.primaryContainer else colors.surfaceContainerLow,
                contentColor = if (rating >= score) colors.primary else colors.onSurfaceVariant,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (rating >= score) Icons.Filled.Star else Icons.Outlined.StarOutline, contentDescription = null)
                }
            }
        }
    }
    OutlinedTextField(comment, { comment = it.take(1000) }, Modifier.fillMaxWidth(),
        enabled = !saving, label = { Text(appText(Res.string.settings_feedback_comment)) }, minLines = 2)
    if (failed) FeedbackError(appText(Res.string.settings_feedback_save_failed))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onSubmit(rating, comment.trim()) }, enabled = rating != 0 && !saving) {
            Text(appText(Res.string.settings_feedback_send))
        }
        TextButton(onClick = onCancel, enabled = !saving) { Text(appText(Res.string.settings_feedback_cancel)) }
    }
}

@Composable
private fun feedbackScoreLabel(score: Int): String =
    appText(Res.string.settings_feedback_score).replace("{score}", score.toString())

@Composable
private fun FeedbackError(message: String) {
    Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}
