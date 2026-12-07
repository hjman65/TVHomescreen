package com.tvhomescreen.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "launcher")
private val SETTINGS_KEY = stringPreferencesKey("settings_json")

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    coerceInputValues = true
    explicitNulls = false
}

/** A brand-new install: nothing saved yet, so the first-launch setup runs. */
private val Fresh = LauncherSettings(setupDone = false)

/** Persists all launcher settings as a single JSON document. */
class SettingsStore(private val context: Context, scope: CoroutineScope) {

    val settings: StateFlow<LauncherSettings?> = context.dataStore.data
        .map { prefs ->
            prefs[SETTINGS_KEY]?.let { raw ->
                runCatching { AppJson.decodeFromString<LauncherSettings>(raw) }.getOrNull()
            } ?: Fresh
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun update(transform: (LauncherSettings) -> LauncherSettings) {
        context.dataStore.edit { prefs ->
            val current = prefs[SETTINGS_KEY]?.let {
                runCatching { AppJson.decodeFromString<LauncherSettings>(it) }.getOrNull()
            } ?: Fresh
            prefs[SETTINGS_KEY] = AppJson.encodeToString(LauncherSettings.serializer(), transform(current))
        }
    }
}
