package dev.orestegabo.sequo.core.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.orestegabo.sequo.feature.settings.rememberAppPreferencesStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ProductFavorites(
    private val loadOfferIds: suspend () -> Set<String>,
    private val saveOfferIds: suspend (Set<String>) -> Unit,
) {
    private val mutex = Mutex()
    private var loaded = false

    var offerIds by mutableStateOf<Set<String>>(emptySet())
        private set

    suspend fun load() = mutex.withLock { loadIfNeeded() }

    suspend fun toggle(offerId: String) {
        if (offerId.isBlank()) return
        mutex.withLock {
            loadIfNeeded()
            val updated = if (offerId in offerIds) offerIds - offerId else offerIds + offerId
            saveOfferIds(updated)
            offerIds = updated
        }
    }

    private suspend fun loadIfNeeded() {
        if (loaded) return
        offerIds = loadOfferIds().filterTo(linkedSetOf(), String::isNotBlank)
        loaded = true
    }
}

@Composable
internal fun rememberProductFavorites(): ProductFavorites {
    val preferences = rememberAppPreferencesStore()
    val favorites = remember(preferences) {
        ProductFavorites(preferences::getFavoriteOfferIds, preferences::saveFavoriteOfferIds)
    }
    LaunchedEffect(favorites) { favorites.load() }
    return favorites
}
