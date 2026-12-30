package com.meemo.app.ui

import android.app.Application
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meemo.app.agent.CursorCommand
import com.meemo.app.agent.ScreenAgentBridge
import com.meemo.app.agent.ScreenAgentPlanner
import com.meemo.app.agent.ScreenCommandParser
import com.meemo.app.ai.AiConfig
import com.meemo.app.ai.AiMessage
import com.meemo.app.ai.AiMode
import com.meemo.app.ai.AiProviderPreset
import com.meemo.app.ai.AiResult
import com.meemo.app.ai.AiRouter
import com.meemo.app.ai.OllamaHelper
import com.meemo.app.core.AssistantState
import com.meemo.app.core.ChatMessage
import com.meemo.app.core.ChatSender
import com.meemo.app.core.CloudTtsConfig
import com.meemo.app.core.CloudTtsProvider
import com.meemo.app.core.DeviceActionExecutor
import com.meemo.app.core.DeviceActionParser
import com.meemo.app.core.DeviceTelemetryMonitor
import com.meemo.app.core.HudUiState
import com.meemo.app.core.VoiceMood
import com.meemo.app.data.MeemoMemoryStore
import com.meemo.app.data.MemoryCategory
import com.meemo.app.data.MemoryHelper
import com.meemo.app.data.SecureKeyStore
import com.meemo.app.data.SettingsRepository
import com.meemo.app.service.MeemoForegroundService
import com.meemo.app.ui.hud.ApiKeyDialogState
import com.meemo.app.ui.hud.QuickKeyProvider
import com.meemo.app.voice.SilentVoiceCapture
import com.meemo.app.voice.SystemSoundEffects
import com.meemo.app.voice.VoiceInputManager
import com.meemo.app.voice.VoiceOutputManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class MeemoViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val settingsRepository = SettingsRepository(appContext)
    private val memoryStore = MeemoMemoryStore(appContext)
    private val telemetryMonitor = DeviceTelemetryMonitor(appContext)
    private val aiRouter = AiRouter()
    private val silentMic = SilentVoiceCapture()

    private val _uiState = MutableStateFlow(HudUiState())
    val uiState: StateFlow<HudUiState> = _uiState.asStateFlow()

    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    private val msgTimeFormatter = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)
    private val dayNumFormatter = DateTimeFormatter.ofPattern("dd", Locale.getDefault())
    private val monthFormatter = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
    private val dowFormatter = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)

    private var restartListenJob: Job? = null
    private var activePromptJob: Job? = null
    private var bootStarted = false
    private var ollamaAutoChecked = false
    private var pendingActivationGreeting = false
    private var consecutiveRetries = 0
    private val maxSilentRetries = 2
    @Volatile
    private var preferSystemSttUntilMs = 0L
    private var wasListeningBeforeBackground = false

    private val voiceOutput: VoiceOutputManager = VoiceOutputManager(
        context = appContext,
        onReadyChanged = { ready, voices ->
            _uiState.update { state ->
                val chosenName = if (state.ttsVoiceName.isBlank() && voices.isNotEmpty()) {
                    voices.first().name
                } else state.ttsVoiceName
                state.copy(
                    isTtsReady = ready,
                    availableVoices = voices,
                    ttsVoiceName = chosenName
                )
            }
            if (ready && pendingActivationGreeting) {
                pendingActivationGreeting = false
                val name = _uiState.value.preferredName.ifBlank { "Sir" }
                viewModelScope.launch {
                    voiceOutput.speak("System activating, Sir. All systems activated, $name. अब मैं हिंदी में बात करने के लिए तैयार हूँ।")
                }
            }
        },
        onSpeakingChanged = { speaking ->
            var wasSpeaking = false
            _uiState.update { state ->
                wasSpeaking = state.assistantState == AssistantState.SPEAKING
                val next = when {
                    speaking -> AssistantState.SPEAKING
                    state.assistantState == AssistantState.SPEAKING -> AssistantState.IDLE
                    else -> state.assistantState
                }
                state.copy(
                    assistantState = next,
                    audioLevel = if (speaking) state.audioLevel else 0f,
                    isGreetingWave = if (!speaking && state.bootStage >= 6) false else state.isGreetingWave
                )
            }
            if (speaking) {
                // Fully release AudioRecord while MEEMO speaks so MediaTek/HiOS never ducks speaker output!
                silentMic.stop()
            } else if (wasSpeaking) {
                maybeAutoRestartListening(delayMs = 480L)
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
            maybeAutoRestartListening(delayMs = 600L)
        }
    )

    private val voiceInput = VoiceInputManager(
        context = appContext,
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
            consecutiveRetries = 0
            _uiState.update { it.copy(liveTranscript = finalText) }
            handleUserPrompt(finalText)
        },
        onError = { err, isRecoverable ->
            val current = _uiState.value
            if (isRecoverable && current.isContinuousSessionActive && current.continuousListeningEnabled) {
                // Hard-cap false-trigger retries so SpeechRecognizer NEVER loops and beeps endlessly!
                consecutiveRetries++
                if (consecutiveRetries <= maxSilentRetries) {
                    val coolDownMs = if (consecutiveRetries == 1) 4_500L else 10_000L
                    _uiState.update { it.copy(statusNotice = "Quiet standby (no beep). Speak clearly or tap Mic.") }
                    maybeAutoRestartListening(delayMs = coolDownMs)
                } else {
                    stopContinuousSession("Standby (mic muted to prevent beeps). Tap Mic to speak.")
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
        MeemoForegroundService.onStopRequested = {
            viewModelScope.launch {
                stopContinuousSession("Background listening stopped.")
                voiceOutput.stop()
                _uiState.update { it.copy(assistantState = AssistantState.PAUSED) }
            }
        }
        _uiState.update {
            it.copy(
                isSpeechAvailable = voiceInput.isAvailable,
                telemetry = telemetryMonitor.sample(),
                memories = memoryStore.getAllMemories(),
                chatMessages = memoryStore.loadRecentChatMessages(40)
            )
        }
        observeSettings()
        startClockLoop()
        startTelemetryLoop()
        startBootChoreographyOnce()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { saved ->
                voiceOutput.updateConfig(
                    voiceName = saved.ttsVoiceName,
                    rate = saved.ttsRate,
                    pitchValue = saved.ttsPitch,
                    mood = saved.voiceMood,
                    cloudTtsConfig = saved.cloudTtsConfig,
                    allowOfflineFallbackOnQuota = saved.allowOfflineFallbackOn429
                )
                _uiState.update { current ->
                    val autoShowWizard = saved.hasCompletedOnboarding && !saved.setupWizardDone
                    if (saved.hasCompletedOnboarding && saved.setupWizardDone && !saved.ollamaPromptDismissed &&
                        !saved.aiConfig.isCloudConfigured && !ollamaAutoChecked
                    ) {
                        ollamaAutoChecked = true
                        checkOllamaOnStartup()
                    }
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
                        aiConfig = saved.aiConfig,
                        allowOfflineFallbackOn429 = saved.allowOfflineFallbackOn429,
                        showSetupWizard = if (autoShowWizard) true else current.showSetupWizard
                    )
                }
            }
        }
    }

    /**
     * Choreographed sci-fi activation requested by user:
     * 1. Plays sci-fi initializing sweep sound
     * 2. Anime girl summons telemetry cards & buttons open one by one with ticks
     * 3. Speaks "System activating, Sir." -> "All systems activated, <Name>. अब मैं हिंदी में बात करने के लिए तैयार हूँ।"
     * 4. Waves happily and auto-starts continuous Hindi listening (if mic permission granted)!
     */
    private fun startBootChoreographyOnce() {
        if (bootStarted) return
        bootStarted = true
        viewModelScope.launch {
            val saved = settingsRepository.settingsFlow.first()
            if (!saved.hasCompletedOnboarding) {
                // First run: jump buttons ready so onboarding is crisp & immediate
                _uiState.update { it.copy(bootStage = 6, assistantState = AssistantState.IDLE, isGreetingWave = true) }
                return@launch
            }

            _uiState.update {
                it.copy(
                    bootStage = 0,
                    assistantState = AssistantState.BOOT,
                    lastAssistantReply = "System activating, Sir...",
                    lastReplySourceBadge = "SYSTEM • INIT"
                )
            }
            // Ensure voiceOutput already has decrypted key before first boot word!
            voiceOutput.updateConfig(
                voiceName = saved.ttsVoiceName,
                rate = saved.ttsRate,
                pitchValue = saved.ttsPitch,
                mood = saved.voiceMood,
                cloudTtsConfig = saved.cloudTtsConfig,
                allowOfflineFallbackOnQuota = saved.allowOfflineFallbackOn429
            )
            if (!saved.isMuted) {
                launch { SystemSoundEffects.playInitializingSweep() }
            }
            delay(380L)

            // Stage 1: Left telemetry cards + "System activating, Sir."
            _uiState.update { it.copy(bootStage = 1) }
            if (!saved.isMuted) {
                if (_uiState.value.isTtsReady) {
                    voiceOutput.speak("System activating, Sir.")
                } else {
                    pendingActivationGreeting = true
                }
            }
            delay(520L)

            // Stage 2: Top mini gauges
            _uiState.update { it.copy(bootStage = 2) }
            if (!saved.isMuted) launch { SystemSoundEffects.playPanelUnlockTick(1.0f) }
            delay(360L)

            // Stage 3: VOICE tile
            _uiState.update { it.copy(bootStage = 3) }
            if (!saved.isMuted) launch { SystemSoundEffects.playPanelUnlockTick(1.18f) }
            delay(320L)

            // Stage 4: Center Hero MIC button
            _uiState.update { it.copy(bootStage = 4) }
            if (!saved.isMuted) launch { SystemSoundEffects.playPanelUnlockTick(1.36f) }
            delay(340L)

            // Stage 5: CHAT + PAUSE / MINIMIZE / END bar
            _uiState.update { it.copy(bootStage = 5) }
            if (!saved.isMuted) launch { SystemSoundEffects.playPanelUnlockTick(1.52f) }
            delay(480L)

            // Stage 6: All systems activated! Wave + chime + Hindi greeting!
            val userName = saved.preferredName.ifBlank { "Sir" }
            val readyMsg = "All systems activated, $userName! अब मैं हिंदी में बात करने के लिए तैयार हूँ। बताइए, आज क्या मदद करूँ?"
            _uiState.update {
                it.copy(
                    bootStage = 6,
                    isGreetingWave = true,
                    lastAssistantReply = readyMsg,
                    lastReplySourceBadge = if (saved.aiConfig.isCloudConfigured) "READY • ${saved.aiConfig.preset.label}" else "READY • LOCAL",
                    assistantState = if (!saved.isMuted && _uiState.value.isTtsReady) AssistantState.SPEAKING else AssistantState.IDLE
                )
            }
            if (!saved.isMuted) {
                SystemSoundEffects.playAllActivatedChord()
                if (_uiState.value.isTtsReady) {
                    voiceOutput.speak(readyMsg)
                }
            }

            // Auto-start hands-free listening if user already granted mic permission!
            val micGranted = ContextCompat.checkSelfPermission(
                appContext,
                android.Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (micGranted && saved.continuousListening) {
                _uiState.update { it.copy(isContinuousSessionActive = true) }
                if (saved.isMuted || !_uiState.value.isTtsReady) {
                    maybeAutoRestartListening(delayMs = 900L)
                }
            }

            // Relax wave after a few seconds if silent
            delay(3200L)
            _uiState.update {
                if (it.assistantState != AssistantState.SPEAKING) it.copy(isGreetingWave = false) else it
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

    private fun geminiKeyOrEmpty(): String {
        val st = _uiState.value
        return when {
            st.cloudTtsConfig.provider == CloudTtsProvider.GEMINI_TTS && st.cloudTtsConfig.apiKey.isNotBlank() -> st.cloudTtsConfig.apiKey
            st.aiConfig.preset == AiProviderPreset.GEMINI && st.aiConfig.apiKey.isNotBlank() -> st.aiConfig.apiKey
            else -> ""
        }
    }

    private fun groqKeyOrEmpty(): String {
        val st = _uiState.value
        return if (st.aiConfig.preset == AiProviderPreset.GROQ && st.aiConfig.apiKey.isNotBlank()) {
            st.aiConfig.apiKey
        } else ""
    }

    private fun shouldUseCloudSilentMic(): Boolean {
        val hasCloudSttKey = geminiKeyOrEmpty().isNotBlank() || groqKeyOrEmpty().isNotBlank()
        val inCooldown = System.currentTimeMillis() < preferSystemSttUntilMs
        return hasCloudSttKey && !inCooldown
    }

    private fun startSilentCloudMicLoop() {
        _uiState.update { it.copy(assistantState = AssistantState.LISTENING) }
        silentMic.startLoop(
            geminiKeyProvider = { geminiKeyOrEmpty() },
            groqKeyProvider = { groqKeyOrEmpty() },
            onRmsLevel = { level ->
                if (_uiState.value.assistantState == AssistantState.LISTENING) {
                    _uiState.update { it.copy(audioLevel = level) }
                }
            },
            onHearingSpeech = {
                _uiState.update { it.copy(liveTranscript = "सुन रही हूँ...") }
            },
            onTranscribing = {
                _uiState.update { it.copy(liveTranscript = "समझ रही हूँ...") }
            },
            onUtteranceCaptured = { transcript ->
                viewModelScope.launch {
                    consecutiveRetries = 0
                    _uiState.update { it.copy(liveTranscript = transcript) }
                    handleUserPrompt(transcript)
                }
            },
            onFallbackToSystemStt = { reason ->
                viewModelScope.launch {
                    // Cool down cloud STT for 45s on 503/429/timeout so live conversation NEVER dies!
                    preferSystemSttUntilMs = System.currentTimeMillis() + 45_000L
                    val current = _uiState.value
                    if (!current.isSessionEnded && current.assistantState != AssistantState.PAUSED) {
                        val friendlyMsg = when {
                            reason.contains("503") || reason.contains("Timeout", true) ->
                                "Cloud mic busy — switched to fast local mic!"
                            reason.contains("429") ->
                                "Gemini STT limit hit — switched to fast local mic!"
                            else -> "$reason — local mic active!"
                        }
                        _uiState.update {
                            it.copy(
                                statusNotice = friendlyMsg,
                                liveTranscript = "",
                                audioLevel = 0f,
                                assistantState = AssistantState.LISTENING
                            )
                        }
                        if (voiceInput.isAvailable) {
                            voiceInput.startListening(suppressBeep = current.muteMicBeep, languageTag = "hi-IN")
                        } else {
                            // Even without Google SpeechRecognizer, gently retry cloud mic after backoff!
                            preferSystemSttUntilMs = System.currentTimeMillis() + 4_000L
                            maybeAutoRestartListening(delayMs = 4_200L)
                        }
                    }
                }
            },
            onStatusError = { err ->
                viewModelScope.launch {
                    _uiState.update {
                        it.copy(
                            statusNotice = err,
                            isContinuousSessionActive = false,
                            assistantState = AssistantState.IDLE
                        )
                    }
                }
            }
        )
    }

    private fun startBeepFreeVadGate() {
        _uiState.update { it.copy(assistantState = AssistantState.LISTENING, liveTranscript = "") }
        silentMic.startVadGateOnly(
            onRmsLevel = { level ->
                if (_uiState.value.assistantState == AssistantState.LISTENING) {
                    _uiState.update { it.copy(audioLevel = level) }
                }
            },
            onSpeechDetected = {
                viewModelScope.launch {
                    val now = _uiState.value
                    if (now.isSessionEnded || now.assistantState == AssistantState.PAUSED || !now.isContinuousSessionActive) {
                        return@launch
                    }
                    _uiState.update { it.copy(liveTranscript = "सुन रही हूँ...") }
                    voiceInput.startListening(suppressBeep = now.muteMicBeep, languageTag = "hi-IN")
                }
            },
            onStatusError = { err ->
                viewModelScope.launch {
                    _uiState.update { it.copy(statusNotice = err) }
                }
            }
        )
    }

    private fun maybeAutoRestartListening(delayMs: Long) {
        val st = _uiState.value
        if (!st.isContinuousSessionActive || !st.continuousListeningEnabled) return
        if (st.isSessionEnded || st.assistantState == AssistantState.PAUSED) return
        if (st.assistantState == AssistantState.THINKING || st.assistantState == AssistantState.SPEAKING) return

        // Use pure AudioRecord silent capture when cloud STT key exists & not in cooldown
        if (shouldUseCloudSilentMic()) {
            restartListenJob?.cancel()
            restartListenJob = viewModelScope.launch {
                delay(delayMs.coerceAtLeast(220L))
                val now = _uiState.value
                if (now.isContinuousSessionActive &&
                    now.continuousListeningEnabled &&
                    !now.isSessionEnded &&
                    now.assistantState != AssistantState.PAUSED &&
                    now.assistantState != AssistantState.THINKING &&
                    now.assistantState != AssistantState.SPEAKING
                ) {
                    if (shouldUseCloudSilentMic()) {
                        startSilentCloudMicLoop()
                    } else {
                        startBeepFreeVadGate()
                    }
                }
            }
            return
        }

        // Offline / Ollama-only mode (NO cloud STT key): NEVER loop SpeechRecognizer (prevents HiOS ON/OFF beep!).
        // Wait silently via 0%-beep AudioRecord VAD gate until user actually speaks!
        restartListenJob?.cancel()
        restartListenJob = viewModelScope.launch {
            delay(delayMs.coerceAtLeast(350L))
            val now = _uiState.value
            if (now.isContinuousSessionActive &&
                now.continuousListeningEnabled &&
                !now.isSessionEnded &&
                now.assistantState != AssistantState.PAUSED &&
                now.assistantState != AssistantState.THINKING &&
                now.assistantState != AssistantState.SPEAKING
            ) {
                startBeepFreeVadGate()
            }
        }
    }

    private fun stopContinuousSession(notice: String? = null) {
        restartListenJob?.cancel()
        consecutiveRetries = 0
        silentMic.stop()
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

    // --- Phase 4 Memory CRUD ---
    fun addMemory(content: String, category: MemoryCategory = MemoryCategory.NOTE) {
        if (content.isBlank()) return
        memoryStore.addMemory(content, category)
        _uiState.update {
            it.copy(
                memories = memoryStore.getAllMemories(),
                statusNotice = "याद रख लिया: ${content.trim()}"
            )
        }
    }

    fun deleteMemory(id: Long) {
        memoryStore.deleteMemory(id)
        _uiState.update {
            it.copy(
                memories = memoryStore.getAllMemories(),
                statusNotice = "Memory deleted."
            )
        }
    }

    fun clearAllMemories() {
        memoryStore.clearAllMemories()
        _uiState.update {
            it.copy(
                memories = emptyList(),
                statusNotice = "All local memories cleared."
            )
        }
    }

    fun submitPreferredName(rawName: String) {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(nameValidationError = "कृपया अपना नाम लिखें।") }
            return
        }
        if (trimmed.length > 32) {
            _uiState.update { it.copy(nameValidationError = "नाम 32 अक्षरों से छोटा रखें।") }
            return
        }
        viewModelScope.launch {
            settingsRepository.savePreferredName(trimmed)
            val welcome = "All systems activated, $trimmed! नमस्ते — अब मैं आपसे हिंदी में बात करूँगी।"
            _uiState.update {
                it.copy(
                    bootStage = 6,
                    isGreetingWave = true,
                    nameValidationError = null,
                    isSessionEnded = false,
                    assistantState = AssistantState.IDLE,
                    lastAssistantReply = welcome,
                    lastReplySourceBadge = "LOCAL • READY",
                    statusNotice = "Saved locally: $trimmed"
                )
            }
            if (!_uiState.value.isMuted) {
                SystemSoundEffects.playAllActivatedChord()
                if (_uiState.value.isTtsReady) {
                    voiceOutput.speak(welcome)
                }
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
            _uiState.update { it.copy(statusNotice = if (nextMuted) "Voice muted." else "Voice unmuted.") }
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
                    it.copy(statusNotice = if (next) "Auto-listen ON (continuous)." else "Auto-listen OFF.")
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
        viewModelScope.launch { settingsRepository.setMuteMicBeep(enabled) }
    }

    fun saveAiConfig(config: AiConfig) {
        viewModelScope.launch {
            settingsRepository.saveAiConfig(config)
            _uiState.update { it.copy(statusNotice = "AI Brain saved: ${config.mode.label} • ${config.preset.label}") }
        }
    }

    fun clearAiApiKey() {
        viewModelScope.launch {
            settingsRepository.clearAiApiKey()
            _uiState.update { it.copy(statusNotice = "Cloud API key removed.") }
        }
    }

    fun toggleReducedMotion(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setReducedMotion(enabled) }
    }

    fun selectTtsVoice(voiceName: String) {
        viewModelScope.launch {
            settingsRepository.setTtsVoice(voiceName)
            val name = _uiState.value.preferredName.ifBlank { "Sir" }
            _uiState.update { it.copy(statusNotice = "▶ Previewing phone voice: $voiceName") }
            voiceOutput.previewAndroidVoice(voiceName, "नमस्ते $name! मैं MEEMO हूँ।")
        }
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
        val clean = config.copy(apiKey = SecureKeyStore.sanitizeApiKey(config.apiKey))
        viewModelScope.launch {
            settingsRepository.saveCloudTtsConfig(clean)
            voiceOutput.updateConfig(
                voiceName = _uiState.value.ttsVoiceName,
                rate = _uiState.value.ttsRate,
                pitchValue = _uiState.value.ttsPitch,
                mood = _uiState.value.voiceMood,
                cloudTtsConfig = clean,
                allowOfflineFallbackOnQuota = _uiState.value.allowOfflineFallbackOn429
            )
            _uiState.update {
                it.copy(
                    statusNotice = if (clean.provider == CloudTtsProvider.SYSTEM_HD) {
                        "Voice set to Phone HD / Offline Pack."
                    } else {
                        "Voice switched to ${clean.voiceId.ifBlank { clean.provider.label }}!"
                    }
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

    fun openSetupWizard() {
        _uiState.update { it.copy(showSetupWizard = true) }
    }

    fun completeSetupWizard() {
        viewModelScope.launch {
            settingsRepository.setSetupWizardDone(true)
            _uiState.update { it.copy(showSetupWizard = false) }
        }
    }

    fun setAllowOfflineFallbackOn429(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAllowOfflineFallbackOn429(enabled)
        }
    }

    fun useOfflineVoicePackPrimary() {
        viewModelScope.launch {
            settingsRepository.saveCloudTtsConfig(
                _uiState.value.cloudTtsConfig.copy(provider = CloudTtsProvider.SYSTEM_HD)
            )
            _uiState.update {
                it.copy(statusNotice = "Offline Voice Pack set as primary (works offline, zero 429!).")
            }
        }
    }

    fun keepLedaVoicePrimary() {
        viewModelScope.launch {
            settingsRepository.saveCloudTtsConfig(
                _uiState.value.cloudTtsConfig.copy(
                    provider = CloudTtsProvider.GEMINI_TTS,
                    baseUrl = CloudTtsProvider.GEMINI_TTS.defaultBaseUrl,
                    model = CloudTtsProvider.GEMINI_TTS.defaultModel,
                    voiceId = "Leda"
                )
            )
            _uiState.update {
                it.copy(statusNotice = "Leda voice set as primary.")
            }
        }
    }

    fun testVoice() {
        val name = _uiState.value.preferredName.ifBlank { "Sir" }
        val wanted = _uiState.value.cloudTtsConfig.voiceId.ifBlank { _uiState.value.cloudTtsConfig.provider.label }
        _uiState.update { it.copy(statusNotice = "Testing voice: $wanted...") }
        voiceOutput.speak(
            "नमस्ते $name! मैं MEEMO हूँ। अब बताइए, मेरी आवाज़ आपको कैसी लग रही है?",
            isExplicitTest = true
        )
    }

    fun openQuickKeyDialog(
        title: String = "Unlock Human Female Voice & AI Brain",
        reason: String = "Paste a free Gemini key (1 key for BOTH smart Hindi AI + natural sweet female voice) or ElevenLabs key below.",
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
        val apiKey = SecureKeyStore.sanitizeApiKey(rawApiKey)
        val pendingRetry = _uiState.value.apiKeyDialog?.pendingPromptToRetry
        val testAfter = _uiState.value.apiKeyDialog?.testVoiceAfterSave ?: true

        viewModelScope.launch {
            when (provider) {
                QuickKeyProvider.GEMINI_FREE -> {
                    settingsRepository.saveAiConfig(
                        AiConfig(
                            mode = AiMode.HYBRID,
                            preset = AiProviderPreset.GEMINI,
                            baseUrl = AiProviderPreset.GEMINI.defaultBaseUrl,
                            model = AiProviderPreset.GEMINI.defaultModel,
                            apiKey = apiKey
                        )
                    )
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
                            cloudTtsConfig = newTts,
                            allowOfflineFallbackOnQuota = _uiState.value.allowOfflineFallbackOn429
                        )
                    }
                    _uiState.update {
                        it.copy(
                            apiKeyDialog = null,
                            statusNotice = if (useForVoiceToo) "Key saved! Testing $geminiVoiceId voice..." else "Gemini AI key saved!"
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
                        cloudTtsConfig = newTts,
                        allowOfflineFallbackOnQuota = _uiState.value.allowOfflineFallbackOn429
                    )
                    _uiState.update { it.copy(apiKeyDialog = null, statusNotice = "ElevenLabs key saved! Testing voice...") }
                }
                QuickKeyProvider.GROQ_FREE -> {
                    settingsRepository.saveAiConfig(
                        AiConfig(AiMode.HYBRID, AiProviderPreset.GROQ, AiProviderPreset.GROQ.defaultBaseUrl, AiProviderPreset.GROQ.defaultModel, apiKey)
                    )
                    _uiState.update { it.copy(apiKeyDialog = null, statusNotice = "Groq AI key saved!") }
                }
                QuickKeyProvider.OPENROUTER -> {
                    settingsRepository.saveAiConfig(
                        AiConfig(AiMode.HYBRID, AiProviderPreset.OPENROUTER, AiProviderPreset.OPENROUTER.defaultBaseUrl, AiProviderPreset.OPENROUTER.defaultModel, apiKey)
                    )
                    _uiState.update { it.copy(apiKeyDialog = null, statusNotice = "OpenRouter AI key saved!") }
                }
            }
            if (!pendingRetry.isNullOrBlank()) {
                delay(180L)
                handleUserPrompt(pendingRetry)
            } else if (testAfter && (provider == QuickKeyProvider.ELEVENLABS || (provider == QuickKeyProvider.GEMINI_FREE && useForVoiceToo))) {
                delay(240L)
                val name = _uiState.value.preferredName.ifBlank { "Sir" }
                voiceOutput.speak(
                    "नमस्ते $name! अब मेरी नई प्यारी आवाज़ कैसी लग रही है?",
                    isExplicitTest = true
                )
            }
        }
    }

    fun requestShowMicRationale(show: Boolean) {
        _uiState.update { it.copy(showMicPermissionRationale = show) }
    }

    fun onMicPermissionDenied() {
        stopContinuousSession("माइक permission नहीं मिली — आप Chat से टाइप कर सकते हैं।")
        _uiState.update { it.copy(showMicPermissionRationale = false) }
    }

    fun startOrStopListening() {
        val current = _uiState.value
        // Barge-in / Interrupt: tapping MIC while she's speaking or thinking lets you interrupt like Gemini Live!
        if (current.assistantState == AssistantState.SPEAKING || current.assistantState == AssistantState.THINKING) {
            activePromptJob?.cancel()
            voiceOutput.stop()
            restartListenJob?.cancel()
            consecutiveRetries = 0
            _uiState.update {
                it.copy(
                    isSessionEnded = false,
                    isSendingMessage = false,
                    isGreetingWave = false,
                    isContinuousSessionActive = it.continuousListeningEnabled,
                    assistantState = AssistantState.LISTENING,
                    liveTranscript = "",
                    statusNotice = null
                )
            }
            if (shouldUseCloudSilentMic()) {
                startSilentCloudMicLoop()
            } else {
                // Direct user tap starts one immediate listen turn; after that, returns to 0%-beep VAD gate!
                voiceInput.startListening(suppressBeep = current.muteMicBeep, languageTag = "hi-IN")
            }
            return
        }

        if (current.assistantState == AssistantState.LISTENING || current.isContinuousSessionActive) {
            wasListeningBeforeBackground = false
            MeemoForegroundService.stop(appContext)
            stopContinuousSession("Listening stopped.")
            return
        }
        restartListenJob?.cancel()
        consecutiveRetries = 0
        preferSystemSttUntilMs = 0L // Fresh tap retries fast cloud STT first!
        voiceOutput.stop()
        _uiState.update {
            it.copy(
                isSessionEnded = false,
                isGreetingWave = false,
                isContinuousSessionActive = it.continuousListeningEnabled,
                assistantState = AssistantState.LISTENING,
                liveTranscript = "",
                statusNotice = null
            )
        }

        // Prefer 100% BEEP-FREE SilentVoiceCapture (AudioRecord + Gemini Flash-Lite / Groq Whisper)
        if (shouldUseCloudSilentMic()) {
            startSilentCloudMicLoop()
        } else {
            // Direct user tap hears immediately; subsequent idle turns wait silently in 0%-beep VAD gate!
            voiceInput.startListening(suppressBeep = current.muteMicBeep, languageTag = "hi-IN")
        }
    }

    fun stopSpeaking() {
        voiceOutput.stop()
        if (_uiState.value.isContinuousSessionActive) {
            maybeAutoRestartListening(delayMs = 380L)
        }
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        restartListenJob?.cancel()
        silentMic.stop()
        voiceInput.cancel()
        voiceOutput.stop()
        handleUserPrompt(text)
    }

    private fun handleUserPrompt(prompt: String) {
        activePromptJob?.cancel()
        silentMic.stop()
        val nowLabel = LocalDateTime.now().format(msgTimeFormatter)
        val savedUserMsg = memoryStore.saveChatMessage(ChatSender.USER, prompt, nowLabel)
        val priorHistory = _uiState.value.chatMessages.takeLast(8).mapNotNull { m ->
            when (m.sender) {
                ChatSender.USER -> AiMessage("user", m.text)
                ChatSender.MEEMO -> AiMessage("assistant", m.text)
                ChatSender.SYSTEM -> null
            }
        }

        // 1. Explicit user-requested memory capture ("yaad rakhna..." / "remember...")
        val extractedMemory = MemoryHelper.extractMemoryToSave(prompt)
        if (extractedMemory != null) {
            memoryStore.addMemory(extractedMemory, MemoryCategory.FACT)
            val updatedMemories = memoryStore.getAllMemories()
            val confirmReply = "जी, मैंने याद रख लिया: \"$extractedMemory\"।"
            val replyMsg = memoryStore.saveChatMessage(ChatSender.MEEMO, confirmReply, LocalDateTime.now().format(msgTimeFormatter))
            _uiState.update {
                it.copy(
                    memories = updatedMemories,
                    chatMessages = it.chatMessages + savedUserMsg + replyMsg,
                    lastAssistantReply = confirmReply,
                    lastReplySourceBadge = "MEMORY • SAVED",
                    isSendingMessage = false,
                    assistantState = if (!it.isMuted && it.isTtsReady) AssistantState.SPEAKING else AssistantState.IDLE
                )
            }
            if (!_uiState.value.isMuted && _uiState.value.isTtsReady) {
                voiceOutput.speak(confirmReply)
            } else {
                maybeAutoRestartListening(delayMs = 480L)
            }
            return
        }

        // 2. Skydive AI Cursor / Set-of-Mark / Screen Automation (100% FREE, 0 API key, offline!)
        val cursorCmd = ScreenCommandParser.parse(prompt)
        if (cursorCmd != null) {
            val reply = executeScreenCursorCommand(cursorCmd)
            val replyMsg = memoryStore.saveChatMessage(ChatSender.MEEMO, reply, LocalDateTime.now().format(msgTimeFormatter))
            _uiState.update {
                it.copy(
                    chatMessages = it.chatMessages + savedUserMsg + replyMsg,
                    lastAssistantReply = reply,
                    lastReplySourceBadge = "SKYDIVE • CURSOR",
                    isSendingMessage = false,
                    liveTranscript = prompt,
                    assistantState = if (!it.isMuted && it.isTtsReady) AssistantState.SPEAKING else AssistantState.IDLE
                )
            }
            if (!_uiState.value.isMuted && _uiState.value.isTtsReady) {
                voiceOutput.speak(reply)
            } else {
                maybeAutoRestartListening(delayMs = 480L)
            }
            return
        }

        // 2b. Optional multi-step Skydive Planner ("skydive ..." / "agent ...") using Ollama localhost or Cloud
        val plannerGoal = extractSkydiveGoal(prompt)
        if (plannerGoal != null) {
            val service = ScreenAgentBridge.getService()
            if (service == null) {
                val msg = "Skydive प्लानर चलाने के लिए पहले Setup → Skydive AI Cursor में Accessibility चालू करें।"
                openAccessibilitySettings()
                val replyMsg = memoryStore.saveChatMessage(ChatSender.MEEMO, msg, LocalDateTime.now().format(msgTimeFormatter))
                _uiState.update {
                    it.copy(
                        chatMessages = it.chatMessages + savedUserMsg + replyMsg,
                        lastAssistantReply = msg,
                        lastReplySourceBadge = "SKYDIVE • SETUP",
                        statusNotice = msg,
                        isSendingMessage = false,
                        assistantState = AssistantState.IDLE
                    )
                }
                return
            }
            _uiState.update {
                it.copy(
                    chatMessages = it.chatMessages + savedUserMsg,
                    isSendingMessage = true,
                    assistantState = AssistantState.THINKING,
                    liveTranscript = plannerGoal
                )
            }
            activePromptJob = viewModelScope.launch {
                val snap = telemetryMonitor.sample()
                val finalMsg = ScreenAgentPlanner.runGoal(
                    goal = plannerGoal,
                    service = service,
                    aiRouter = aiRouter,
                    aiConfig = _uiState.value.aiConfig,
                    preferredName = _uiState.value.preferredName,
                    telemetry = snap,
                    isNetworkAvailable = snap.networkLabel != "OFFLINE",
                    onProgress = { status ->
                        _uiState.update { it.copy(statusNotice = status) }
                    }
                )
                val replyMsg = memoryStore.saveChatMessage(ChatSender.MEEMO, finalMsg, LocalDateTime.now().format(msgTimeFormatter))
                _uiState.update {
                    it.copy(
                        chatMessages = it.chatMessages + replyMsg,
                        lastAssistantReply = finalMsg,
                        lastReplySourceBadge = "SKYDIVE • DONE",
                        isSendingMessage = false,
                        assistantState = if (!it.isMuted && it.isTtsReady) AssistantState.SPEAKING else AssistantState.IDLE
                    )
                }
                if (!_uiState.value.isMuted && _uiState.value.isTtsReady) {
                    voiceOutput.speak(finalMsg)
                } else {
                    maybeAutoRestartListening(delayMs = 520L)
                }
            }
            return
        }

        // 3. Jarvis Direct Android Task Execution (instant, works offline too!)
        val directAction = DeviceActionParser.parseDirectCommand(prompt)
        if (directAction != null) {
            val exec = DeviceActionExecutor.execute(appContext, directAction, _uiState.value.preferredName)
            val replyMsg = memoryStore.saveChatMessage(ChatSender.MEEMO, exec.replyHindi, LocalDateTime.now().format(msgTimeFormatter))
            _uiState.update {
                it.copy(
                    chatMessages = it.chatMessages + savedUserMsg + replyMsg,
                    lastAssistantReply = exec.replyHindi,
                    lastReplySourceBadge = exec.badge,
                    isSendingMessage = false,
                    liveTranscript = prompt,
                    assistantState = if (!it.isMuted && it.isTtsReady) AssistantState.SPEAKING else AssistantState.IDLE
                )
            }
            if (!_uiState.value.isMuted && _uiState.value.isTtsReady) {
                voiceOutput.speak(exec.replyHindi)
            } else {
                maybeAutoRestartListening(delayMs = 520L)
            }
            return
        }

        _uiState.update {
            it.copy(
                chatMessages = it.chatMessages + savedUserMsg,
                isSendingMessage = true,
                isSessionEnded = false,
                isGreetingWave = false,
                assistantState = AssistantState.THINKING,
                liveTranscript = prompt
            )
        }

        activePromptJob = viewModelScope.launch {
            val snap = telemetryMonitor.sample()
            val isOnline = snap.networkLabel != "OFFLINE"
            val memoriesBlock = MemoryHelper.formatForSystemPrompt(_uiState.value.memories)
            val result = aiRouter.route(
                userPrompt = prompt,
                history = priorHistory,
                preferredName = _uiState.value.preferredName,
                telemetry = snap,
                config = _uiState.value.aiConfig,
                isNetworkAvailable = isOnline,
                memoriesBlock = memoriesBlock
            )

            val rawReply: String
            var badge: String
            val notice: String?
            when (result) {
                is AiResult.Success -> {
                    rawReply = result.text
                    badge = result.sourceBadge
                    notice = null
                }
                is AiResult.Fallback -> {
                    rawReply = result.text
                    badge = result.sourceBadge
                    notice = result.reason
                    val needsKey = result.reason.contains("not configured", ignoreCase = true) ||
                        result.reason.contains("API_KEY_INVALID", ignoreCase = true) ||
                        result.reason.contains("invalid", ignoreCase = true) ||
                        result.reason.contains("HTTP 401", ignoreCase = true) ||
                        result.reason.contains("HTTP 403", ignoreCase = true)
                    if (needsKey && _uiState.value.apiKeyDialog == null) {
                        val isAuthErr = result.reason.contains("401") || result.reason.contains("403") || result.reason.contains("invalid", ignoreCase = true)
                        openQuickKeyDialog(
                            title = if (isAuthErr) "API Key Invalid / Expired" else "Paste API Key to Unlock AI & Voice",
                            reason = if (isAuthErr) "${result.reason} Paste a fresh key below." else "Paste a free Gemini key once for smart Hindi AI + natural female voice!",
                            pendingPromptToRetry = prompt,
                            testVoiceAfterSave = false
                        )
                    }
                }
            }

            // 3. Execute optional structured AI task tag `[[ACTION:TYPE|ARG]]` and strip tag before speaking!
            val (cleanReply, aiAction) = DeviceActionParser.extractAiActionTag(rawReply)
            var finalReply = cleanReply.ifBlank { rawReply }
            if (aiAction != null) {
                val exec = DeviceActionExecutor.execute(appContext, aiAction, _uiState.value.preferredName)
                badge = exec.badge
                if (!exec.executed) {
                    finalReply = exec.replyHindi
                }
            }

            val replyMsg = memoryStore.saveChatMessage(
                ChatSender.MEEMO,
                finalReply,
                LocalDateTime.now().format(msgTimeFormatter)
            )
            _uiState.update {
                it.copy(
                    telemetry = snap,
                    chatMessages = it.chatMessages + replyMsg,
                    lastAssistantReply = finalReply,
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
                voiceOutput.speak(finalReply)
            } else {
                maybeAutoRestartListening(delayMs = 520L)
            }
        }
    }

    fun clearChat() {
        memoryStore.clearChatHistory()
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
            wasListeningBeforeBackground = false
            activePromptJob?.cancel()
            MeemoForegroundService.stop(appContext)
            stopContinuousSession("Session paused. Microphone & voice released.")
            voiceOutput.stop()
            _uiState.update { it.copy(assistantState = AssistantState.PAUSED) }
        }
    }

    fun onMinimizeTapped() {
        _uiState.update { it.copy(statusNotice = "Enable 'Display over other apps' permission for floating avatar.") }
    }

    fun onEndSessionTapped() {
        wasListeningBeforeBackground = false
        activePromptJob?.cancel()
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
        val st = _uiState.value
        val micGranted = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        // Android 16 compliant: Keep live voice + Skydive Cursor commands WORKING in background
        // via visible foreground notification (with Stop button) instead of killing the mic!
        if (micGranted && st.isContinuousSessionActive && st.continuousListeningEnabled &&
            !st.isSessionEnded && st.assistantState != AssistantState.PAUSED
        ) {
            MeemoForegroundService.start(appContext)
            wasListeningBeforeBackground = true
        } else if (st.assistantState == AssistantState.LISTENING) {
            stopContinuousSession("Paused listening in background.")
        }
    }

    fun onAppResumed() {
        MeemoForegroundService.stop(appContext)
        val st = _uiState.value
        val micGranted = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (wasListeningBeforeBackground && micGranted && !st.isSessionEnded &&
            st.assistantState != AssistantState.PAUSED && st.continuousListeningEnabled &&
            !st.isContinuousSessionActive
        ) {
            wasListeningBeforeBackground = false
            _uiState.update {
                it.copy(
                    statusNotice = null,
                    isContinuousSessionActive = true,
                    assistantState = AssistantState.IDLE
                )
            }
            maybeAutoRestartListening(delayMs = 400L)
        }
    }

    fun previewState(state: AssistantState) {
        stopContinuousSession()
        voiceOutput.stop()
        _uiState.update {
            it.copy(
                assistantState = state,
                isSessionEnded = false,
                audioLevel = if (state == AssistantState.LISTENING || state == AssistantState.SPEAKING) 0.65f else 0f,
                statusNotice = "Previewing state: ${state.badgeLabel}"
            )
        }
    }

    private fun extractSkydiveGoal(raw: String): String? {
        val m = Regex("^(?:skydive|agent|auto|automate|स्क्रीन पर|ऑटोमेट)\\s*[:\\-]?\\s+(.+)$", RegexOption.IGNORE_CASE).find(raw.trim())
        return m?.groupValues?.get(1)?.trim()?.takeIf { it.length >= 3 }
    }

    private fun executeScreenCursorCommand(command: CursorCommand): String {
        if (command is CursorCommand.OpenAgentSettings) {
            openAccessibilitySettings()
            return "Accessibility सेटिंग्स खोल रही हूँ — 'MEEMO Skydive Cursor' को ON कर दीजिए!"
        }
        val service = ScreenAgentBridge.getService()
        if (service == null) {
            openAccessibilitySettings()
            return "AI Cursor चलाने के लिए Settings → Accessibility → 'MEEMO Skydive Cursor' को एक बार ON कर दीजिए।"
        }
        val (_, msg) = service.executeCommand(command)
        return msg
    }

    fun openAccessibilitySettings() {
        try {
            val intent = android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (_: Exception) {
            _uiState.update { it.copy(statusNotice = "Open Android Settings → Accessibility → MEEMO Skydive Cursor.") }
        }
    }

    fun toggleScreenNumbers() {
        val service = ScreenAgentBridge.getService()
        if (service == null) {
            _uiState.update { it.copy(statusNotice = "Enable 'MEEMO Skydive Cursor' in Accessibility first.") }
            openAccessibilitySettings()
            return
        }
        val cmd = if (ScreenAgentBridge.status.value.showingNumbers) CursorCommand.HideNumbers else CursorCommand.ShowNumbers
        val (_, msg) = service.executeCommand(cmd)
        _uiState.update { it.copy(statusNotice = msg) }
    }

    fun testCursorGlide() {
        val service = ScreenAgentBridge.getService()
        if (service == null) {
            _uiState.update { it.copy(statusNotice = "Enable 'MEEMO Skydive Cursor' in Accessibility first.") }
            openAccessibilitySettings()
            return
        }
        service.executeCommand(CursorCommand.Move(0f, 0f, toCenter = true))
        val (_, msg) = service.executeCommand(CursorCommand.ShowNumbers)
        _uiState.update { it.copy(statusNotice = "Neon Cursor active! $msg") }
    }

    fun hideCursorOverlay() {
        ScreenAgentBridge.getService()?.executeCommand(CursorCommand.HideCursor)
        _uiState.update { it.copy(statusNotice = "Cursor hidden.") }
    }

    fun openOllamaSetupDialog() {
        _uiState.update { it.copy(showOllamaSetupDialog = true) }
    }

    fun dismissOllamaSetupDialog() {
        viewModelScope.launch {
            settingsRepository.setOllamaPromptDismissed(true)
            _uiState.update { it.copy(showOllamaSetupDialog = false) }
        }
    }

    fun activateOllamaModel(modelTag: String) {
        val cfg = AiConfig(
            mode = AiMode.HYBRID,
            preset = AiProviderPreset.CUSTOM,
            baseUrl = OllamaHelper.DEFAULT_OPENAI_URL,
            model = modelTag.trim().ifEmpty { "qwen2.5:1.5b" },
            apiKey = ""
        )
        viewModelScope.launch {
            settingsRepository.saveAiConfig(cfg)
            settingsRepository.setOllamaPromptDismissed(true)
            _uiState.update {
                it.copy(
                    showOllamaSetupDialog = false,
                    statusNotice = "✓ Ollama Local AI active: ${cfg.model} (zero API key!)"
                )
            }
        }
    }

    private fun checkOllamaOnStartup() {
        viewModelScope.launch {
            val st = OllamaHelper.checkStatus()
            if (st.isRunning && st.installedModels.isNotEmpty()) {
                val best = st.installedModels.first()
                activateOllamaModel(best)
            } else {
                _uiState.update { it.copy(showOllamaSetupDialog = true) }
            }
        }
    }

    fun useOllamaLocalPreset() {
        openOllamaSetupDialog()
    }

    fun dismissNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    override fun onCleared() {
        MeemoForegroundService.onStopRequested = null
        restartListenJob?.cancel()
        silentMic.stop()
        voiceInput.release()
        voiceOutput.release()
        memoryStore.close()
        super.onCleared()
    }
}
