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
import java.io.DataOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

/**
 * Self-healing, Noise-Immune, 100% BEEP-FREE Hands-Free Voice Capture.
 * Fixes from real-device testing on TECNO LJ8 (Android 16 / MT6878):
 * - Session-token (`AtomicLong`) prevents an old stopped thread's `finally` from killing a new session.
 * - Calibrates room noise floor cleanly (0.45s) with MT6878-tuned thresholds so normal speech is ALWAYS heard!
 * - Sends `thinkingConfig: { thinkingBudget: 0 }` so Gemini 2.5 doesn't waste time thinking -> eliminates `SocketTimeoutException`!
 * - Rapidly falls back across `gemini-2.5-flash-lite` -> `gemini-2.0-flash` -> `gemini-2.5-flash` -> `gemini-flash-latest`
 *   on HTTP 404 / 429 / 500 / 502 / 503 / 504 / SocketTimeoutException!
 * - Uses Groq Whisper (`whisper-large-v3-turbo`) automatically if a Groq key is configured.
 * - Never kills the live session on cloud hiccups: triggers `onFallbackToSystemStt(reason)` seamlessly!
 */
class SilentVoiceCapture {

    private val sessionSeq = AtomicLong(0L)

    @Volatile
    private var paused = false

    @Volatile
    private var activeThread: Thread? = null

    fun stop() {
        sessionSeq.incrementAndGet()
        try {
            activeThread?.interrupt()
        } catch (_: Exception) {
        }
        activeThread = null
    }

    fun setPaused(isPaused: Boolean) {
        paused = isPaused
    }

    @SuppressLint("MissingPermission")
    fun startLoop(
        geminiKeyProvider: () -> String,
        groqKeyProvider: () -> String = { "" },
        onRmsLevel: (Float) -> Unit,
        onHearingSpeech: () -> Unit = {},
        onTranscribing: () -> Unit = {},
        onUtteranceCaptured: (transcript: String) -> Unit,
        onFallbackToSystemStt: (reason: String) -> Unit,
        onStatusError: (String) -> Unit
    ) {
        val mySession = sessionSeq.incrementAndGet()
        try {
            activeThread?.interrupt()
        } catch (_: Exception) {
        }
        paused = false

        val sampleRate = 16_000
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding).coerceAtLeast(3200)

        fun isAlive(): Boolean = sessionSeq.get() == mySession && !Thread.currentThread().isInterrupted

        val thread = Thread {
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
                    if (isAlive()) onFallbackToSystemStt("Mic busy — switching to system speech.")
                    return@Thread
                }
                recorder.startRecording()

                val buffer = ShortArray(1024)
                val utteranceStream = ByteArrayOutputStream()
                val preRoll = ArrayDeque<ByteArray>()

