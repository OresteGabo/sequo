package dev.orestegabo.sequo.ui.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.design.SequoOutlineButton
import dev.orestegabo.sequo.feature.settings.appText
import sequo.shared.generated.resources.Res
import sequo.shared.generated.resources.catalog_load_more
import sequo.shared.generated.resources.catalog_load_more_error
import sequo.shared.generated.resources.catalog_loading_more
import sequo.shared.generated.resources.catalog_results_shown
import sequo.shared.generated.resources.catalog_retry_page

internal const val CatalogPageSize = 12

@Composable
internal fun rememberCatalogBatchSize(vararg keys: Any?): MutableIntState =
    rememberSaveable(*keys) { mutableIntStateOf(CatalogPageSize) }

@Composable
internal fun CatalogLoadMore(
    shown: Int,
    total: Int,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    failed: Boolean = false,
) {
    if (shown >= total && !loading && !failed) return

    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val progress = appText(Res.string.catalog_results_shown)
            .replace("{shown}", shown.toString())
            .replace("{total}", total.toString())
        Text(
            text = if (failed) appText(Res.string.catalog_load_more_error) else progress,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SequoOutlineButton(onClick = onLoadMore, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
            if (loading) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(appText(Res.string.catalog_loading_more), Modifier.padding(start = 8.dp))
            } else {
                Text(appText(if (failed) Res.string.catalog_retry_page else Res.string.catalog_load_more))
                Icon(Icons.Filled.ExpandMore, contentDescription = null, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}
