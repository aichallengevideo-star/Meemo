package com.meemo.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meemo.app.core.AssistantState
import com.meemo.app.core.HudUiState
import com.meemo.app.data.SettingsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class MeemoViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(HudUiState())
    val uiState: StateFlow<HudUiState> = _uiState.asStateFlow()

    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    private val dayNumFormatter = DateTimeFormatter.ofPattern("dd", Locale.getDefault())
    private val monthFormatter = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
    private val dowFormatter = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)

    init {
        observeSettings()
        startClockLoop()
        runBootReveal()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { saved ->
                _uiState.update { current ->
                    current.copy(
                        isLoadingPrefs = false,
                        preferredName = saved.preferredName,
                        hasCompletedOnboarding = saved.hasCompletedOnboarding,
                        isReducedMotion = saved.isReducedMotion,
                        isMuted = saved.isMuted
                    )
                }
            }
        }
    }

    private fun startClockLoop() {
        viewModelScope.launch {
            while (true) {
                val now = LocalDateTime.now()
                _uiState.update {
                    it.copy(
                        clockText = now.format(clockFormatter),
                        dateNumber = now.format(dayNumFormatter),
                        monthLabel = now.format(monthFormatter).uppercase(Locale.ENGLISH),
                        dayOfWeekLabel = now.format(dowFormatter).uppercase(Locale.ENGLISH)
                    )
                }
                delay(15_000L)
            }
        }
    }

    private fun runBootReveal() {
        viewModelScope.launch {
            delay(950L)
            _uiState.update { current ->
                if (current.assistantState == AssistantState.BOOT) {
                    current.copy(assistantState = AssistantState.IDLE)
                } else current
            }
        }
    }

    fun submitPreferredName(rawName: String) {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(nameValidationError = "Please enter a name so I know what to call you.") }
            return
        }
        if (trimmed.length > 32) {
            _uiState.update { it.copy(nameValidationError = "Please keep your name under 32 characters.") }
            return
        }
        viewModelScope.launch {
            settingsRepository.savePreferredName(trimmed)
            _uiState.update {
                it.copy(
                    nameValidationError = null,
                    isSessionEnded = false,
                    assistantState = AssistantState.IDLE,
                    statusNotice = "Saved locally: $trimmed"
                )
            }
        }
    }

    fun clearPreferredName() {
        viewModelScope.launch {
            settingsRepository.clearPreferredName()
            _uiState.update {
                it.copy(
                    nameValidationError = null,
                    statusNotice = "Local name cleared."
                )
            }
        }
    }

    fun clearValidationError() {
        _uiState.update { it.copy(nameValidationError = null) }
    }

    fun toggleMute() {
        val nextMuted = !_uiState.value.isMuted
        viewModelScope.launch {
            settingsRepository.setMuted(nextMuted)
            _uiState.update {
                it.copy(
                    statusNotice = if (nextMuted) {
                        "Voice muted (live TTS connects in Phase 2)."
                    } else {
                        "Voice unmuted (live TTS connects in Phase 2)."
                    }
                )
            }
        }
    }

    fun toggleReducedMotion(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setReducedMotion(enabled)
        }
    }

    /**
     * Phase 1 honest preview toggle: demonstrates orb listening/standby state
     * without faking real microphone capture (SpeechRecognizer integrates in Phase 2).
     */
    fun onListenTapped() {
        _uiState.update { current ->
            val nextState = if (current.assistantState == AssistantState.LISTENING) {
                AssistantState.IDLE
            } else {
                AssistantState.LISTENING
            }
            current.copy(
                isSessionEnded = false,
                assistantState = nextState,
                statusNotice = if (nextState == AssistantState.LISTENING) {
                    "UI preview: Listening animation (live mic lands in Phase 2)."
                } else {
                    "Returned to standby."
                }
            )
        }
    }

    fun onPauseOrResumeTapped() {
        _uiState.update { current ->
            val nextState = if (current.assistantState == AssistantState.PAUSED) {
                AssistantState.IDLE
            } else {
                AssistantState.PAUSED
            }
            current.copy(
                isSessionEnded = false,
                assistantState = nextState,
                statusNotice = if (nextState == AssistantState.PAUSED) {
                    "Session paused."
                } else {
                    "Session resumed."
                }
            )
        }
    }

    fun onMinimizeTapped() {
        _uiState.update {
            it.copy(
                statusNotice = "Floating orb overlay is scheduled for Phase 5 (requires overlay permission)."
            )
        }
    }

    fun onChatTapped() {
        _uiState.update {
            it.copy(
                statusNotice = "Text chat & AI brain are scheduled for Phases 2–3."
            )
        }
    }

    fun onEndSessionTapped() {
        _uiState.update {
            it.copy(
                assistantState = AssistantState.PAUSED,
                isSessionEnded = true,
                statusNotice = "Session ended. Tap Listen or Resume to restart."
            )
        }
    }

    fun previewState(state: AssistantState) {
        _uiState.update {
            it.copy(
                assistantState = state,
                isSessionEnded = false,
                statusNotice = "Previewing orb state: ${state.badgeLabel}"
            )
        }
    }

    fun dismissNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }
}
