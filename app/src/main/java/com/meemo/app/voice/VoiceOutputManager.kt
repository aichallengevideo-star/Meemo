package com.meemo.app.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.meemo.app.core.CloudTtsConfig
import com.meemo.app.core.VoiceMood
import com.meemo.app.core.VoiceOption
import com.meemo.app.core.VoiceProsody
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.sin

/**
 * Upgraded MEEMO Voice Engine:
 * 1. Prioritizes high-quality HD neural Android voices (en-IN / hi-IN / en-US soft female hints)
 *    instead of forcing flat legacy offline voices!
 * 2. Inserts subtle natural prosody pauses between sentences/clauses so speech feels warm & alive.
 * 3. Supports optional ultra-natural Cloud Neural TTS (ElevenLabs / OpenAI-compat / Kokoro)
 *    with seamless automatic fallback to Phone HD TTS.
 * 4. Emits smooth speaking pulse levels so MEEMO's glowing orb dances while she talks.
 */
class VoiceOutputManager(
    private val context: Context,
    private val onReadyChanged: (Boolean, List<VoiceOption>) -> Unit,
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onSpeakingPulse: (Float) -> Unit,
    private val onBadgeChanged: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cloudTts = NeuralCloudTtsClient(context.applicationContext)

    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var synthJob: Job? = null
    private var isReady = false
    private var cachedVoices: List<Voice> = emptyList()

    private var selectedVoiceName: String = ""
    private var speechRate: Float = VoiceMood.SOFT_WARM.rate
    private var pitch: Float = VoiceMood.SOFT_WARM.pitch
    private var currentMood: VoiceMood = VoiceMood.SOFT_WARM
    private var cloudConfig: CloudTtsConfig = CloudTtsConfig()
    private var fallbackToOfflineOnQuota: Boolean = true

    private var activeFinalUtteranceId: String? = null
    private var isPulseRunning = false
    private var pulseTick = 0

    private val pulseRunnable = object : Runnable {
        override fun run() {
            if (!isPulseRunning) return
            pulseTick++
            val wave = ((sin(pulseTick * 0.55) * 0.5 + 0.5) * 0.65 + 0.25).toFloat()
            onSpeakingPulse(wave)
            mainHandler.postDelayed(this, 85L)
        }
    }

    init {
        initAndroidTts()
    }

    private fun initAndroidTts() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                mainHandler.post {
                    if (status == TextToSpeech.SUCCESS) {
                        val engine = tts ?: return@post
                        isReady = true
                        // Route TTS through USAGE_MEDIA so speaker output is ALWAYS loud & clear on TECNO/HiOS!
                        engine.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                mainHandler.post {
                                    startPulse()
                                    onSpeakingChanged(true)
                                }
                            }

                            override fun onDone(utteranceId: String?) {
                                mainHandler.post {
                                    if (utteranceId == null || utteranceId == activeFinalUtteranceId) {
                                        activeFinalUtteranceId = null
                                        stopPulse()
                                        onSpeakingChanged(false)
                                    }
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                mainHandler.post {
                                    activeFinalUtteranceId = null
                                    stopPulse()
                                    onSpeakingChanged(false)
                                    onError("Voice output hit an error.")
                                }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                mainHandler.post {
                                    activeFinalUtteranceId = null
                                    stopPulse()
                                    onSpeakingChanged(false)
                                    onError("Voice output error (code $errorCode).")
                                }
                            }

                            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                                mainHandler.post {
                                    if (utteranceId == null || utteranceId == activeFinalUtteranceId) {
                                        activeFinalUtteranceId = null
                                        stopPulse()
                                        onSpeakingChanged(false)
                                    }
                                }
                            }
                        })

                        cachedVoices = loadRankedVoices(engine)
                        applyConfigInternal()
                        val options = cachedVoices.map { v ->
                            val isHd = v.quality >= Voice.QUALITY_HIGH || v.name.contains("network", ignoreCase = true)
                            val score = VoiceProsody.scoreVoice(
                                name = v.name,
                                localeTag = v.locale?.toLanguageTag().orEmpty(),
                                quality = v.quality,
                                isNetwork = v.isNetworkConnectionRequired,
                                features = v.features.orEmpty()
                            )
                            VoiceOption(
                                name = v.name,
                                displayLabel = formatVoiceLabel(v, isHd),
                                localeTag = v.locale?.toLanguageTag().orEmpty(),
                                isOffline = !v.isNetworkConnectionRequired,
                                isHighQuality = isHd,
                                score = score
                            )
                        }
                        onReadyChanged(true, options)
                    } else {
                        isReady = false
                        onReadyChanged(false, emptyList())
                        onError("Text-to-Speech engine unavailable on this device.")
                    }
                }
            }
        } catch (e: Exception) {
            isReady = false
            onReadyChanged(false, emptyList())
            onError("Couldn't initialize voice engine: ${e.message ?: "unknown error"}")
        }
    }

    fun updateConfig(
        voiceName: String,
        rate: Float,
        pitchValue: Float,
        mood: VoiceMood,
        cloudTtsConfig: CloudTtsConfig,
        allowOfflineFallbackOnQuota: Boolean = true
    ) {
        selectedVoiceName = voiceName
        speechRate = rate.coerceIn(0.7f, 1.45f)
        pitch = pitchValue.coerceIn(0.75f, 1.45f)
        currentMood = mood
        cloudConfig = cloudTtsConfig
        fallbackToOfflineOnQuota = allowOfflineFallbackOnQuota
        if (isReady) {
            applyConfigInternal()
        }
        onBadgeChanged(
            if (cloudConfig.provider == com.meemo.app.core.CloudTtsProvider.SYSTEM_HD) {
                "VOICE • OFFLINE PACK"
            } else {
                "VOICE • ${cloudConfig.voiceId.ifBlank { cloudConfig.provider.label }}"
            }
        )
    }

    fun speak(text: String, isExplicitTest: Boolean = false) {
        val clean = VoiceProsody.sanitizeForSpeech(text)
        if (clean.isEmpty()) {
            onSpeakingChanged(false)
            return
        }
        stop()

        if (cloudConfig.provider == com.meemo.app.core.CloudTtsProvider.SYSTEM_HD) {
            if (isExplicitTest) {
                val label = cachedVoices.firstOrNull { it.name == selectedVoiceName }?.name ?: "Phone Default"
                onBadgeChanged("VOICE • PHONE HD")
                onError("▶ Testing Phone voice: $label")
            }
            speakWithAndroidHd(clean)
            return
        }

        if (!cloudConfig.isCloudActive) {
            val wanted = cloudConfig.voiceId.ifBlank { "Leda" }
            if (fallbackToOfflineOnQuota && isReady && !isExplicitTest) {
                onBadgeChanged("VOICE • OFFLINE PACK")
                speakWithAndroidHd(clean)
            } else {
                onSpeakingChanged(false)
                onBadgeChanged("VOICE • $wanted (KEY)")
                onError("$wanted ke liye valid Gemini API key save karein (ya Phone HD voice select karein).")
            }
            return
        }

        onSpeakingChanged(true)
        synthJob = scope.launch {
            val wanted = cloudConfig.voiceId.ifBlank { cloudConfig.provider.label }
            val res = cloudTts.synthesizeToTempFile(clean, cloudConfig, currentMood)
            res.onSuccess { audioFile ->
                onBadgeChanged("VOICE • $wanted")
                if (isExplicitTest) {
                    onError("✓ $wanted voice playing!")
                }
                playAudioFile(audioFile)
            }.onFailure { err ->
                val msg = err.message.orEmpty()
                val isBadKey = msg.contains("Invalid", true) || msg.contains("401") || msg.contains("403")
                val isTransientOrQuota = !isBadKey && (
                    msg.contains("429") || msg.contains("404") ||
                        msg.contains("500") || msg.contains("502") || msg.contains("503") || msg.contains("504") ||
                        msg.contains("quota", true) || msg.contains("UnknownHost", true) ||
                        msg.contains("Timeout", true) || msg.contains("ConnectException", true)
                    )
                if (isExplicitTest) {
                    // Always tell user honestly WHY the requested voice didn't play!
                    onError("⚠ $wanted failed: $msg")
                }
                if (fallbackToOfflineOnQuota && isReady && isTransientOrQuota && !isExplicitTest) {
                    onBadgeChanged("VOICE • FEMALE OFFLINE")
                    speakWithAndroidHd(clean)
                } else {
                    onSpeakingChanged(false)
                    onBadgeChanged("VOICE • $wanted ERR")
                    if (!isExplicitTest) {
                        onError("$wanted error: $msg")
                    }
                }
            }
        }
    }

    fun previewAndroidVoice(voiceName: String, sampleText: String) {
        selectedVoiceName = voiceName
        stop()
        if (!isReady) {
            onError("Phone TTS engine abhi ready nahi hua.")
            return
        }
        speakWithAndroidHd(VoiceProsody.sanitizeForSpeech(sampleText))
    }

    private fun checkMediaVolume(): Boolean {
        val vol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 1
        if (vol <= 0) {
            onError("Phone media volume is 0! Please press Volume Up to hear MEEMO.")
            return false
        }
        return true
    }

    private fun playAudioFile(file: File) {
        mainHandler.post {
            checkMediaVolume()
            try {
                releaseMediaPlayer()
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setVolume(1.0f, 1.0f)
                    setDataSource(file.absolutePath)
                    setOnPreparedListener { player ->
                        startPulse()
                        onSpeakingChanged(true)
                        player.start()
                    }
                    setOnCompletionListener {
                        stopPulse()
                        releaseMediaPlayer()
                        onSpeakingChanged(false)
                    }
                    setOnErrorListener { _, _, _ ->
                        stopPulse()
                        releaseMediaPlayer()
                        onSpeakingChanged(false)
                        onError("Cloud audio playback error.")
                        true
                    }
                    prepareAsync()
                }
                mediaPlayer = mp
            } catch (e: Exception) {
                stopPulse()
                releaseMediaPlayer()
                onSpeakingChanged(false)
                onError("Audio playback failed: ${e.message ?: "error"}")
            }
        }
    }

    private fun speakWithAndroidHd(text: String) {
        if (!isReady) {
            onError("Voice engine is still initializing or unavailable.")
            onSpeakingChanged(false)
            return
        }
        mainHandler.post {
            checkMediaVolume()
            try {
                val engine = tts ?: return@post
                applyConfigInternal()
                val chunks = VoiceProsody.splitIntoExpressiveChunks(
                    raw = text,
                    sentencePauseMs = currentMood.sentencePauseMs,
                    clausePauseMs = currentMood.clausePauseMs
                )
                if (chunks.isEmpty()) return@post

                val finalId = UUID.randomUUID().toString()
                activeFinalUtteranceId = finalId
                val params = Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                }

                chunks.forEachIndexed { idx, chunk ->
                    val isFirst = idx == 0
                    val isLast = idx == chunks.lastIndex
                    val qMode = if (isFirst) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                    val uid = if (isLast) finalId else "seg-${UUID.randomUUID()}"
                    engine.speak(chunk.text, qMode, params, uid)
                    if (!isLast && chunk.pauseAfterMs > 0L) {
                        engine.playSilentUtterance(chunk.pauseAfterMs, TextToSpeech.QUEUE_ADD, "pause-$idx")
                    }
                }
            } catch (e: Exception) {
                activeFinalUtteranceId = null
                stopPulse()
                onSpeakingChanged(false)
                onError("Could not speak response: ${e.message ?: "error"}")
            }
        }
    }

    fun stop() {
        synthJob?.cancel()
        synthJob = null
        mainHandler.post {
            activeFinalUtteranceId = null
            stopPulse()
            releaseMediaPlayer()
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            onSpeakingChanged(false)
        }
    }

    fun openInstallHdVoicePack() {
        try {
            val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            onError("Open Android Settings → Text-to-Speech to download Google HD voices.")
        }
    }

    fun release() {
        synthJob?.cancel()
        scope.cancel()
        mainHandler.post {
            activeFinalUtteranceId = null
            stopPulse()
            releaseMediaPlayer()
            try {
                tts?.stop()
                tts?.shutdown()
            } catch (_: Exception) {
            } finally {
                tts = null
                isReady = false
            }
        }
    }

    private fun startPulse() {
        if (isPulseRunning) return
        isPulseRunning = true
        pulseTick = 0
        mainHandler.post(pulseRunnable)
    }

    private fun stopPulse() {
        isPulseRunning = false
        mainHandler.removeCallbacks(pulseRunnable)
        onSpeakingPulse(0f)
    }

    private fun releaseMediaPlayer() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
    }

    private fun applyConfigInternal() {
        val engine = tts ?: return
        engine.setSpeechRate(speechRate)
        // Respect user's selected pitch & mood preset so voice changes are genuinely audible!
        engine.setPitch(pitch.coerceIn(0.82f, 1.35f))

        val chosen = if (selectedVoiceName.isNotBlank()) {
            cachedVoices.firstOrNull { it.name == selectedVoiceName }
        } else {
            // Prefer an installed local female voice first so offline fallback ALWAYS speaks reliably!
            cachedVoices.firstOrNull { !it.isNetworkConnectionRequired } ?: cachedVoices.firstOrNull()
        }

        if (chosen != null) {
            try {
                engine.voice = chosen
            } catch (_: Exception) {
                engine.language = Locale.forLanguageTag("en-IN")
            }
        } else {
            try {
                engine.language = Locale.forLanguageTag("en-IN")
            } catch (_: Exception) {
                engine.language = Locale.US
            }
        }
    }

    private fun loadRankedVoices(engine: TextToSpeech): List<Voice> {
        return try {
            engine.voices.orEmpty()
                .filter { v ->
                    val lang = v.locale?.language?.lowercase(Locale.ENGLISH).orEmpty()
                    lang == "en" || lang == "hi"
                }
                .sortedByDescending { v ->
                    VoiceProsody.scoreVoice(
                        name = v.name,
                        localeTag = v.locale?.toLanguageTag().orEmpty(),
                        quality = v.quality,
                        isNetwork = v.isNetworkConnectionRequired,
                        features = v.features.orEmpty()
                    )
                }
                .take(20)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun formatVoiceLabel(voice: Voice, isHd: Boolean): String {
        val tag = voice.locale?.toLanguageTag() ?: "en"
        val qTag = if (isHd) "HD" else "STD"
        val conn = if (voice.isNetworkConnectionRequired) "Net" else "Loc"
        val code = voice.name
            .removeSuffix("-network")
            .removeSuffix("-local")
            .substringAfterLast("-")
            .take(5)
            .uppercase(Locale.ENGLISH)
        return "$tag • $code • $qTag/$conn"
    }
}
