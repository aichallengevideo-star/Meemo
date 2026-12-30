package com.meemo.app.ai

import com.meemo.app.core.DeviceTelemetry
import com.meemo.app.core.LocalAssistantEngine
import java.util.Locale

/**
 * Phase 3 Hybrid AI Router (PRD §7).
 * - Answers real-time hardware/clock queries immediately on-device (free, fast, works offline).
 * - Routes open-ended prompts to the user-configured Cloud OpenAI-compatible provider when enabled.
 * - Falls back gracefully to LocalAiProvider if offline, unconfigured, or rate-limited (HTTP 429).
 */
class AiRouter(
    private val cloudProvider: AiProvider = CloudOpenAiCompatProvider(),
    private val localProvider: AiProvider = LocalAiProvider()
) {
    suspend fun route(
        userPrompt: String,
        history: List<AiMessage>,
        preferredName: String,
        telemetry: DeviceTelemetry,
        config: AiConfig,
        isNetworkAvailable: Boolean,
        memoriesBlock: String = ""
    ): AiResult {
        val isLocalCommand = isInstantLocalQuery(userPrompt)

        if (config.mode == AiMode.LOCAL_ONLY || (config.mode == AiMode.HYBRID && isLocalCommand)) {
            return localProvider.generate(userPrompt, history, preferredName, telemetry, config, memoriesBlock)
        }

        val isLocalLoopback = isLocalLoopbackUrl(config.baseUrl)
        if (!isNetworkAvailable && !isLocalLoopback) {
            val fallbackText = LocalAssistantEngine.respond(userPrompt, preferredName, telemetry)
            return AiResult.Fallback(
                text = fallbackText,
                sourceBadge = "OFFLINE • LOCAL",
                reason = "No internet connection. Using local fallback."
            )
        }

        if (!config.isCloudConfigured) {
            val namePart = if (preferredName.isNotBlank()) ", $preferredName" else ""
            val fallbackText = if (isLocalCommand) {
                LocalAssistantEngine.respond(userPrompt, preferredName, telemetry)
            } else {
                "I heard you$namePart. To unlock full AI conversations, add your free API key or self-hosted endpoint in Setup → AI Brain."
            }
            return AiResult.Fallback(
                text = fallbackText,
                sourceBadge = "LOCAL • SETUP",
                reason = "Cloud AI key/endpoint not configured yet."
            )
        }

        return when (val result = cloudProvider.generate(userPrompt, history, preferredName, telemetry, config, memoriesBlock)) {
            is AiResult.Success -> result
            is AiResult.Fallback -> {
                val localReply = LocalAssistantEngine.respond(userPrompt, preferredName, telemetry)
                AiResult.Fallback(
                    text = localReply,
                    sourceBadge = "LOCAL • FALLBACK",
                    reason = result.reason
                )
            }
        }
    }

    companion object {
        fun isLocalLoopbackUrl(url: String): Boolean {
            val u = url.trim().lowercase(Locale.ENGLISH)
            return u.startsWith("http://127.0.0.1") ||
                u.startsWith("http://localhost") ||
                u.startsWith("http://10.0.2.2") ||
                u.startsWith("https://127.0.0.1") ||
                u.startsWith("https://localhost")
        }

        fun isInstantLocalQuery(prompt: String): Boolean {
            val q = prompt.trim().lowercase(Locale.ENGLISH)
            val asciiWords = listOf(
                "ram", "rom", "storage", "disk space", "cpu", "processor",
                "battery", "charge", "charging", "temp", "temperature", "uptime", "system status",
                "what time", "time now", "kitne baje", "what date", "today's date"
            )
            val devanagariWords = listOf(
                "कितना समय", "समय", "बजे", "टाइम", "तारीख", "आज क्या",
                "रैम", "स्टोरेज", "बैटरी", "प्रोसेसर", "स्टेटस"
            )
            val asciiMatch = asciiWords.any { kw ->
                val escaped = Regex.escape(kw)
                Regex("(^|[^a-z0-9])$escaped([^a-z0-9]|$)").containsMatchIn(q)
            }
            return asciiMatch || devanagariWords.any { q.contains(it) }
        }
    }
}
