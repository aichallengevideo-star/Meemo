package com.meemo.app.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import com.meemo.app.ai.CloudOpenAiCompatProvider
import com.meemo.app.core.VoiceProsody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.sqrt

/**
 * 100% BEEP-FREE Hands-Free Voice Capture using [AudioRecord] + Gemini 2.5 Flash native audio transcription.
 * Eliminates BOTH:
 * - Android SpeechRecognizer's constant mic-on / mic-off beep sounds
 * - SpeechRecognizer ERROR_SERVER_DISCONNECTED (code 11)
 */
class SilentVoiceCapture {

    @Volatile
    private var active = false

    @Volatile
    private var paused = false

    private var recordThread: Thread? = null

    fun stop() {
        active = false
        try {
            recordThread?.interrupt()
        } catch (_: Exception) {
        }
        recordThread = null
    }

    fun setPaused(isPaused: Boolean) {
        paused = isPaused
    }

    @SuppressLint("MissingPermission")
    fun startLoop(
        apiKeyProvider: () -> String,
        onRmsLevel: (Float) -> Unit,
        onUtteranceCaptured: (transcript: String) -> Unit,
        onStatusError: (String) -> Unit
    ) {
        stop()
        active = true
        paused = false

        val sampleRate = 16_000
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding).coerceAtLeast(3200)

        recordThread = Thread {
            var recorder: AudioRecord? = null
            try {
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    channelConfig,
                    encoding,
                    minBuf * 2
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    onStatusError("Microphone could not initialize.")
                    active = false
                    return@Thread
                }
                recorder.startRecording()

                val buffer = ShortArray(1024)
                val utteranceStream = ByteArrayOutputStream()
                var noiseFloor = 450.0
                var isSpeaking = false
                var silenceChunks = 0
                var speechChunks = 0
                // ~16 chunks/sec at 1024 samples @ 16 kHz
                val maxSpeechChunks = 16 * 12 // 12 seconds max clip
                val endSilenceChunks = 18     // ~1.1s natural silence ends turn

                while (active && !Thread.currentThread().isInterrupted) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read <= 0) continue

                    if (paused) {
                        isSpeaking = false
                        silenceChunks = 0
                        speechChunks = 0
                        utteranceStream.reset()
                        onRmsLevel(0f)
                        continue
                    }

                    // Compute RMS amplitude
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val s = buffer[i].toDouble()
                        sumSq += s * s
                    }
                    val rms = sqrt(sumSq / read)
                    val normalized = ((rms - 150.0) / 3600.0).toFloat().coerceIn(0f, 1f)
                    onRmsLevel(normalized)

                    val threshold = (noiseFloor * 2.7).coerceIn(950.0, 2800.0)

                    if (!isSpeaking) {
                        // Slowly adapt background room noise floor
                        noiseFloor = (noiseFloor * 0.96 + rms * 0.04).coerceIn(200.0, 950.0)
                        if (rms > threshold) {
                            isSpeaking = true
                            silenceChunks = 0
                            speechChunks = 1
                            utteranceStream.reset()
                            writeShortsLE(utteranceStream, buffer, read)
                        }
                    } else {
                        speechChunks++
                        writeShortsLE(utteranceStream, buffer, read)
                        if (rms < threshold * 0.72) {
                            silenceChunks++
                        } else {
                            silenceChunks = 0
                        }

                        if (silenceChunks >= endSilenceChunks || speechChunks >= maxSpeechChunks) {
                            val pcmBytes = utteranceStream.toByteArray()
                            val capturedEnough = speechChunks >= 6 // ignore tiny clicks/taps (<0.38s)
                            isSpeaking = false
                            silenceChunks = 0
                            speechChunks = 0
                            utteranceStream.reset()
                            onRmsLevel(0f)

                            if (capturedEnough && apiKeyProvider().isNotBlank()) {
                                paused = true
                                val wavBytes = VoiceProsody.pcm24kMonoToWav(pcmBytes, sampleRate = sampleRate)
                                val transcript = transcribeWithGemini(wavBytes, apiKeyProvider().trim())
                                if (!transcript.isNullOrBlank()) {
                                    onUtteranceCaptured(transcript.trim())
                                } else {
                                    paused = false
                                }
                            }
                        }
                    }
                }
            } catch (e: SecurityException) {
                onStatusError("Microphone permission required.")
            } catch (e: Exception) {
                if (active) {
                    onStatusError("Silent mic error: ${e.message ?: "unknown"}")
                }
            } finally {
                onRmsLevel(0f)
                try {
                    recorder?.stop()
                } catch (_: Exception) {
                }
                try {
                    recorder?.release()
                } catch (_: Exception) {
                }
                active = false
            }
        }.apply {
            name = "MeemoSilentMicThread"
            isDaemon = true
            start()
        }
    }

    private fun writeShortsLE(out: ByteArrayOutputStream, data: ShortArray, count: Int) {
        for (i in 0 until count) {
            val v = data[i].toInt()
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }
    }

    private fun transcribeWithGemini(wavBytes: ByteArray, apiKey: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
            val payload = """{"contents":[{"parts":[{"text":"Transcribe this short speech accurately in Hindi/Hinglish/English exactly as spoken. Return ONLY the spoken words, nothing else. If it is only silence or noise, return empty string."},{"inline_data":{"mime_type":"audio/wav","data":"$b64"}}]}],"generationConfig":{"temperature":0.0,"maxOutputTokens":120}}"""
            val models = listOf("gemini-2.5-flash", "gemini-2.0-flash", "gemini-flash-latest")
            for (model in models) {
                val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 18_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                }
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code == 404) {
                    conn.disconnect()
                    conn = null
                    continue
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                if (code in 200..299) {
                    return CloudOpenAiCompatProvider.extractGeminiText(body)
                }
                return null
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
