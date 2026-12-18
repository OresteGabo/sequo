package dev.orestegabo.sequo.ui.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class CatalogItems<T>(
    val items: List<T>,
    val total: Int,
    val nextOffset: Int? = null,
)

internal class CatalogPagingState<T>(private val itemKey: (T) -> String) {
    var page by mutableStateOf<CatalogItems<T>?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set
    private var request by mutableIntStateOf(0)

    fun loadMore() {
        if (loading || (page != null && page?.nextOffset == null)) return
        loading = true
        failed = false
        request++
    }

    @Composable
    fun Load(fetch: suspend (Int) -> CatalogItems<T>) {
        LaunchedEffect(this, request) {
            if (!loading) return@LaunchedEffect
            val offset = page?.nextOffset ?: 0
            try {
                val next = fetch(offset)
                currentCoroutineContext().ensureActive()
                check(next.nextOffset == null || next.nextOffset > offset)
                val items = (page?.items.orEmpty() + next.items).distinctBy(itemKey)
                page = next.copy(items = items)
                loading = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
                loading = false
            }
        }
    }
}
