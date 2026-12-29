package com.meemo.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meemo.app.core.AssistantState
import com.meemo.app.core.ChatMessage
import com.meemo.app.core.ChatSender
import com.meemo.app.core.DeviceTelemetryMonitor
import com.meemo.app.core.HudUiState
import com.meemo.app.core.LocalAssistantEngine
import com.meemo.app.data.SettingsRepository
import com.meemo.app.voice.VoiceInputManager
import com.meemo.app.voice.VoiceOutputManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

class MeemoViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application.applicationContext)
    private val telemetryMonitor = DeviceTelemetryMonitor(application.applicationContext)

    private val _uiState = MutableStateFlow(HudUiState())
    val uiState: StateFlow<HudUiState> = _uiState.asStateFlow()

    private val messageIdSeq = AtomicLong(1L)
    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    private val msgTimeFormatter = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)
    private val dayNumFormatter = DateTimeFormatter.ofPattern("dd", Locale.getDefault())
    private val monthFormatter = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
    private val dowFormatter = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)

    private val voiceOutput = VoiceOutputManager(
        context = application.applicationContext,
        onReadyChanged = { ready, voices ->
            _uiState.update { state ->
                val chosenName = if (state.ttsVoiceName.isBlank() && voices.isNotEmpty()) {
                    voices.firstOrNull { it.isOffline }?.name ?: voices.first().name
                } else state.ttsVoiceName
                state.copy(
                    isTtsReady = ready,
                    availableVoices = voices,
                    ttsVoiceName = chosenName
                )
            }
        },
        onSpeakingChanged = { speaking ->
            _uiState.update { state ->
                val next = when {
                    speaking -> AssistantState.SPEAKING
                    state.assistantState == AssistantState.SPEAKING -> AssistantState.IDLE
                    else -> state.assistantState
                }
                state.copy(assistantState = next)
            }
        },
        onError = { err ->
            _uiState.update { it.copy(statusNotice = err) }
        }
    )

    private val voiceInput = VoiceInputManager(
        context = application.applicationContext,
        onReady = {
            _uiState.update {
                it.copy(
                    assistantState = AssistantState.LISTENING,
                    liveTranscript = "",
                    isSessionEnded = false
                )
            }
        },
        onRmsLevel = { level ->
            _uiState.update { it.copy(audioLevel = level) }
        },
        onPartialResult = { partial ->
            _uiState.update { it.copy(liveTranscript = partial) }
        },
        onFinalResult = { finalText ->
            _uiState.update { it.copy(liveTranscript = finalText) }
            handleUserPrompt(finalText)
        },
        onError = { err ->
            _uiState.update {
                it.copy(
                    statusNotice = err,
                    audioLevel = 0f,
                    assistantState = if (it.assistantState == AssistantState.LISTENING) {
                        AssistantState.IDLE
                    } else it.assistantState
                )
            }
        },
        onEnded = {
            _uiState.update {
                it.copy(
                    audioLevel = 0f,
                    assistantState = if (it.assistantState == AssistantState.LISTENING) {
                        AssistantState.IDLE
                    } else it.assistantState
                )
            }
        }
    )

    init {
        _uiState.update {
            it.copy(
                isSpeechAvailable = voiceInput.isAvailable,
                telemetry = telemetryMonitor.sample()
            )
        }
        observeSettings()
        startClockLoop()
        startTelemetryLoop()
        runBootReveal()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { saved ->
                voiceOutput.updateConfig(
                    voiceName = saved.ttsVoiceName,
                    rate = saved.ttsRate,
                    pitchValue = saved.ttsPitch
                )
                _uiState.update { current ->
                    current.copy(
                        isLoadingPrefs = false,
                        preferredName = saved.preferredName,
                        hasCompletedOnboarding = saved.hasCompletedOnboarding,
                        isReducedMotion = saved.isReducedMotion,
                        isMuted = saved.isMuted,
                        ttsVoiceName = saved.ttsVoiceName,
                        ttsRate = saved.ttsRate,
                        ttsPitch = saved.ttsPitch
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

    /**
     * Polls real Android RAM, ROM, CPU, Battery, Temperature, Network & Uptime every 2 seconds
     * so the sci-fi left diagnostics rail and sparkline/bar graphs stay live.
     */
    private fun startTelemetryLoop() {
        viewModelScope.launch {
            while (true) {
                val snap = telemetryMonitor.sample()
                _uiState.update { it.copy(telemetry = snap) }
                delay(2_000L)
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
            val welcome = "Good morning, $trimmed. All local diagnostics are online."
            _uiState.update {
                it.copy(
                    nameValidationError = null,
                    isSessionEnded = false,
                    assistantState = AssistantState.IDLE,
                    lastAssistantReply = welcome,
                    statusNotice = "Saved locally: $trimmed"
                )
            }
            if (!_uiState.value.isMuted && _uiState.value.isTtsReady) {
                voiceOutput.speak(welcome)
            }
        }
    }

    fun clearPreferredName() {
        viewModelScope.launch {
            settingsRepository.clearPreferredName()
            _uiState.update {
                it.copy(
                    nameValidationError = null,
                    lastAssistantReply = "",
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
        if (nextMuted) {
            voiceOutput.stop()
        }
        viewModelScope.launch {
            settingsRepository.setMuted(nextMuted)
            _uiState.update {
                it.copy(
                    statusNotice = if (nextMuted) "Voice muted." else "Voice unmuted."
                )
            }
        }
    }

    fun toggleReducedMotion(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setReducedMotion(enabled)
        }
    }

    fun selectTtsVoice(voiceName: String) {
        viewModelScope.launch {
            settingsRepository.setTtsVoice(voiceName)
        }
    }

    fun setTtsRate(rate: Float) {
        viewModelScope.launch {
            settingsRepository.setTtsRate(rate)
        }
    }

    fun setTtsPitch(pitch: Float) {
        viewModelScope.launch {
            settingsRepository.setTtsPitch(pitch)
        }
    }

    fun testVoice() {
        val name = _uiState.value.preferredName.ifBlank { "friend" }
        val sample = "Good morning, $name. I'm MEEMO, your personal AI companion. Systems are looking bright today."
        voiceOutput.speak(sample)
    }

    fun requestShowMicRationale(show: Boolean) {
        _uiState.update { it.copy(showMicPermissionRationale = show) }
    }

    fun onMicPermissionDenied() {
        _uiState.update {
            it.copy(
                showMicPermissionRationale = false,
                statusNotice = "Microphone permission denied. You can still type and chat with MEEMO anytime."
            )
        }
    }

    fun startOrStopListening() {
        val current = _uiState.value
        if (current.assistantState == AssistantState.LISTENING) {
            voiceInput.stopListening()
            _uiState.update { it.copy(assistantState = AssistantState.IDLE, audioLevel = 0f) }
            return
        }
        voiceOutput.stop()
        _uiState.update {
            it.copy(
                isSessionEnded = false,
                liveTranscript = "",
                statusNotice = null
            )
        }
        voiceInput.startListening()
    }

    fun stopSpeaking() {
        voiceOutput.stop()
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        voiceOutput.stop()
        handleUserPrompt(text)
    }

    private fun handleUserPrompt(prompt: String) {
        val nowLabel = LocalDateTime.now().format(msgTimeFormatter)
        val userMsg = ChatMessage(
            id = messageIdSeq.getAndIncrement(),
            sender = ChatSender.USER,
            text = prompt,
            timestampLabel = nowLabel
        )
        _uiState.update {
            it.copy(
                chatMessages = it.chatMessages + userMsg,
                isSendingMessage = true,
                isSessionEnded = false,
                assistantState = AssistantState.THINKING,
                liveTranscript = prompt
            )
        }

        viewModelScope.launch {
            delay(280L)
            val snap = telemetryMonitor.sample()
            val reply = LocalAssistantEngine.respond(
                userText = prompt,
                preferredName = _uiState.value.preferredName,
                telemetry = snap
            )
            val replyMsg = ChatMessage(
                id = messageIdSeq.getAndIncrement(),
                sender = ChatSender.MEEMO,
                text = reply,
                timestampLabel = LocalDateTime.now().format(msgTimeFormatter)
            )
            _uiState.update {
                it.copy(
                    telemetry = snap,
                    chatMessages = it.chatMessages + replyMsg,
                    lastAssistantReply = reply,
                    isSendingMessage = false,
                    assistantState = if (!it.isMuted && it.isTtsReady) {
                        AssistantState.SPEAKING
                    } else {
                        AssistantState.IDLE
                    }
                )
            }
            if (!_uiState.value.isMuted) {
                voiceOutput.speak(reply)
            }
        }
    }

    fun clearChat() {
        _uiState.update {
            it.copy(
                chatMessages = emptyList(),
                lastAssistantReply = "",
                liveTranscript = ""
            )
        }
    }

    fun onPauseOrResumeTapped() {
        val current = _uiState.value
        if (current.assistantState == AssistantState.PAUSED) {
            _uiState.update {
                it.copy(
                    assistantState = AssistantState.IDLE,
                    isSessionEnded = false,
                    statusNotice = "Session resumed."
                )
            }
        } else {
            voiceInput.cancel()
            voiceOutput.stop()
            _uiState.update {
                it.copy(
                    assistantState = AssistantState.PAUSED,
                    audioLevel = 0f,
                    statusNotice = "Session paused. Microphone & voice released."
                )
            }
        }
    }

    fun onMinimizeTapped() {
        _uiState.update {
            it.copy(
                statusNotice = "Floating orb overlay is scheduled for Phase 5 (requires overlay permission)."
            )
        }
    }

    fun onEndSessionTapped() {
        voiceInput.cancel()
        voiceOutput.stop()
        _uiState.update {
            it.copy(
                assistantState = AssistantState.PAUSED,
                isSessionEnded = true,
                audioLevel = 0f,
                liveTranscript = "",
                statusNotice = "Session ended. Audio resources released."
            )
        }
    }

    fun previewState(state: AssistantState) {
        voiceInput.cancel()
        voiceOutput.stop()
        _uiState.update {
            it.copy(
                assistantState = state,
                isSessionEnded = false,
                audioLevel = if (state == AssistantState.LISTENING) 0.5f else 0f,
                statusNotice = "Previewing orb state: ${state.badgeLabel}"
            )
        }
    }

    fun dismissNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    override fun onCleared() {
        voiceInput.release()
        voiceOutput.release()
        super.onCleared()
    }
}
