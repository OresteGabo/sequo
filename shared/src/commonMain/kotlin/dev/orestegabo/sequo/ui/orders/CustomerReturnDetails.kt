package dev.orestegabo.sequo.ui.orders

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.orestegabo.sequo.core.catalog.CustomerReturnRequest
import dev.orestegabo.sequo.core.catalog.OrderedProduct
import dev.orestegabo.sequo.core.catalog.RelayDestination
import dev.orestegabo.sequo.core.platform.DeliveryCoordinates
import dev.orestegabo.sequo.core.platform.plainTextClipEntry
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.formatCfa
import dev.orestegabo.sequo.ui.account.sequoContactUrl
import dev.orestegabo.sequo.ui.components.SequoCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sequo.shared.generated.resources.*

internal data class ReturnOrderSummary(val id: String, val reference: String, val deliveredAt: String?,
    val totalCfa: Int, val lines: List<OrderedProduct>)

@Composable
internal fun CustomerReturnDetails(order: ReturnOrderSummary, loadReturns: suspend (String) -> List<CustomerReturnRequest>,
    onBack: () -> Unit, modifier: Modifier = Modifier) {
    val language = LocalAppLanguage.current
    fun t(en: String, fr: String) = if (language == AppLanguage.French) fr else en
    val colors = MaterialTheme.colorScheme
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val load by rememberUpdatedState(loadReturns)
    var requests by remember(order.id) { mutableStateOf<List<CustomerReturnRequest>?>(null) }
    var failure by remember(order.id) { mutableStateOf(false) }
    var refresh by remember(order.id) { mutableIntStateOf(0) }
    LaunchedEffect(lifecycle, order.id, refresh) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                while (true) {
                    try {
                        requests = load(order.id).filter { it.orderId == order.id }
                        failure = false
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { requests = null; failure = true }
                    delay(15_000)
                }
            } finally { requests = null }
        }
    }
    Column(modifier.fillMaxSize().background(colors.background)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, appText(Res.string.cd_back)) }
            Column(Modifier.weight(1f)) {
                Text(t("Back to orders", "Retour aux commandes"), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                val status = requests?.firstOrNull()?.status
                Text(if (status == "CollectedBySequo" || status == "ReceivedBySequo" || status == "RefundPending")
                    t("Return tracking", "Suivi du retour") else t("Return details", "Détail du retour"), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { requests = null; failure = false; refresh++ }) {
                Icon(Icons.Filled.Refresh, appText(Res.string.cart_refresh), tint = colors.primary)
            }
        }
        HorizontalDivider()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = SequoDesign.ScreenGutter, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)) {
            when {
                failure -> Text(appText(Res.string.returns_load_failed), color = colors.error)
                requests == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                requests.orEmpty().isEmpty() -> Text(t("No recorded return for this order.", "Aucun retour enregistré pour cette commande."))
            }
            requests.orEmpty().forEach { request ->
                key(request.id) { ReturnJourney(order, request) }
            }
        }
    }
}

