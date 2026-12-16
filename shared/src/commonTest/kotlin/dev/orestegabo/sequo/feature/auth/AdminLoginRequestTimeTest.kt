package dev.orestegabo.sequo.feature.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class AdminLoginRequestTimeTest {
    private val now = Instant.parse("2026-12-14T01:02:28.255809Z")

    @Test
    fun parsesServerTimestampsWithSixFractionalDigits() {
        val requestedAt = assertNotNull(parseAdminRequestTime("2026-12-14T01:01:28.255809Z"))
        assertEquals(255_809_000, requestedAt.nanosecondsOfSecond)
        assertEquals(now - 1.minutes, requestedAt)
    }

    @Test
    fun invalidTimestampsHaveNoAgeOrCountdown() {
        assertNull(parseAdminRequestTime(""))
        assertNull(parseAdminRequestTime("not a timestamp"))
        assertNull(adminRequestRemainingSeconds(null, now))
        assertNull(adminRequestAgeMinutes(null, now))
    }

    @Test
    fun countdownRoundsPositiveFractionsUpWithoutAnEarlyMinuteRollover() {
        val expiresAt = now + 60.seconds
        assertEquals(60L, adminRequestRemainingSeconds(expiresAt, now))
        assertEquals(60L, adminRequestRemainingSeconds(expiresAt, now + 1.nanoseconds))
        assertEquals(59L, adminRequestRemainingSeconds(expiresAt, now + 1.seconds))
        assertEquals(1L, adminRequestRemainingSeconds(expiresAt, expiresAt - 1.nanoseconds))
        assertEquals(0L, adminRequestRemainingSeconds(expiresAt, expiresAt))
        assertEquals(0L, adminRequestRemainingSeconds(expiresAt, expiresAt + 1.nanoseconds))
    }

    @Test
    fun countdownShowsMinutesAndSecondsAndAddsAnHourSegmentWhenNeeded() {
        assertEquals("0:00", adminRequestCountdown(0))
        assertEquals("0:05", adminRequestCountdown(5))
        assertEquals("0:59", adminRequestCountdown(59))
        assertEquals("1:00", adminRequestCountdown(60))
        assertEquals("2:08", adminRequestCountdown(128))
        assertEquals("59:59", adminRequestCountdown(3_599))
        assertEquals("1:00:00", adminRequestCountdown(3_600))
        assertEquals("1:02:08", adminRequestCountdown(3_728))
    }

    @Test
    fun requestAgeUsesCompletedMinutesAndClampsFutureTimestamps() {
        assertEquals(0L, adminRequestAgeMinutes(now + 3.minutes, now))
        assertEquals(0L, adminRequestAgeMinutes(now - 59.seconds, now))
        assertEquals(1L, adminRequestAgeMinutes(now - 1.minutes, now))
        assertEquals(2L, adminRequestAgeMinutes(now - 179.seconds, now))
    }
}
