package com.meemo.app.ai

import com.meemo.app.core.DeviceTelemetry

/**
 * Common interface for cloud, local basic, and optional future on-device LLM providers.
 */
interface AiProvider {
    val id: String
    suspend fun generate(
        userPrompt: String,
        history: List<AiMessage>,
        preferredName: String,
        telemetry: DeviceTelemetry,
        config: AiConfig,
        memoriesBlock: String = ""
    ): AiResult
}
