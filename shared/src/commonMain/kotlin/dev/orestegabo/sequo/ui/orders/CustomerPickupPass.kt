package dev.orestegabo.sequo.ui.orders

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.orestegabo.sequo.core.catalog.CustomerPickupRelaySite
import dev.orestegabo.sequo.core.catalog.CustomerRelayPickup
import dev.orestegabo.sequo.core.catalog.RelayDestination
import dev.orestegabo.sequo.core.platform.DeliveryCoordinates
import dev.orestegabo.sequo.design.SequoDesign
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.ui.account.sequoContactUrl
import dev.orestegabo.sequo.ui.catalog.formatRestockDate
import dev.orestegabo.sequo.ui.components.SequoCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sequo.shared.generated.resources.*
import kotlin.math.floor
import kotlin.time.Clock
import kotlin.time.Instant

@Composable
internal fun CustomerPickupPass(
    orderId: String,
    orderReference: String,
    relayDestinations: Map<String, RelayDestination>,
    load: suspend (String) -> List<CustomerRelayPickup>,
    renew: suspend (String, String) -> Unit,
    onBack: () -> Unit,
    onOpenNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    returnOptions: (@Composable () -> Unit)? = null,
) {
    var pickups by remember(orderId) { mutableStateOf<List<CustomerRelayPickup>?>(null) }
    var loadFailed by remember(orderId) { mutableStateOf(false) }
    var renewFailed by remember(orderId) { mutableStateOf(false) }
    var refresh by remember(orderId) { mutableIntStateOf(0) }
    var renewing by remember(orderId) { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentLoad by rememberUpdatedState(load)
    val scope = rememberCoroutineScope()
    LaunchedEffect(lifecycle, orderId, refresh, renewing) {
        if (renewing) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                while (true) {
                    try {
                        pickups = currentLoad(orderId)
                        loadFailed = false
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        pickups = null
                        loadFailed = true
                    }
                    val current = pickups
                    if (!current.isNullOrEmpty() && current.all { it.isClosed }) break
                    delay(15_000)
                }
                // Clear loaded credentials when the screen loses focus, even for a closed pass.
                kotlinx.coroutines.awaitCancellation()
            } finally {
                pickups = null
            }
        }
    }

    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxSize().background(colors.background)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, appText(Res.string.cd_back)) }
            Text(appText(Res.string.relay_pass_title), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            IconButton(onClick = onOpenNotifications) { Icon(Icons.Outlined.NotificationsNone, appText(Res.string.cd_notifications)) }
        }
        HorizontalDivider()
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = SequoDesign.ScreenGutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            PickupPassPill(appText(Res.string.relay_pass_order).replace("{reference}", orderReference))
            if (loadFailed || renewFailed) {
                Text(appText(if (renewFailed) Res.string.relay_pass_renew_failed else Res.string.orders_load_failed),
                    color = colors.error, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { renewFailed = false; loadFailed = false; refresh++ }, enabled = !renewing) {
                    Text(appText(Res.string.cart_refresh))
                }
            } else if (pickups == null) {
                Text(appText(Res.string.orders_loading), color = colors.onSurfaceVariant)
            } else if (pickups.orEmpty().isEmpty()) {
                Text(appText(Res.string.relay_pass_empty), color = colors.onSurfaceVariant)
            }
            val parcels = pickups.orEmpty()
            parcels.forEachIndexed { index, pickup ->
                key(pickup.parcelId) {
                    val destination = relayDestinations[pickup.relayPointId]
                    PickupPassStatus(pickup)
                    PickupPassSite(pickup.relaySite, destination)
                    PickupPassTicket(pickup, onRenew = {
                        if (!renewing) {
                            renewing = true
                            renewFailed = false
                            scope.launch {
                                try {
                                    renew(orderId, pickup.parcelId)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    renewFailed = true
                                } finally {
                                    renewing = false
                                    refresh++
                                }
                            }
                        }
                    }, returnOptions = returnOptions.takeIf { index == parcels.lastIndex })
                }
            }
            if (parcels.isEmpty() && returnOptions != null && !renewing && (loadFailed || pickups != null)) {
                SequoCard(content = returnOptions)
            }
        }
    }
}

private val CustomerRelayPickup.isClosed: Boolean get() = credentialState == "CLOSED" || credentialState == "USED"

