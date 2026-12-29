package dev.orestegabo.sequo.ui.notifications

import dev.orestegabo.sequo.ui.components.SequoEmptyState
import dev.orestegabo.sequo.ui.components.EmptyStateVisual
import dev.orestegabo.sequo.feature.settings.appText
import sequo.shared.generated.resources.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.core.bargaining.BargainingThread
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.notification.*
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun LiveCustomerNotificationsContent(
    accountId: String, accessToken: suspend () -> String?,
    onUnreadCountChanged: (Int) -> Unit, onSignInRequested: () -> Unit, onOpenOrders: () -> Unit,
    onOpenBargaining: suspend (BargainingThread) -> Unit,
    deliveryRequests: RecipientDeliveryRequests? = null,
) {
    val latestAccount by rememberUpdatedState(accountId)
    val latestToken by rememberUpdatedState(accessToken)
    val client = remember(accountId) { CustomerInboxClient(accountId, { latestToken() }, { latestAccount }) }
    var rows by remember(accountId) { mutableStateOf<List<CustomerInboxMessage>>(emptyList()) }
    var loading by remember(accountId) { mutableStateOf(false) }
    var failed by remember(accountId) { mutableStateOf(false) }
    var hasLoaded by remember(accountId) { mutableStateOf(false) }
    var expired by remember(accountId) { mutableStateOf(false) }
    var archived by remember(accountId) { mutableStateOf(false) }
    var active by remember(accountId) { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val language = LocalAppLanguage.current
    val text = customerInboxText(language)
    var openingBargaining by remember(accountId) { mutableStateOf(false) }
    var failedBargainingMessage by remember(accountId) { mutableStateOf<String?>(null) }
    DisposableEffect(client) { onDispose { active = false; client.close() } }
    suspend fun read() {
        val actual = client.inbox()
        if (active && latestAccount == accountId) {
            rows = actual
            onUnreadCountChanged(actual.count { it.readAt == null && it.archivedAt == null })
        }
    }
    fun run(action: CustomerInboxAction? = null, id: String? = null) {
        if (loading || !active) return
        loading = true; failed = false; expired = false
        scope.launch {
            try {
                if (action != null && id != null) client.change(id, action)
                read()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if (active) {
                    rows = emptyList(); failed = true
                    expired = failure is CustomerInboxSessionUnavailable ||
                        ((failure as? SequoApiException)?.statusCode ?: (failure as? ResponseException)?.response?.status?.value) in setOf(401, 403)
                    onUnreadCountChanged(0)
                }
            } finally { if (active) { loading = false; hasLoaded = true } }
        }
    }
    fun openBargaining(message: CustomerInboxMessage) {
        if (openingBargaining || loading || !active) return
        openingBargaining = true
        failedBargainingMessage = null
        scope.launch {
            try {
                onOpenBargaining(client.bargainingThread(message))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (active) failedBargainingMessage = message.id
            } finally {
                if (active) openingBargaining = false
            }
        }
    }
    LaunchedEffect(client) { run() }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        RecipientDeliveryInboxEntry(deliveryRequests)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(text.saved, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!loading && !failed) Text("${rows.count { it.readAt == null && it.archivedAt == null }} ${text.unread}",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            IconButton(enabled = !loading, onClick = { run() }) { Icon(Icons.Default.Refresh, text.refresh) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !archived, onClick = { archived = false }, label = { Text(text.active) })
            FilterChip(selected = archived, onClick = { archived = true }, label = { Text(text.archived) })
        }
        if (loading) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp)); Text(text.loading) }
        if (failed) {
            Text(if (expired) text.sessionError else text.error, color = MaterialTheme.colorScheme.error)
            if (expired) OutlinedButton(onClick = onSignInRequested) { Text(text.signIn) }
        } else if (hasLoaded && !loading && rows.none { (it.archivedAt != null) == archived }) {
            SequoEmptyState(
                visual = if (archived) EmptyStateVisual.Archived else EmptyStateVisual.Notifications,
                title = appText(if (archived) Res.string.empty_archive_title else Res.string.empty_notifications_title),
                detail = appText(if (archived) Res.string.empty_archive_detail else Res.string.empty_notifications_detail),
                actionLabel = if (archived) appText(Res.string.empty_back_to_inbox) else text.orders,
                onAction = { if (archived) archived = false else onOpenOrders() },
            )
        }
        rows.filter { (it.archivedAt != null) == archived }.forEach { message ->
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .3f))) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val deliveryNotice = message.appFamily == "SEQUO_CUSTOMER" &&
                        message.eventType == "DELIVERY_REQUEST_RECEIVED" && message.actionUrl == "sequo://delivery-requests"
                    val notice = if (deliveryNotice) {
                        appText(Res.string.recipient_delivery_notice_title) to appText(Res.string.recipient_delivery_notice_detail)
                    } else message.bargainingAlert?.localizedNotice(language) ?: message.merchantResponseAlert()?.localizedNotice(language)
                    Text(notice?.first ?: message.title, style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (message.readAt == null) FontWeight.Bold else FontWeight.Medium)
                    Text(notice?.second ?: message.body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (deliveryNotice && deliveryRequests != null && !archived) {
                        TextButton(onClick = deliveryRequests::openInbox) { Text(appText(Res.string.recipient_delivery_requests)) }
                    }
                    if (message.bargainingThreadId() != null) {
                        TextButton(enabled = !openingBargaining && !loading, onClick = { openBargaining(message) }) {
                            Text(text.openBargaining)
                        }
                    }
                    if (failedBargainingMessage == message.id) {
                        Text(text.bargainingLinkError, color = MaterialTheme.colorScheme.error)
                    }
                    Text(message.createdAt, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!archived && message.readAt == null) TextButton(enabled = !loading, onClick = { run(CustomerInboxAction.Read, message.id) }) { Text(text.markRead) }
                        TextButton(enabled = !loading, onClick = { run(if (archived) CustomerInboxAction.Restore else CustomerInboxAction.Archive, message.id) }) { Text(if (archived) text.restore else text.archive) }
                    }
                }
            }
        }
        if (rows.any { (it.archivedAt != null) == archived }) {
            TextButton(onClick = onOpenOrders) { Text(text.orders) }
        }
    }
}
