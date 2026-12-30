package com.meemo.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.meemo.app.ai.AiConfig
import com.meemo.app.ai.AiMode
import com.meemo.app.ai.AiProviderPreset
import com.meemo.app.core.CloudTtsConfig
import com.meemo.app.core.CloudTtsProvider
import com.meemo.app.core.VoiceMood
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.meemoDataStore: DataStore<Preferences> by preferencesDataStore(name = "meemo_settings")

data class PersistedSettings(
    val preferredName: String = "",
    val hasCompletedOnboarding: Boolean = false,
    val isReducedMotion: Boolean = false,
    val isMuted: Boolean = false,
    val ttsVoiceName: String = "",
    val ttsRate: Float = VoiceMood.SOFT_WARM.rate,
    val ttsPitch: Float = VoiceMood.SOFT_WARM.pitch,
    val voiceMood: VoiceMood = VoiceMood.SOFT_WARM,
    val cloudTtsConfig: CloudTtsConfig = CloudTtsConfig(),
    val continuousListening: Boolean = true,
    val muteMicBeep: Boolean = true,
    val setupWizardDone: Boolean = false,
    val ollamaPromptDismissed: Boolean = false,
    val allowOfflineFallbackOn429: Boolean = true,
    val aiConfig: AiConfig = AiConfig()
)

