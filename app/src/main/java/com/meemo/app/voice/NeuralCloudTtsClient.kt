package com.meemo.app.voice

import android.content.Context
import android.util.Base64
import com.meemo.app.ai.CloudOpenAiCompatProvider
import com.meemo.app.core.CloudTtsConfig
import com.meemo.app.core.CloudTtsProvider
import com.meemo.app.core.VoiceMood
import com.meemo.app.core.VoiceProsody
import com.meemo.app.data.SecureKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/**
 * Zero-dependency HTTPS client for ultra-natural human female neural voices:
 * - Gemini Native TTS (`gemini-2.5-flash-preview-tts`, free tier at aistudio.google.com, Leda/Aoede/Kore/Zephyr)
 * - ElevenLabs (`/v1/text-to-speech/{voiceId}`, Sarah)
 * - OpenAI-compatible (`/audio/speech`, nova/shimmer/Kokoro/XTTS)
 */
class NeuralCloudTtsClient(private val context: Context) {

    private val fileSlot = AtomicInteger(0)

    suspend fun synthesizeToTempFile(
        text: String,
        config: CloudTtsConfig,
        mood: VoiceMood
    ): Result<File> = withContext(Dispatchers.IO) {
        val cleanText = VoiceProsody.sanitizeForSpeech(text)
        if (cleanText.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Empty speech text"))
        when (config.provider) {
            CloudTtsProvider.GEMINI_TTS -> synthesizeGeminiWithRetry(cleanText, config, mood)
            CloudTtsProvider.ELEVENLABS -> synthesizeBinaryAudio(cleanText, config, mood, isElevenLabs = true)
            CloudTtsProvider.OPENAI_COMPAT -> synthesizeBinaryAudio(cleanText, config, mood, isElevenLabs = false)
            CloudTtsProvider.SYSTEM_HD -> Result.failure(IllegalStateException("Cloud TTS disabled"))
        }
    }

    private fun synthesizeGeminiWithRetry(
        text: String,
        config: CloudTtsConfig,
        mood: VoiceMood
    ): Result<File> {
        val first = synthesizeGemini(text, config, mood)
        if (first.isSuccess) return first
        val msg = first.exceptionOrNull()?.message.orEmpty()
        val retryable = msg.contains("503") || msg.contains("500") || msg.contains("502") ||
            msg.contains("504") || msg.contains("Timeout", true)
        if (retryable) {
            return synthesizeGemini(text, config, mood)
        }
        return first
    }

    private fun synthesizeGemini(
        text: String,
        config: CloudTtsConfig,
        mood: VoiceMood
    ): Result<File> {
        val cleanBase = config.baseUrl.trim().trimEnd('/').removeSuffix("/openai")
        val primaryModel = config.model.trim().ifEmpty { "gemini-2.5-flash-preview-tts" }
        val models = listOf(primaryModel, "gemini-2.5-flash-preview-tts").distinct()
        val voice = config.voiceId.trim().ifEmpty { "Leda" }
        val cleanKey = SecureKeyStore.sanitizeApiKey(config.apiKey)
        if (cleanKey.isEmpty()) {
            return Result.failure(RuntimeException("Gemini API key is empty"))
        }
        var lastError = "Leda TTS unavailable"

        for (model in models) {
            var conn: HttpURLConnection? = null
            try {
                val endpoint = "$cleanBase/models/$model:generateContent"
                val prompt = VoiceProsody.buildGeminiTtsPrompt(text, mood)
                val payload = """{"contents":[{"parts":[{"text":"${CloudOpenAiCompatProvider.escapeJson(prompt)}"}]}],"generationConfig":{"responseModalities":["AUDIO"],"speechConfig":{"voiceConfig":{"prebuiltVoiceConfig":{"voiceName":"${CloudOpenAiCompatProvider.escapeJson(voice)}"}}}}}"""

                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 9_000
                    readTimeout = 16_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("x-goog-api-key", cleanKey)
                }
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()

                if (code == 404) {
                    lastError = "$voice HTTP 404 ($model)"
                    continue
                }
                if (code !in 200..299) {
                    val detail = extractJsonErrorMessage(body)
                    val isBadKey = body.contains("API_KEY_INVALID", true) || code == 401 || code == 403
                    return Result.failure(
                        RuntimeException(
                            if (isBadKey) "API Key Invalid (HTTP $code): ${detail ?: "check key"}"
                            else "$voice HTTP $code${if (detail != null) ": $detail" else ""}"
                        )
                    )
                }

                val b64 = VoiceProsody.extractGeminiAudioBase64(body)
                    ?: return Result.failure(RuntimeException("No audio returned by $voice"))
                val rawAudio = Base64.decode(b64, Base64.DEFAULT)
                val sampleRate = VoiceProsody.extractSampleRateFromMime(body, 24_000)
                val wavBytes = VoiceProsody.pcm24kMonoToWav(rawAudio, sampleRate = sampleRate)
                val slot = (fileSlot.incrementAndGet() and 0x3)
                val outFile = File(context.cacheDir, "meemo_neural_reply_$slot.wav")
                outFile.writeBytes(wavBytes)
                return Result.success(outFile)
            } catch (e: Exception) {
                lastError = "$voice ${e.javaClass.simpleName}: ${e.message ?: "error"}"
            } finally {
                conn?.disconnect()
            }
        }
        return Result.failure(RuntimeException(lastError))
    }

