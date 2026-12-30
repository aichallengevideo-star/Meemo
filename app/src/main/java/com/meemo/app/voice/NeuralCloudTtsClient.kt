package com.meemo.app.voice

import android.content.Context
import android.util.Base64
import com.meemo.app.ai.CloudOpenAiCompatProvider
import com.meemo.app.core.CloudTtsConfig
import com.meemo.app.core.CloudTtsProvider
import com.meemo.app.core.VoiceMood
import com.meemo.app.core.VoiceProsody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Zero-dependency HTTPS client for ultra-natural human female neural voices:
 * - Gemini Native TTS (`gemini-2.5-flash-preview-tts`, free tier at aistudio.google.com, Aoede/Leda/Kore/Zephyr)
 * - ElevenLabs (`/v1/text-to-speech/{voiceId}`, Sarah)
 * - OpenAI-compatible (`/audio/speech`, nova/shimmer/Kokoro/XTTS)
 */
class NeuralCloudTtsClient(private val context: Context) {

    suspend fun synthesizeToTempFile(
        text: String,
        config: CloudTtsConfig,
        mood: VoiceMood
    ): Result<File> = withContext(Dispatchers.IO) {
        when (config.provider) {
            CloudTtsProvider.GEMINI_TTS -> synthesizeGemini(text, config, mood)
            CloudTtsProvider.ELEVENLABS -> synthesizeBinaryAudio(text, config, mood, isElevenLabs = true)
            CloudTtsProvider.OPENAI_COMPAT -> synthesizeBinaryAudio(text, config, mood, isElevenLabs = false)
            CloudTtsProvider.SYSTEM_HD -> Result.failure(IllegalStateException("Cloud TTS disabled"))
        }
    }

    private fun synthesizeGemini(
        text: String,
        config: CloudTtsConfig,
        mood: VoiceMood
    ): Result<File> {
        val primaryModel = config.model.trim().ifEmpty { "gemini-2.5-flash-preview-tts" }
        val candidates = listOf(primaryModel, "gemini-2.5-flash-tts", "gemini-2.5-flash-preview-tts").distinct()
        var lastError: String = "Gemini TTS failed"

        for (model in candidates) {
            var conn: HttpURLConnection? = null
            try {
                val cleanBase = config.baseUrl.trim().trimEnd('/').removeSuffix("/openai")
                val voice = config.voiceId.trim().ifEmpty { "Leda" }
                val endpoint = "$cleanBase/models/$model:generateContent"

                val prompt = VoiceProsody.buildGeminiTtsPrompt(text, mood)
                val payload = """{"contents":[{"parts":[{"text":"${CloudOpenAiCompatProvider.escapeJson(prompt)}"}]}],"generationConfig":{"responseModalities":["AUDIO"],"speechConfig":{"voiceConfig":{"prebuiltVoiceConfig":{"voiceName":"${CloudOpenAiCompatProvider.escapeJson(voice)}"}}}}}"""

                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12_000
                    readTimeout = 25_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("x-goog-api-key", config.apiKey.trim())
                }
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()

                if (code == 404) {
                    lastError = "Gemini TTS model $model returned 404"
                    continue
                }
                if (code !in 200..299) {
                    val detail = extractJsonErrorMessage(body)
                    return Result.failure(RuntimeException("Leda HTTP $code${if (detail != null) ": $detail" else ""}"))
                }

                val b64 = VoiceProsody.extractGeminiAudioBase64(body)
                    ?: return Result.failure(RuntimeException("No audio returned by Leda TTS"))
                val rawAudio = Base64.decode(b64, Base64.DEFAULT)
                val wavBytes = VoiceProsody.pcm24kMonoToWav(rawAudio, sampleRate = 24_000)
                val outFile = File(context.cacheDir, "meemo_neural_reply.wav")
                outFile.writeBytes(wavBytes)
                return Result.success(outFile)
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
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

            val outFile = File(context.cacheDir, "meemo_neural_reply.mp3")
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
