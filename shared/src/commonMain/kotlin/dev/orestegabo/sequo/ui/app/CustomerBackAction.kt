package dev.orestegabo.sequo.ui.app

internal enum class CustomerBackAction {
    CloseDrawer, CloseSearch, CloseProduct, CloseFavorites, NotificationOrigin, CloseMarketPage, CloseShoppingCollection, Home, None,
}

/** Reuse existing close/tab actions; this deliberately does not invent a navigation stack. */
internal fun customerBackAction(
    drawerOpen: Boolean,
    searchOpen: Boolean,
    productOpen: Boolean,
    hasNotificationOrigin: Boolean,
    isHome: Boolean,
    marketPageOpen: Boolean = false,
    favoritesOpen: Boolean = false,
    shoppingCollectionOpen: Boolean = false,
): CustomerBackAction = when {
    drawerOpen -> CustomerBackAction.CloseDrawer
    searchOpen -> CustomerBackAction.CloseSearch
    productOpen -> CustomerBackAction.CloseProduct
    favoritesOpen -> CustomerBackAction.CloseFavorites
    shoppingCollectionOpen -> CustomerBackAction.CloseShoppingCollection
    hasNotificationOrigin -> CustomerBackAction.NotificationOrigin
    marketPageOpen -> CustomerBackAction.CloseMarketPage
    !isHome -> CustomerBackAction.Home
    else -> CustomerBackAction.None
}
