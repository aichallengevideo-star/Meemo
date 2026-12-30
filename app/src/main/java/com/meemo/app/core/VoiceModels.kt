package com.meemo.app.core

import java.util.Locale

/**
 * Curated voice personality presets tuned for expressive, soft, energetic delivery.
 * Avoids extreme pitch values that cause metallic/chipmunk distortion.
 */
enum class VoiceMood(
    val label: String,
    val rate: Float,
    val pitch: Float,
    val sentencePauseMs: Long,
    val clausePauseMs: Long,
    val stylePrompt: String,
    val sampleLine: String
) {
    SOFT_WARM(
        label = "SOFT & WARM",
        rate = 0.96f,
        pitch = 1.07f,
        sentencePauseMs = 170L,
        clausePauseMs = 85L,
        stylePrompt = "Speak in a soft, sweet, warm, affectionate, natural human female voice with gentle smile and caring emotion",
        sampleLine = "Hey! It's so lovely to hear you today. Tell me, how's your day going?"
    ),
    ENERGETIC(
        label = "ENERGETIC",
        rate = 1.08f,
        pitch = 1.11f,
        sentencePauseMs = 120L,
        clausePauseMs = 60L,
        stylePrompt = "Speak in a bright, energetic, cheerful, playful, youthful natural human female voice full of warmth",
        sampleLine = "Hey there! Energy is high and systems are glowing. Let's build something awesome together!"
    ),
    GENTLE_CARE(
        label = "GENTLE CARE",
        rate = 0.90f,
        pitch = 1.03f,
        sentencePauseMs = 220L,
        clausePauseMs = 110L,
        stylePrompt = "Speak softly, slowly, calmly, and tenderly like a caring, comforting natural human female companion",
        sampleLine = "Take a deep breath and relax for a moment. I'm right here with you whenever you're ready."
    ),
    SCI_FI(
        label = "SCI-FI",
        rate = 1.02f,
        pitch = 1.15f,
        sentencePauseMs = 140L,
        clausePauseMs = 70L,
        stylePrompt = "Speak in a crisp, clear, gently futuristic yet warm female assistant voice",
        sampleLine = "MEEMO neural core online. All telemetry and voice channels are nominal."
    )
}

enum class CloudTtsProvider(
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val defaultVoiceId: String,
    val hint: String
) {
    SYSTEM_HD(
        label = "PHONE HD",
        defaultBaseUrl = "",
        defaultModel = "",
        defaultVoiceId = "",
        hint = "Built-in Android TTS (sounds slightly robotic). Switch to Gemini/ElevenLabs for real human voice."
    ),
    GEMINI_TTS(
        label = "GEMINI (FREE)",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-2.5-flash-preview-tts",
        defaultVoiceId = "Leda",
        hint = "Primary human female voice 'Leda' (soft & youthful) — supports Hindi & English naturally!"
    ),
    ELEVENLABS(
        label = "ELEVENLABS",
        defaultBaseUrl = "https://api.elevenlabs.io/v1",
        defaultModel = "eleven_multilingual_v2",
        defaultVoiceId = "EXAVITQu4vr4xnSDxMaL",
        hint = "Ultra-natural warm & expressive female voice 'Sarah' (free tier ~10k chars/mo)."
    ),
    OPENAI_COMPAT(
        label = "OPENAI / KOKORO",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "tts-1",
        defaultVoiceId = "nova",
        hint = "Works with OpenAI TTS ('nova'/'shimmer') or self-hosted Kokoro / XTTS."
    )
}

data class GeminiFemaleVoice(val id: String, val label: String)

val GEMINI_FEMALE_VOICES = listOf(
    GeminiFemaleVoice("Leda", "Leda • Primary (Soft)"),
    GeminiFemaleVoice("Aoede", "Aoede • Sweet"),
    GeminiFemaleVoice("Kore", "Kore • Warm"),
    GeminiFemaleVoice("Zephyr", "Zephyr • Energetic")
)

