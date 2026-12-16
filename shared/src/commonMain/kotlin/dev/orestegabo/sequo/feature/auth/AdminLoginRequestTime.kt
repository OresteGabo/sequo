package dev.orestegabo.sequo.feature.auth

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal fun parseAdminRequestTime(value: String): Instant? = try {
    Instant.parse(value)
} catch (_: IllegalArgumentException) {
    null
}

internal fun adminRequestRemainingSeconds(expiresAt: Instant?, now: Instant): Long? {
    val remaining = (expiresAt ?: return null) - now
    if (remaining <= Duration.ZERO) return 0L

    val wholeSeconds = remaining.inWholeSeconds
    // Keep the final second visible until the request reaches its actual expiry.
    return if (remaining > wholeSeconds.seconds) wholeSeconds + 1 else wholeSeconds
}

internal fun adminRequestCountdown(remainingSeconds: Long): String {
    val totalSeconds = remainingSeconds.coerceAtLeast(0)
    val hours = totalSeconds / 3_600
    val minutes = (totalSeconds / 60) % 60
    val seconds = (totalSeconds % 60).toString().padStart(2, '0')
    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:$seconds"
    } else {
        "$minutes:$seconds"
    }
}

internal fun adminRequestAgeMinutes(requestedAt: Instant?, now: Instant): Long? {
    val elapsed = now - (requestedAt ?: return null)
    return elapsed.inWholeMinutes.coerceAtLeast(0)
}