@Composable
private fun PickupPassPill(label: String) {
    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun PickupPassStatus(pickup: CustomerRelayPickup) {
    val colors = MaterialTheme.colorScheme
    val collectedAt = pickupDate(pickup.pickedUpAt)
    val available = !pickup.isClosed && (pickup.credentialState != "UNAVAILABLE" || pickup.canRenew != false)
    val status = when {
        collectedAt != null -> Res.string.orders_tracking_collected
        available -> Res.string.relay_pass_available
        else -> Res.string.relay_pass_unavailable
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(18.dp).background(if (available || collectedAt != null) colors.primary else colors.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(if (available || collectedAt != null) Icons.Outlined.Check else Icons.Outlined.Schedule,
                    contentDescription = null, modifier = Modifier.size(13.dp),
                    tint = if (available || collectedAt != null) colors.onPrimary else colors.onSurfaceVariant)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(appText(status), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = if (available || collectedAt != null) colors.primary else colors.onSurface)
                val arrival = pickupDate(pickup.depositedAt)
                if (collectedAt != null || arrival != null) {
                    Text(if (collectedAt != null) appText(Res.string.relay_pass_picked_up).replace("{date}", collectedAt)
                        else appText(Res.string.relay_pass_arrived).replace("{date}", arrival.orEmpty()),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
        if (available) {
            Box(Modifier.padding(start = 8.dp).size(2.dp, 8.dp).background(colors.primary.copy(alpha = 0.25f)))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                Text(appText(Res.string.relay_pass_next), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickupPassSite(site: CustomerPickupRelaySite?, destination: RelayDestination?) {
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val support = sequoContactUrl(LocalAppLanguage.current)
    val latitude = site?.latitude ?: destination?.latitude
    val longitude = site?.longitude ?: destination?.longitude
    val mapLink = if (latitude != null && longitude != null) {
        DeliveryCoordinates(latitude, longitude).takeIf { it.valid() }?.mapLink()
    } else null
    val address = site?.address?.takeIf(String::isNotBlank)
        ?: listOfNotNull(destination?.landmark, destination?.neighborhood, destination?.city)
            .map(String::trim).filter(String::isNotBlank).distinct().joinToString(", ")
    var linkFailed by remember(site, destination) { mutableStateOf(false) }
    val openLink: (String) -> Unit = { url -> linkFailed = runCatching { uriHandler.openUri(url) }.isFailure }
    SequoCard(shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(appText(Res.string.relay_pass_site).uppercase(), style = MaterialTheme.typography.labelMedium, color = colors.primary)
            (site?.name ?: destination?.name)?.let {
                Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            if (address.isNotBlank()) Text(address, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            site?.hours?.let { hours ->
                val label = when {
                    hours.opensAt == null || hours.closesAt == null -> appText(Res.string.relay_pass_closed_today)
                    else -> appText(if (hours.exception) Res.string.relay_pass_hours_exception else Res.string.relay_pass_hours)
                        .replace("{opens}", hours.opensAt).replace("{closes}", hours.closesAt)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(15.dp), tint = colors.onSurfaceVariant)
                    Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mapLink != null) PickupSiteAction(Icons.Outlined.Map, appText(Res.string.relay_pass_map)) { openLink(mapLink) }
                PickupSiteAction(Icons.AutoMirrored.Outlined.HelpOutline, appText(Res.string.relay_pass_support)) { openLink(support) }
            }
            if (linkFailed) Text(appText(Res.string.relay_pass_link_failed), color = colors.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PickupSiteAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.primary)
        Text(label, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PickupPassTicket(pickup: CustomerRelayPickup, onRenew: () -> Unit, returnOptions: (@Composable () -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val expiry = pickup.expiresAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
    var expired by remember(expiry) { mutableStateOf(expiry == null || expiry <= Clock.System.now()) }
    LaunchedEffect(expiry) {
        if (expiry != null && !expired) {
            delay((expiry - Clock.System.now()).coerceAtLeast(kotlin.time.Duration.ZERO))
            expired = true
        }
    }
    val pin = pickup.numericCode?.takeIf { code -> code.length == 6 && code.all { it in '0'..'9' } }
    val modules = remember(pickup.qrModules) {
        pickup.qrModules.takeIf { grid -> grid.size in 21..185 && grid.all { row ->
            row.length == grid.size && row.all { it == '0' || it == '1' }
        } && grid.any { '1' in it } }
    }
    val usable = pickup.credentialState == "READY" && !expired && (pin != null || modules != null)
    val canRenew = pickup.canRenew ?: (pickup.credentialState in setOf("EXPIRED", "LOCKED") || pickup.credentialState == "READY")
    val reference = pickup.parcelReference?.takeIf(String::isNotBlank) ?: pickup.publicReference?.takeIf(String::isNotBlank)
    SequoCard(
        modifier = Modifier.shadow(1.dp, SequoDesign.CardShape).drawWithCache {
            val stroke = 1.dp.toPx()
            val corner = SequoDesign.CardShape.topStart.toPx(size, this)
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
            onDrawWithContent {
                drawContent()
                drawRoundRect(colors.outlineVariant, Offset(stroke / 2, stroke / 2),
                    Size(size.width - stroke, size.height - stroke), CornerRadius(corner), style = Stroke(stroke, pathEffect = dash))
            }
        },
        border = null,
    ) {
        Column {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PickupPassPill(appText(Res.string.relay_pass_single_use).uppercase())
                reference?.let {
                    Text(appText(Res.string.relay_pass_parcel).replace("{reference}", it),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                if (usable) {
                    Surface(shape = RoundedCornerShape(9.dp), color = colors.primaryContainer.copy(alpha = 0.58f)) {
                        Row(Modifier.fillMaxWidth().padding(9.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.PersonOutline, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.primary)
                            Text(appText(Res.string.relay_pickup_identity), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (pin != null) {
                            Text(appText(Res.string.relay_pass_pin).uppercase(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            Surface(shape = RoundedCornerShape(9.dp), color = colors.primaryContainer.copy(alpha = 0.52f)) {
                                Text(pin.chunked(3).joinToString(" "), Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                                    letterSpacing = 2.sp, color = colors.primary)
                            }
                        }
                        if (modules != null) {
                            PickupQr(modules)
                            Text(appText(Res.string.relay_pass_scan), style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                    }
                } else {
                    val message = when {
                        pickup.isClosed -> Res.string.relay_pickup_closed
                        canRenew -> Res.string.relay_pickup_renew_note
                        else -> Res.string.relay_pass_unavailable
                    }
                    Text(appText(message), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    if (canRenew && !pickup.isClosed) TextButton(onClick = onRenew) { Text(appText(Res.string.relay_pickup_renew)) }
                }
                val arrived = pickupDate(pickup.depositedAt)
                val expires = expiry?.let { pickupDate(it.toString()) }
                if (arrived != null || (usable && expires != null)) {
                    HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (arrived != null) PickupDateRow(appText(Res.string.relay_pass_since), arrived)
                        if (usable && expires != null) PickupDateRow(appText(Res.string.relay_pass_expiry), expires)
                    }
                }
            }
            if (returnOptions != null) {
                HorizontalDivider()
                returnOptions()
            }
        }
    }
}

@Composable
private fun PickupDateRow(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
        Text(value, Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PickupQr(modules: List<String>) {
    val description = appText(Res.string.relay_pass_qr)
    val shape = RoundedCornerShape(9.dp)
    Canvas(Modifier.padding(3.dp).size(130.dp).shadow(3.dp, shape).background(Color.White, shape)
        .semantics { contentDescription = description; role = Role.Image }) {
        val cell = floor(size.minDimension / (modules.size + 2))
        if (cell >= 1) {
            val origin = floor((size.minDimension - cell * modules.size) / 2)
            modules.forEachIndexed { y, row ->
                row.forEachIndexed { x, bit ->
                    if (bit == '1') drawRect(Color.Black, Offset(origin + cell * x, origin + cell * y), Size(cell, cell))
                }
            }
        }
    }
}

@Composable
internal fun pickupDate(raw: String?): String? {
    val utc = raw?.let { runCatching { Instant.parse(it).toString() }.getOrNull() } ?: return null
    val date = formatRestockDate(utc.substringBefore('T'), LocalAppLanguage.current) ?: return null
    return "$date · ${utc.substringAfter('T').take(5)}"
}
