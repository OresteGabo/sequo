package dev.orestegabo.sequo.feature.auth

internal data class AdminLoginDeviceDetails(val browser: String?, val device: String?)

private const val AdminWebDevicePrefix = "Admin web on "
private val BrowserNames = listOf("Samsung Internet", "Firefox", "Chrome", "Safari", "Edge", "Opera")
private val UnnamedDevices = setOf("admin web", "admin web on", "browser", "computer", "unknown", "unknown device")
private val ProductVersion = Regex("""^[a-z][a-z0-9._-]*/[0-9]""", RegexOption.IGNORE_CASE)
private val RepeatedWhitespace = Regex("""\s+""")

/** Present the request's client-provided hints without showing the raw user agent or generated platform label. */
internal fun adminLoginDeviceDetails(deviceLabel: String?, browserInfo: String?): AdminLoginDeviceDetails {
    val label = deviceLabel?.take(255)?.trim().orEmpty()
    val userAgent = browserInfo?.take(255)?.lowercase().orEmpty()
    val generated = label.startsWith(AdminWebDevicePrefix, ignoreCase = true)
    val legacyBrowser = BrowserNames.firstOrNull {
        label.equals(it, ignoreCase = true) || label.startsWith("$it on ", ignoreCase = true)
    }
    val rawDevice = when {
        generated -> label.drop(AdminWebDevicePrefix.length)
        legacyBrowser != null -> label.drop(legacyBrowser.length + " on ".length)
        else -> label
    }

    val platform = knownPlatform(rawDevice)
    val userAgentDevice = knownUserAgentDevice(userAgent)
    // Current browser platforms can be generic Linux on Android or Macintosh in iPad desktop mode.
    val device = if (generated) {
        if (platform in setOf("iPad", "iPhone", "iPod")) platform else userAgentDevice ?: platform
    } else {
        platform ?: safeCustomDevice(rawDevice) ?: userAgentDevice
    }

    val browser = knownBrowser(userAgent) ?: legacyBrowser
    return AdminLoginDeviceDetails(browser, device?.takeUnless { it.equals(browser, ignoreCase = true) })
}

private fun knownBrowser(agent: String): String? = when {
    "edg/" in agent || "edga/" in agent || "edgios/" in agent || "edge/" in agent -> "Edge"
    "opr/" in agent || "opera/" in agent -> "Opera"
    "firefox/" in agent || "fxios/" in agent -> "Firefox"
    "samsungbrowser/" in agent -> "Samsung Internet"
    "chrome/" in agent || "crios/" in agent -> "Chrome"
    "safari/" in agent -> "Safari"
    else -> BrowserNames.firstOrNull { it.equals(agent.trim(), ignoreCase = true) }
}

private fun knownPlatform(label: String): String? {
    val platform = label.trim().lowercase()
    return when {
        platform in setOf("mac", "macintel", "macppc", "mac68k", "macintosh", "macos", "mac os x") -> "Mac"
        platform in setOf("win32", "win64", "win16", "windows") -> "Windows"
        platform == "iphone" -> "iPhone"
        platform == "ipad" -> "iPad"
        platform == "ipod" -> "iPod"
        platform == "android" -> "Android"
        platform in setOf("cros", "chromeos", "chrome os") -> "ChromeOS"
        platform == "linux" || platform.startsWith("linux ") -> "Linux"
        else -> null
    }
}

private fun knownUserAgentDevice(agent: String): String? = when {
    "windows phone" in agent -> "Windows Phone"
    "android" in agent -> "Android"
    "ipad" in agent -> "iPad"
    "ipod" in agent -> "iPod"
    "iphone" in agent -> "iPhone"
    "cros " in agent -> "ChromeOS"
    "windows nt" in agent -> "Windows"
    "macintosh" in agent || "mac os x" in agent -> "Mac"
    "linux" in agent -> "Linux"
    else -> null
}

private fun safeCustomDevice(label: String): String? {
    val trimmed = label.trim()
    if (trimmed.lowercase() in UnnamedDevices || ProductVersion.containsMatchIn(trimmed)) return null
    return trimmed
        .mapNotNull { char ->
            when {
                char.isWhitespace() -> ' '
                char.isLetterOrDigit() || char in "-_().'’" -> char
                else -> null
            }
        }
        .joinToString("")
        .replace(RepeatedWhitespace, " ")
        .take(72)
        .trim()
        .takeIf { it.any(Char::isLetter) }
}
