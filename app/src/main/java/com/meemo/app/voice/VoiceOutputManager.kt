package com.meemo.app.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.meemo.app.core.VoiceOption
import java.util.Locale
import java.util.UUID

/**
 * Lifecycle-safe wrapper around Android [TextToSpeech].
 * Supports installed voice enumeration, configurable rate/pitch (warm feminine robotic tuning),
 * immediate stop/mute interruption, and speaking-state callbacks.
 */
class VoiceOutputManager(
    context: Context,
    private val onReadyChanged: (Boolean, List<VoiceOption>) -> Unit,
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var isReady = false
    private var cachedVoices: List<Voice> = emptyList()

    private var selectedVoiceName: String = ""
    private var speechRate: Float = 0.98f
    private var pitch: Float = 1.10f

    init {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                mainHandler.post {
                    if (status == TextToSpeech.SUCCESS) {
                        val engine = tts ?: return@post
                        isReady = true
                        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                mainHandler.post { onSpeakingChanged(true) }
                            }

                            override fun onDone(utteranceId: String?) {
                                mainHandler.post { onSpeakingChanged(false) }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                mainHandler.post {
                                    onSpeakingChanged(false)
                                    onError("Voice output hit an error.")
                                }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                mainHandler.post {
                                    onSpeakingChanged(false)
                                    onError("Voice output error (code $errorCode).")
                                }
                            }

                            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                                mainHandler.post { onSpeakingChanged(false) }
                            }
                        })

                        cachedVoices = loadAvailableVoices(engine)
                        applyConfigInternal()
                        val options = cachedVoices.map { v ->
                            VoiceOption(
                                name = v.name,
                                displayLabel = formatVoiceLabel(v),
                                localeTag = v.locale?.toLanguageTag().orEmpty(),
                                isOffline = !v.isNetworkConnectionRequired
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

    fun updateConfig(voiceName: String, rate: Float, pitchValue: Float) {
        selectedVoiceName = voiceName
        speechRate = rate.coerceIn(0.6f, 1.6f)
        pitch = pitchValue.coerceIn(0.6f, 1.6f)
        if (isReady) {
            applyConfigInternal()
        }
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (!isReady) {
            onError("Voice engine is still initializing or unavailable.")
            return
        }
        mainHandler.post {
            try {
                applyConfigInternal()
                val utteranceId = UUID.randomUUID().toString()
                tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            } catch (e: Exception) {
                onSpeakingChanged(false)
                onError("Could not speak response: ${e.message ?: "error"}")
            }
        }
    }

    fun stop() {
        mainHandler.post {
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            onSpeakingChanged(false)
        }
    }

    fun release() {
        mainHandler.post {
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

    private fun applyConfigInternal() {
        val engine = tts ?: return
        engine.setSpeechRate(speechRate)
        engine.setPitch(pitch)

        val chosen = if (selectedVoiceName.isNotBlank()) {
            cachedVoices.firstOrNull { it.name == selectedVoiceName }
        } else {
            // Best-effort default: prefer Indian/US English offline voice with female hint if tagged
            cachedVoices.firstOrNull {
                val n = it.name.lowercase(Locale.ENGLISH)
                (n.contains("female") || n.contains("tpd") || n.contains("sfg") || n.contains("en-in-x-enc")) &&
                    !it.isNetworkConnectionRequired
            } ?: cachedVoices.firstOrNull { !it.isNetworkConnectionRequired }
        }

        if (chosen != null) {
            try {
                engine.voice = chosen
            } catch (_: Exception) {
                engine.language = Locale.getDefault()
            }
        } else {
            try {
                engine.language = Locale("en", "IN")
            } catch (_: Exception) {
                engine.language = Locale.US
            }
        }
    }

    private fun loadAvailableVoices(engine: TextToSpeech): List<Voice> {
        return try {
            engine.voices.orEmpty()
                .filter { v ->
                    val lang = v.locale?.language?.lowercase(Locale.ENGLISH).orEmpty()
                    lang == "en" || lang == "hi"
                }
                .sortedWith(
                    compareBy<Voice>(
                        { it.isNetworkConnectionRequired },
                        { !(it.locale?.country.equals("IN", ignoreCase = true)) },
                        { it.name }
                    )
                )
                .take(24)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun formatVoiceLabel(voice: Voice): String {
        val tag = voice.locale?.toLanguageTag() ?: "en"
        val offline = if (!voice.isNetworkConnectionRequired) "Local" else "Online"
        val shortName = voice.name.substringAfterLast("-").take(8).uppercase(Locale.ENGLISH)
        return "$tag • $shortName ($offline)"
    }
}
