package com.smarttoolspro.app.core.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "smart_tools_settings")

enum class AppThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val defaultImageQuality: Int = 85,
    val autoSaveNotes: Boolean = true,
    val defaultOutputTreeUri: String? = null
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val IMAGE_QUALITY = intPreferencesKey("image_quality")
        val AUTO_SAVE_NOTES = booleanPreferencesKey("auto_save_notes")
        val OUTPUT_TREE_URI = stringPreferencesKey("output_tree_uri")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.SYSTEM,
            defaultImageQuality = prefs[Keys.IMAGE_QUALITY] ?: 85,
            autoSaveNotes = prefs[Keys.AUTO_SAVE_NOTES] ?: true,
            defaultOutputTreeUri = prefs[Keys.OUTPUT_TREE_URI]
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setImageQuality(quality: Int) {
        context.dataStore.edit { it[Keys.IMAGE_QUALITY] = quality.coerceIn(10, 100) }
    }

    suspend fun setAutoSaveNotes(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SAVE_NOTES] = enabled }
    }

    suspend fun setDefaultOutputTreeUri(uri: String?) {
        context.dataStore.edit {
            if (uri == null) it.remove(Keys.OUTPUT_TREE_URI) else it[Keys.OUTPUT_TREE_URI] = uri
        }
    }
}