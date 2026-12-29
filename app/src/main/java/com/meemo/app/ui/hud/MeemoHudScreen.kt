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
import androidx.compose.foundation.shape.CutCornerShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.meemo.app.core.AssistantState
import com.meemo.app.core.HudUiState
import com.meemo.app.ui.chat.ChatSheet
import com.meemo.app.ui.onboarding.OnboardingNamePanel
import com.meemo.app.ui.settings.QuickSettingsSheet
import com.meemo.app.ui.theme.MeemoColors

/**
 * Full-screen responsive portrait HUD combining Reference Images 1 & 2:
 * - Left vertical real-time System Diagnostics rail (RAM, ROM, CPU, Battery, Net, Uptime)
 * - Right/center luminous cyan + warm amber radial MEEMO orb reactive to live mic RMS
 * - Phase 2 live Voice STT / TTS & Chat sheet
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
    onMuteTapped: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSendChatMessage: (String) -> Unit,
    onClearChat: () -> Unit,
    onPauseOrResumeTapped: () -> Unit,
    onMinimizeTapped: () -> Unit,
    onEndSessionTapped: () -> Unit,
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
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isLifecycleActive = false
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
                .padding(horizontal = 12.dp, vertical = 8.dp)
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

                    Spacer(modifier = Modifier.height(10.dp))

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
                                sizeDp = if (isUltraNarrow) 52.dp else 58.dp
                            )
                            MiniCircularGauge(
                                topLabel = "VOICE",
                                centerValue = if (uiState.isMuted) "OFF" else if (uiState.isTtsReady) "ON" else "..",
                                bottomLabel = if (uiState.isMuted) "MUTED" else "LIVE",
                                sweepFraction = if (uiState.isMuted) 0.15f else if (uiState.isTtsReady) 1f else 0.45f,
                                accentColor = if (uiState.isMuted) MeemoColors.MutedSlate else MeemoColors.AmberAccent,
                                sizeDp = if (isUltraNarrow) 52.dp else 58.dp
                            )
                            MiniCircularGauge(
                                topLabel = "CPU",
                                centerValue = "${uiState.telemetry.cpuPercent}%",
                                bottomLabel = uiState.telemetry.processorLabel.take(6),
                                sweepFraction = (uiState.telemetry.cpuPercent / 100f).coerceIn(0.08f, 1f),
                                accentColor = MeemoColors.CyanElectric,
                                sizeDp = if (isUltraNarrow) 52.dp else 58.dp
                            )
                            MiniCircularGauge(
                                topLabel = "MEM",
                                centerValue = "${uiState.telemetry.ramPercent}%",
                                bottomLabel = "RAM",
                                sweepFraction = uiState.telemetry.ramFraction.coerceIn(0.08f, 1f),
                                accentColor = if (uiState.telemetry.ramPercent >= 80) MeemoColors.DangerCoral else MeemoColors.SuccessTeal,
                                sizeDp = if (isUltraNarrow) 52.dp else 58.dp
                            )
                        }
                    }
                }

                // MAIN SCI-FI STAGE: Left Vertical Telemetry Rail + Central-Right Radial Core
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
                            modifier = Modifier.width(126.dp)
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
                                .width(8.dp)
                                .height(210.dp)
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
                                max = if (!uiState.hasCompletedOnboarding) 230.dp else 300.dp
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

                // BOTTOM SECTION: Onboarding OR Live Caption/Transcript + Controls
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(9.dp)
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
                                .padding(horizontal = 12.dp, vertical = 7.dp),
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
                        val cardShape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(cardShape)
                                .background(MeemoColors.BgSurface)
                                .border(1.dp, MeemoColors.BgCardBorder, cardShape)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = when {
                                    uiState.isSessionEnded -> "Session ended, ${uiState.preferredName}."
                                    uiState.assistantState == AssistantState.LISTENING && uiState.liveTranscript.isNotBlank() ->
                                        "\"${uiState.liveTranscript}\""
                                    else -> "${uiState.greetingLine}."
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                                textAlign = TextAlign.Center,
                                color = if (uiState.assistantState == AssistantState.LISTENING) {
                                    MeemoColors.SuccessTeal
                                } else MeemoColors.IceWhite,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = if (uiState.lastAssistantReply.isNotBlank() && !uiState.isSessionEnded && uiState.assistantState != AssistantState.LISTENING) {
                                    uiState.lastAssistantReply
                                } else {
                                    uiState.assistantState.captionHint
                                },
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 12.5.sp,
                                lineHeight = 16.sp,
                                textAlign = TextAlign.Center,
                                color = MeemoColors.TextSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Primary action bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HudActionButton(
                                label = if (uiState.assistantState == AssistantState.LISTENING) "Stop Mic" else "Listen",
                                accentColor = if (uiState.assistantState == AssistantState.LISTENING) {
                                    MeemoColors.SuccessTeal
                                } else {
                                    MeemoColors.CyanCore
                                },
                                isActive = uiState.assistantState == AssistantState.LISTENING,
                                onClick = triggerMicWithPermission,
                                modifier = Modifier.weight(1.1f)
                            )
                            HudActionButton(
                                label = when {
                                    uiState.assistantState == AssistantState.SPEAKING -> "Stop"
                                    uiState.isMuted -> "Muted"
                                    else -> "Voice"
                                },
                                accentColor = when {
                                    uiState.assistantState == AssistantState.SPEAKING -> MeemoColors.DangerCoral
                                    uiState.isMuted -> MeemoColors.MutedSlate
                                    else -> MeemoColors.AmberAccent
                                },
                                isActive = !uiState.isMuted || uiState.assistantState == AssistantState.SPEAKING,
                                onClick = {
                                    if (uiState.assistantState == AssistantState.SPEAKING) {
                                        onStopSpeaking()
                                    } else {
                                        onMuteTapped()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            HudActionButton(
                                label = "Chat",
                                accentColor = MeemoColors.CyanElectric,
                                isActive = showChat,
                                onClick = { showChat = true },
                                modifier = Modifier.weight(0.9f)
                            )
                        }

                        // Secondary session control bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HudActionButton(
                                label = if (uiState.assistantState == AssistantState.PAUSED) "Resume" else "Pause",
                                accentColor = MeemoColors.CyanElectric,
                                onClick = onPauseOrResumeTapped,
                                modifier = Modifier.weight(1f)
                            )
                            HudActionButton(
                                label = "Minimize",
                                accentColor = MeemoColors.MutedSlate,
                                onClick = onMinimizeTapped,
                                modifier = Modifier.weight(1f)
                            )
                            HudActionButton(
                                label = "End",
                                accentColor = MeemoColors.DangerCoral,
                                onClick = onEndSessionTapped,
                                modifier = Modifier.weight(0.9f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))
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
                    "MEEMO only listens when you tap Listen. No background or hidden recording occurs. If you decline, you can still type and chat anytime."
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
            onToggleReducedMotion = onToggleReducedMotion,
            onSelectVoice = onSelectVoice,
            onRateChanged = onRateChanged,
            onPitchChanged = onPitchChanged,
            onTestVoice = onTestVoice,
            onPreviewState = onPreviewState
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