data class CloudTtsConfig(
    val provider: CloudTtsProvider = CloudTtsProvider.GEMINI_TTS,
    val baseUrl: String = CloudTtsProvider.GEMINI_TTS.defaultBaseUrl,
    val model: String = CloudTtsProvider.GEMINI_TTS.defaultModel,
    val voiceId: String = "Leda",
    val apiKey: String = ""
) {
    val isCloudActive: Boolean
        get() = provider != CloudTtsProvider.SYSTEM_HD &&
            baseUrl.isNotBlank() &&
            voiceId.isNotBlank() &&
            (apiKey.isNotBlank() || baseUrl.contains("127.0.0.1") || baseUrl.contains("localhost"))
}

/**
 * Pure-Kotlin prosody, voice ranking, Gemini audio extraction & WAV helpers (unit-testable on JVM).
 */
object VoiceProsody {
    private val knownSoftFemaleTokens = listOf(
        "hia", "hic", "hif", "ena", "ene", "sfg", "tpf", "tpc", "iob", "iog",
        "female", "woman", "sarah", "aria", "nova", "ava", "emma", "maya", "aoede", "leda", "kore", "zephyr"
    )
    private val knownLikelyMaleTokens = listOf(
        "hib", "hid", "hie", "enb", "end", "sfb", "tpd", "male", "man", "rishi", "daniel", "guy"
    )

    data class SpeechChunk(val text: String, val pauseAfterMs: Long)

