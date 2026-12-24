package com.ni6hant.storage_analyzer.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ni6hant.storage_analyzer.core.model.SortMode
import com.ni6hant.storage_analyzer.core.model.ThemeMode
import com.ni6hant.storage_analyzer.core.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "storage_analyzer_settings")

data class UserPrefs(
    val viewMode: ViewMode = ViewMode.LIST,
    val sortMode: SortMode = SortMode.SIZE_DESC,
    val allFilesDeclined: Boolean = false,
    val onboardingVersion: Int = 0,
    val themeMode: ThemeMode = ThemeMode.AUTO
)

/** Small preferences only (ARCHITECTURE.md section 10). No paths or file names are stored here. */
class UserPreferences(context: Context) {
    private val store = context.applicationContext.dataStore

    val preferences: Flow<UserPrefs> = store.data.map { prefs ->
        UserPrefs(
            viewMode = prefs[VIEW_MODE]?.let { runCatching { ViewMode.valueOf(it) }.getOrNull() } ?: ViewMode.LIST,
            sortMode = prefs[SORT_MODE]?.let { runCatching { SortMode.valueOf(it) }.getOrNull() } ?: SortMode.SIZE_DESC,
            allFilesDeclined = prefs[ALL_FILES_DECLINED] ?: false,
            onboardingVersion = prefs[ONBOARDING_VERSION] ?: 0,
            themeMode = prefs[THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.AUTO
        )
    }

    suspend fun setViewMode(mode: ViewMode) {
        store.edit { it[VIEW_MODE] = mode.name }
    }

    suspend fun setSortMode(mode: SortMode) {
        store.edit { it[SORT_MODE] = mode.name }
    }

    suspend fun setAllFilesDeclined(declined: Boolean) {
        store.edit { it[ALL_FILES_DECLINED] = declined }
    }

    /**
     * Returns true only on the first call for this install, then records that the
     * first-launch All files access request was already shown.
     */
    suspend fun consumeFirstLaunchAccessPrompt(): Boolean {
        var first = false
        store.edit { prefs ->
            if (prefs[FIRST_LAUNCH_ACCESS_PROMPTED] != true) {
                prefs[FIRST_LAUNCH_ACCESS_PROMPTED] = true
                first = true
            }
        }
        return first
    }

    suspend fun setOnboardingVersion(version: Int) {
        store.edit { it[ONBOARDING_VERSION] = version }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[THEME_MODE] = mode.name }
    }

    private companion object {
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val SORT_MODE = stringPreferencesKey("sort_mode")
        val ALL_FILES_DECLINED = booleanPreferencesKey("all_files_declined")
        val FIRST_LAUNCH_ACCESS_PROMPTED = booleanPreferencesKey("first_launch_access_prompted")
        val ONBOARDING_VERSION = intPreferencesKey("onboarding_version")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }
}
