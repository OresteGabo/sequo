package dev.orestegabo.sequo.ui.chrome

import dev.orestegabo.sequo.design.sequoBrandLogoPainter
import dev.orestegabo.sequo.design.sequoBrandSymbolPainter
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.ui.catalog.savedProductsTitle
import dev.orestegabo.sequo.ui.catalog.LocalProductFavorites
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import kotlinx.coroutines.launch
import dev.orestegabo.sequo.data.*
import dev.orestegabo.sequo.core.notification.CustomerInboxUnreadCount
import dev.orestegabo.sequo.design.SequoPageHeader
import dev.orestegabo.sequo.domain.*
import dev.orestegabo.sequo.feature.settings.appText
import dev.orestegabo.sequo.logic.*
import dev.orestegabo.sequo.model.*
import dev.orestegabo.sequo.theme.*
import dev.orestegabo.sequo.ui.account.*
import dev.orestegabo.sequo.ui.app.*
import dev.orestegabo.sequo.ui.basket.*
import dev.orestegabo.sequo.ui.catalog.*
import dev.orestegabo.sequo.ui.chrome.*
import dev.orestegabo.sequo.ui.components.*
import dev.orestegabo.sequo.ui.home.*
import dev.orestegabo.sequo.ui.markets.*
import dev.orestegabo.sequo.ui.notifications.unreadStatus
import dev.orestegabo.sequo.ui.orders.*
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource
import sequo.shared.generated.resources.*