    fun splitIntoExpressiveChunks(
        raw: String,
        sentencePauseMs: Long = 170L,
        clausePauseMs: Long = 85L
    ): List<SpeechChunk> {
        val cleaned = raw
            .replace(Regex("[*_`#~]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return emptyList()

        val result = mutableListOf<SpeechChunk>()
        val sentenceParts = cleaned.split(Regex("(?<=[.!?])\\s+"))
        for ((sIdx, sentence) in sentenceParts.withIndex()) {
            val sTrim = sentence.trim()
            if (sTrim.isEmpty()) continue
            if (sTrim.length <= 90) {
                val pause = if (sIdx < sentenceParts.lastIndex) sentencePauseMs else 0L
                result.add(SpeechChunk(sTrim, pause))
            } else {
                val clauses = sTrim.split(Regex("(?<=[,;:])\\s+"))
                for ((cIdx, clause) in clauses.withIndex()) {
                    val cTrim = clause.trim()
                    if (cTrim.isEmpty()) continue
                    val pause = when {
                        cIdx < clauses.lastIndex -> clausePauseMs
                        sIdx < sentenceParts.lastIndex -> sentencePauseMs
                        else -> 0L
                    }
                    result.add(SpeechChunk(cTrim, pause))
                }
            }
        }
        return result
    }

    /**
     * Gemini dedicated TTS models (`-tts`) strictly expect a clean transcript only!
     * Sending meta-instructions like "Speak softly..." triggers HTTP 400
     * ("Model tried to generate text, but it should only be used for TTS").
     */
    fun buildGeminiTtsPrompt(text: String, mood: VoiceMood): String {
        return sanitizeForSpeech(text)
    }

    /**
     * Strips action tags, markdown symbols, raw URLs, and excess whitespace so neural/offline
     * TTS reads replies naturally like a human companion.
     */
    fun sanitizeForSpeech(raw: String): String {
        return raw
            .replace(Regex("\\[\\[ACTION:[^\\]]*\\]\\]"), "")
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*_`#~|<>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Extracts base64 audio bytes from Gemini `inlineData.data` or `inline_data.data` JSON response.
     */
    fun extractGeminiAudioBase64(json: String): String? {
        val inlineIdx = listOf(json.indexOf("\"inlineData\""), json.indexOf("\"inline_data\""))
            .filter { it >= 0 }
            .minOrNull() ?: return null
        val dataKey = "\"data\""
        val keyIdx = json.indexOf(dataKey, inlineIdx)
        if (keyIdx < 0) return null
        var i = keyIdx + dataKey.length
        while (i < json.length && (json[i] == ' ' || json[i] == ':' || json[i] == '\n' || json[i] == '\r' || json[i] == '\t')) {
            i++
        }
        if (i >= json.length || json[i] != '"') return null
        i++
        val endIdx = json.indexOf('"', i)
        if (endIdx <= i) return null
        return json.substring(i, endIdx)
    }

    /**
     * Parses PCM sample rate from Gemini mimeType like `audio/L16;codec=pcm;rate=24000`.
     */
    fun extractSampleRateFromMime(json: String, fallbackRate: Int = 24_000): Int {
        val m = Regex("rate=(\\d{4,6})").find(json)
        val parsed = m?.groupValues?.get(1)?.toIntOrNull()
        return if (parsed != null && parsed in 8000..48000) parsed else fallbackRate
    }

    /**
     * Wraps raw signed 16-bit LE mono PCM (24 kHz) in a standard 44-byte RIFF/WAV header
     * so Android MediaPlayer plays it cleanly. Leaves data untouched if already a WAV container.
     */
    fun pcm24kMonoToWav(audioBytes: ByteArray, sampleRate: Int = 24_000): ByteArray {
        if (audioBytes.size >= 4 &&
            audioBytes[0] == 'R'.code.toByte() &&
            audioBytes[1] == 'I'.code.toByte() &&
            audioBytes[2] == 'F'.code.toByte() &&
            audioBytes[3] == 'F'.code.toByte()
        ) {
            return audioBytes
        }
        val channels = 1
        val bitsPerSample = 16
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val dataSize = audioBytes.size
        val chunkSize = 36 + dataSize

        val out = ByteArray(44 + dataSize)
        fun writeAscii(offset: Int, s: String) {
            for (k in s.indices) out[offset + k] = s[k].code.toByte()
        }
        fun writeIntLE(offset: Int, v: Int) {
            out[offset] = (v and 0xFF).toByte()
            out[offset + 1] = ((v shr 8) and 0xFF).toByte()
            out[offset + 2] = ((v shr 16) and 0xFF).toByte()
            out[offset + 3] = ((v shr 24) and 0xFF).toByte()
        }
        fun writeShortLE(offset: Int, v: Int) {
            out[offset] = (v and 0xFF).toByte()
            out[offset + 1] = ((v shr 8) and 0xFF).toByte()
        }

        writeAscii(0, "RIFF")
        writeIntLE(4, chunkSize)
        writeAscii(8, "WAVE")
        writeAscii(12, "fmt ")
        writeIntLE(16, 16)
        writeShortLE(20, 1) // PCM
        writeShortLE(22, channels)
        writeIntLE(24, sampleRate)
        writeIntLE(28, byteRate)
        writeShortLE(32, blockAlign)
        writeShortLE(34, bitsPerSample)
        writeAscii(36, "data")
        writeIntLE(40, dataSize)
        System.arraycopy(audioBytes, 0, out, 44, dataSize)
        return out
    }

    fun scoreVoice(
        name: String,
        localeTag: String,
        quality: Int,
        isNetwork: Boolean,
        features: Set<String> = emptySet()
    ): Int {
        var score = 0
        val n = name.lowercase(Locale.ENGLISH)
        val loc = localeTag.lowercase(Locale.ENGLISH)
        val featText = features.joinToString(" ").lowercase(Locale.ENGLISH)

        score += when {
            quality >= 500 -> 100
            quality >= 400 -> 85
            quality >= 300 -> 50
            else -> 10
        }
        if (n.contains("network") || isNetwork) score += 28
        score += when {
            loc.startsWith("hi-in") -> 38
            loc.startsWith("en-in") -> 32
            loc.startsWith("en-us") -> 22
            loc.startsWith("en-gb") -> 16
            else -> 0
        }

        // Strongly prioritize FEMALE voices over male voices!
        val isFemale = featText.contains("female") || knownSoftFemaleTokens.any { n.contains("-$it") || n.contains(it) }
        val isMale = (featText.contains("male") && !featText.contains("female")) ||
            knownLikelyMaleTokens.any { n.contains("-$it") }
        if (isFemale) score += 90
        if (isMale && !isFemale) score -= 110
        return score
    }
}
