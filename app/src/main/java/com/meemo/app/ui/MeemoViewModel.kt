package com.meemo.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meemo.app.ai.AiConfig
import com.meemo.app.ai.AiMessage
import com.meemo.app.ai.AiMode
import com.meemo.app.ai.AiProviderPreset
import com.meemo.app.ai.AiResult
import com.meemo.app.ai.AiRouter
import com.meemo.app.core.AssistantState
import com.meemo.app.core.ChatMessage
import com.meemo.app.core.ChatSender
import com.meemo.app.core.CloudTtsConfig
import com.meemo.app.core.CloudTtsProvider
import com.meemo.app.core.DeviceTelemetryMonitor
import com.meemo.app.core.HudUiState
import com.meemo.app.core.VoiceMood
import com.meemo.app.data.SettingsRepository
import com.meemo.app.ui.hud.ApiKeyDialogState
import com.meemo.app.ui.hud.QuickKeyProvider
import com.meemo.app.voice.VoiceInputManager
import com.meemo.app.voice.VoiceOutputManager
import kotlinx.coroutines.Job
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
    private val aiRouter = AiRouter()

    private val _uiState = MutableStateFlow(HudUiState())
    val uiState: StateFlow<HudUiState> = _uiState.asStateFlow()

    private val messageIdSeq = AtomicLong(1L)
    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    private val msgTimeFormatter = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)
    private val dayNumFormatter = DateTimeFormatter.ofPattern("dd", Locale.getDefault())
    private val monthFormatter = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
    private val dowFormatter = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)

    private var restartListenJob: Job? = null
    private var consecutiveSilentRetries = 0
    private val maxSilentRetries = 12

    private val voiceOutput = VoiceOutputManager(
        context = application.applicationContext,
        onReadyChanged = { ready, voices ->
            _uiState.update { state ->
                // Voices are already sorted best-first (HD neural en-IN / hi-IN / en-US soft voices at top!)
                val chosenName = if (state.ttsVoiceName.isBlank() && voices.isNotEmpty()) {
                    voices.first().name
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
                state.copy(assistantState = next, audioLevel = if (speaking) state.audioLevel else 0f)
            }
            if (!speaking) {
                maybeAutoRestartListening(delayMs = 380L)
            }
        },
        onSpeakingPulse = { level ->
            _uiState.update { state ->
                if (state.assistantState == AssistantState.SPEAKING) {
                    state.copy(audioLevel = level)
                } else state
            }
        },
        onBadgeChanged = { badge ->
            _uiState.update { it.copy(activeVoiceBadge = badge) }
        },
        onError = { err ->
            _uiState.update { it.copy(statusNotice = err) }
            maybeAutoRestartListening(delayMs = 550L)
        }
    )

    private val voiceInput = VoiceInputManager(
        context = application.applicationContext,
        onReady = {
            _uiState.update {
                it.copy(
                    assistantState = AssistantState.LISTENING,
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
            consecutiveSilentRetries = 0
            _uiState.update { it.copy(liveTranscript = finalText) }
            handleUserPrompt(finalText)
        },
        onError = { err, isSilentRetryable ->
            val current = _uiState.value
            if (isSilentRetryable && current.isContinuousSessionActive && current.continuousListeningEnabled) {
                consecutiveSilentRetries++
                if (consecutiveSilentRetries <= maxSilentRetries) {
                    maybeAutoRestartListening(delayMs = 550L)
                } else {
                    stopContinuousSession("Auto-listen paused after quiet period. Tap Mic to resume.")
                }
            } else {
                _uiState.update {
                    it.copy(
                        statusNotice = err,
                        isContinuousSessionActive = false,
                        audioLevel = 0f,
                        assistantState = if (it.assistantState == AssistantState.LISTENING) {
                            AssistantState.IDLE
                        } else it.assistantState
                    )
                }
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
                    pitchValue = saved.ttsPitch,
                    mood = saved.voiceMood,
                    cloudTtsConfig = saved.cloudTtsConfig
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
                        ttsPitch = saved.ttsPitch,
                        voiceMood = saved.voiceMood,
                        cloudTtsConfig = saved.cloudTtsConfig,
                        continuousListeningEnabled = saved.continuousListening,
                        muteMicBeep = saved.muteMicBeep,
                        aiConfig = saved.aiConfig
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
            delay(900L)
            _uiState.update { current ->
                if (current.assistantState == AssistantState.BOOT) {
                    current.copy(assistantState = AssistantState.IDLE)
                } else current
            }
        }
    }

    private fun maybeAutoRestartListening(delayMs: Long) {
        val st = _uiState.value
        if (!st.isContinuousSessionActive || !st.continuousListeningEnabled) return
        if (st.isSessionEnded || st.assistantState == AssistantState.PAUSED) return
        if (st.assistantState == AssistantState.THINKING || st.assistantState == AssistantState.SPEAKING) return

        restartListenJob?.cancel()
        restartListenJob = viewModelScope.launch {
            delay(delayMs)
            val now = _uiState.value
            if (now.isContinuousSessionActive &&
                now.continuousListeningEnabled &&
                !now.isSessionEnded &&
                now.assistantState == AssistantState.IDLE
            ) {
                voiceInput.startListening(suppressBeep = now.muteMicBeep)
            }
        }
    }

    private fun stopContinuousSession(notice: String? = null) {
        restartListenJob?.cancel()
        consecutiveSilentRetries = 0
        voiceInput.cancel()
        _uiState.update {
            it.copy(
                isContinuousSessionActive = false,
                audioLevel = 0f,
                assistantState = if (it.assistantState == AssistantState.LISTENING) {
                    AssistantState.IDLE
                } else it.assistantState,
                statusNotice = notice ?: it.statusNotice
            )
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
            val welcome = "Good morning, $trimmed. All systems and diagnostics are online."
            _uiState.update {
                it.copy(
                    nameValidationError = null,
                    isSessionEnded = false,
                    assistantState = AssistantState.IDLE,
                    lastAssistantReply = welcome,
                    lastReplySourceBadge = "LOCAL • READY",
                    statusNotice = "Saved locally: $trimmed"
                )
            }
            if (!_uiState.value.isMuted && _uiState.value.isTtsReady) {
                voiceOutput.speak(welcome)
            }
        }
    }

    fun clearPreferredName() {
        stopContinuousSession()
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
        if (nextMuted) voiceOutput.stop()
        viewModelScope.launch {
            settingsRepository.setMuted(nextMuted)
            _uiState.update {
                it.copy(statusNotice = if (nextMuted) "Voice muted." else "Voice unmuted.")
            }
        }
    }

    fun toggleContinuousListening() {
        val next = !_uiState.value.continuousListeningEnabled
        viewModelScope.launch {
            settingsRepository.setContinuousListening(next)
            if (!next && _uiState.value.isContinuousSessionActive) {
                stopContinuousSession("Auto-listen turned off.")
            } else {
                _uiState.update {
                    it.copy(
                        statusNotice = if (next) "Auto-listen ON (continuous mode)."
                        else "Auto-listen OFF (tap mic per turn)."
                    )
                }
            }
        }
    }

    fun setContinuousListening(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setContinuousListening(enabled)
            if (!enabled) stopContinuousSession()
        }
    }

    fun setMuteMicBeep(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setMuteMicBeep(enabled)
        }
    }

    fun saveAiConfig(config: AiConfig) {
        viewModelScope.launch {
            settingsRepository.saveAiConfig(config)
            _uiState.update {
                it.copy(
                    statusNotice = "AI Brain saved: ${config.mode.label} • ${config.preset.label}"
                )
            }
        }
    }

    fun clearAiApiKey() {
        viewModelScope.launch {
            settingsRepository.clearAiApiKey()
            _uiState.update { it.copy(statusNotice = "Cloud API key removed from Keystore.") }
        }
    }

    fun toggleReducedMotion(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setReducedMotion(enabled) }
    }

    fun selectTtsVoice(voiceName: String) {
        viewModelScope.launch { settingsRepository.setTtsVoice(voiceName) }
    }

    fun setTtsRate(rate: Float) {
        viewModelScope.launch { settingsRepository.setTtsRate(rate) }
    }

    fun setTtsPitch(pitch: Float) {
        viewModelScope.launch { settingsRepository.setTtsPitch(pitch) }
    }

    fun selectVoiceMood(mood: VoiceMood) {
        viewModelScope.launch {
            settingsRepository.setVoiceMood(mood)
            _uiState.update { it.copy(statusNotice = "Voice mood: ${mood.label}") }
        }
    }

    fun saveCloudTtsConfig(config: CloudTtsConfig) {
        viewModelScope.launch {
            settingsRepository.saveCloudTtsConfig(config)
            _uiState.update {
                it.copy(
                    statusNotice = "Voice engine set to ${config.provider.label}."
                )
            }
        }
    }

    fun clearCloudTtsKey() {
        viewModelScope.launch {
            settingsRepository.clearCloudTtsKey()
            _uiState.update { it.copy(statusNotice = "Cloud voice key cleared.") }
        }
    }

    fun openInstallHdVoicePack() {
        voiceOutput.openInstallHdVoicePack()
    }

    fun testVoice() {
        val name = _uiState.value.preferredName.ifBlank { "friend" }
        val moodLine = _uiState.value.voiceMood.sampleLine
            .replace("Hey!", "Hey $name!")
            .replace("Hey there!", "Hey $name!")
        voiceOutput.speak(moodLine)
    }

    fun openQuickKeyDialog(
        title: String = "Unlock Human Female Voice & AI Brain",
        reason: String = "Android's built-in TTS sounds robotic. Paste a free Gemini key (1 key for BOTH smart AI + natural sweet female voice) or ElevenLabs key below.",
        defaultProvider: QuickKeyProvider = QuickKeyProvider.GEMINI_FREE,
        pendingPromptToRetry: String? = null,
        testVoiceAfterSave: Boolean = true
    ) {
        _uiState.update {
            it.copy(
                apiKeyDialog = ApiKeyDialogState(
                    title = title,
                    reason = reason,
                    defaultProvider = defaultProvider,
                    pendingPromptToRetry = pendingPromptToRetry,
                    testVoiceAfterSave = testVoiceAfterSave
                )
            )
        }
    }

    fun dismissApiKeyDialog() {
        _uiState.update { it.copy(apiKeyDialog = null) }
    }

    fun applyQuickApiKey(
        provider: QuickKeyProvider,
        rawApiKey: String,
        useForVoiceToo: Boolean,
        geminiVoiceId: String
    ) {
        val apiKey = rawApiKey.trim()
        val pendingRetry = _uiState.value.apiKeyDialog?.pendingPromptToRetry
        val testAfter = _uiState.value.apiKeyDialog?.testVoiceAfterSave ?: true

        viewModelScope.launch {
            when (provider) {
                QuickKeyProvider.GEMINI_FREE -> {
                    val newAiConfig = AiConfig(
                        mode = AiMode.HYBRID,
                        preset = AiProviderPreset.GEMINI,
                        baseUrl = AiProviderPreset.GEMINI.defaultBaseUrl,
                        model = AiProviderPreset.GEMINI.defaultModel,
                        apiKey = apiKey
                    )
                    settingsRepository.saveAiConfig(newAiConfig)
                    if (useForVoiceToo) {
                        val newTts = CloudTtsConfig(
                            provider = CloudTtsProvider.GEMINI_TTS,
                            baseUrl = CloudTtsProvider.GEMINI_TTS.defaultBaseUrl,
                            model = CloudTtsProvider.GEMINI_TTS.defaultModel,
                            voiceId = geminiVoiceId,
                            apiKey = apiKey
                        )
                        settingsRepository.saveCloudTtsConfig(newTts)
                        voiceOutput.updateConfig(
                            voiceName = _uiState.value.ttsVoiceName,
                            rate = _uiState.value.ttsRate,
                            pitchValue = _uiState.value.ttsPitch,
                            mood = _uiState.value.voiceMood,
                            cloudTtsConfig = newTts
                        )
                    }
                    _uiState.update {
                        it.copy(
                            apiKeyDialog = null,
                            statusNotice = if (useForVoiceToo) {
                                "Gemini AI Brain + Human Voice ($geminiVoiceId) activated!"
                            } else {
                                "Gemini AI Brain activated!"
                            }
                        )
                    }
                }
                QuickKeyProvider.ELEVENLABS -> {
                    val newTts = CloudTtsConfig(
                        provider = CloudTtsProvider.ELEVENLABS,
                        baseUrl = CloudTtsProvider.ELEVENLABS.defaultBaseUrl,
                        model = CloudTtsProvider.ELEVENLABS.defaultModel,
                        voiceId = CloudTtsProvider.ELEVENLABS.defaultVoiceId,
                        apiKey = apiKey
                    )
                    settingsRepository.saveCloudTtsConfig(newTts)
                    voiceOutput.updateConfig(
                        voiceName = _uiState.value.ttsVoiceName,
                        rate = _uiState.value.ttsRate,
                        pitchValue = _uiState.value.ttsPitch,
                        mood = _uiState.value.voiceMood,
                        cloudTtsConfig = newTts
                    )
                    _uiState.update {
                        it.copy(
                            apiKeyDialog = null,
                            statusNotice = "ElevenLabs human female voice (Sarah) activated!"
                        )
                    }
                }
                QuickKeyProvider.GROQ_FREE -> {
                    settingsRepository.saveAiConfig(
                        AiConfig(
                            mode = AiMode.HYBRID,
                            preset = AiProviderPreset.GROQ,
                            baseUrl = AiProviderPreset.GROQ.defaultBaseUrl,
                            model = AiProviderPreset.GROQ.defaultModel,
                            apiKey = apiKey
                        )
                    )
                    _uiState.update {
                        it.copy(apiKeyDialog = null, statusNotice = "Groq free AI Brain activated!")
                    }
                }
                QuickKeyProvider.OPENROUTER -> {
                    settingsRepository.saveAiConfig(
                        AiConfig(
                            mode = AiMode.HYBRID,
                            preset = AiProviderPreset.OPENROUTER,
                            baseUrl = AiProviderPreset.OPENROUTER.defaultBaseUrl,
                            model = AiProviderPreset.OPENROUTER.defaultModel,
                            apiKey = apiKey
                        )
                    )
                    _uiState.update {
                        it.copy(apiKeyDialog = null, statusNotice = "OpenRouter AI Brain activated!")
                    }
                }
            }

            if (!pendingRetry.isNullOrBlank()) {
                delay(180L)
                handleUserPrompt(pendingRetry)
            } else if (testAfter && (provider == QuickKeyProvider.ELEVENLABS || (provider == QuickKeyProvider.GEMINI_FREE && useForVoiceToo))) {
                delay(180L)
                val name = _uiState.value.preferredName.ifBlank { "friend" }
                voiceOutput.speak("Hey $name! Now I'm using my new warm, natural voice. How do I sound?")
            }
        }
    }

    fun requestShowMicRationale(show: Boolean) {
        _uiState.update { it.copy(showMicPermissionRationale = show) }
    }

    fun onMicPermissionDenied() {
        stopContinuousSession("Microphone denied. You can still type and chat anytime.")
        _uiState.update { it.copy(showMicPermissionRationale = false) }
    }

    fun startOrStopListening() {
        val current = _uiState.value
        if (current.assistantState == AssistantState.LISTENING || current.isContinuousSessionActive) {
            stopContinuousSession("Listening stopped.")
            return
        }
        restartListenJob?.cancel()
        consecutiveSilentRetries = 0
        voiceOutput.stop()
        _uiState.update {
            it.copy(
                isSessionEnded = false,
                isContinuousSessionActive = it.continuousListeningEnabled,
                liveTranscript = "",
                statusNotice = null
            )
        }
        voiceInput.startListening(suppressBeep = current.muteMicBeep)
    }

    fun stopSpeaking() {
        voiceOutput.stop()
        if (_uiState.value.isContinuousSessionActive) {
            maybeAutoRestartListening(delayMs = 350L)
        }
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        restartListenJob?.cancel()
        voiceInput.cancel()
        voiceOutput.stop()
        handleUserPrompt(text)
    }

    private fun handleUserPrompt(prompt: String) {
        val nowLabel = LocalDateTime.now().format(msgTimeFormatter)
        val priorHistory = _uiState.value.chatMessages.takeLast(8).mapNotNull { m ->
            when (m.sender) {
                ChatSender.USER -> AiMessage("user", m.text)
                ChatSender.MEEMO -> AiMessage("assistant", m.text)
                ChatSender.SYSTEM -> null
            }
        }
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
            val snap = telemetryMonitor.sample()
            val isOnline = snap.networkLabel != "OFFLINE"
            val result = aiRouter.route(
                userPrompt = prompt,
                history = priorHistory,
                preferredName = _uiState.value.preferredName,
                telemetry = snap,
                config = _uiState.value.aiConfig,
                isNetworkAvailable = isOnline
            )

            val replyText: String
            val badge: String
            val notice: String?
            when (result) {
                is AiResult.Success -> {
                    replyText = result.text
                    badge = result.sourceBadge
                    notice = null
                }
                is AiResult.Fallback -> {
                    replyText = result.text
                    badge = result.sourceBadge
                    notice = result.reason
                    val needsKey = result.reason.contains("not configured", ignoreCase = true) ||
                        result.reason.contains("HTTP 401", ignoreCase = true) ||
                        result.reason.contains("HTTP 403", ignoreCase = true)
                    if (needsKey && _uiState.value.apiKeyDialog == null) {
                        val isAuthErr = result.reason.contains("401") || result.reason.contains("403")
                        openQuickKeyDialog(
                            title = if (isAuthErr) "API Key Invalid / Expired" else "Paste API Key to Unlock AI & Voice",
                            reason = if (isAuthErr) {
                                "${result.reason} Paste a fresh key below."
                            } else {
                                "Paste a free Gemini key once to answer any question AND unlock a truly natural human female voice!"
                            },
                            pendingPromptToRetry = prompt,
                            testVoiceAfterSave = false
                        )
                    }
                }
            }

            val replyMsg = ChatMessage(
                id = messageIdSeq.getAndIncrement(),
                sender = ChatSender.MEEMO,
                text = replyText,
                timestampLabel = LocalDateTime.now().format(msgTimeFormatter)
            )
            _uiState.update {
                it.copy(
                    telemetry = snap,
                    chatMessages = it.chatMessages + replyMsg,
                    lastAssistantReply = replyText,
                    lastReplySourceBadge = badge,
                    statusNotice = notice ?: it.statusNotice,
                    isSendingMessage = false,
                    assistantState = if (!it.isMuted && it.isTtsReady) {
                        AssistantState.SPEAKING
                    } else {
                        AssistantState.IDLE
                    }
                )
            }
            if (!_uiState.value.isMuted && _uiState.value.isTtsReady) {
                voiceOutput.speak(replyText)
            } else {
                maybeAutoRestartListening(delayMs = 550L)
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
            stopContinuousSession("Session paused. Microphone & voice released.")
            voiceOutput.stop()
            _uiState.update { it.copy(assistantState = AssistantState.PAUSED) }
        }
    }

    fun onMinimizeTapped() {
        _uiState.update {
            it.copy(
                statusNotice = "Floating orb overlay lands in Phase 5 (requires overlay permission)."
            )
        }
    }

    fun onEndSessionTapped() {
        stopContinuousSession("Session ended. Audio resources released.")
        voiceOutput.stop()
        _uiState.update {
            it.copy(
                assistantState = AssistantState.PAUSED,
                isSessionEnded = true,
                liveTranscript = ""
            )
        }
    }

    fun onAppBackgrounded() {
        if (_uiState.value.isContinuousSessionActive || _uiState.value.assistantState == AssistantState.LISTENING) {
            stopContinuousSession("Paused listening in background for privacy.")
        }
    }

    fun previewState(state: AssistantState) {
        stopContinuousSession()
        voiceOutput.stop()
        _uiState.update {
            it.copy(
                assistantState = state,
                isSessionEnded = false,
                audioLevel = if (state == AssistantState.LISTENING) 0.55f else 0f,
                statusNotice = "Previewing orb state: ${state.badgeLabel}"
            )
        }
    }

    fun dismissNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    override fun onCleared() {
        restartListenJob?.cancel()
        voiceInput.release()
        voiceOutput.release()
        super.onCleared()
    }
}