@Composable
internal fun SequoTopAppBar(
    currentDestination: SequoSection,
    sectionTitle: String? = null,
    sectionSubtitle: String? = null,
    onMenuClick: () -> Unit,
    onSearchClick: () -> Unit,
    onFavoritesClick: (() -> Unit)? = null,
    onNotificationsClick: () -> Unit,
    notificationUnreadCount: CustomerInboxUnreadCount? = null,
    showNotificationCount: Boolean = false,
    productListing: SequoProductListing? = null,
    fallbackProductTitle: String? = null,
    showBackButton: Boolean = false,
    onBackClick: () -> Unit = {},
    cartPageVisible: Boolean = false,
    checkoutStep: CheckoutStep? = null,
    checkoutBackEnabled: Boolean = true,
    compactCheckoutStep: CheckoutStep? = null,
    cartItemCount: Int? = null,
    onClearCart: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val productTitle = productListing?.product?.name ?: fallbackProductTitle
    val productMode = productTitle != null
    val backMode = productMode || showBackButton || checkoutStep != null
    val home = currentDestination == SequoSection.Home && !backMode &&
        sectionTitle == null && sectionSubtitle == null
    val verticalPadding = when {
        home -> 4.dp
        checkoutStep != null -> 6.dp
        else -> 10.dp
    }

    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (home || checkoutStep != null) 0.dp else 4.dp),
    ) {
        IconButton(
            onClick = if (backMode) onBackClick else onMenuClick,
            enabled = checkoutStep == null || checkoutBackEnabled,
        ) {
            Icon(
                imageVector = if (backMode) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Menu,
                contentDescription = appText(if (backMode) Res.string.cd_back else Res.string.cd_open_menu),
                tint = if (productMode) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                modifier = if (home) {
                    Modifier.size(36.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
                        .padding(8.dp)
                } else {
                    Modifier.size(23.dp)
                },
            )
        }
        if (home) {
            Box(Modifier.weight(1f).padding(start = 4.dp), contentAlignment = Alignment.CenterStart) {
                Image(
                    painter = sequoBrandLogoPainter(),
                    contentDescription = appText(Res.string.nav_home_title),
                    modifier = Modifier.size(width = 122.dp, height = 34.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        } else {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    when {
                        productTitle != null -> AnnotatedString(productTitle)
                        sectionTitle != null -> AnnotatedString(sectionTitle)
                        checkoutStep != null -> AnnotatedString(appText(Res.string.checkout_header_title))
                        cartPageVisible && cartItemCount != null -> cartAppBarTitle(cartItemCount)
                        else -> AnnotatedString(currentDestination.appBarTitle())
                    },
                    style = if (productMode) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = if (cartPageVisible) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = when {
                    checkoutStep == CheckoutStep.Delivery -> appText(Res.string.checkout_header_delivery)
                    checkoutStep == CheckoutStep.Payment -> appText(Res.string.cart_step_payment)
                    productMode -> productListing?.shop?.name
                    else -> sectionSubtitle ?: currentDestination.appBarSubtitle()
                }
                if (cartPageVisible) {
                    Crossfade(compactCheckoutStep, animationSpec = tween(150), label = "Checkout progress") { step ->
                        if (step != null) {
                            val labels = checkoutStepLabels()
                            val next = labels.getOrNull(step.ordinal + 1)
                            CompactCheckoutProgress(
                                currentStep = step,
                                labels = labels,
                                stepDescription = step.progressDescription(labels),
                                nextStepDescription = next?.let { appText(Res.string.cart_next_step).replace("%1\$s", it) },
                            )
                        } else if (subtitle != null) {
                            AppBarSubtitle(subtitle)
                        }
                    }
                } else if (subtitle != null) {
                    AppBarSubtitle(subtitle)
                }
            }
        }
        if (cartPageVisible) {
            if (onClearCart != null) {
                TextButton(
                    onClick = onClearCart,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(appText(Res.string.cart_clear_all))
                }
            }
        } else if (productListing != null) {
            ProductHeaderActions(productListing.product)
        } else if (!productMode && currentDestination != SequoSection.Notifications) {
            IconButton(onClick = onSearchClick) {
                Icon(Icons.Filled.Search, appText(Res.string.cd_search), modifier = Modifier.size(23.dp))
            }
            onFavoritesClick?.let { openFavorites ->
                IconButton(onClick = openFavorites) {
                    Icon(Icons.Filled.FavoriteBorder, savedProductsTitle(), modifier = Modifier.size(23.dp))
                }
            }
            val unreadStatus = if (showNotificationCount) notificationUnreadCount.unreadStatus() else null
            val badge = if (showNotificationCount) {
                if (notificationUnreadCount == null) "—" else notificationUnreadCount.badge
            } else null
            IconButton(
                onClick = onNotificationsClick,
                modifier = if (unreadStatus != null) Modifier.semantics { stateDescription = unreadStatus } else Modifier,
            ) {
                BadgedBox(badge = {
                    if (badge == "—") Badge(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ) { Text(badge, Modifier.clearAndSetSemantics {}) }
                    else if (badge != null) Badge { Text(badge, Modifier.clearAndSetSemantics {}) }
                }) { Icon(Icons.Filled.NotificationsNone, appText(Res.string.cd_notifications), modifier = Modifier.size(23.dp)) }
            }
        }
    }
}

@Composable
private fun ProductHeaderActions(product: SequoProduct) {
    val favorites = LocalProductFavorites.current
    val isFavorite = favorites?.offerIds?.contains(product.id) == true
    val scope = rememberCoroutineScope()
    val french = LocalAppLanguage.current == AppLanguage.French
    var showPhotoActions by remember(product.id) { mutableStateOf(false) }
    if (!product.imageUrl.isNullOrBlank()) {
        IconButton(onClick = { showPhotoActions = true }) {
            Icon(Icons.Filled.Share, appText(Res.string.polish_view_photo), modifier = Modifier.size(21.dp))
        }
    }
    if (favorites != null) {
        IconToggleButton(checked = isFavorite, onCheckedChange = { scope.launch { favorites.toggle(product.id) } }) {
            val label = when {
                french && isFavorite -> "Retirer des favoris"
                french -> "Ajouter aux favoris"
                isFavorite -> "Remove from favorites"
                else -> "Add to favorites"
            }
            Icon(if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                label, Modifier.size(22.dp),
                tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
    }
    if (showPhotoActions) ProductPhotoActionDialog(product, onDismiss = { showPhotoActions = false })
}

@Composable
private fun AppBarSubtitle(subtitle: String) {
    Text(
        subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun cartAppBarTitle(itemCount: Int): AnnotatedString {
    val title = appText(Res.string.nav_basket_title)
    val count = if (itemCount == 1) appText(Res.string.cart_item_count_one)
    else appText(Res.string.cart_item_count).replace("%1\$d", itemCount.toString())
    val countColor = MaterialTheme.colorScheme.onSurfaceVariant
    return buildAnnotatedString {
        append(title)
        withStyle(SpanStyle(color = countColor, fontWeight = FontWeight.Normal)) { append(" ($count)") }
    }
}

@Composable
private fun SequoSection.appBarTitle(): String =
    when (this) {
        SequoSection.Home -> appText(Res.string.nav_home_title)
        SequoSection.Markets -> appText(Res.string.nav_markets_title)
        SequoSection.Basket -> appText(Res.string.nav_basket_title)
        SequoSection.Orders -> appText(Res.string.nav_orders_title)
        SequoSection.Notifications -> appText(Res.string.nav_notifications_title)
        SequoSection.Settings -> appText(Res.string.drawer_settings)
    }

@Composable
private fun SequoSection.appBarSubtitle(): String? =
    when (this) {
        SequoSection.Home -> null
        SequoSection.Markets -> appText(Res.string.nav_markets_subtitle)
        SequoSection.Basket -> appText(Res.string.nav_basket_subtitle)
        SequoSection.Orders -> appText(Res.string.nav_orders_subtitle)
        SequoSection.Notifications -> appText(Res.string.nav_notifications_subtitle)
        SequoSection.Settings -> appText(Res.string.settings_subtitle)
    }

@Composable
internal fun HomeAppBar() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SequoAppBar(
            title = "Tokoin Gbadago",
            subtitle = "Deliver to Pharmacie des Etoiles area",
            leadingIcon = Icons.Filled.Place,
            actions = listOf(
                AppBarAction(Icons.Filled.Payments, "Yas payment ready", emphasized = true),
            ),
        )
        SequoStatusStrip(
            icon = Icons.Filled.PhotoCamera,
            title = "Camera checks nearby",
            detail = "8 refreshed",
            tag = "live",
        )
    }
}

@Composable
internal fun SequoAppBar(
    title: String,
    subtitle: String,
    leadingIcon: ImageVector,
    actions: List<AppBarAction>,
) {
    SequoCard(shape = RoundedCornerShape(18.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SequoIconMark(leadingIcon, MaterialTheme.colorScheme.primary, Modifier.size(38.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            actions.forEach { action ->
                AppBarIconButton(action)
            }
        }
    }
}

@Composable
internal fun AppBarIconButton(action: AppBarAction) {
    val accent = if (action.emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
    Box {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (action.emphasized) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(1.dp, accent.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                .clickable { }
                .padding(11.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = action.contentDescription,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
        }
        action.badge?.let { badge ->
            Surface(
                modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.32f)),
            ) {
                Text(
                    text = badge,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
internal fun SequoStatusStrip(
    icon: ImageVector,
    title: String,
    detail: String,
    tag: String,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.56f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SequoIconMark(icon, MaterialTheme.colorScheme.primary, Modifier.size(30.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            MetaPill(tag, SequoSecondary)
        }
    }
}

@Composable
internal fun SequoIconMark(icon: ImageVector, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.13f))
            .border(1.dp, color.copy(alpha = 0.22f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(17.dp))
    }
}

@Composable
internal fun SequoShoppingMark(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.13f))
            .border(1.dp, color.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
            .padding(5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = sequoBrandSymbolPainter(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