@Composable
private fun ReturnJourney(order: ReturnOrderSummary, request: CustomerReturnRequest) {
    val language = LocalAppLanguage.current
    fun t(en: String, fr: String) = if (language == AppLanguage.French) fr else en
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val waiting = request.status == "AwaitingRelayDropoff"
    val relay = waiting && request.dropoffMethod == "RELAY"
    val availableSites = request.relayPoints
    val verifiedPin = request.returnPin?.takeIf { relay && it.length == 6 && it.all(Char::isDigit) }
    val rejected = request.status == "Rejected"
    val reference = request.publicReference?.takeIf(String::isNotBlank) ?: request.id
    val statusText = appText(returnStatus(request.status))
    val referenceLabel = appText(Res.string.orders_return_reference)
    val refund = request.refundInstruction
    val estimatedAmount = request.requestedRefundCfa
    val productTitle = order.lines.firstOrNull()?.productName ?: t("Order", "Commande")
    val extra = (order.lines.size - 1).coerceAtLeast(0)
    val delivered = pickupDate(order.deliveredAt)
    var historyOpen by remember { mutableStateOf(false) }
    if (waiting) {
        ReturnLabel(statusText, warning = true)
        if (relay) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(t("Request recorded", "Demande enregistrée"), t("Awaiting drop-off", "En attente de dépôt"),
                    t("Receipt & inspection", "Réception et inspection")).forEachIndexed { index, text ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ReturnStepMarker(done = index == 0, current = index == 1)
                        Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
    SequoCard(shape = RoundedCornerShape(13.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Inventory2, null, Modifier.size(21.dp), tint = colors.tertiary)
                Text(if (extra > 0) "$productTitle + $extra ${t("more", "de plus")}" else productTitle,
                    Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(formatCfa(order.totalCfa), style = MaterialTheme.typography.titleSmall)
            }
            Text(listOfNotNull(t("Order", "Commande") + " " + order.reference,
                delivered?.let { t("Delivered", "Livrée") + " · $it" }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (!waiting) ReturnLabel(statusText)
        }
    }
    SequoCard(shape = RoundedCornerShape(13.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(referenceLabel.uppercase(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(reference, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = { scope.launch { clipboard.setClipEntry(plainTextClipEntry(reference)) } }) {
                    Icon(Icons.Filled.ContentCopy, t("Copy return reference", "Copier la référence de retour"), Modifier.size(17.dp))
                }
            }
            if (verifiedPin != null) {
                HorizontalDivider()
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(appText(Res.string.orders_return_pin).uppercase(), style = MaterialTheme.typography.labelMedium)
                    Surface(shape = MaterialTheme.shapes.small, color = colors.primaryContainer) {
                        Text(verifiedPin.chunked(3).joinToString(" "), Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.headlineSmall, color = colors.onPrimaryContainer, fontWeight = FontWeight.Bold)
                    }
                    Text(t("Present this PIN to the relay operator when dropping off your return.",
                        "Présentez ce code à l’opérateur pour enregistrer le dépôt."), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }
            }
        }
    }
    if (relay) {
        val sites = if (request.relayPointId != null) availableSites.filter { it.id == request.relayPointId } else availableSites
        sites.forEach { ReturnSiteCard(it, request.relayPointId != null) }
        Surface(shape = MaterialTheme.shapes.small, color = colors.tertiaryContainer.copy(alpha = 0.42f),
            border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.3f))) {
            Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t("What to bring to the relay", "Ce que vous devez apporter au relais"), style = MaterialTheme.typography.titleSmall)
                Text(t("The packaged item and your return reference ($reference).", "L’article emballé et votre référence de retour ($reference)."))
                if (verifiedPin != null) Text(t("Your return PIN shown above.", "Votre code PIN de retour affiché ci-dessus."))
                Text(t("Sequo reviews refund eligibility after receiving and inspecting the return.",
                    "Sequo examine l’éligibilité au remboursement après réception et inspection du colis."), style = MaterialTheme.typography.bodySmall)
            }
        }
    } else {
        SequoCard(shape = RoundedCornerShape(13.dp)) {
            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                val instructions = request.instructions?.let { returnInstructionTranslations[it]?.let { label -> appText(label) } ?: it }
                if (request.status == "CollectedBySequo") {
                    Text(t("Awaiting receipt and inspection", "En attente de réception et d’inspection"), style = MaterialTheme.typography.titleMedium)
                }
                instructions?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                if (!rejected && request.status != "Requested") {
                    HorizontalDivider()
                    Text(t("Return progress", "Étapes du retour"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    val inspectionTime = pickupDate(request.inspectedAt)
                    val started = listOf(
                        t("Return request recorded", "Demande de retour enregistrée") to pickupDate(request.requestedAt),
                        t("Dropped off at relay", "Déposé au relais") to pickupDate(request.droppedAt),
                        t("Collected by Sequo", "Collecté par Sequo") to pickupDate(request.collectedBySequoAt),
                        t("Receipt and inspection", "Réception et inspection") to inspectionTime,
                        t("Refund instruction", "Instruction de remboursement") to refund?.requestedAt?.let { pickupDate(it) },
                    )
                    val site = availableSites.firstOrNull { it.id == request.relayPointId }
                    val current = when {
                        refund != null -> 5
                        inspectionTime != null -> 4
                        request.collectedBySequoAt != null -> 3
                        request.droppedAt != null -> 2
                        else -> 1
                    }
                    started.forEachIndexed { index, (label, date) ->
                        val detail = when (index) {
                            1 -> listOfNotNull(date, site?.name).joinToString(" · ").ifBlank { null }
                            3 -> date ?: pickupDate(request.receivedBySequoAt)
                            else -> date
                        }
                        ReturnTimelineRow(label, detail, date != null, index == current)
                    }
                    ReturnTimelineRow(t("Refund confirmation", "Confirmation du remboursement"), null, false, current == 5)
                }
            }
        }
    }
    SequoCard(shape = RoundedCornerShape(13.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(t("Order items", "Articles de la commande"), style = MaterialTheme.typography.titleSmall)
            order.lines.forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${line.quantity} × ${line.productName}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    line.lineTotalCfa?.let { Text(formatCfa(it), style = MaterialTheme.typography.bodySmall) }
                }
            }
            estimatedAmount?.let {
                HorizontalDivider()
                Text(t("Requested refund", "Remboursement demandé") + " · " + formatCfa(it),
                    Modifier.fillMaxWidth(), textAlign = TextAlign.End, style = MaterialTheme.typography.titleSmall)
            }
            HorizontalDivider()
            TextButton(onClick = { historyOpen = !historyOpen }) { Text(appText(Res.string.relay_pass_returns)) }
            if (historyOpen) {
                Text(request.reason, style = MaterialTheme.typography.bodySmall)
                if (relay) request.instructions?.let {
                    Text(returnInstructionTranslations[it]?.let { label -> appText(label) } ?: it, style = MaterialTheme.typography.bodySmall)
                }
                if (request.status == "AwaitingRelayDropoff" && !relay) {
                    Text(t("Follow the return instructions from Sequo.", "Suivez les consignes de retour de Sequo."))
                }
                refund?.let {
                    Text(t("Recorded refund instruction", "Instruction de remboursement enregistrée") + " · " + formatCfa(it.amountCfa))
                }
                request.refundDueAt?.let { date ->
                    pickupDate(date)?.let { Text(appText(Res.string.returns_refund_due) + " " + it) }
                }
            }
        }
    }
}

