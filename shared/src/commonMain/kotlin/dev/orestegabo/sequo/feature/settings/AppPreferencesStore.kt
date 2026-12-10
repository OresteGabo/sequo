package dev.orestegabo.sequo.feature.settings

import androidx.compose.runtime.Composable

interface AppPreferencesStore {
    suspend fun getShoppingPreferences(): ShoppingPreferences
    suspend fun saveShoppingPreferences(preferences: ShoppingPreferences)
    suspend fun getFavoriteOfferIds(): Set<String>
    suspend fun saveFavoriteOfferIds(offerIds: Set<String>)
    suspend fun getLanguage(): AppLanguage?
    suspend fun saveLanguage(language: AppLanguage)
    suspend fun getThemePreference(): AppThemePreference?
    suspend fun saveThemePreference(themePreference: AppThemePreference)
}

@Composable
expect fun rememberAppPreferencesStore(): AppPreferencesStore
