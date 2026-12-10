package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.ProductFavorites
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals

class ProductFavoritesTest {
    @Test
    fun separateOffersRemainIndependentAcrossStoreRecreation() = runBlocking {
        var saved = setOf("coffee-shop-b")
        val favorites = ProductFavorites({ saved }, { saved = it })

        favorites.toggle("coffee-shop-a")
        assertEquals(setOf("coffee-shop-a", "coffee-shop-b"), favorites.offerIds)
        favorites.toggle("coffee-shop-b")
        favorites.toggle(" ")

        val restored = ProductFavorites({ saved }, { saved = it })
        restored.load()
        assertEquals(setOf("coffee-shop-a"), restored.offerIds)
    }

    @Test
    fun overlappingTogglesLoadOnceAndPreserveBothFavorites() = runBlocking {
        val loadStarted = CompletableDeferred<Unit>()
        val finishLoading = CompletableDeferred<Unit>()
        var loads = 0
        var saved = setOf("previous-offer")
        val favorites = ProductFavorites(
            loadOfferIds = {
                loads++
                loadStarted.complete(Unit)
                finishLoading.await()
                saved
            },
            saveOfferIds = {
                yield()
                saved = it
            },
        )

        val initialLoad = async { favorites.load() }
        loadStarted.await()
        val firstTap = async { favorites.toggle("first-new-offer") }
        val secondTap = async { favorites.toggle("second-new-offer") }
        yield()
        finishLoading.complete(Unit)
        initialLoad.await()
        firstTap.await()
        secondTap.await()

        assertEquals(1, loads)
        assertEquals(setOf("previous-offer", "first-new-offer", "second-new-offer"), saved)
        assertEquals(saved, favorites.offerIds)
    }
}
