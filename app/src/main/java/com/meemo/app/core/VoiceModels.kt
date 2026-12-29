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
    val sampleLine: String
) {
    SOFT_WARM(
        label = "SOFT & WARM",
        rate = 0.96f,
        pitch = 1.07f,
        sentencePauseMs = 170L,
        clausePauseMs = 85L,
        sampleLine = "Hey! It's so lovely to hear you today. Tell me, how's your day going?"
    ),
    ENERGETIC(
        label = "ENERGETIC",
        rate = 1.08f,
        pitch = 1.11f,
        sentencePauseMs = 120L,
        clausePauseMs = 60L,
        sampleLine = "Hey there! Energy is high and systems are glowing. Let's build something awesome together!"
    ),
    GENTLE_CARE(
        label = "GENTLE CARE",
        rate = 0.90f,
        pitch = 1.03f,
        sentencePauseMs = 220L,
        clausePauseMs = 110L,
        sampleLine = "Take a deep breath and relax for a moment. I'm right here with you whenever you're ready."
    ),
    SCI_FI(
        label = "SCI-FI",
        rate = 1.02f,
        pitch = 1.15f,
        sentencePauseMs = 140L,
        clausePauseMs = 70L,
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
        hint = "Free built-in Google/Android neural HD voice with natural pause pacing."
    ),
    ELEVENLABS(
        label = "ELEVENLABS",
        defaultBaseUrl = "https://api.elevenlabs.io/v1",
        defaultModel = "eleven_multilingual_v2",
        defaultVoiceId = "EXAVITQu4vr4xnSDxMaL", // Sarah — soft, warm, expressive female voice
        hint = "Ultra-natural warm & expressive voices (free tier ~10k chars/mo)."
    ),
    OPENAI_COMPAT(
        label = "OPENAI / KOKORO",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "tts-1",
        defaultVoiceId = "nova", // Bright, energetic, warm female voice
        hint = "Works with OpenAI TTS ('nova'/'shimmer') or self-hosted Kokoro / XTTS."
    )
}

data class CloudTtsConfig(
    val provider: CloudTtsProvider = CloudTtsProvider.SYSTEM_HD,
    val baseUrl: String = CloudTtsProvider.ELEVENLABS.defaultBaseUrl,
    val model: String = CloudTtsProvider.ELEVENLABS.defaultModel,
    val voiceId: String = CloudTtsProvider.ELEVENLABS.defaultVoiceId,
    val apiKey: String = ""
) {
    val isCloudActive: Boolean
        get() = provider != CloudTtsProvider.SYSTEM_HD &&
            baseUrl.isNotBlank() &&
            voiceId.isNotBlank() &&
            (apiKey.isNotBlank() || baseUrl.contains("127.0.0.1") || baseUrl.contains("localhost"))
}

/**
 * Pure-Kotlin prosody & voice scoring helpers (unit-testable on JVM).
 */
object VoiceProsody {
    private val knownSoftFemaleTokens = listOf(
        "ena", "enc", "end", "ene", "hia", "hic", "hid",
        "sfg", "tpf", "tpc", "tpd", "iob", "iog",
        "female", "woman", "sarah", "aria", "nova", "ava", "emma", "maya", "ananya", "kajal"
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
     * Higher score = warmer, higher-quality neural English/Hindi voice.
     * Prioritizes HD/VeryHigh quality over legacy robotic offline voices!
     */
    fun scoreVoice(name: String, localeTag: String, quality: Int, isNetwork: Boolean): Int {
        var score = 0
        val n = name.lowercase(Locale.ENGLISH)
        val loc = localeTag.lowercase(Locale.ENGLISH)

        // Quality is the #1 factor separating natural neural TTS from metallic robotic TTS
        score += when {
            quality >= 500 -> 100
            quality >= 400 -> 85
            quality >= 300 -> 50
            else -> 10
        }

        // Google neural network voices ("-network") generally sound far warmer & smoother than "-local"
        if (n.contains("network") || isNetwork) score += 28

        // Accent preference for natural Hinglish/Indian English + soft US English
        score += when {
            loc.startsWith("en-in") -> 32
            loc.startsWith("hi-in") -> 30
            loc.startsWith("en-us") -> 24
            loc.startsWith("en-gb") -> 18
            else -> 0
        }

        // Soft female voice token hints
        if (knownSoftFemaleTokens.any { n.contains(it) }) score += 22
        if (n.contains("male") && !n.contains("female")) score -= 25

        return score
    }
}