/**
 * Local-only settings repository backed by Jetpack DataStore + Android Keystore AES-256-GCM.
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
        val VOICE_MOOD = stringPreferencesKey("voice_mood")
        val CLOUD_TTS_PROVIDER = stringPreferencesKey("cloud_tts_provider")
        val CLOUD_TTS_BASE_URL = stringPreferencesKey("cloud_tts_base_url")
        val CLOUD_TTS_MODEL = stringPreferencesKey("cloud_tts_model")
        val CLOUD_TTS_VOICE_ID = stringPreferencesKey("cloud_tts_voice_id")
        val CLOUD_TTS_API_KEY_ENC = stringPreferencesKey("cloud_tts_api_key_enc")
        val USER_SELECTED_TTS_MANUALLY = booleanPreferencesKey("user_selected_tts_manually")
        val CONTINUOUS_LISTENING = booleanPreferencesKey("continuous_listening")
        val MUTE_MIC_BEEP = booleanPreferencesKey("mute_mic_beep")
        val SETUP_WIZARD_DONE = booleanPreferencesKey("setup_wizard_done")
        val OLLAMA_PROMPT_DISMISSED = booleanPreferencesKey("ollama_prompt_dismissed")
        val ALLOW_OFFLINE_FALLBACK_429 = booleanPreferencesKey("allow_offline_fallback_429")
        val AI_MODE = stringPreferencesKey("ai_mode")
        val AI_PRESET = stringPreferencesKey("ai_preset")
        val AI_BASE_URL = stringPreferencesKey("ai_base_url")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val AI_API_KEY_ENC = stringPreferencesKey("ai_api_key_enc")
    }

    val settingsFlow: Flow<PersistedSettings> = context.meemoDataStore.data.map { prefs ->
        val mode = prefs[Keys.AI_MODE]?.let { raw ->
            AiMode.entries.firstOrNull { it.name == raw }
        } ?: AiMode.HYBRID
        val preset = prefs[Keys.AI_PRESET]?.let { raw ->
            AiProviderPreset.entries.firstOrNull { it.name == raw }
        } ?: AiProviderPreset.GEMINI
        val baseUrl = prefs[Keys.AI_BASE_URL] ?: preset.defaultBaseUrl
        val rawModel = prefs[Keys.AI_MODEL] ?: preset.defaultModel
        // Auto-upgrade legacy gemini-2.0-flash configs to active gemini-2.5-flash
        val model = if (preset == AiProviderPreset.GEMINI && rawModel == "gemini-2.0-flash") {
            "gemini-2.5-flash"
        } else rawModel
        val encKey = prefs[Keys.AI_API_KEY_ENC].orEmpty()
        val apiKey = if (encKey.isNotEmpty()) SecureKeyStore.decrypt(encKey) else ""

        val mood = prefs[Keys.VOICE_MOOD]?.let { raw ->
            VoiceMood.entries.firstOrNull { it.name == raw }
        } ?: VoiceMood.SOFT_WARM

        val manuallySelectedTts = prefs[Keys.USER_SELECTED_TTS_MANUALLY] ?: false
        val rawTtsProvider = prefs[Keys.CLOUD_TTS_PROVIDER]?.let { raw ->
            CloudTtsProvider.entries.firstOrNull { it.name == raw }
        }
        // Per user preference: Leda (Gemini human female voice) stays PRIMARY until user explicitly picks another voice!
        val ttsProvider = if (!manuallySelectedTts || rawTtsProvider == null) {
            CloudTtsProvider.GEMINI_TTS
        } else {
            rawTtsProvider
        }
        val ttsBase = prefs[Keys.CLOUD_TTS_BASE_URL] ?: CloudTtsProvider.GEMINI_TTS.defaultBaseUrl
        val rawTtsModel = prefs[Keys.CLOUD_TTS_MODEL] ?: CloudTtsProvider.GEMINI_TTS.defaultModel
        // Auto-migrate stale legacy TTS model IDs to active Gemini TTS preview model
        val ttsModel = if (ttsProvider == CloudTtsProvider.GEMINI_TTS &&
            (rawTtsModel.isBlank() || rawTtsModel == "gemini-2.5-flash-tts")
        ) {
            CloudTtsProvider.GEMINI_TTS.defaultModel
        } else {
            rawTtsModel
        }
        val ttsVoiceId = if (!manuallySelectedTts) {
            "Leda"
        } else {
            prefs[Keys.CLOUD_TTS_VOICE_ID]?.ifBlank { "Leda" } ?: "Leda"
        }
        val encTtsKey = prefs[Keys.CLOUD_TTS_API_KEY_ENC].orEmpty()
        val storedTtsKey = if (encTtsKey.isNotEmpty()) SecureKeyStore.decrypt(encTtsKey) else ""
        // Auto-reuse saved Gemini AI Brain key for Leda voice so user never has to paste it twice!
        val effectiveTtsKey = if (storedTtsKey.isNotBlank()) {
            storedTtsKey
        } else if (ttsProvider == CloudTtsProvider.GEMINI_TTS && preset == AiProviderPreset.GEMINI) {
            apiKey
        } else {
            ""
        }

        PersistedSettings(
            preferredName = prefs[Keys.PREFERRED_NAME].orEmpty(),
            hasCompletedOnboarding = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            isReducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            isMuted = prefs[Keys.MUTED] ?: false,
            ttsVoiceName = prefs[Keys.TTS_VOICE_NAME].orEmpty(),
            ttsRate = (prefs[Keys.TTS_RATE] ?: mood.rate).coerceIn(0.7f, 1.45f),
            ttsPitch = (prefs[Keys.TTS_PITCH] ?: mood.pitch).coerceIn(0.75f, 1.45f),
            voiceMood = mood,
            cloudTtsConfig = CloudTtsConfig(
                provider = ttsProvider,
                baseUrl = ttsBase,
                model = ttsModel,
                voiceId = ttsVoiceId,
                apiKey = effectiveTtsKey
            ),
            continuousListening = prefs[Keys.CONTINUOUS_LISTENING] ?: true,
            muteMicBeep = prefs[Keys.MUTE_MIC_BEEP] ?: true,
            setupWizardDone = prefs[Keys.SETUP_WIZARD_DONE] ?: false,
            ollamaPromptDismissed = prefs[Keys.OLLAMA_PROMPT_DISMISSED] ?: false,
            allowOfflineFallbackOn429 = prefs[Keys.ALLOW_OFFLINE_FALLBACK_429] ?: true,
            aiConfig = AiConfig(
                mode = mode,
                preset = preset,
                baseUrl = baseUrl,
                model = model,
                apiKey = apiKey
            )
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
        context.meemoDataStore.edit { prefs -> prefs[Keys.REDUCED_MOTION] = enabled }
    }

    suspend fun setMuted(muted: Boolean) {
        context.meemoDataStore.edit { prefs -> prefs[Keys.MUTED] = muted }
    }

    suspend fun setTtsVoice(voiceName: String) {
        context.meemoDataStore.edit { prefs -> prefs[Keys.TTS_VOICE_NAME] = voiceName }
    }

    suspend fun setTtsRate(rate: Float) {
        context.meemoDataStore.edit { prefs -> prefs[Keys.TTS_RATE] = rate.coerceIn(0.7f, 1.45f) }
    }

    suspend fun setTtsPitch(pitch: Float) {
        context.meemoDataStore.edit { prefs -> prefs[Keys.TTS_PITCH] = pitch.coerceIn(0.75f, 1.45f) }
    }

    suspend fun setVoiceMood(mood: VoiceMood) {
        context.meemoDataStore.edit { prefs ->
            prefs[Keys.VOICE_MOOD] = mood.name
            prefs[Keys.TTS_RATE] = mood.rate
            prefs[Keys.TTS_PITCH] = mood.pitch
        }
    }

    suspend fun saveCloudTtsConfig(config: CloudTtsConfig) {
        val cleanKey = SecureKeyStore.sanitizeApiKey(config.apiKey)
        val enc = if (cleanKey.isNotEmpty()) SecureKeyStore.encrypt(cleanKey) else ""
        context.meemoDataStore.edit { prefs ->
            prefs[Keys.USER_SELECTED_TTS_MANUALLY] = true
            prefs[Keys.CLOUD_TTS_PROVIDER] = config.provider.name
            prefs[Keys.CLOUD_TTS_BASE_URL] = config.baseUrl.trim()
            prefs[Keys.CLOUD_TTS_MODEL] = config.model.trim()
            prefs[Keys.CLOUD_TTS_VOICE_ID] = config.voiceId.trim()
            if (cleanKey.isNotEmpty() && enc.isNotEmpty()) {
                prefs[Keys.CLOUD_TTS_API_KEY_ENC] = enc
            } else if (cleanKey.isEmpty()) {
                prefs.remove(Keys.CLOUD_TTS_API_KEY_ENC)
            }
        }
    }

    suspend fun clearCloudTtsKey() {
        context.meemoDataStore.edit { prefs -> prefs.remove(Keys.CLOUD_TTS_API_KEY_ENC) }
    }

    suspend fun setContinuousListening(enabled: Boolean) {
        context.meemoDataStore.edit { prefs -> prefs[Keys.CONTINUOUS_LISTENING] = enabled }
    }

    suspend fun setMuteMicBeep(enabled: Boolean) {
        context.meemoDataStore.edit { prefs -> prefs[Keys.MUTE_MIC_BEEP] = enabled }
    }

    suspend fun setSetupWizardDone(done: Boolean) {
        context.meemoDataStore.edit { prefs -> prefs[Keys.SETUP_WIZARD_DONE] = done }
    }

    suspend fun setOllamaPromptDismissed(dismissed: Boolean) {
        context.meemoDataStore.edit { prefs -> prefs[Keys.OLLAMA_PROMPT_DISMISSED] = dismissed }
    }

    suspend fun setAllowOfflineFallbackOn429(enabled: Boolean) {
        context.meemoDataStore.edit { prefs -> prefs[Keys.ALLOW_OFFLINE_FALLBACK_429] = enabled }
    }

    suspend fun saveAiConfig(config: AiConfig) {
        val cleanKey = SecureKeyStore.sanitizeApiKey(config.apiKey)
        val encrypted = if (cleanKey.isNotEmpty()) SecureKeyStore.encrypt(cleanKey) else ""
        context.meemoDataStore.edit { prefs ->
            prefs[Keys.AI_MODE] = config.mode.name
            prefs[Keys.AI_PRESET] = config.preset.name
            prefs[Keys.AI_BASE_URL] = config.baseUrl.trim()
            prefs[Keys.AI_MODEL] = config.model.trim()
            if (cleanKey.isNotEmpty() && encrypted.isNotEmpty()) {
                prefs[Keys.AI_API_KEY_ENC] = encrypted
            } else if (cleanKey.isEmpty()) {
                prefs.remove(Keys.AI_API_KEY_ENC)
            }
        }
    }

    suspend fun clearAiApiKey() {
        context.meemoDataStore.edit { prefs -> prefs.remove(Keys.AI_API_KEY_ENC) }
    }
}
