package dev.orestegabo.sequo.ui.chrome

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.model.SequoSection
import dev.orestegabo.sequo.model.sequoPrimaryDestinations
import sequo.shared.generated.resources.*

@Composable
internal fun SequoBottomBar(
    modifier: Modifier = Modifier,
    currentDestination: SequoSection,
    onDestinationSelected: (SequoSection) -> Unit,
    pendingBasketCount: Int = 0,
    notificationBadge: String? = null,
    destinations: List<SequoSection> = sequoPrimaryDestinations,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), color = colors.surface) {
        Column {
            HorizontalDivider(color = colors.outlineVariant)
            Row(
                Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.Top,
            ) {
                destinations.forEach { destination ->
                    val selected = destination == currentDestination
                    val badge = when (destination) {
                        SequoSection.Basket -> pendingBasketCount.takeIf { it > 0 }?.let { if (it > 99) "99+" else it.toString() }
                        SequoSection.Notifications -> notificationBadge
                        else -> null
                    }
                    Column(
                        Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp))
                            .selectable(selected, role = Role.Tab, onClick = { onDestinationSelected(destination) })
                            .padding(horizontal = 2.dp, vertical = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(48.dp, 28.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) colors.primary else Color.Transparent,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                BadgedBox(badge = { if (badge != null) Badge { Text(badge) } }) {
                                    Icon(
                                        destination.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(21.dp),
                                        tint = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        Text(
                            destination.bottomLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) colors.primary else colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SequoSection.bottomLabel(): String = when (this) {
    SequoSection.Home -> appText(Res.string.bottom_home)
    SequoSection.Markets -> appText(Res.string.nav_markets_title)
    SequoSection.Basket -> appText(Res.string.nav_basket_title)
    SequoSection.Orders -> appText(Res.string.bottom_orders)
    SequoSection.Notifications -> appText(Res.string.nav_notifications_title)
    SequoSection.Settings -> appText(Res.string.drawer_settings)
}
