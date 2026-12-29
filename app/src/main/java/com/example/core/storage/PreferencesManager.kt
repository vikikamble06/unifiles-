package com.example.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.common.SortDirection
import com.example.core.common.SortField
import com.example.core.common.ViewMode
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.uniFilesDataStore: DataStore<Preferences> by preferencesDataStore(name = "unifiles_prefs")

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val defaultViewMode: ViewMode = ViewMode.LIST,
    val defaultSortField: SortField = SortField.MODIFIED,
    val defaultSortDirection: SortDirection = SortDirection.DESC,
    val defaultSaveFolder: String = "Documents",
    val aiConsentGrantedOnce: Boolean = false,
    val askAiConsentEveryTime: Boolean = true,
    val vaultAutoLockSeconds: Int = 120,
    val biometricEnabled: Boolean = false,
    val darkPdfReadingMode: Boolean = false
)

class PreferencesManager(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_DIRECTION = stringPreferencesKey("sort_direction")
        val DEFAULT_SAVE_FOLDER = stringPreferencesKey("default_save_folder")
        val AI_CONSENT_ONCE = booleanPreferencesKey("ai_consent_once")
        val ASK_AI_CONSENT_EVERY_TIME = booleanPreferencesKey("ask_ai_consent_every_time")
        val VAULT_AUTO_LOCK_SECONDS = intPreferencesKey("vault_auto_lock_seconds")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val DARK_PDF_READING = booleanPreferencesKey("dark_pdf_reading")
    }

    val preferencesFlow: Flow<UserPreferences> = context.uniFilesDataStore.data.map { prefs ->
        UserPreferences(
            themeMode = runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM),
            defaultViewMode = runCatching { ViewMode.valueOf(prefs[Keys.VIEW_MODE] ?: "LIST") }.getOrDefault(ViewMode.LIST),
            defaultSortField = runCatching { SortField.valueOf(prefs[Keys.SORT_FIELD] ?: "MODIFIED") }.getOrDefault(SortField.MODIFIED),
            defaultSortDirection = runCatching { SortDirection.valueOf(prefs[Keys.SORT_DIRECTION] ?: "DESC") }.getOrDefault(SortDirection.DESC),
            defaultSaveFolder = prefs[Keys.DEFAULT_SAVE_FOLDER] ?: "Documents",
            aiConsentGrantedOnce = prefs[Keys.AI_CONSENT_ONCE] ?: false,
            askAiConsentEveryTime = prefs[Keys.ASK_AI_CONSENT_EVERY_TIME] ?: true,
            vaultAutoLockSeconds = prefs[Keys.VAULT_AUTO_LOCK_SECONDS] ?: 120,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            darkPdfReadingMode = prefs[Keys.DARK_PDF_READING] ?: false
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.uniFilesDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setViewMode(mode: ViewMode) {
        context.uniFilesDataStore.edit { it[Keys.VIEW_MODE] = mode.name }
    }

    suspend fun setSort(field: SortField, direction: SortDirection) {
        context.uniFilesDataStore.edit {
            it[Keys.SORT_FIELD] = field.name
            it[Keys.SORT_DIRECTION] = direction.name
        }
    }

    suspend fun setDefaultSaveFolder(folder: String) {
        context.uniFilesDataStore.edit { it[Keys.DEFAULT_SAVE_FOLDER] = folder }
    }

    suspend fun setAiConsentPolicy(askEveryTime: Boolean, grantedOnce: Boolean) {
        context.uniFilesDataStore.edit {
            it[Keys.ASK_AI_CONSENT_EVERY_TIME] = askEveryTime
            it[Keys.AI_CONSENT_ONCE] = grantedOnce
        }
    }

    suspend fun setVaultAutoLockSeconds(seconds: Int) {
        context.uniFilesDataStore.edit { it[Keys.VAULT_AUTO_LOCK_SECONDS] = seconds }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.uniFilesDataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setDarkPdfReading(enabled: Boolean) {
        context.uniFilesDataStore.edit { it[Keys.DARK_PDF_READING] = enabled }
    }
}
