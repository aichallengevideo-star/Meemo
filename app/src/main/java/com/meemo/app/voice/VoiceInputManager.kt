package com.meemo.app.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * Lifecycle-safe wrapper around Android [SpeechRecognizer] (must be driven on the main thread).
 * Reports partial/final transcripts, normalized RMS audio levels (0f..1f), and friendly errors.
 */
class VoiceInputManager(
    private val context: Context,
    private val onReady: () -> Unit,
    private val onRmsLevel: (Float) -> Unit,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onEnded: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isListening = false

    val isAvailable: Boolean
        get() = try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (_: Exception) {
            false
        }

    fun startListening(languageTag: String = Locale.getDefault().toLanguageTag()) {
        mainHandler.post {
            if (!isAvailable) {
                onError("Speech recognition service isn't available on this device. You can still use Chat.")
                onEnded()
                return@post
            }
            stopInternal(notifyEnd = false)
            try {
                val sr = SpeechRecognizer.createSpeechRecognizer(context)
                recognizer = sr
                sr.setRecognitionListener(createListener())
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                }
                isListening = true
                sr.startListening(intent)
            } catch (e: Exception) {
                isListening = false
                onError("Couldn't start microphone: ${e.message ?: "unknown error"}")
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

    private fun createListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            onReady()
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            // Android typically reports rmsdB in [-2f, 10f]; normalize cleanly to 0f..1f
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            onRmsLevel(normalized)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            onRmsLevel(0f)
        }

        override fun onError(error: Int) {
            isListening = false
            onRmsLevel(0f)
            val msg = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone availability."
                SpeechRecognizer.ERROR_CLIENT -> "Speech recognizer stopped."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required to listen."
                SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition. Check internet or offline pack."
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition timed out."
                SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that. Tap Listen and try again."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech engine is busy. Wait a moment and retry."
                SpeechRecognizer.ERROR_SERVER -> "Speech service error. Try again or type in Chat."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                else -> "Speech recognition unavailable (code $error)."
            }
            if (error != SpeechRecognizer.ERROR_CLIENT) {
                onError(msg)
            }
            onEnded()
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            onRmsLevel(0f)
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) {
                onFinalResult(text)
            } else {
                onError("I didn't catch any words. Try again.")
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
