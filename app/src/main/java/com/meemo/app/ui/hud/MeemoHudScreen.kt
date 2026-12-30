package com.meemo.app.ui.hud

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.meemo.app.ui.onboarding.OllamaSetupDialog
import com.meemo.app.ui.onboarding.OnboardingNamePanel
import com.meemo.app.ui.onboarding.PermissionsAndVoicePackDialog
import com.meemo.app.ui.settings.QuickSettingsSheet
import com.meemo.app.ui.theme.MeemoColors
import kotlin.math.PI

/**
 * Dream UI layout matching user's uploaded reference (`media_1798594013092`):
 * - Brand Header (`(M)` logo, MEEMO, AI/Voice badge, Setup gear)
 * - Top 5 horizontal neon telemetry cards (RAM, ROM, BAT, TEMP, CPU sparkline)
 * - Center hero cyber-neko anime companion framed by cyan+violet rings, floating speech bubble,
 *   live circular Listening badge, floating Time/Date card & spinning wireframe holo-globe
 * - Action row (`Chat` — Huge glowing circular MIC orb — `Leda / Stop`)
 * - Full-width live neon audio waveform bar
 * - Sleek 6-icon BottomNavDock (`Home`, `Voice`, `Memory`, `Pause`, `Setup`, `End`)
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
    onOpenSetupWizard: () -> Unit,
    onCompleteSetupWizard: () -> Unit,
    onToggleOfflineFallback429: (Boolean) -> Unit,
    onUseOfflineVoicePrimary: () -> Unit,
    onKeepLedaVoicePrimary: () -> Unit,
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
    onAppResumed: () -> Unit = {},
    onToggleReducedMotion: (Boolean) -> Unit,
    onSelectVoice: (String) -> Unit,
    onRateChanged: (Float) -> Unit,
    onPitchChanged: (Float) -> Unit,
    onTestVoice: () -> Unit,
    onPreviewState: (AssistantState) -> Unit,
    onOpenAccessibilitySettings: () -> Unit = {},
    onToggleScreenNumbers: () -> Unit = {},
    onTestCursorGlide: () -> Unit = {},
    onHideCursorOverlay: () -> Unit = {},
    onUseOllamaPreset: () -> Unit = {},
    onOllamaModelReady: (String) -> Unit = {},
    onDismissOllamaSetup: () -> Unit = {},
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
                Lifecycle.Event.ON_RESUME -> {
                    isLifecycleActive = true
                    onAppResumed()
                }
                Lifecycle.Event.ON_START -> isLifecycleActive = true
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

    // Auto-clear transient status banners after 4.5s so stale error notices never clutter the HUD
    LaunchedEffect(uiState.statusNotice) {
        if (uiState.statusNotice != null) {
            kotlinx.coroutines.delay(4500L)
            onDismissNotice()
        }
    }

    val globalLoop = rememberInfiniteTransition(label = "hudGlobal")
    val wavePhase by globalLoop.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI.toFloat()),
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "wavePhase"
    )
    val globeRot by globalLoop.animateFloat(
        initialValue = 0f,
        targetValue = 180f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "globeRot"
    )

    val isMicActive = uiState.assistantState == AssistantState.LISTENING || uiState.isContinuousSessionActive
    val primaryAccent = when (uiState.assistantState) {
        AssistantState.LISTENING -> MeemoColors.SuccessTeal
        AssistantState.SPEAKING -> NeonPink
        AssistantState.THINKING -> NeonViolet
        else -> MeemoColors.CyanCore
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HudBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 1. TOP BRAND HEADER
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MeemoColors.BgDeepNavy)
                            .border(
                                1.8.dp,
                                Brush.sweepGradient(listOf(MeemoColors.CyanCore, NeonViolet, MeemoColors.CyanCore)),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "M",
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = MeemoColors.IceWhite
                        )
                    }
                    Column {
                        Text(
                            text = "MEEMO",
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            letterSpacing = 2.sp,
                            color = MeemoColors.IceWhite
                        )
                        Text(
                            text = "Your Personal AI Assistant ♥",
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 10.sp,
                            color = NeonPink.copy(alpha = 0.9f)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MeemoColors.BgSurface)
                            .border(1.dp, MeemoColors.AmberAccent, RoundedCornerShape(50))
                            .clickable(onClick = onOpenQuickKeyDialog)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (uiState.cloudTtsConfig.isCloudActive) "♛ ${uiState.cloudTtsConfig.voiceId.uppercase()}" else "♛ SET KEY",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.5.sp,
                            color = MeemoColors.AmberSoft
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(MeemoColors.BgSurface)
                            .border(1.dp, NeonViolet.copy(alpha = 0.65f), CircleShape)
                            .clickable {
                                if (Settings.canDrawOverlays(context)) {
                                    onMinimizeTapped()
                                } else {
                                    try {
                                        context.startActivity(
                                            Intent(
                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.parse("package:${context.packageName}")
                                            )
                                        )
                                    } catch (_: Exception) {
                                        onMinimizeTapped()
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("⤢", fontSize = 14.sp, color = NeonViolet)
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(MeemoColors.BgSurface)
                            .border(1.dp, MeemoColors.CyanCore.copy(alpha = 0.6f), CircleShape)
                            .clickable { showSettings = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("⚙", fontSize = 14.sp, color = MeemoColors.CyanCore)
                    }
                }
            }

            // 2. TOP 5 HORIZONTAL NEON TELEMETRY CARDS
            if (!uiState.isLoadingPrefs && uiState.hasCompletedOnboarding) {
                TopTelemetryCardsRow(telemetry = uiState.telemetry)
            }

            // 3. CENTER HERO STAGE
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                MeemoAnimeCharacterCanvas(
                    state = uiState.assistantState,
                    reducedMotion = uiState.isReducedMotion,
                    isActive = isLifecycleActive,
                    audioLevel = uiState.audioLevel,
                    isGreetingWave = uiState.isGreetingWave,
                    modifier = Modifier.fillMaxSize()
                )

                if (!uiState.isLoadingPrefs && uiState.hasCompletedOnboarding) {
                    val bubbleShape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 6.dp, bottomStart = 6.dp)
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = 12.dp)
                            .width(142.dp)
                            .clip(bubbleShape)
                            .background(MeemoColors.BgSurface.copy(alpha = 0.88f))
                            .border(1.dp, MeemoColors.CyanCore.copy(alpha = 0.65f), bubbleShape)
                            .clickable { showChat = true }
                            .padding(horizontal = 9.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "☀ ${uiState.greetingLine}!",
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            color = MeemoColors.CyanCore,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (uiState.lastAssistantReply.isNotBlank()) uiState.lastAssistantReply else "मैं तैयार हूँ 💕",
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 9.5.sp,
                            lineHeight = 12.5.sp,
                            color = MeemoColors.IceWhite,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(bottom = 18.dp, start = 2.dp)
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(MeemoColors.BgSurface.copy(alpha = 0.86f))
                            .border(1.4.dp, primaryAccent.copy(alpha = 0.8f), CircleShape)
                            .clickable(onClick = triggerMicWithPermission),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = when (uiState.assistantState) {
                                    AssistantState.LISTENING -> "ılılı"
                                    AssistantState.SPEAKING -> "♫"
                                    AssistantState.THINKING -> "◌"
                                    else -> "◎"
                                },
                                color = primaryAccent,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = uiState.assistantState.badgeLabel.take(9),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 7.2.sp,
                                color = MeemoColors.IceWhite
                            )
                        }
                    }

                    val dtShape = RoundedCornerShape(10.dp)
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 12.dp)
                            .width(88.dp)
                            .clip(dtShape)
                            .background(MeemoColors.BgSurface.copy(alpha = 0.86f))
                            .border(1.dp, NeonViolet.copy(alpha = 0.65f), dtShape)
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("TIME", fontFamily = FontFamily.Monospace, fontSize = 7.sp, color = MeemoColors.CyanCore)
                        Text(
                            text = uiState.clockText,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MeemoColors.IceWhite
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text("DATE", fontFamily = FontFamily.Monospace, fontSize = 7.sp, color = NeonViolet)
                        Text(
                            text = "${uiState.dateNumber} ${uiState.monthLabel}",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            color = MeemoColors.IceWhite
                        )
                        Text(
                            text = uiState.dayOfWeekLabel,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            color = MeemoColors.TextSecondary
                        )
                    }

                    HoloGlobe(
                        rotationDeg = globeRot,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(bottom = 14.dp, end = 0.dp)
                            .size(72.dp)
                    )
                }
            }

            // Transient notice banner
            AnimatedVisibility(
                visible = uiState.statusNotice != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MeemoColors.BgSurface)
                        .border(1.dp, MeemoColors.AmberAccent.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .clickable(onClick = onDismissNotice)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = uiState.statusNotice.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MeemoColors.AmberSoft,
                        maxLines = 2,
                        modifier = Modifier.weight(1f)
                    )
                    Text(" ✕", fontSize = 11.sp, color = MeemoColors.TextSecondary)
                }
            }

            // 4. ONBOARDING OR DREAM ACTION DECK
            if (!uiState.isLoadingPrefs && !uiState.hasCompletedOnboarding) {
                OnboardingNamePanel(
                    validationError = uiState.nameValidationError,
                    onClearError = onClearValidationError,
                    onSubmitName = onSubmitName
                )
            } else if (!uiState.isLoadingPrefs) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    HudActionPill(
                        label = if (uiState.chatMessages.isNotEmpty()) "Chat (${uiState.chatMessages.size})" else "Chat",
                        accent = MeemoColors.CyanCore,
                        onClick = { showChat = true }
                    )

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        primaryAccent.copy(alpha = if (isMicActive) 0.55f else 0.25f),
                                        NeonViolet.copy(alpha = 0.25f),
                                        MeemoColors.BgVoid
                                    )
                                )
                            )
                            .border(
                                width = if (isMicActive) 3.dp else 2.2.dp,
                                brush = Brush.sweepGradient(listOf(MeemoColors.CyanCore, NeonViolet, NeonPink, MeemoColors.CyanCore)),
                                shape = CircleShape
                            )
                            .clickable(onClick = triggerMicWithPermission),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = primaryAccent.copy(alpha = 0.35f + uiState.audioLevel * 0.55f),
                                radius = size.minDimension * (0.37f + uiState.audioLevel * 0.08f),
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                        Text(
                            text = if (isMicActive) "ON" else "MIC",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            color = MeemoColors.IceWhite
                        )
                    }

                    HudActionPill(
                        label = if (uiState.assistantState == AssistantState.SPEAKING) "Stop" else uiState.cloudTtsConfig.voiceId.ifBlank { "Leda" },
                        accent = if (uiState.assistantState == AssistantState.SPEAKING) MeemoColors.DangerCoral else NeonViolet,
                        onClick = {
                            if (uiState.assistantState == AssistantState.SPEAKING) onStopSpeaking()
                            else onOpenQuickKeyDialog()
                        }
                    )
                }

                NeonWaveformBar(
                    audioLevel = uiState.audioLevel,
                    phaseRad = wavePhase,
                    title = when {
                        isMicActive && uiState.liveTranscript.isNotBlank() -> uiState.liveTranscript
                        isMicActive -> "Listening silently... (no beep!)"
                        uiState.assistantState == AssistantState.SPEAKING -> "Speaking in ${uiState.cloudTtsConfig.voiceId} voice..."
                        uiState.assistantState == AssistantState.THINKING -> "Thinking via Gemini..."
                        else -> "Tap mic to speak in Hindi"
                    },
                    subtitle = if (uiState.cloudTtsConfig.isCloudActive) {
                        "${uiState.lastReplySourceBadge} • VOICE: ${uiState.cloudTtsConfig.voiceId.uppercase()}"
                    } else {
                        "Tap ♛ SET KEY for Leda voice & Gemini AI"
                    },
                    accent = primaryAccent,
                    onClick = triggerMicWithPermission
                )

                BottomNavDock(
                    isMuted = uiState.isMuted,
                    isPaused = uiState.assistantState == AssistantState.PAUSED,
                    memoryCount = uiState.memories.size,
                    onHome = { if (uiState.assistantState == AssistantState.PAUSED) onPauseOrResumeTapped() },
                    onVoice = onMuteTapped,
                    onMemory = { showMemory = true },
                    onPause = onPauseOrResumeTapped,
                    onSettings = { showSettings = true },
                    onExit = onEndSessionTapped
                )
            }
        }
    }

    if (uiState.showMicPermissionRationale) {
        AlertDialog(
            onDismissRequest = { onRequestMicRationale(false) },
            containerColor = MeemoColors.BgSurfaceSolid,
            titleContentColor = MeemoColors.CyanCore,
            textContentColor = MeemoColors.IceWhite,
            title = { Text("Enable Silent Microphone?") },
            text = {
                Text("MEEMO uses silent audio capture only while you tap Mic (zero beep sound!) and stops immediately when paused, ended, or backgrounded.")
            },
            confirmButton = {
                TextButton(onClick = {
                    onRequestMicRationale(false)
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("Allow Mic", color = MeemoColors.CyanCore) }
            },
            dismissButton = {
                TextButton(onClick = onMicPermissionDenied) {
                    Text("Text Only", color = MeemoColors.TextSecondary)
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
            onOpenSetupWizard = onOpenSetupWizard,
            onSelectVoice = onSelectVoice,
            onRateChanged = onRateChanged,
            onPitchChanged = onPitchChanged,
            onTestVoice = onTestVoice,
            onPreviewState = onPreviewState,
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            onToggleScreenNumbers = onToggleScreenNumbers,
            onTestCursorGlide = onTestCursorGlide,
            onHideCursorOverlay = onHideCursorOverlay,
            onUseOllamaPreset = onUseOllamaPreset
        )
    }

    if (uiState.showOllamaSetupDialog) {
        OllamaSetupDialog(
            totalRamBytes = uiState.telemetry.ramTotalBytes,
            onModelReady = onOllamaModelReady,
            onDismiss = onDismissOllamaSetup
        )
    }

    if (uiState.showSetupWizard) {
        PermissionsAndVoicePackDialog(
            availableVoices = uiState.availableVoices,
            allowOfflineFallbackOn429 = uiState.allowOfflineFallbackOn429,
            isUsingOfflinePackOnly = uiState.cloudTtsConfig.provider == com.meemo.app.core.CloudTtsProvider.SYSTEM_HD,
            onToggleOfflineFallback = onToggleOfflineFallback429,
            onDownloadVoicePack = onInstallHdVoices,
            onUseOfflinePackPrimary = onUseOfflineVoicePrimary,
            onKeepLedaPrimary = onKeepLedaVoicePrimary,
            onTestVoice = onTestVoice,
            onDone = onCompleteSetupWizard
        )
    }

    uiState.apiKeyDialog?.let { dlgState ->
        val existingMap = buildMap {
            if (uiState.aiConfig.preset == com.meemo.app.ai.AiProviderPreset.GEMINI && uiState.aiConfig.apiKey.isNotBlank()) {
                put(QuickKeyProvider.GEMINI_FREE, uiState.aiConfig.apiKey)
            } else if (uiState.cloudTtsConfig.provider == com.meemo.app.core.CloudTtsProvider.GEMINI_TTS && uiState.cloudTtsConfig.apiKey.isNotBlank()) {
                put(QuickKeyProvider.GEMINI_FREE, uiState.cloudTtsConfig.apiKey)
            }
            if (uiState.cloudTtsConfig.provider == com.meemo.app.core.CloudTtsProvider.ELEVENLABS && uiState.cloudTtsConfig.apiKey.isNotBlank()) {
                put(QuickKeyProvider.ELEVENLABS, uiState.cloudTtsConfig.apiKey)
            }
            if (uiState.aiConfig.preset == com.meemo.app.ai.AiProviderPreset.GROQ && uiState.aiConfig.apiKey.isNotBlank()) {
                put(QuickKeyProvider.GROQ_FREE, uiState.aiConfig.apiKey)
            }
            if (uiState.aiConfig.preset == com.meemo.app.ai.AiProviderPreset.OPENROUTER && uiState.aiConfig.apiKey.isNotBlank()) {
                put(QuickKeyProvider.OPENROUTER, uiState.aiConfig.apiKey)
            }
        }
        ApiKeyPromptDialog(
            dialogState = dlgState,
            existingKeys = existingMap,
            currentGeminiVoice = uiState.cloudTtsConfig.voiceId,
            onDismiss = onDismissApiKeyDialog,
            onSave = onApplyQuickApiKey
        )
    }
}

@Composable
private fun HudActionPill(label: String, accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(98.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(50))
            .background(MeemoColors.BgSurface.copy(alpha = 0.92f))
            .border(1.2.dp, accent.copy(alpha = 0.78f), RoundedCornerShape(50))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = MeemoColors.IceWhite,
            maxLines = 1
        )
    }
}
