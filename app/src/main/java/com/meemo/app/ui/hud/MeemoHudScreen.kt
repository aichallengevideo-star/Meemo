package com.meemo.app.ui.hud

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.meemo.app.ai.AiConfig
import com.meemo.app.core.AssistantState
import com.meemo.app.core.CloudTtsConfig
import com.meemo.app.core.HudUiState
import com.meemo.app.core.VoiceMood
import com.meemo.app.data.MemoryCategory
import com.meemo.app.ui.chat.ChatSheet
import com.meemo.app.ui.memory.MemorySheet
import com.meemo.app.ui.onboarding.OnboardingNamePanel
import com.meemo.app.ui.settings.QuickSettingsSheet
import com.meemo.app.ui.theme.MeemoColors

/**
 * Full-screen ZERO-SCROLL portrait HUD (Phase 4):
 * - Top status strip (`MEM`, `SETUP`, live state, clock) + 4 mini gauges
 * - Center hero stage: Left 5 modular telemetry cards + CENTER Full-Body Animated Cute Anime Girl
 * - Bottom CommandDock (Comms card + choreographed boot-revealing VOICE / MIC / CHAT + PAUSE / MINIMIZE / END)
 */
@Composable
fun MeemoHudScreen(
    uiState: HudUiState,
    onSubmitName: (String) -> Unit,
    onClearName: () -> Unit,
    onClearValidationError: () -> Unit,
    onStartOrStopListening: () -> Unit,
    onRequestMicRationale: (Boolean) -> Unit,
    onMicPermissionDenied: () -> Unit,
    onToggleContinuous: () -> Unit,
    onSetContinuous: (Boolean) -> Unit,
    onSetMuteBeep: (Boolean) -> Unit,
    onMuteTapped: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSendChatMessage: (String) -> Unit,
    onClearChat: () -> Unit,
    onSaveAiConfig: (AiConfig) -> Unit,
    onClearAiKey: () -> Unit,
    onSelectVoiceMood: (VoiceMood) -> Unit,
    onSaveCloudTtsConfig: (CloudTtsConfig) -> Unit,
    onClearCloudTtsKey: () -> Unit,
    onInstallHdVoices: () -> Unit,
    onOpenQuickKeyDialog: () -> Unit,
    onDismissApiKeyDialog: () -> Unit,
    onApplyQuickApiKey: (QuickKeyProvider, String, Boolean, String) -> Unit,
    onAddMemory: (String, MemoryCategory) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onClearAllMemories: () -> Unit,
    onPauseOrResumeTapped: () -> Unit,
    onMinimizeTapped: () -> Unit,
    onEndSessionTapped: () -> Unit,
    onAppBackgrounded: () -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit,
    onSelectVoice: (String) -> Unit,
    onRateChanged: (Float) -> Unit,
    onPitchChanged: (Float) -> Unit,
    onTestVoice: () -> Unit,
    onPreviewState: (AssistantState) -> Unit,
    onDismissNotice: () -> Unit
) {
    val context = LocalContext.current
    var showSettings by remember { mutableStateOf(false) }
    var showChat by remember { mutableStateOf(false) }
    var showMemory by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartOrStopListening() else onMicPermissionDenied()
    }

    val triggerMicWithPermission = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) onStartOrStopListening() else onRequestMicRationale(true)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleActive by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME, Lifecycle.Event.ON_START -> isLifecycleActive = true
                Lifecycle.Event.ON_STOP -> {
                    isLifecycleActive = false
                    onAppBackgrounded()
                }
                Lifecycle.Event.ON_PAUSE -> isLifecycleActive = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HudBackground()

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            val isUltraNarrow = maxWidth < 340.dp

            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. TOP STATUS STRIP + 4 COMPACT MINI GAUGES
                TopStatusStrip(
                    state = uiState.assistantState,
                    clockText = uiState.clockText,
                    onMemoryClick = { showMemory = true },
                    onSettingsClick = { showSettings = true }
                )

                AnimatedVisibility(
                    visible = !uiState.isLoadingPrefs && uiState.hasCompletedOnboarding && uiState.bootStage >= 2,
                    enter = fadeIn(tween(300))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MiniCircularGauge(
                            topLabel = uiState.monthLabel,
                            centerValue = uiState.dateNumber,
                            bottomLabel = uiState.dayOfWeekLabel,
                            sweepFraction = 0.72f,
                            accentColor = MeemoColors.CyanCore,
                            sizeDp = if (isUltraNarrow) 46.dp else 52.dp
                        )
                        MiniCircularGauge(
                            topLabel = "AI",
                            centerValue = if (uiState.aiConfig.isCloudConfigured) "HYB" else "LOC",
                            bottomLabel = uiState.aiConfig.preset.label.take(6),
                            sweepFraction = if (uiState.aiConfig.isCloudConfigured) 1f else 0.45f,
                            accentColor = if (uiState.aiConfig.isCloudConfigured) MeemoColors.SuccessTeal else MeemoColors.AmberAccent,
                            sizeDp = if (isUltraNarrow) 46.dp else 52.dp
                        )
                        MiniCircularGauge(
                            topLabel = "CPU",
                            centerValue = "${uiState.telemetry.cpuPercent}%",
                            bottomLabel = uiState.telemetry.processorLabel.take(6),
                            sweepFraction = (uiState.telemetry.cpuPercent / 100f).coerceIn(0.08f, 1f),
                            accentColor = MeemoColors.CyanElectric,
                            sizeDp = if (isUltraNarrow) 46.dp else 52.dp
                        )
                        MiniCircularGauge(
                            topLabel = "MEM",
                            centerValue = "${uiState.memories.size}",
                            bottomLabel = "SAVED",
                            sweepFraction = (uiState.memories.size / 10f).coerceIn(0.15f, 1f),
                            accentColor = MeemoColors.AmberSoft,
                            sizeDp = if (isUltraNarrow) 46.dp else 52.dp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // 2. MAIN CENTER STAGE (fills remaining height cleanly — ZERO overflow!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!uiState.isLoadingPrefs && uiState.hasCompletedOnboarding && !isUltraNarrow) {
                        AnimatedVisibility(
                            visible = uiState.bootStage >= 1,
                            enter = fadeIn(tween(340)) + slideInHorizontally(tween(340)) { -it / 2 }
                        ) {
                            TelemetryRail(
                                telemetry = uiState.telemetry,
                                modifier = Modifier.width(106.dp)
                            )
                        }
                    }

                    // CENTER FULL-BODY CUTE ANIME GIRL (MEEMO)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        MeemoAnimeCharacterCanvas(
                            state = uiState.assistantState,
                            reducedMotion = uiState.isReducedMotion,
                            isActive = isLifecycleActive,
                            audioLevel = uiState.audioLevel,
                            isGreetingWave = uiState.isGreetingWave,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (!isUltraNarrow) {
                        VerticalTickStrip(
                            modifier = Modifier
                                .width(6.dp)
                                .fillMaxHeight(0.62f)
                        )
                    }
                }

                // Transient Notice Banner
                AnimatedVisibility(
                    visible = uiState.statusNotice != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    val msg = uiState.statusNotice.orEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 5.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MeemoColors.BgSurface)
                            .border(1.dp, MeemoColors.AmberAccent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .clickable(onClick = onDismissNotice)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MeemoColors.AmberSoft,
                            maxLines = 2,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "  ✕",
                            style = MaterialTheme.typography.labelSmall,
                            color = MeemoColors.TextSecondary
                        )
                    }
                }

                // 3. BOTTOM SECTION: Onboarding OR Full Aligned CommandDock
                if (!uiState.isLoadingPrefs && !uiState.hasCompletedOnboarding) {
                    OnboardingNamePanel(
                        validationError = uiState.nameValidationError,
                        onClearError = onClearValidationError,
                        onSubmitName = onSubmitName
                    )
                } else if (!uiState.isLoadingPrefs) {
                    CommandDock(
                        uiState = uiState,
                        showChatActive = showChat,
                        bootStage = uiState.bootStage,
                        onMicClick = triggerMicWithPermission,
                        onVoiceClick = {
                            if (uiState.assistantState == AssistantState.SPEAKING) {
                                onStopSpeaking()
                            } else {
                                onMuteTapped()
                            }
                        },
                        onChatClick = { showChat = true },
                        onOpenKeyPopup = onOpenQuickKeyDialog,
                        onToggleContinuous = onToggleContinuous,
                        onPauseOrResumeClick = onPauseOrResumeTapped,
                        onMinimizeClick = onMinimizeTapped,
                        onEndClick = onEndSessionTapped
                    )
                }
            }
        }
    }

    if (uiState.showMicPermissionRationale) {
        AlertDialog(
            onDismissRequest = { onRequestMicRationale(false) },
            containerColor = MeemoColors.BgSurfaceSolid,
            titleContentColor = MeemoColors.CyanCore,
            textContentColor = MeemoColors.IceWhite,
            title = { Text("Enable Microphone Access?") },
            text = {
                Text(
                    "MEEMO only listens during an active session while the app is open, and releases the mic immediately when paused, ended, or backgrounded."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRequestMicRationale(false)
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) {
                    Text("Allow Mic", color = MeemoColors.CyanCore)
                }
            },
            dismissButton = {
                TextButton(onClick = onMicPermissionDenied) {
                    Text("Use Text Only", color = MeemoColors.TextSecondary)
                }
            }
        )
    }

    if (showChat) {
        ChatSheet(
            messages = uiState.chatMessages,
            assistantState = uiState.assistantState,
            liveTranscript = uiState.liveTranscript,
            isSending = uiState.isSendingMessage,
            onDismiss = { showChat = false },
            onSendMessage = onSendChatMessage,
            onMicTapped = triggerMicWithPermission,
            onStopSpeaking = onStopSpeaking,
            onClearChat = onClearChat
        )
    }

    if (showMemory) {
        MemorySheet(
            memories = uiState.memories,
            onDismiss = { showMemory = false },
            onAddMemory = onAddMemory,
            onDeleteMemory = onDeleteMemory,
            onClearAll = onClearAllMemories
        )
    }

    if (showSettings) {
        QuickSettingsSheet(
            uiState = uiState,
            onDismiss = { showSettings = false },
            onSaveName = onSubmitName,
            onClearName = {
                onClearName()
                showSettings = false
            },
            onToggleContinuous = onSetContinuous,
            onToggleMuteBeep = onSetMuteBeep,
            onToggleReducedMotion = onToggleReducedMotion,
            onSaveAiConfig = onSaveAiConfig,
            onClearAiKey = onClearAiKey,
            onSelectVoiceMood = onSelectVoiceMood,
            onSaveCloudTtsConfig = onSaveCloudTtsConfig,
            onClearCloudTtsKey = onClearCloudTtsKey,
            onInstallHdVoices = onInstallHdVoices,
            onOpenQuickKeyPopup = onOpenQuickKeyDialog,
            onSelectVoice = onSelectVoice,
            onRateChanged = onRateChanged,
            onPitchChanged = onPitchChanged,
            onTestVoice = onTestVoice,
            onPreviewState = onPreviewState
        )
    }

    uiState.apiKeyDialog?.let { dlgState ->
        ApiKeyPromptDialog(
            dialogState = dlgState,
            onDismiss = onDismissApiKeyDialog,
            onSave = onApplyQuickApiKey
        )
    }
}

@Composable
private fun VerticalTickStrip(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val ticks = 28
        val dy = size.height / (ticks - 1)
        for (i in 0 until ticks) {
            val y = i * dy
            val major = i % 5 == 0
            drawLine(
                color = if (major) MeemoColors.AmberAccent.copy(alpha = 0.65f)
                else MeemoColors.MutedSlate.copy(alpha = 0.35f),
                start = Offset(if (major) 0f else size.width * 0.45f, y),
                end = Offset(size.width, y),
                strokeWidth = if (major) 2f else 1f
            )
        }
    }
}
