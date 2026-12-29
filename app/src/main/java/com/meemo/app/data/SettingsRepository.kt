package com.meemo.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.meemoDataStore: DataStore<Preferences> by preferencesDataStore(name = "meemo_settings")

data class PersistedSettings(
    val preferredName: String = "",
    val hasCompletedOnboarding: Boolean = false,
    val isReducedMotion: Boolean = false,
    val isMuted: Boolean = false
)

/**
 * Local-only settings repository backed by Jetpack DataStore.
 * Stores user-approved preferences with no cloud upload.
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val PREFERRED_NAME = stringPreferencesKey("preferred_name")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val MUTED = booleanPreferencesKey("muted")
    }

    val settingsFlow: Flow<PersistedSettings> = context.meemoDataStore.data.map { prefs ->
        PersistedSettings(
            preferredName = prefs[Keys.PREFERRED_NAME].orEmpty(),
            hasCompletedOnboarding = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            isReducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            isMuted = prefs[Keys.MUTED] ?: false
        )
    }

    suspend fun savePreferredName(name: String) {
        val sanitized = name.trim()
        context.meemoDataStore.edit { prefs ->
            prefs[Keys.PREFERRED_NAME] = sanitized
            prefs[Keys.ONBOARDING_COMPLETED] = sanitized.isNotEmpty()
        }
    }

    suspend fun clearPreferredName() {
        context.meemoDataStore.edit { prefs ->
            prefs.remove(Keys.PREFERRED_NAME)
            prefs[Keys.ONBOARDING_COMPLETED] = false
        }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.meemoDataStore.edit { prefs ->
            prefs[Keys.REDUCED_MOTION] = enabled
        }
    }

    suspend fun setMuted(muted: Boolean) {
        context.meemoDataStore.edit { prefs ->
            prefs[Keys.MUTED] = muted
        }
    }
}
