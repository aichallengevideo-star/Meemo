package com.meemo.app.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * Lifecycle-safe wrapper around Android [SpeechRecognizer] (main thread).
 * Supports:
 * - Optional short-window beep suppression via guarded AudioManager mute/unmute
 * - Continuous hands-free restart signaling (distinguishes silent no-match timeouts from real errors)
 * - Normalized RMS audio levels (0f..1f) coupled to MEEMO's glowing orb
 */
class VoiceInputManager(
    private val context: Context,
    private val onReady: () -> Unit,
    private val onRmsLevel: (Float) -> Unit,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onError: (message: String, isSilentRetryable: Boolean) -> Unit,
    private val onEnded: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var recognizer: SpeechRecognizer? = null
    private var isListening = false
    private var beepMuted = false
    private val mutedStreams = mutableListOf<Int>()
    private val savedVolumes = mutableMapOf<Int, Int>()

    private val unmuteSafetyRunnable = Runnable { restoreBeepStreams() }

    val isAvailable: Boolean
        get() = try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (_: Exception) {
            false
        }

    fun startListening(
        suppressBeep: Boolean = true,
        languageTag: String = Locale.getDefault().toLanguageTag()
    ) {
        mainHandler.post {
            if (!isAvailable) {
                onError("Speech recognition service isn't available on this device. You can still use Chat.", false)
                onEnded()
                return@post
            }
            stopInternal(notifyEnd = false)
            try {
                if (suppressBeep) {
                    muteBeepStreamsTemporarily()
                }
                val sr = SpeechRecognizer.createSpeechRecognizer(context)
                recognizer = sr
                sr.setRecognitionListener(createListener())
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
                }
                isListening = true
                sr.startListening(intent)
            } catch (e: Exception) {
                restoreBeepStreams()
                isListening = false
                onError("Couldn't start microphone: ${e.message ?: "unknown error"}", false)
                onEnded()
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            if (isListening) {
                try {
                    recognizer?.stopListening()
                } catch (_: Exception) {
                    stopInternal(notifyEnd = true)
                }
            }
        }
    }

    fun cancel() {
        mainHandler.post {
            stopInternal(notifyEnd = true)
        }
    }

    fun release() {
        mainHandler.post {
            stopInternal(notifyEnd = false)
        }
    }

    private fun stopInternal(notifyEnd: Boolean) {
        val wasListening = isListening
        isListening = false
        restoreBeepStreams()
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            recognizer = null
        }
        onRmsLevel(0f)
        if (notifyEnd && wasListening) onEnded()
    }

    /**
     * Android's SpeechRecognizer beep is usually routed through STREAM_MUSIC / STREAM_NOTIFICATION /
     * STREAM_SYSTEM. We mute only those streams that are currently unmuted for the brief startup window
     * and restore them immediately once ready (or within 1.1s safety timeout) so audio is never stuck muted.
     */
    private fun muteBeepStreamsTemporarily() {
        val am = audioManager ?: return
        if (beepMuted) return
        val targets = intArrayOf(
            AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_SYSTEM,
            AudioManager.STREAM_MUSIC
        )
        mutedStreams.clear()
        savedVolumes.clear()
        for (stream in targets) {
            try {
                if (!am.isStreamMute(stream)) {
                    savedVolumes[stream] = am.getStreamVolume(stream)
                    am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
                    mutedStreams.add(stream)
                }
            } catch (_: SecurityException) {
                // DND or OEM policy may restrict muting a specific stream — skip safely.
            } catch (_: Exception) {
            }
        }
        beepMuted = mutedStreams.isNotEmpty()
        mainHandler.removeCallbacks(unmuteSafetyRunnable)
        mainHandler.postDelayed(unmuteSafetyRunnable, 1100L)
    }

    private fun restoreBeepStreams() {
        mainHandler.removeCallbacks(unmuteSafetyRunnable)
        val am = audioManager ?: return
        if (!beepMuted && mutedStreams.isEmpty()) return
        for (stream in mutedStreams) {
            try {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                savedVolumes[stream]?.let { vol ->
                    if (am.getStreamVolume(stream) == 0 && vol > 0) {
                        am.setStreamVolume(stream, vol, 0)
                    }
                }
            } catch (_: Exception) {
            }
        }
        mutedStreams.clear()
        savedVolumes.clear()
        beepMuted = false
    }

    private fun createListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            // Delay restore slightly so OEM beep burst finishes silently
            mainHandler.postDelayed({ restoreBeepStreams() }, 180L)
            onReady()
        }

        override fun onBeginningOfSpeech() {
            restoreBeepStreams()
        }

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            onRmsLevel(normalized)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            onRmsLevel(0f)
        }

        override fun onError(error: Int) {
            restoreBeepStreams()
            isListening = false
            onRmsLevel(0f)
            val isSilentRetryable = error == SpeechRecognizer.ERROR_NO_MATCH ||
                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            val msg = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone availability."
                SpeechRecognizer.ERROR_CLIENT -> ""
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required to listen."
                SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition."
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition timed out."
                SpeechRecognizer.ERROR_NO_MATCH -> "No speech matched."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech engine is busy."
                SpeechRecognizer.ERROR_SERVER -> "Speech service error. Try Chat."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                else -> "Speech recognition unavailable (code $error)."
            }
            if (msg.isNotEmpty()) {
                onError(msg, isSilentRetryable)
            }
            onEnded()
        }

        override fun onResults(results: Bundle?) {
            restoreBeepStreams()
            isListening = false
            onRmsLevel(0f)
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) {
                onFinalResult(text)
            } else {
                onError("No speech detected.", true)
            }
            onEnded()
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                onPartialResult(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
