package com.meemo.app.ui.hud

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.meemo.app.ui.chat.ChatSheet
import com.meemo.app.ui.onboarding.OnboardingNamePanel
import com.meemo.app.ui.settings.QuickSettingsSheet
import com.meemo.app.ui.theme.MeemoColors

/**
 * Full-screen responsive portrait HUD (Phase 3):
 * - Left modular System Diagnostics cards (RAM, ROM, CPU, Battery/Temp, Net/Uptime)
 * - Right/center luminous cyan + warm amber MEEMO orb coupled to live voice RMS
 * - Polished bottom CommandDock (Comms card + Auto-Listen toggle + Hero Mic + Utility bar)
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

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onStartOrStopListening()
        } else {
            onMicPermissionDenied()
        }
    }

    val triggerMicWithPermission = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onStartOrStopListening()
        } else {
            onRequestMicRationale(true)
        }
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
                .padding(horizontal = 11.dp, vertical = 8.dp)
        ) {
            val isUltraNarrow = maxWidth < 340.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // TOP STRIP + MINI GAUGES
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TopStatusStrip(
                        state = uiState.assistantState,
                        clockText = uiState.clockText,
                        onSettingsClick = { showSettings = true }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    if (!uiState.isLoadingPrefs && uiState.hasCompletedOnboarding) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MiniCircularGauge(
                                topLabel = uiState.monthLabel,
                                centerValue = uiState.dateNumber,
                                bottomLabel = uiState.dayOfWeekLabel,
                                sweepFraction = 0.72f,
                                accentColor = MeemoColors.CyanCore,
                                sizeDp = if (isUltraNarrow) 50.dp else 56.dp
                            )
                            MiniCircularGauge(
                                topLabel = "AI",
                                centerValue = if (uiState.aiConfig.isCloudConfigured) "HYB" else "LOC",
                                bottomLabel = uiState.aiConfig.preset.label.take(6),
                                sweepFraction = if (uiState.aiConfig.isCloudConfigured) 1f else 0.45f,
                                accentColor = if (uiState.aiConfig.isCloudConfigured) MeemoColors.SuccessTeal else MeemoColors.AmberAccent,
                                sizeDp = if (isUltraNarrow) 50.dp else 56.dp
                            )
                            MiniCircularGauge(
                                topLabel = "CPU",
                                centerValue = "${uiState.telemetry.cpuPercent}%",
                                bottomLabel = uiState.telemetry.processorLabel.take(6),
                                sweepFraction = (uiState.telemetry.cpuPercent / 100f).coerceIn(0.08f, 1f),
                                accentColor = MeemoColors.CyanElectric,
                                sizeDp = if (isUltraNarrow) 50.dp else 56.dp
                            )
                            MiniCircularGauge(
                                topLabel = "MEM",
                                centerValue = "${uiState.telemetry.ramPercent}%",
                                bottomLabel = "RAM",
                                sweepFraction = uiState.telemetry.ramFraction.coerceIn(0.08f, 1f),
                                accentColor = if (uiState.telemetry.ramPercent >= 80) MeemoColors.DangerCoral else MeemoColors.SuccessTeal,
                                sizeDp = if (isUltraNarrow) 50.dp else 56.dp
                            )
                        }
                    }
                }

                // MAIN SCI-FI STAGE: Modular Left Telemetry Cards + Central-Right Radial Core
                if (!uiState.isLoadingPrefs && uiState.hasCompletedOnboarding && !isUltraNarrow) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryRail(
                            telemetry = uiState.telemetry,
                            modifier = Modifier.width(128.dp)
                        )

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            MeemoOrbCanvas(
                                state = uiState.assistantState,
                                reducedMotion = uiState.isReducedMotion,
                                isActive = isLifecycleActive,
                                audioLevel = uiState.audioLevel,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        VerticalTickStrip(
                            modifier = Modifier
                                .width(7.dp)
                                .height(220.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        MeemoOrbCanvas(
                            state = uiState.assistantState,
                            reducedMotion = uiState.isReducedMotion,
                            isActive = isLifecycleActive,
                            audioLevel = uiState.audioLevel,
                            modifier = Modifier.widthIn(
                                max = if (!uiState.hasCompletedOnboarding) 230.dp else 290.dp
                            )
                        )
                    }
                    if (!uiState.isLoadingPrefs && uiState.hasCompletedOnboarding && isUltraNarrow) {
                        TelemetryRail(
                            telemetry = uiState.telemetry,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        )
                    }
                }

                // BOTTOM DOCK SECTION
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnimatedVisibility(
                        visible = uiState.statusNotice != null,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        val msg = uiState.statusNotice.orEmpty()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MeemoColors.BgSurface)
                                .border(1.dp, MeemoColors.AmberAccent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .clickable(onClick = onDismissNotice)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MeemoColors.AmberSoft,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "  ✕",
                                style = MaterialTheme.typography.labelSmall,
                                color = MeemoColors.TextSecondary
                            )
                        }
                    }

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
                    "MEEMO listens only during an active session you start with the Mic button. In Auto-Listen mode, it keeps listening while the app stays open and stops immediately when you tap Mic, Pause, End, or leave the app."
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
    Canvas(modifier = modifier.fillMaxHeight()) {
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