    private fun synthesizeBinaryAudio(
        text: String,
        config: CloudTtsConfig,
        mood: VoiceMood,
        isElevenLabs: Boolean
    ): Result<File> {
        var conn: HttpURLConnection? = null
        return try {
            val cleanBase = config.baseUrl.trim().trimEnd('/')
            val (endpoint, payload, authHeaderName, authHeaderVal) = if (isElevenLabs) {
                val stability = when (mood) {
                    VoiceMood.ENERGETIC -> 0.42
                    VoiceMood.SOFT_WARM -> 0.50
                    VoiceMood.GENTLE_CARE -> 0.62
                    VoiceMood.SCI_FI -> 0.78
                }
                val style = when (mood) {
                    VoiceMood.ENERGETIC -> 0.45
                    VoiceMood.SOFT_WARM -> 0.30
                    VoiceMood.GENTLE_CARE -> 0.22
                    VoiceMood.SCI_FI -> 0.05
                }
                val body = """{"text":"${CloudOpenAiCompatProvider.escapeJson(text)}","model_id":"${CloudOpenAiCompatProvider.escapeJson(config.model)}","voice_settings":{"stability":$stability,"similarity_boost":0.82,"style":$style,"use_speaker_boost":true}}"""
                Quad(
                    "$cleanBase/text-to-speech/${config.voiceId.trim()}",
                    body,
                    "xi-api-key",
                    config.apiKey.trim()
                )
            } else {
                val speed = mood.rate.coerceIn(0.7f, 1.3f)
                val body = """{"model":"${CloudOpenAiCompatProvider.escapeJson(config.model)}","voice":"${CloudOpenAiCompatProvider.escapeJson(config.voiceId)}","input":"${CloudOpenAiCompatProvider.escapeJson(text)}","speed":$speed,"response_format":"mp3"}"""
                Quad(
                    if (cleanBase.endsWith("/audio/speech")) cleanBase else "$cleanBase/audio/speech",
                    body,
                    "Authorization",
                    if (config.apiKey.isNotBlank()) "Bearer ${config.apiKey.trim()}" else ""
                )
            }

            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "audio/mpeg")
                if (authHeaderVal.isNotEmpty()) {
                    setRequestProperty(authHeaderName, authHeaderVal)
                }
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code !in 200..299) {
                return Result.failure(RuntimeException("Neural TTS HTTP $code"))
            }

            val slot = (fileSlot.incrementAndGet() and 0x3)
            val outFile = File(context.cacheDir, "meemo_neural_reply_$slot.mp3")
            conn.inputStream.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
            if (outFile.length() < 256L) {
                return Result.failure(RuntimeException("Empty audio returned"))
            }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun extractJsonErrorMessage(json: String): String? {
        val key = "\"message\""
        val idx = json.indexOf(key)
        if (idx < 0) return null
        var i = idx + key.length
        while (i < json.length && (json[i] == ' ' || json[i] == ':' || json[i] == '\n' || json[i] == '\t')) i++
        if (i >= json.length || json[i] != '"') return null
        i++
        val end = json.indexOf('"', i)
        if (end <= i) return null
        return json.substring(i, end).take(90)
    }

    private data class Quad(val url: String, val body: String, val headerName: String, val headerVal: String)
}
