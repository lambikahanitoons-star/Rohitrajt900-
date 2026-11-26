package com.example.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ExportFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "web2apk_settings")

data class AppSettings(
    val darkMode: Boolean = false,
    val defaultExportFormat: ExportFormat = ExportFormat.APK_AND_AAB
)

class SettingsPreferences(private val context: Context) {
    private object Keys {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val EXPORT_FORMAT = stringPreferencesKey("default_export_format")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val dark = prefs[Keys.DARK_MODE] ?: false
        val fmtName = prefs[Keys.EXPORT_FORMAT] ?: ExportFormat.APK_AND_AAB.name
        val format = runCatching { ExportFormat.valueOf(fmtName) }.getOrDefault(ExportFormat.APK_AND_AAB)
        AppSettings(darkMode = dark, defaultExportFormat = format)
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setDefaultExportFormat(format: ExportFormat) {
        context.dataStore.edit { it[Keys.EXPORT_FORMAT] = format.name }
    }
}
