package com.meemo.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.meemoDataStore: DataStore<Preferences> by preferencesDataStore(name = "meemo_settings")

data class PersistedSettings(
    val preferredName: String = "",
    val hasCompletedOnboarding: Boolean = false,
    val isReducedMotion: Boolean = false,
    val isMuted: Boolean = false,
    val ttsVoiceName: String = "",
    val ttsRate: Float = 0.98f,
    val ttsPitch: Float = 1.10f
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
        val TTS_VOICE_NAME = stringPreferencesKey("tts_voice_name")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
    }

    val settingsFlow: Flow<PersistedSettings> = context.meemoDataStore.data.map { prefs ->
        PersistedSettings(
            preferredName = prefs[Keys.PREFERRED_NAME].orEmpty(),
            hasCompletedOnboarding = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            isReducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            isMuted = prefs[Keys.MUTED] ?: false,
            ttsVoiceName = prefs[Keys.TTS_VOICE_NAME].orEmpty(),
            ttsRate = (prefs[Keys.TTS_RATE] ?: 0.98f).coerceIn(0.6f, 1.6f),
            ttsPitch = (prefs[Keys.TTS_PITCH] ?: 1.10f).coerceIn(0.6f, 1.6f)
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

    suspend fun setTtsVoice(voiceName: String) {
        context.meemoDataStore.edit { prefs ->
            prefs[Keys.TTS_VOICE_NAME] = voiceName
        }
    }

    suspend fun setTtsRate(rate: Float) {
        context.meemoDataStore.edit { prefs ->
            prefs[Keys.TTS_RATE] = rate.coerceIn(0.6f, 1.6f)
        }
    }

    suspend fun setTtsPitch(pitch: Float) {
        context.meemoDataStore.edit { prefs ->
            prefs[Keys.TTS_PITCH] = pitch.coerceIn(0.6f, 1.6f)
        }
    }
}
