package com.musevault.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.museVaultDataStore by preferencesDataStore(name = "musevault_prefs")

class ThemePrefs(private val context: Context) {

    private val keyIsDark = booleanPreferencesKey("is_dark_theme")

    val isDarkTheme: Flow<Boolean> = context.museVaultDataStore.data.map { prefs ->
        prefs[keyIsDark] ?: false // Default to Light Mode on fresh install (UX-1.3-1)
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        context.museVaultDataStore.edit { prefs ->
            prefs[keyIsDark] = isDark
        }
    }
}