                // Step 1: Fast ambient room noise calibration (~0.45s = 7 frames)
                var calSum = 0.0
                var calCount = 0
                while (isAlive() && calCount < 7) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        calSum += computeRms(buffer, read)
                        calCount++
                    }
                }
                // MediaTek VOICE_RECOGNITION AGC produces lower RMS than raw MIC — allow quiet calibration!
                var noiseFloor = if (calCount > 0) (calSum / calCount).coerceIn(110.0, 1800.0) else 260.0

                var isSpeaking = false
                var consecutiveLoud = 0
                var silenceChunks = 0
                var speechChunks = 0
                var peakRmsInClip = 0.0
                val maxSpeechChunks = 16 * 10 // 10s max clip
                val endSilenceChunks = 12     // ~0.77s silence ends turn snappily

                while (isAlive()) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read <= 0) continue

                    if (paused) {
                        isSpeaking = false
                        consecutiveLoud = 0
                        silenceChunks = 0
                        speechChunks = 0
                        peakRmsInClip = 0.0
                        preRoll.clear()
                        utteranceStream.reset()
                        onRmsLevel(0f)
                        try {
                            Thread.sleep(24L)
                        } catch (_: InterruptedException) {
                            break
                        }
                        continue
                    }

                    val rms = computeRms(buffer, read)
                    val startThreshold = (noiseFloor * 2.65).coerceAtLeast(noiseFloor + 460.0).coerceIn(680.0, 3600.0)
                    val keepThreshold = startThreshold * 0.56

                    val normalized = ((rms - noiseFloor) / (startThreshold * 1.65)).toFloat().coerceIn(0f, 1f)
                    onRmsLevel(normalized)

                    val chunkBytes = shortsToBytesLE(buffer, read)

                    if (!isSpeaking) {
                        if (preRoll.size >= 6) preRoll.removeFirst()
                        preRoll.addLast(chunkBytes)

                        if (rms > startThreshold) {
                            consecutiveLoud++
                            if (consecutiveLoud >= 2) {
                                isSpeaking = true
                                speechChunks = preRoll.size
                                silenceChunks = 0
                                peakRmsInClip = rms
                                utteranceStream.reset()
                                preRoll.forEach { utteranceStream.write(it) }
                                preRoll.clear()
                                onHearingSpeech()
                            }
                        } else {
                            consecutiveLoud = 0
                            // Gently track steady fan/AC hum
                            noiseFloor = (noiseFloor * 0.94 + rms * 0.06).coerceIn(110.0, 1800.0)
                        }
                    } else {
                        speechChunks++
                        if (rms > peakRmsInClip) peakRmsInClip = rms
                        utteranceStream.write(chunkBytes)
                        if (rms < keepThreshold) {
                            silenceChunks++
                        } else {
                            silenceChunks = 0
                        }

                        if (silenceChunks >= endSilenceChunks || speechChunks >= maxSpeechChunks) {
                            val pcmBytes = utteranceStream.toByteArray()
                            val hitNoiseCap = speechChunks >= maxSpeechChunks && silenceChunks < 3
                            val validLength = speechChunks >= 6 // >= ~0.38s including pre-roll
                            val strongEnough = peakRmsInClip > startThreshold * 1.05
                            isSpeaking = false
                            consecutiveLoud = 0
                            silenceChunks = 0
                            speechChunks = 0
                            peakRmsInClip = 0.0
                            utteranceStream.reset()
                            onRmsLevel(0f)

                            if (hitNoiseCap) {
                                noiseFloor = (noiseFloor * 1.25).coerceAtMost(2000.0)
                            } else if (validLength && strongEnough) {
                                val geminiKey = geminiKeyProvider().trim()
                                val groqKey = groqKeyProvider().trim()
                                if (geminiKey.isBlank() && groqKey.isBlank()) {
                                    if (isAlive()) onFallbackToSystemStt("No cloud STT key — using system speech.")
                                    return@Thread
                                }

                                paused = true
                                onTranscribing()
                                val wavBytes = VoiceProsody.pcm24kMonoToWav(pcmBytes, sampleRate = sampleRate)

                                val result = transcribeWithFallback(
                                    wavBytes = wavBytes,
                                    geminiKey = geminiKey,
                                    groqKey = groqKey
                                )
                                if (!isAlive()) break

                                result.onSuccess { text ->
                                    val clean = cleanTranscript(text)
                                    if (clean.isNotBlank()) {
                                        onUtteranceCaptured(clean)
                                    } else {
                                        paused = false
                                    }
                                }.onFailure { err ->
                                    val reason = err.message ?: "Voice STT temporarily unavailable"
                                    // Seamlessly hand off to Android SpeechRecognizer instead of dying!
                                    onFallbackToSystemStt(reason)
                                    return@Thread
                                }
                            }
                        }
                    }
                }
            } catch (_: SecurityException) {
                if (isAlive()) onStatusError("माइक permission चाहिए।")
            } catch (_: InterruptedException) {
                // Clean stop
            } catch (e: Exception) {
                if (isAlive()) {
                    onFallbackToSystemStt("Mic reset (${e.javaClass.simpleName}) — switching to fast mic.")
                }
            } finally {
                if (sessionSeq.get() == mySession) {
                    onRmsLevel(0f)
                }
                try {
                    recorder?.stop()
                } catch (_: Exception) {
                }
                try {
                    recorder?.release()
                } catch (_: Exception) {
                }
            }
        }.apply {
            name = "MeemoSilentMic-$mySession"
            isDaemon = true
            start()
        }
        activeThread = thread
    }

    /**
     * 100% BEEP-FREE offline VAD Gate (`AudioRecord` only — ZERO SpeechRecognizer while idle!).
     * Used when running Ollama locally (no cloud STT key) or during cloud STT cooldown so Android's
     * unmutable SpeechRecognizer start/stop beep NEVER loops in the background!
     * Fires [onSpeechDetected] once when clear human voice crosses the adaptive room noise threshold.
     */
    @SuppressLint("MissingPermission")
    fun startVadGateOnly(
        onRmsLevel: (Float) -> Unit,
        onSpeechDetected: () -> Unit,
        onStatusError: (String) -> Unit
    ) {
        val mySession = sessionSeq.incrementAndGet()
        try {
            activeThread?.interrupt()
        } catch (_: Exception) {
        }
        paused = false

        val sampleRate = 16_000
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding).coerceAtLeast(3200)

        fun isAlive(): Boolean = sessionSeq.get() == mySession && !Thread.currentThread().isInterrupted

        val thread = Thread {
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
                    if (isAlive()) onStatusError("Microphone could not initialize.")
                    return@Thread
                }
                recorder.startRecording()
                val buffer = ShortArray(1024)

                // Calibrate room noise floor silently (~0.45s)
                var calSum = 0.0
                var calCount = 0
                while (isAlive() && calCount < 7) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        calSum += computeRms(buffer, read)
                        calCount++
                    }
                }
                var noiseFloor = if (calCount > 0) (calSum / calCount).coerceIn(140.0, 2200.0) else 320.0
                var consecutiveLoud = 0

                while (isAlive()) {
                    val read = recorder?.read(buffer, 0, buffer.size) ?: break
                    if (read <= 0) continue
                    val rms = computeRms(buffer, read)
                    // Strict voice-only gate so fans/taps/rustle NEVER false-trigger SpeechRecognizer's beep!
                    val startThreshold = (noiseFloor * 4.0).coerceAtLeast(noiseFloor + 1100.0).coerceIn(1650.0, 5200.0)
                    onRmsLevel(((rms - noiseFloor) / (startThreshold * 1.45)).toFloat().coerceIn(0f, 1f))
                    if (rms > startThreshold) {
                        consecutiveLoud++
                        if (consecutiveLoud >= 4) {
                            onRmsLevel(0f)
                            try { recorder?.stop() } catch (_: Exception) {}
                            try { recorder?.release() } catch (_: Exception) {}
                            recorder = null
                            if (isAlive()) onSpeechDetected()
                            return@Thread
                        }
                    } else {
                        consecutiveLoud = 0
                        noiseFloor = (noiseFloor * 0.94 + rms * 0.06).coerceIn(140.0, 2200.0)
                    }
                }
            } catch (_: SecurityException) {
                if (isAlive()) onStatusError("माइक permission चाहिए।")
            } catch (_: InterruptedException) {
            } catch (e: Exception) {
                if (isAlive()) onStatusError("Mic gate error: ${e.javaClass.simpleName}")
            } finally {
                if (sessionSeq.get() == mySession) onRmsLevel(0f)
                try { recorder?.stop() } catch (_: Exception) {}
                try { recorder?.release() } catch (_: Exception) {}
            }
        }.apply {
            name = "MeemoVadGate-$mySession"
            isDaemon = true
            start()
        }
        activeThread = thread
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

    private fun transcribeWithFallback(
        wavBytes: ByteArray,
        geminiKey: String,
        groqKey: String
    ): Result<String> {
        var lastErr = "Voice transcription unavailable"

        // Lane 1: Groq Whisper (ultra-fast, super accurate for Hindi/Hinglish!) if key exists
        if (groqKey.isNotBlank()) {
            val groqRes = transcribeWithGroqWhisper(wavBytes, groqKey)
            if (groqRes.isSuccess) return groqRes
            lastErr = groqRes.exceptionOrNull()?.message ?: lastErr
        }

        // Lane 2: Gemini Flash native audio with thinkingBudget=0 (fast, zero timeouts!)
        if (geminiKey.isNotBlank()) {
            val gemRes = transcribeWithGemini(wavBytes, geminiKey)
            if (gemRes.isSuccess) return gemRes
            lastErr = gemRes.exceptionOrNull()?.message ?: lastErr
        }

        return Result.failure(RuntimeException(lastErr))
    }

    private fun transcribeWithGemini(wavBytes: ByteArray, apiKey: String): Result<String> {
        val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        val instruction = "Transcribe ONLY clear human speech (Hindi, Hinglish, or English). Output NOTHING (empty string) if audio is only noise, breathing, music, fan sound, or silence. No quotes or explanations."
        // Fast model order: 2.5-flash-lite rarely 503s and responds in ~0.8s!
        val models = listOf("gemini-2.5-flash-lite", "gemini-2.0-flash", "gemini-2.5-flash", "gemini-flash-latest")
        var lastErr = "STT unavailable"

        for (model in models) {
            var conn: HttpURLConnection? = null
            try {
                val thinkingPart = if (model.startsWith("gemini-2.5")) {
                    ""","thinkingConfig":{"thinkingBudget":0}"""
                } else ""
                val payload = """{"contents":[{"parts":[{"text":"$instruction"},{"inline_data":{"mime_type":"audio/wav","data":"$b64"}}]}],"generationConfig":{"temperature":0.0,"maxOutputTokens":128$thinkingPart}}"""
                val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 7_000
                    readTimeout = 10_000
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

                when {
                    code in 200..299 -> {
                        val txt = CloudOpenAiCompatProvider.extractGeminiText(body).orEmpty().trim()
                        return Result.success(txt)
                    }
                    code == 401 || code == 403 -> {
                        return Result.failure(RuntimeException("Gemini key invalid (HTTP $code)"))
                    }
                    code == 404 || code == 429 || code in 500..599 -> {
                        lastErr = "STT $model HTTP $code"
                        continue // try next fast model!
                    }
                    else -> {
                        lastErr = "STT HTTP $code"
                        continue
                    }
                }
            } catch (e: Exception) {
                // SocketTimeoutException / SSLException / IOException -> try next model cleanly!
                lastErr = "STT ${e.javaClass.simpleName}"
                continue
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(RuntimeException(lastErr))
    }

    private fun transcribeWithGroqWhisper(wavBytes: ByteArray, apiKey: String): Result<String> {
        val boundary = "----MeemoAudio${System.currentTimeMillis()}"
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 7_000
                readTimeout = 12_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            DataOutputStream(conn.outputStream).use { out ->
                fun writeField(name: String, value: String) {
                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                    out.writeBytes("$value\r\n")
                }
                writeField("model", "whisper-large-v3-turbo")
                writeField("response_format", "json")
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\n")
                out.writeBytes("Content-Type: audio/wav\r\n\r\n")
                out.write(wavBytes)
                out.writeBytes("\r\n--$boundary--\r\n")
                out.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
            }.orEmpty()
            if (code in 200..299) {
                val txt = CloudOpenAiCompatProvider.extractJsonStringField(body, "text").orEmpty().trim()
                Result.success(txt)
            } else {
                Result.failure(RuntimeException("Groq STT HTTP $code"))
            }
        } catch (e: Exception) {
            Result.failure(RuntimeException("Groq STT ${e.javaClass.simpleName}"))
        } finally {
            conn?.disconnect()
        }
    }

    private fun cleanTranscript(raw: String): String {
        val t = raw.trim().trim('"', '\'', '`')
        if (t.equals("empty", true) || t.equals("none", true) || t.equals("silence", true) ||
            t.equals("[silence]", true) || t.equals("[noise]", true) || t.equals("...", true)
        ) {
            return ""
        }
        return t
    }
}
