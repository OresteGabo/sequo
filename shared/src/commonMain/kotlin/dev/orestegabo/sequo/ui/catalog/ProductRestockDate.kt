package dev.orestegabo.sequo.ui.catalog

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import dev.orestegabo.sequo.feature.settings.AppLanguage
import dev.orestegabo.sequo.feature.settings.LocalAppLanguage
import dev.orestegabo.sequo.feature.settings.appText
import kotlin.time.Instant
import sequo.shared.generated.resources.Res
import sequo.shared.generated.resources.catalog_product_estimated_restock

@Composable
internal fun ProductRestockDate(estimatedRestockDate: String?) {
    val date = formatRestockDate(estimatedRestockDate, LocalAppLanguage.current) ?: return
    Text(
        appText(Res.string.catalog_product_estimated_restock).replace("{date}", date),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

internal fun formatRestockDate(isoDate: String?, language: AppLanguage): String? {
    if (isoDate == null || isoDate.length != 10) return null
    val canonical = runCatching { Instant.parse("${isoDate}T00:00:00Z").toString().substringBefore('T') }.getOrNull()
    if (canonical != isoDate) return null
    val (year, month, day) = isoDate.split("-")
    return when (language) {
        AppLanguage.French -> "$day/$month/$year"
        AppLanguage.English -> "$month/$day/$year"
    }
}