@Composable
private fun ReturnLabel(label: String, warning: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = if (warning) colors.tertiaryContainer else colors.primaryContainer,
        contentColor = if (warning) colors.onTertiaryContainer else colors.onPrimaryContainer) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ReturnStepMarker(done: Boolean, current: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.size(19.dp), shape = CircleShape, color = if (done || current) colors.primary else colors.surface,
        border = BorderStroke(1.dp, if (done || current) colors.primary else colors.outlineVariant)) {
        Box(contentAlignment = Alignment.Center) {
            if (done) Icon(Icons.Filled.Check, null, Modifier.size(13.dp), tint = colors.onPrimary)
            else if (current) Box(Modifier.size(7.dp).background(colors.onPrimary, CircleShape))
        }
    }
}

@Composable
private fun ReturnTimelineRow(label: String, detail: String?, done: Boolean, current: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        ReturnStepMarker(done, current)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            if (current && !done) Text(if (LocalAppLanguage.current == AppLanguage.French) "Étape actuelle" else "Current step",
                color = colors.primary, style = MaterialTheme.typography.labelSmall)
            detail?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReturnSiteCard(site: RelayDestination, designated: Boolean) {
    val language = LocalAppLanguage.current
    val uri = LocalUriHandler.current
    val french = language == AppLanguage.French
    var linkFailed by remember(site.id) { mutableStateOf(false) }
    fun open(url: String) { linkFailed = runCatching { uri.openUri(url) }.isFailure }
    SequoCard(shape = RoundedCornerShape(13.dp)) {
        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (designated) { if (french) "Relais de dépôt désigné" else "Assigned drop-off relay" }
                else appText(Res.string.relay_pass_site), style = MaterialTheme.typography.labelMedium)
            Text(site.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(listOfNotNull(site.landmark, site.neighborhood, site.city).filter(String::isNotBlank).distinct().joinToString(", "),
                style = MaterialTheme.typography.bodySmall)
            if (site.todayOpensAt != null && site.todayClosesAt != null) {
                Text(appText(Res.string.relay_pass_hours).replace("{opens}", site.todayOpensAt).replace("{closes}", site.todayClosesAt),
                    style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (site.latitude != null && site.longitude != null) {
                    val pin = DeliveryCoordinates(site.latitude, site.longitude)
                    if (pin.valid()) OutlinedButton(onClick = { open(pin.mapLink()) }) { Text(appText(Res.string.relay_pass_map)) }
                }
                OutlinedButton(onClick = { open(sequoContactUrl(language)) }) { Text(appText(Res.string.relay_pass_support)) }
            }
            if (linkFailed) Text(appText(Res.string.relay_pass_link_failed), color = MaterialTheme.colorScheme.error)
        }
    }
}
