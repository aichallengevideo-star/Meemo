package com.meemo.app.ai

import com.meemo.app.core.DeviceTelemetry
import com.meemo.app.core.LocalAssistantEngine

/**
 * Instant offline provider handling device telemetry queries, greetings, and fallback notices.
 */
class LocalAiProvider : AiProvider {
    override val id: String = "local_basic"

    override suspend fun generate(
        userPrompt: String,
        history: List<AiMessage>,
        preferredName: String,
        telemetry: DeviceTelemetry,
        config: AiConfig,
        memoriesBlock: String
    ): AiResult {
        val text = LocalAssistantEngine.respond(
            userText = userPrompt,
            preferredName = preferredName,
            telemetry = telemetry
        )
        return AiResult.Success(text = text, sourceBadge = "LOCAL • DIAG")
    }
}

/**
 * Placeholder interface for optional future on-device quantized LLM (e.g., MediaPipe / llama.cpp).
 * Intentionally disabled by default per PRD §7 & §9 so no large model is auto-downloaded.
 */
class OptionalOnDeviceLlmProvider : AiProvider {
    override val id: String = "on_device_llm_stub"
    val isModelInstalled: Boolean = false

    override suspend fun generate(
        userPrompt: String,
        history: List<AiMessage>,
        preferredName: String,
        telemetry: DeviceTelemetry,
        config: AiConfig,
        memoriesBlock: String
    ): AiResult {
        return AiResult.Fallback(
            text = "On-device local LLM isn't installed yet (optional future download).",
            sourceBadge = "LOCAL LLM",
            reason = "No quantized model downloaded."
        )
    }
}
