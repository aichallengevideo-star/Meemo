package com.meemo.app.voice

import android.content.Context
import com.meemo.app.ai.CloudOpenAiCompatProvider
import com.meemo.app.core.CloudTtsConfig
import com.meemo.app.core.CloudTtsProvider
import com.meemo.app.core.VoiceMood
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Zero-dependency HTTPS client for optional studio-quality neural TTS:
 * - ElevenLabs (`/v1/text-to-speech/{voiceId}`) for soft, warm, expressive human-like voices
 * - OpenAI-compatible (`/audio/speech`) for OpenAI (`nova`/`shimmer`), Kokoro, or local XTTS
 */
class NeuralCloudTtsClient(private val context: Context) {

    suspend fun synthesizeToTempFile(
        text: String,
        config: CloudTtsConfig,
        mood: VoiceMood
    ): Result<File> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val cleanBase = config.baseUrl.trim().trimEnd('/')
            val (endpoint, payload, authHeaderName, authHeaderVal) = when (config.provider) {
                CloudTtsProvider.ELEVENLABS -> {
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
                }
                CloudTtsProvider.OPENAI_COMPAT -> {
                    val speed = mood.rate.coerceIn(0.7f, 1.3f)
                    val body = """{"model":"${CloudOpenAiCompatProvider.escapeJson(config.model)}","voice":"${CloudOpenAiCompatProvider.escapeJson(config.voiceId)}","input":"${CloudOpenAiCompatProvider.escapeJson(text)}","speed":$speed,"response_format":"mp3"}"""
                    Quad(
                        if (cleanBase.endsWith("/audio/speech")) cleanBase else "$cleanBase/audio/speech",
                        body,
                        "Authorization",
                        if (config.apiKey.isNotBlank()) "Bearer ${config.apiKey.trim()}" else ""
                    )
                }
                CloudTtsProvider.SYSTEM_HD -> {
                    return@withContext Result.failure(IllegalStateException("Cloud TTS disabled"))
                }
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
                return@withContext Result.failure(RuntimeException("Neural TTS HTTP $code"))
            }

            val outFile = File(context.cacheDir, "meemo_neural_reply.mp3")
            conn.inputStream.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (outFile.length() < 256L) {
                return@withContext Result.failure(RuntimeException("Empty audio returned"))
            }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private data class Quad(val url: String, val body: String, val headerName: String, val headerVal: String)
}
