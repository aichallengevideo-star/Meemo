package com.meemo.app.core

/**
 * High-level visual and session states of the MEEMO companion.
 * Each state maps deterministically to orb color balance, rotation speed, and status badge.
 */
enum class AssistantState(val badgeLabel: String, val captionHint: String) {
    BOOT("BOOTING", "Initializing MEEMO diagnostics..."),
    IDLE("STANDBY", "Ready when you are."),
    LISTENING("LISTENING", "Listening... speak now."),
    THINKING("THINKING", "Processing locally (Phase 2)..."),
    SPEAKING("SPEAKING", "Speaking... tap Voice or End to stop."),
    PAUSED("PAUSED", "Session paused. Tap Resume or Listen anytime."),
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
    // Phase 2: Real device hardware telemetry
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    // Phase 2: Voice & Text experience
    val liveTranscript: String = "",
    val lastAssistantReply: String = "",
    val audioLevel: Float = 0f,
    val isSpeechAvailable: Boolean = true,
    val isTtsReady: Boolean = false,
    val ttsVoiceName: String = "",
    val ttsRate: Float = 0.98f,
    val ttsPitch: Float = 1.10f,
    val availableVoices: List<VoiceOption> = emptyList(),
    val chatMessages: List<ChatMessage> = emptyList(),
    val isSendingMessage: Boolean = false,
    val showMicPermissionRationale: Boolean = false
) {
    val greetingLine: String
        get() = if (preferredName.isNotBlank()) {
            "Good morning, $preferredName"
        } else {
            "Good morning"
        }
}
