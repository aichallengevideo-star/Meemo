package com.meemo.app

import com.meemo.app.ai.AiConfig
import com.meemo.app.ai.AiMessage
import com.meemo.app.ai.AiMode
import com.meemo.app.ai.AiProvider
import com.meemo.app.ai.AiProviderPreset
import com.meemo.app.ai.AiResult
import com.meemo.app.ai.AiRouter
import com.meemo.app.ai.CloudOpenAiCompatProvider
import com.meemo.app.core.DeviceTelemetry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3Test {

    private val sampleTelemetry = DeviceTelemetry(
        ramUsedBytes = 5L * 1024L * 1024L * 1024L,
        ramTotalBytes = 8L * 1024L * 1024L * 1024L,
        romUsedBytes = 70L * 1024L * 1024L * 1024L,
        romTotalBytes = 105L * 1024L * 1024L * 1024L,
        cpuPercent = 18,
        cpuCores = 8,
        processorLabel = "MT6878",
        batteryPercent = 65,
        batteryCharging = true
    )

    @Test
    fun jsonHelpers_roundTripEscapedContent() {
        val req = CloudOpenAiCompatProvider.buildRequestJson(
            model = "test-model",
            messages = listOf(AiMessage("user", "Hello \"Sanjay\"\nLine 2"))
        )
        assertTrue(req.contains("\\\"Sanjay\\\"\\nLine 2"))

        val fakeResponse = """{"choices":[{"message":{"role":"assistant","content":"Hi Sanjay!\nAll good."}}]}"""
        assertEquals("Hi Sanjay!\nAll good.", CloudOpenAiCompatProvider.extractAssistantContent(fakeResponse))
    }

    @Test
    fun router_hardwareQueryAlwaysUsesLocalInHybridMode() = runBlocking {
        var cloudCalled = false
        val fakeCloud = object : AiProvider {
            override val id = "fake"
            override suspend fun generate(
                userPrompt: String,
                history: List<AiMessage>,
                preferredName: String,
                telemetry: DeviceTelemetry,
                config: AiConfig,
                memoriesBlock: String
            ): AiResult {
                cloudCalled = true
                return AiResult.Success("cloud", "CLOUD")
            }
        }
        val router = AiRouter(cloudProvider = fakeCloud)
        val result = router.route(
            userPrompt = "RAM kitna free hai?",
            history = emptyList(),
            preferredName = "Sanjay",
            telemetry = sampleTelemetry,
            config = AiConfig(mode = AiMode.HYBRID, apiKey = "dummy"),
            isNetworkAvailable = true
        )
        assertTrue(!cloudCalled)
        assertTrue(result is AiResult.Success)
        assertTrue((result as AiResult.Success).text.contains("5.0 GB"))
    }

    @Test
    fun router_offlineFallsBackGracefully() = runBlocking {
        val router = AiRouter()
        val result = router.route(
            userPrompt = "Tell me a story",
            history = emptyList(),
            preferredName = "Sanjay",
            telemetry = sampleTelemetry,
            config = AiConfig(mode = AiMode.HYBRID, preset = AiProviderPreset.GROQ, apiKey = "dummy"),
            isNetworkAvailable = false
        )
        assertTrue(result is AiResult.Fallback)
        assertEquals("OFFLINE • LOCAL", (result as AiResult.Fallback).sourceBadge)
    }

    @Test
    fun router_unconfiguredCloudPromptsSetup() = runBlocking {
        val router = AiRouter()
        val result = router.route(
            userPrompt = "Explain black holes",
            history = emptyList(),
            preferredName = "Sanjay",
            telemetry = sampleTelemetry,
            config = AiConfig(mode = AiMode.HYBRID, preset = AiProviderPreset.GROQ, apiKey = ""),
            isNetworkAvailable = true
        )
        assertTrue(result is AiResult.Fallback)
        val txt = (result as AiResult.Fallback).text
        assertTrue(txt.contains("AI Brain") || txt.contains("Gemini") || txt.contains("API key"))
    }
}
