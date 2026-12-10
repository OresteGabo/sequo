package dev.orestegabo.sequo.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSUserDefaults

@Composable
actual fun rememberAppPreferencesStore(): AppPreferencesStore =
    remember { IosAppPreferencesStore() }

private class IosAppPreferencesStore(
    private val userDefaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : AppPreferencesStore {
    override suspend fun getShoppingPreferences() = ShoppingPreferences(
        largerText = userDefaults.boolForKey("larger_text"),
        tapFeedback = if (userDefaults.objectForKey("tap_feedback") == null) true else userDefaults.boolForKey("tap_feedback"),
    )

    override suspend fun saveShoppingPreferences(preferences: ShoppingPreferences) {
        userDefaults.setBool(preferences.largerText, forKey = "larger_text")
        userDefaults.setBool(preferences.tapFeedback, forKey = "tap_feedback")
    }

    override suspend fun getFavoriteOfferIds(): Set<String> =
        userDefaults.stringArrayForKey(FavoriteOfferIdsKey).orEmpty().filterIsInstance<String>().toSet()

    override suspend fun saveFavoriteOfferIds(offerIds: Set<String>) {
        userDefaults.setObject(offerIds.toList(), forKey = FavoriteOfferIdsKey)
    }

    override suspend fun getLanguage(): AppLanguage? =
        userDefaults.stringForKey(LanguageKey)?.let { value ->
            runCatching { AppLanguage.valueOf(value) }.getOrNull()
        }

    override suspend fun saveLanguage(language: AppLanguage) {
        userDefaults.setObject(language.name, forKey = LanguageKey)
    }

    override suspend fun getThemePreference(): AppThemePreference? =
        userDefaults.stringForKey(ThemeKey)?.let { value ->
            runCatching { AppThemePreference.valueOf(value) }.getOrNull()
        }

    override suspend fun saveThemePreference(themePreference: AppThemePreference) {
        userDefaults.setObject(themePreference.name, forKey = ThemeKey)
    }

    private companion object {
        const val FavoriteOfferIdsKey = "favorite_offer_ids"
        const val LanguageKey = "language"
        const val ThemeKey = "theme"
    }
}
