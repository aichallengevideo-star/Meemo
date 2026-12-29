package com.meemo.app.ui.hud

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.meemo.app.core.AssistantState
import com.meemo.app.core.HudUiState
import com.meemo.app.ui.onboarding.OnboardingNamePanel
import com.meemo.app.ui.settings.QuickSettingsSheet
import com.meemo.app.ui.theme.MeemoColors

/**
 * Full-screen responsive portrait HUD combining Reference Images 1 & 2.
 * Automatically pauses continuous orb animations when lifecycle stops.
 */
@Composable
fun MeemoHudScreen(
    uiState: HudUiState,
    onSubmitName: (String) -> Unit,
    onClearName: () -> Unit,
    onClearValidationError: () -> Unit,
    onListenTapped: () -> Unit,
    onMuteTapped: () -> Unit,
    onChatTapped: () -> Unit,
    onPauseOrResumeTapped: () -> Unit,
    onMinimizeTapped: () -> Unit,
    onEndSessionTapped: () -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit,
    onPreviewState: (AssistantState) -> Unit,
    onDismissNotice: () -> Unit
) {
    var showSettings by remember { mutableStateOf(false) }

    // Pause animations when app goes to background (PRD §9 Performance)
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
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            val isCompactWidth = maxWidth < 360.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // TOP STRIP + REAL LOCAL STATUS GAUGES
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TopStatusStrip(
                        state = uiState.assistantState,
                        clockText = uiState.clockText,
                        onSettingsClick = { showSettings = true }
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Compact real-state circular gauges (inspired by Reference Image 1 left column)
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
                                sizeDp = if (isCompactWidth) 58.dp else 66.dp
                            )
                            MiniCircularGauge(
                                topLabel = "VOICE",
                                centerValue = if (uiState.isMuted) "OFF" else "UI",
                                bottomLabel = if (uiState.isMuted) "MUTED" else "PH-2",
                                sweepFraction = if (uiState.isMuted) 0.15f else 0.50f,
                                accentColor = if (uiState.isMuted) MeemoColors.MutedSlate else MeemoColors.AmberAccent,
                                sizeDp = if (isCompactWidth) 58.dp else 66.dp
                            )
                            MiniCircularGauge(
                                topLabel = "LOCAL",
                                centerValue = "OK",
                                bottomLabel = "MEM-1",
                                sweepFraction = if (uiState.preferredName.isNotBlank()) 1f else 0.35f,
                                accentColor = MeemoColors.CyanElectric,
                                sizeDp = if (isCompactWidth) 58.dp else 66.dp
                            )
                        }
                    }
                }

                // CENTRAL ANIMATED RADIAL AI CORE
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MeemoOrbCanvas(
                        state = uiState.assistantState,
                        reducedMotion = uiState.isReducedMotion,
                        isActive = isLifecycleActive,
                        modifier = Modifier.widthIn(
                            max = if (!uiState.hasCompletedOnboarding) 240.dp else 330.dp
                        )
                    )
                }

                // BOTTOM SECTION: Either first-run onboarding or active HUD greeting & controls
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Honest transient status notice banner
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
                                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                        // Greeting / active caption card
                        val cardShape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(cardShape)
                                .background(MeemoColors.BgSurface)
                                .border(1.dp, MeemoColors.BgCardBorder, cardShape)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (uiState.isSessionEnded) {
                                    "Session ended, ${uiState.preferredName}."
                                } else {
                                    "${uiState.greetingLine}."
                                },
                                style = MaterialTheme.typography.displaySmall,
                                textAlign = TextAlign.Center,
                                color = MeemoColors.IceWhite
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = uiState.assistantState.captionHint,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                color = MeemoColors.TextSecondary
                            )
                        }

                        // Primary action bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HudActionButton(
                                label = if (uiState.assistantState == AssistantState.LISTENING) "Stop" else "Listen",
                                accentColor = if (uiState.assistantState == AssistantState.LISTENING) {
                                    MeemoColors.SuccessTeal
                                } else {
                                    MeemoColors.CyanCore
                                },
                                isActive = uiState.assistantState == AssistantState.LISTENING,
                                onClick = onListenTapped,
                                modifier = Modifier.weight(1.1f)
                            )
                            HudActionButton(
                                label = if (uiState.isMuted) "Muted" else "Voice",
                                accentColor = if (uiState.isMuted) MeemoColors.MutedSlate else MeemoColors.AmberAccent,
                                isActive = !uiState.isMuted,
                                onClick = onMuteTapped,
                                modifier = Modifier.weight(1f)
                            )
                            HudActionButton(
                                label = "Chat",
                                accentColor = MeemoColors.CyanElectric,
                                onClick = onChatTapped,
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

                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }

    if (showSettings) {
        QuickSettingsSheet(
            uiState = uiState,
            onDismiss = { showSettings = false },
            onSaveName = {
                onSubmitName(it)
            },
            onClearName = {
                onClearName()
                showSettings = false
            },
            onToggleReducedMotion = onToggleReducedMotion,
            onPreviewState = onPreviewState
        )
    }
}
