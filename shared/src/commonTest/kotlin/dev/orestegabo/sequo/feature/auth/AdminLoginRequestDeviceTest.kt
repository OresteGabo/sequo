package dev.orestegabo.sequo.feature.auth

import kotlin.test.Test
import kotlin.test.assertEquals

class AdminLoginRequestDeviceTest {
    @Test
    fun showsBrowserAndDeviceInsteadOfGeneratedTechnicalLabels() {
        assertEquals(
            AdminLoginDeviceDetails("Safari", "Mac"),
            adminLoginDeviceDetails(
                "Admin web on MacIntel",
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 Version/26.1 Safari/605.1.15",
            ),
        )
        assertEquals(
            AdminLoginDeviceDetails(null, "Windows"),
            adminLoginDeviceDetails("Admin web on Win32", null),
        )
    }

    @Test
    fun recognisesSpecificBrowsersBeforeTheirCompatibilityMarkers() {
        listOf("Edg/120" to "Edge", "OPR/99" to "Opera", "SamsungBrowser/27" to "Samsung Internet").forEach { (marker, browser) ->
            assertEquals(
                AdminLoginDeviceDetails(browser, "Windows"),
                adminLoginDeviceDetails(
                    "Admin web on Win32",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/120 Mobile Safari/537.36 $marker",
                ),
            )
        }
    }

    @Test
    fun usesMobileHintsWhenThePlatformIsGeneric() {
        assertEquals(
            AdminLoginDeviceDetails("Chrome", "Android"),
            adminLoginDeviceDetails("Admin web on Linux armv8l", "Mozilla/5.0 (Linux; Android 15) Chrome/133 Mobile Safari/537.36"),
        )
        assertEquals(
            AdminLoginDeviceDetails("Safari", "iPad"),
            adminLoginDeviceDetails("Admin web on iPad", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) Version/18.0 Safari/605.1.15"),
        )
    }

    @Test
    fun keepsUsefulLegacyAndCustomLabels() {
        assertEquals(AdminLoginDeviceDetails("Firefox", "Mac"), adminLoginDeviceDetails("Firefox on macOS", null))
        assertEquals(AdminLoginDeviceDetails("Chrome", "MacBook Pro"), adminLoginDeviceDetails("Chrome on MacBook Pro", null))
        assertEquals(AdminLoginDeviceDetails("Firefox", null), adminLoginDeviceDetails("Firefox", "Firefox/134"))
        assertEquals(
            AdminLoginDeviceDetails("Chrome", "Équipe d’astreinte"),
            adminLoginDeviceDetails("Équipe\u202E   d’astreinte", "Chrome/134 Safari/537.36"),
        )
    }

    @Test
    fun suppressesUnknownGeneratedLabelsAndRawTechnicalMetadata() {
        assertEquals(AdminLoginDeviceDetails(null, null), adminLoginDeviceDetails("Admin web on X86_UNKNOWN_2", "UnknownAgent/4.0"))
        assertEquals(AdminLoginDeviceDetails(null, null), adminLoginDeviceDetails("Mozilla/5.0 (unrecognised platform)", null))
        assertEquals(AdminLoginDeviceDetails(null, null), adminLoginDeviceDetails(null, null))
    }
}
