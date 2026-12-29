package dev.orestegabo.sequo.core.platform

import androidx.compose.runtime.Composable
import io.ktor.http.Url

internal data class DeliveryCoordinates(val latitude: Double, val longitude: Double) {
    fun valid() = latitude.isFinite() && longitude.isFinite() && latitude in -90.0..90.0 && longitude in -180.0..180.0
    fun mapLink() = "https://maps.apple.com/?ll=$latitude,$longitude"
}

/** Parse an explicitly shared pin, never guess coordinates from a street address or map viewport. */
internal fun deliveryPin(link: String): DeliveryCoordinates? = runCatching {
    val input = link.trim()
    val pair = if (input.startsWith("https://", ignoreCase = true) || input.startsWith("http://", ignoreCase = true)) {
        val url = Url(input)
        when (url.host.lowercase()) {
            "maps.apple.com" -> url.parameters["coordinate"] ?: url.parameters["ll"]
            "www.openstreetmap.org", "openstreetmap.org" ->
                url.parameters["mlat"]?.let { lat -> url.parameters["mlon"]?.let { lon -> "$lat,$lon" } }
            "maps.google.com", "www.google.com", "google.com" -> url.parameters["q"] ?: url.parameters["query"]
            else -> null
        }
    } else input
    if (pair == null) return null
    val numbers = pair.split(',').map { it.trim().toDoubleOrNull() ?: return null }
    if (numbers.size != 2) return null
    DeliveryCoordinates(numbers[0], numbers[1]).takeIf { it.valid() }
}.getOrNull()

@Composable internal expect fun rememberCurrentDeliveryLocation(): suspend () -> DeliveryCoordinates?
