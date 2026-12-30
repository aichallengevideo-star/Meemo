package com.meemo.app.core

import com.meemo.app.ai.AiConfig
import com.meemo.app.data.MemoryEntry
import com.meemo.app.ui.hud.ApiKeyDialogState

/**
 * High-level visual and session states of the MEEMO companion.
 * Each state maps deterministically to orb color balance, rotation speed, and status badge.
 */
enum class AssistantState(val badgeLabel: String, val captionHint: String) {
    BOOT("BOOTING", "Initializing MEEMO diagnostics..."),
    IDLE("STANDBY", "Tap Mic for hands-free conversation or open Chat."),
    LISTENING("LISTENING", "Listening continuously — speak naturally."),
    THINKING("THINKING", "Routing response..."),
    SPEAKING("SPEAKING", "Speaking — tap Stop or Pause anytime."),
    PAUSED("PAUSED", "Paused. Microphone & voice released."),
    OFFLINE("OFFLINE", "Offline fallback active. Local diagnostics ready.")
}

data class HudUiState(
    val isLoadingPrefs: Boolean = true,
    val preferredName: String = "",
    val hasCompletedOnboarding: Boolean = false,
    val assistantState: AssistantState = AssistantState.BOOT,
    val isMuted: Boolean = false,
    val isReducedMotion: Boolean = false,
    val isSessionEnded: Boolean = false,
    val clockText: String = "00:00",
    val dateNumber: String = "01",
    val monthLabel: String = "DEC",
    val dayOfWeekLabel: String = "WED",
    val statusNotice: String? = null,
    val nameValidationError: String? = null,
    // Hardware telemetry
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    // Voice & Continuous Conversation
    val liveTranscript: String = "",
    val lastAssistantReply: String = "",
    val lastReplySourceBadge: String = "LOCAL • DIAG",
    val activeVoiceBadge: String = "VOICE • HD",
    val audioLevel: Float = 0f,
    val isSpeechAvailable: Boolean = true,
    val isTtsReady: Boolean = false,
    val ttsVoiceName: String = "",
    val ttsRate: Float = VoiceMood.SOFT_WARM.rate,
    val ttsPitch: Float = VoiceMood.SOFT_WARM.pitch,
    val voiceMood: VoiceMood = VoiceMood.SOFT_WARM,
    val cloudTtsConfig: CloudTtsConfig = CloudTtsConfig(),
    val availableVoices: List<VoiceOption> = emptyList(),
    val continuousListeningEnabled: Boolean = true,
    val isContinuousSessionActive: Boolean = false,
    val muteMicBeep: Boolean = true,
    // Chat & Hybrid AI (Phase 3)
    val aiConfig: AiConfig = AiConfig(),
    val chatMessages: List<ChatMessage> = emptyList(),
    val isSendingMessage: Boolean = false,
    val showMicPermissionRationale: Boolean = false,
    val apiKeyDialog: ApiKeyDialogState? = null,
    // Phase 4: Persistent local memory & choreographed boot activation
    val memories: List<MemoryEntry> = emptyList(),
    val bootStage: Int = 0,
    val isGreetingWave: Boolean = false,
    // First-run Permissions + Offline Voice Pack wizard
    val showSetupWizard: Boolean = false,
    val showOllamaSetupDialog: Boolean = false,
    val allowOfflineFallbackOn429: Boolean = true
) {
    val greetingLine: String
        get() = if (preferredName.isNotBlank()) {
            "Good morning, $preferredName"
        } else {
            "Good morning"
        }
}
