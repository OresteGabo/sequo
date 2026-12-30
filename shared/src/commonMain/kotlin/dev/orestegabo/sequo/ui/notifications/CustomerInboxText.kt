package dev.orestegabo.sequo.ui.notifications

import androidx.compose.runtime.Composable
import dev.orestegabo.sequo.core.notification.CustomerBargainingAlert
import dev.orestegabo.sequo.core.notification.CustomerInboxUnreadCount
import dev.orestegabo.sequo.core.notification.CustomerMerchantResponseAlert
import dev.orestegabo.sequo.core.notification.CustomerMerchantResponseKind
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.appText
import sequo.shared.generated.resources.*

internal data class CustomerInboxText(
    val title: String, val refresh: String, val loading: String, val error: String,
    val sessionError: String, val signIn: String, val empty: String, val emptyDetail: String,
    val active: String, val archived: String, val markRead: String, val archive: String,
    val restore: String, val saved: String, val orders: String,
    val openBargaining: String, val bargainingLinkError: String,
)
internal fun customerInboxText(language: AppLanguage) = when (language) {
    AppLanguage.English -> CustomerInboxText(
        "Inbox", "Refresh", "Reading saved notifications…", "Notifications could not be confirmed. Refresh to read their current state.",
        "Your inbox session has expired. Sign in again to read your saved notifications.", "Sign in", "No notifications yet", "Your latest saved notifications will appear here.",
        "Inbox", "Archived", "Mark read", "Archive", "Restore", "Latest 100 saved notifications", "View orders",
        "View negotiation", "This negotiation could not be opened. Try again to see the current offer.",
    )
    AppLanguage.French -> CustomerInboxText(
        "Notifications", "Actualiser", "Lecture des notifications enregistrées…", "Les notifications n’ont pas pu être confirmées. Actualisez pour lire leur état actuel.",
        "Votre session a expiré. Reconnectez-vous pour lire vos notifications enregistrées.", "Se connecter", "Aucune notification", "Vos dernières notifications enregistrées apparaîtront ici.",
        "Boîte de réception", "Archivées", "Marquer comme lu", "Archiver", "Restaurer", "100 dernières notifications enregistrées", "Voir les commandes",
        "Voir la négociation", "Impossible d’ouvrir cette négociation. Réessayez pour consulter l’offre actuelle.",
    )
}

@Composable
internal fun CustomerInboxUnreadCount?.unreadStatus(): String = when {
    this == null || isUnknown -> appText(Res.string.notif_unread_count_unavailable)
    limitReached -> appText(Res.string.notif_unread_count_at_least).replace("{count}", observed.toString())
    else -> appText(Res.string.notif_unread_count).replace("{count}", observed.toString())
}

internal fun CustomerMerchantResponseAlert.localizedNotice(language: AppLanguage): Pair<String, String?> {
    val title = when (kind) {
        CustomerMerchantResponseKind.Accepted -> Res.string.orders_tracking_merchant_accepted
        CustomerMerchantResponseKind.Refused -> Res.string.orders_tracking_merchant_refused
        CustomerMerchantResponseKind.Expired -> Res.string.orders_tracking_merchant_expired
        CustomerMerchantResponseKind.Cancelled -> Res.string.orders_tracking_merchant_cancelled_by_shop
        CustomerMerchantResponseKind.CancellationReview -> Res.string.orders_tracking_merchant_cancellation_review
    }
    val detail = when (kind) {
        CustomerMerchantResponseKind.Cancelled -> Res.string.orders_tracking_merchant_cancelled_by_shop_detail
        CustomerMerchantResponseKind.CancellationReview -> Res.string.orders_tracking_merchant_cancellation_review_detail
        CustomerMerchantResponseKind.Accepted, CustomerMerchantResponseKind.Refused, CustomerMerchantResponseKind.Expired -> when (disposition) {
            "ORDER_CANCELLED" -> Res.string.orders_tracking_merchant_cancelled
            "OPERATIONS_REVIEW_REQUIRED" -> Res.string.orders_tracking_merchant_review
            else -> if (kind == CustomerMerchantResponseKind.Accepted) Res.string.orders_tracking_merchant_accepted_detail else null
        }
    }
    return appText(title, language) to detail?.let { appText(it, language) }
}

internal fun CustomerBargainingAlert.localizedNotice(language: AppLanguage): Pair<String, String> = when (this) {
    CustomerBargainingAlert.Counter -> when (language) {
        AppLanguage.French -> "Contre-proposition reçue" to "Le vendeur a proposé un autre prix."
        AppLanguage.English -> "Counteroffer received" to "The seller proposed a different price."
    }
    CustomerBargainingAlert.Accepted -> when (language) {
        AppLanguage.French -> "Prix négocié accepté" to "Consultez le prix convenu dans la négociation."
        AppLanguage.English -> "Negotiated price accepted" to "Open the negotiation to see the agreed price."
    }
}
