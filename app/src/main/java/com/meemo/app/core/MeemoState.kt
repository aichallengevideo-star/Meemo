package com.meemo.app.core

/**
 * High-level visual and session states of the MEEMO companion.
 * Each state maps deterministically to orb color balance, rotation speed, and status badge.
 */
enum class AssistantState(val badgeLabel: String, val captionHint: String) {
    BOOT("BOOTING", "Initializing MEEMO interface..."),
    IDLE("STANDBY", "Ready when you are."),
    LISTENING("LISTENING", "Active listening preview (STT lands in Phase 2)."),
    THINKING("THINKING", "Processing preview (AI router lands in Phase 3)."),
    SPEAKING("SPEAKING", "Voice output preview (TTS lands in Phase 2)."),
    PAUSED("PAUSED", "Session paused. Tap Resume or Listen anytime."),
    OFFLINE("OFFLINE", "Offline fallback active. Local UI ready.")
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
    val dayOfWeekLabel: String = "TUE",
    val statusNotice: String? = null,
    val nameValidationError: String? = null
) {
    val greetingLine: String
        get() = if (preferredName.isNotBlank()) {
            "Good morning, $preferredName"
        } else {
            "Good morning"
        }
}
