package com.meemo.app.ai

/**
 * Provider-agnostic AI configuration and routing types for MEEMO Phase 3.
 * Never embeds provider API keys in source or APK resources.
 */
enum class AiMode(val label: String) {
    HYBRID("HYBRID"),
    CLOUD_ONLY("CLOUD"),
    LOCAL_ONLY("LOCAL")
}

enum class AiProviderPreset(
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val hint: String
) {
    GROQ(
        label = "GROQ",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.1-8b-instant",
        hint = "Free tier available (rate limited). Key from console.groq.com"
    ),
    OPENROUTER(
        label = "OPENROUTER",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "meta-llama/llama-3.2-3b-instruct:free",
        hint = "Free ':free' models available (quota limits apply)."
    ),
    GEMINI(
        label = "GEMINI",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        defaultModel = "gemini-2.0-flash",
        hint = "Google AI Studio OpenAI-compatible endpoint (free limits apply)."
    ),
    CUSTOM(
        label = "CUSTOM",
        defaultBaseUrl = "http://127.0.0.1:3000/v1",
        defaultModel = "default",
        hint = "Use any OpenAI-compatible server (e.g. your self-hosted freellmapi proxy)."
    )
}

data class AiConfig(
    val mode: AiMode = AiMode.HYBRID,
    val preset: AiProviderPreset = AiProviderPreset.GROQ,
    val baseUrl: String = AiProviderPreset.GROQ.defaultBaseUrl,
    val model: String = AiProviderPreset.GROQ.defaultModel,
    val apiKey: String = ""
) {
    val isCloudConfigured: Boolean
        get() = baseUrl.trim().isNotEmpty() && model.trim().isNotEmpty() &&
            (apiKey.trim().isNotEmpty() || preset == AiProviderPreset.CUSTOM)
}

data class AiMessage(
    val role: String, // "system" | "user" | "assistant"
    val content: String
)

sealed class AiResult {
    data class Success(
        val text: String,
        val sourceBadge: String // e.g. "CLOUD • GROQ", "LOCAL • DIAG"
    ) : AiResult()

    data class Fallback(
        val text: String,
        val sourceBadge: String,
        val reason: String
    ) : AiResult()
}
