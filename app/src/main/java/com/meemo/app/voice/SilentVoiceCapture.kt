package com.meemo.app.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import com.meemo.app.ai.CloudOpenAiCompatProvider
import com.meemo.app.core.VoiceProsody
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.sqrt

/**
 * Noise-immune, 100% BEEP-FREE Hands-Free Voice Capture using [AudioRecord] + Gemini audio transcription.
 * Upgrades:
 * - Auto-calibrates room noise floor during first 0.5s so fans/AC never lock VAD open!
 * - Requires 3 consecutive speech frames above adaptive threshold before starting capture (ignores taps/clicks).
 * - Crisp 8s max clip + 0.85s end silence for snappy real-time replies.
 * - Reports explicit `onHearingSpeech`, `onTranscribing`, and `onTranscriptionError` statuses!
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
        onHearingSpeech: () -> Unit = {},
        onTranscribing: () -> Unit = {},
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
                val preRoll = ArrayDeque<ByteArray>()

                // Step 1: Calibrate background room noise floor (first ~0.5s = 8 chunks)
                var calSum = 0.0
                var calCount = 0
                while (active && calCount < 8) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        calSum += computeRms(buffer, read)
                        calCount++
                    }
                }
                var noiseFloor = if (calCount > 0) (calSum / calCount).coerceIn(200.0, 2200.0) else 500.0

                var isSpeaking = false
                var consecutiveLoud = 0
                var silenceChunks = 0
                var speechChunks = 0
                val maxSpeechChunks = 16 * 8 // 8s max utterance so background noise never traps it!
                val endSilenceChunks = 13    // ~0.82s silence ends turn snappily

                while (active && !Thread.currentThread().isInterrupted) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read <= 0) continue

                    if (paused) {
                        isSpeaking = false
                        consecutiveLoud = 0
                        silenceChunks = 0
                        speechChunks = 0
                        preRoll.clear()
                        utteranceStream.reset()
                        onRmsLevel(0f)
                        continue
                    }

                    val rms = computeRms(buffer, read)
                    // Strong noise-rejecting threshold adapted to calibrated room noise floor
                    val startThreshold = (noiseFloor * 3.3).coerceAtLeast(noiseFloor + 950.0).coerceIn(1450.0, 4800.0)
                    val keepThreshold = startThreshold * 0.62

                    val normalized = ((rms - noiseFloor) / (startThreshold * 1.8)).toFloat().coerceIn(0f, 1f)
                    onRmsLevel(normalized)

                    val chunkBytes = shortsToBytesLE(buffer, read)

                    if (!isSpeaking) {
                        if (rms > startThreshold) {
                            consecutiveLoud++
                            if (preRoll.size >= 4) preRoll.removeFirst()
                            preRoll.addLast(chunkBytes)
                            if (consecutiveLoud >= 3) {
                                // Confirmed human voice onset!
                                isSpeaking = true
                                speechChunks = preRoll.size
                                silenceChunks = 0
                                utteranceStream.reset()
                                preRoll.forEach { utteranceStream.write(it) }
                                preRoll.clear()
                                onHearingSpeech()
                            }
                        } else {
                            consecutiveLoud = 0
                            if (preRoll.size >= 4) preRoll.removeFirst()
                            preRoll.addLast(chunkBytes)
                            // Adapt noise floor smoothly to fans / AC hum
                            noiseFloor = (noiseFloor * 0.94 + rms * 0.06).coerceIn(200.0, 2200.0)
                        }
                    } else {
                        speechChunks++
                        utteranceStream.write(chunkBytes)
                        if (rms < keepThreshold) {
                            silenceChunks++
                        } else {
                            silenceChunks = 0
                        }

                        if (silenceChunks >= endSilenceChunks || speechChunks >= maxSpeechChunks) {
                            val pcmBytes = utteranceStream.toByteArray()
                            val hitNoiseCap = speechChunks >= maxSpeechChunks && silenceChunks < 3
                            val validLength = speechChunks >= 7 // >= ~0.43s
                            isSpeaking = false
                            consecutiveLoud = 0
                            silenceChunks = 0
                            speechChunks = 0
                            utteranceStream.reset()
                            onRmsLevel(0f)

                            if (hitNoiseCap) {
                                // Re-raise noise floor if continuous fan/music hit 8s cap
                                noiseFloor = (noiseFloor * 1.35).coerceAtMost(2400.0)
                            } else if (validLength && apiKeyProvider().isNotBlank()) {
                                paused = true
                                onTranscribing()
                                val wavBytes = VoiceProsody.pcm24kMonoToWav(pcmBytes, sampleRate = sampleRate)
                                val result = transcribeWithGemini(wavBytes, apiKeyProvider().trim())
                                result.onSuccess { text ->
                                    if (text.isNotBlank()) {
                                        onUtteranceCaptured(text.trim())
                                    } else {
                                        paused = false
                                    }
                                }.onFailure { err ->
                                    paused = false
                                    onStatusError(err.message ?: "Voice transcription error")
                                }
                            }
                        }
                    }
                }
            } catch (_: SecurityException) {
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

    private fun computeRms(buf: ShortArray, count: Int): Double {
        var sumSq = 0.0
        for (i in 0 until count) {
            val s = buf[i].toDouble()
            sumSq += s * s
        }
        return sqrt(sumSq / count)
    }

    private fun shortsToBytesLE(data: ShortArray, count: Int): ByteArray {
        val out = ByteArray(count * 2)
        for (i in 0 until count) {
            val v = data[i].toInt()
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun transcribeWithGemini(wavBytes: ByteArray, apiKey: String): Result<String> {
        val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        val payload = """{"contents":[{"parts":[{"text":"Transcribe ONLY the clear human speech in this audio (Hindi, Hinglish, or English). Return empty string if it is only background noise, fan sound, or silence."},{"inline_data":{"mime_type":"audio/wav","data":"$b64"}}]}],"generationConfig":{"temperature":0.0,"maxOutputTokens":120}}"""
        val models = listOf("gemini-2.5-flash", "gemini-2.0-flash", "gemini-flash-latest")
        var lastErr = "Transcription failed"

        for (model in models) {
            var conn: HttpURLConnection? = null
            try {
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
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                if (code == 404) {
                    lastErr = "STT HTTP 404"
                    continue
                }
                if (code == 429) {
                    return Result.failure(RuntimeException("Voice STT quota reached (HTTP 429). Use Chat or wait a minute."))
                }
                if (code in 200..299) {
                    val txt = CloudOpenAiCompatProvider.extractGeminiText(body).orEmpty().trim()
                    return Result.success(txt)
                }
                return Result.failure(RuntimeException("Voice STT HTTP $code"))
            } catch (e: Exception) {
                lastErr = "STT ${e.javaClass.simpleName}"
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(RuntimeException(lastErr))
    }
}
