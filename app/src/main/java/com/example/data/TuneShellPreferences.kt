package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.BrowserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.tuneShellDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "tuneshell_preferences",
)

class TuneShellPreferences(context: Context) {

    private val dataStore = context.applicationContext.tuneShellDataStore

    val settingsFlow: Flow<BrowserSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            BrowserSettings(
                adBlockEnabled = prefs[Keys.AD_BLOCK_ENABLED] ?: true,
                cosmeticFilterEnabled = prefs[Keys.COSMETIC_FILTER_ENABLED] ?: true,
                autoSkipAdsEnabled = prefs[Keys.AUTO_SKIP_ADS_ENABLED] ?: true,
                backgroundAudioEnabled = prefs[Keys.BACKGROUND_AUDIO_ENABLED] ?: true,
                autoPipOnExitEnabled = prefs[Keys.AUTO_PIP_ON_EXIT_ENABLED] ?: true,
                floatingPlayerMode = prefs[Keys.FLOATING_PLAYER_MODE] ?: true,
                desktopModeEnabled = prefs[Keys.DESKTOP_MODE_ENABLED] ?: false,
                keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: false,
                totalBlockedCount = prefs[Keys.TOTAL_BLOCKED_COUNT] ?: 0L,
                customRules = prefs[Keys.CUSTOM_RULES] ?: emptySet(),
            )
        }

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AD_BLOCK_ENABLED] = enabled }
    }

    suspend fun setCosmeticFilterEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.COSMETIC_FILTER_ENABLED] = enabled }
    }

    suspend fun setAutoSkipAdsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_SKIP_ADS_ENABLED] = enabled }
    }

    suspend fun setBackgroundAudioEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.BACKGROUND_AUDIO_ENABLED] = enabled }
    }

    suspend fun setAutoPipOnExitEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_PIP_ON_EXIT_ENABLED] = enabled }
    }

    suspend fun setFloatingPlayerMode(enabled: Boolean) {
        dataStore.edit { it[Keys.FLOATING_PLAYER_MODE] = enabled }
    }

    suspend fun setDesktopModeEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DESKTOP_MODE_ENABLED] = enabled }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun incrementTotalBlocked(delta: Long = 1L) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.TOTAL_BLOCKED_COUNT] ?: 0L
            prefs[Keys.TOTAL_BLOCKED_COUNT] = current + delta
        }
    }

    suspend fun resetTotalBlocked() {
        dataStore.edit { it[Keys.TOTAL_BLOCKED_COUNT] = 0L }
    }

    suspend fun addCustomRule(rule: String) {
        dataStore.edit { prefs ->
            val updated = (prefs[Keys.CUSTOM_RULES] ?: emptySet()).toMutableSet()
            updated.add(rule)
            prefs[Keys.CUSTOM_RULES] = updated
        }
    }

    suspend fun removeCustomRule(rule: String) {
        dataStore.edit { prefs ->
            val updated = (prefs[Keys.CUSTOM_RULES] ?: emptySet()).toMutableSet()
            updated.remove(rule)
            prefs[Keys.CUSTOM_RULES] = updated
        }
    }

    private object Keys {
        val AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
        val COSMETIC_FILTER_ENABLED = booleanPreferencesKey("cosmetic_filter_enabled")
        val AUTO_SKIP_ADS_ENABLED = booleanPreferencesKey("auto_skip_ads_enabled")
        val BACKGROUND_AUDIO_ENABLED = booleanPreferencesKey("background_audio_enabled")
        val AUTO_PIP_ON_EXIT_ENABLED = booleanPreferencesKey("auto_pip_on_exit_enabled")
        val FLOATING_PLAYER_MODE = booleanPreferencesKey("floating_player_mode")
        val DESKTOP_MODE_ENABLED = booleanPreferencesKey("desktop_mode_enabled")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val TOTAL_BLOCKED_COUNT = longPreferencesKey("total_blocked_count")
        val CUSTOM_RULES = stringSetPreferencesKey("custom_rules")
    }
}
