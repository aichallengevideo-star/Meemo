package com.meemo.app.ui.hud

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meemo.app.core.AssistantState
import com.meemo.app.core.HudUiState
import com.meemo.app.ui.theme.MeemoColors

/**
 * Polished sci-fi bottom Command Console combining:
 * 1. Dedicated Comms / Transcript readout card (clear YOU vs MEEMO rows + AUTO-LISTEN toggle + AI badge)
 * 2. Hero center circular MIC button flanked by icon-equipped VOICE and CHAT buttons
 * 3. Sleek compact session utility bar (PAUSE/RESUME, MINIMIZE, END)
 */
@Composable
fun CommandDock(
    uiState: HudUiState,
    showChatActive: Boolean,
    onMicClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onChatClick: () -> Unit,
    onOpenKeyPopup: () -> Unit,
    onToggleContinuous: () -> Unit,
    onPauseOrResumeClick: () -> Unit,
    onMinimizeClick: () -> Unit,
    onEndClick: () -> Unit,
    bootStage: Int = 6,
    modifier: Modifier = Modifier
) {
    val dockShape = CutCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
    val isListening = uiState.assistantState == AssistantState.LISTENING || uiState.isContinuousSessionActive
    val micAccent by animateColorAsState(
        targetValue = when {
            uiState.assistantState == AssistantState.LISTENING -> MeemoColors.SuccessTeal
            uiState.isContinuousSessionActive -> MeemoColors.CyanCore
            uiState.assistantState == AssistantState.SPEAKING -> MeemoColors.AmberAccent
            else -> MeemoColors.CyanCore
        },
        animationSpec = tween(250),
        label = "micAccent"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(dockShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MeemoColors.BgSurface.copy(alpha = 0.94f),
                        MeemoColors.BgDeepNavy.copy(alpha = 0.98f)
                    )
                )
            )
            .border(1.dp, MeemoColors.CyanCore.copy(alpha = 0.36f), dockShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // 1. COMMS & TRANSCRIPT CARD
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MeemoColors.BgVoid.copy(alpha = 0.68f))
                .border(1.dp, MeemoColors.MutedSlate.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                .clickable(onClick = onChatClick)
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Header strip inside comms panel
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                when (uiState.assistantState) {
                                    AssistantState.LISTENING -> MeemoColors.SuccessTeal
                                    AssistantState.SPEAKING -> MeemoColors.AmberAccent
                                    AssistantState.THINKING -> MeemoColors.AmberSoft
                                    AssistantState.PAUSED -> MeemoColors.MutedSlate
                                    else -> MeemoColors.CyanCore
                                }
                            )
                    )
                    Text(
                        text = uiState.lastReplySourceBadge,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.2.sp,
                        letterSpacing = 1.sp,
                        color = MeemoColors.CyanCore
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val hasHumanVoice = uiState.cloudTtsConfig.isCloudActive
                    val hasAiKey = uiState.aiConfig.isCloudConfigured
                    if (!hasHumanVoice || !hasAiKey) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MeemoColors.AmberAccent.copy(alpha = 0.20f))
                                .border(0.9.dp, MeemoColors.AmberAccent.copy(alpha = 0.8f), RoundedCornerShape(50))
                                .clickable(onClick = onOpenKeyPopup)
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (!hasHumanVoice) "HUMAN VOICE • KEY" else "AI KEY",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 7.sp,
                                letterSpacing = 0.6.sp,
                                color = MeemoColors.AmberSoft
                            )
                        }
                    }

                    // Continuous Auto-Listen toggle pill
                    val autoOn = uiState.continuousListeningEnabled
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (autoOn) MeemoColors.SuccessTeal.copy(alpha = 0.16f)
                                else MeemoColors.BgSurfaceSolid
                            )
                            .border(
                                0.9.dp,
                                if (autoOn) MeemoColors.SuccessTeal.copy(alpha = 0.68f)
                                else MeemoColors.MutedSlate.copy(alpha = 0.5f),
                                RoundedCornerShape(50)
                            )
                            .clickable(onClick = onToggleContinuous)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (autoOn) "AUTO • ON" else "AUTO • OFF",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 7.sp,
                            letterSpacing = 0.6.sp,
                            color = if (autoOn) MeemoColors.SuccessTeal else MeemoColors.TextSecondary
                        )
                    }
                }
            }

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.22f), thickness = 0.7.dp)

            // Live User Transcript line (if listening or recently spoken)
            if (uiState.liveTranscript.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .height(14.dp)
                            .background(MeemoColors.SuccessTeal)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = "YOU: ${uiState.liveTranscript}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        color = MeemoColors.SuccessTeal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // MEEMO Greeting / Active Reply block
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(30.dp)
                        .background(MeemoColors.AmberAccent.copy(alpha = 0.9f))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (uiState.isSessionEnded) {
                            "Session ended, ${uiState.preferredName}."
                        } else {
                            "${uiState.greetingLine}."
                        },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MeemoColors.IceWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            uiState.isSessionEnded -> "Tap Listen anytime to restart."
                            uiState.assistantState == AssistantState.LISTENING -> "Listening... speak naturally (beep muted)."
                            uiState.assistantState == AssistantState.THINKING -> "Thinking via ${uiState.aiConfig.mode.label} router..."
                            uiState.lastAssistantReply.isNotBlank() -> uiState.lastAssistantReply
                            else -> uiState.assistantState.captionHint
                        },
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MeemoColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 2. HERO PRIMARY CONTROL BAR (VOICE — HERO MIC — CHAT) with choreographed boot reveal
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = bootStage >= 3,
                enter = fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.8f),
                modifier = Modifier.weight(1f)
            ) {
                DockIconTile(
                    label = when {
                        uiState.assistantState == AssistantState.SPEAKING -> "STOP"
                        uiState.isMuted -> "MUTED"
                        else -> "VOICE"
                    },
                    accent = when {
                        uiState.assistantState == AssistantState.SPEAKING -> MeemoColors.DangerCoral
                        uiState.isMuted -> MeemoColors.MutedSlate
                        else -> MeemoColors.AmberAccent
                    },
                    isActive = !uiState.isMuted || uiState.assistantState == AssistantState.SPEAKING,
                    onClick = onVoiceClick,
                    modifier = Modifier.fillMaxWidth()
                ) { col ->
                    SpeakerIcon(color = col, muted = uiState.isMuted)
                }
            }

            AnimatedVisibility(
                visible = bootStage >= 4,
                enter = fadeIn(tween(280)) + scaleIn(tween(280), initialScale = 0.65f)
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    micAccent.copy(alpha = if (isListening) 0.42f else 0.22f),
                                    MeemoColors.BgVoid
                                )
                            )
                        )
                        .border(
                            width = if (isListening) 2.2.dp else 1.5.dp,
                            color = micAccent,
                            shape = CircleShape
                        )
                        .clickable(onClick = onMicClick)
                        .semantics { contentDescription = if (isListening) "Stop listening" else "Start listening" },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        MicIcon(
                            color = if (isListening) MeemoColors.IceWhite else micAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = if (isListening) "ON" else "MIC",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 7.5.sp,
                            letterSpacing = 0.8.sp,
                            color = if (isListening) MeemoColors.IceWhite else micAccent
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = bootStage >= 5,
                enter = fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.8f),
                modifier = Modifier.weight(1f)
            ) {
                DockIconTile(
                    label = if (uiState.chatMessages.isNotEmpty()) "CHAT (${uiState.chatMessages.size})" else "CHAT",
                    accent = MeemoColors.CyanElectric,
                    isActive = showChatActive,
                    onClick = onChatClick,
                    modifier = Modifier.fillMaxWidth()
                ) { col ->
                    ChatIcon(color = col)
                }
            }
        }

        // 3. COMPACT SESSION UTILITY BAR
        AnimatedVisibility(
            visible = bootStage >= 5,
            enter = fadeIn(tween(300))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UtilityChip(
                    label = if (uiState.assistantState == AssistantState.PAUSED) "RESUME" else "PAUSE",
                    accent = MeemoColors.CyanElectric,
                    onClick = onPauseOrResumeClick,
                    modifier = Modifier.weight(1f)
                )
                UtilityChip(
                    label = "MINIMIZE",
                    accent = MeemoColors.MutedSlate,
                    onClick = onMinimizeClick,
                    modifier = Modifier.weight(1f)
                )
                UtilityChip(
                    label = "END",
                    accent = MeemoColors.DangerCoral,
                    onClick = onEndClick,
                    modifier = Modifier.weight(0.9f)
                )
            }
        }
    }
}

@Composable
private fun DockIconTile(
    label: String,
    accent: Color,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit
) {
    val shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp)
    val contentCol = if (isActive) MeemoColors.IceWhite else accent
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(if (isActive) accent.copy(alpha = 0.22f) else MeemoColors.BgVoid.copy(alpha = 0.55f))
            .border(1.dp, if (isActive) accent else accent.copy(alpha = 0.45f), shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            icon(contentCol)
            Text(
                text = label,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 0.9.sp,
                color = contentCol,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun UtilityChip(
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier = modifier
            .height(31.dp)
            .clip(shape)
            .background(MeemoColors.BgVoid.copy(alpha = 0.5f))
            .border(0.9.dp, accent.copy(alpha = 0.46f), shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            color = accent,
            maxLines = 1
        )
    }
}

@Composable
private fun MicIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // Capsule
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.34f, h * 0.08f),
            size = Size(w * 0.32f, h * 0.48f),
            cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
            style = Stroke(width = 2.dp.toPx())
        )
        // Cradle arc
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.20f, h * 0.28f),
            size = Size(w * 0.60f, h * 0.44f),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        )
        // Stem + base
        drawLine(color, Offset(w * 0.5f, h * 0.72f), Offset(w * 0.5f, h * 0.90f), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.90f), Offset(w * 0.66f, h * 0.90f), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
    }
}

@Composable
private fun SpeakerIcon(color: Color, muted: Boolean) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val cone = Path().apply {
            moveTo(w * 0.14f, h * 0.36f)
            lineTo(w * 0.36f, h * 0.36f)
            lineTo(w * 0.60f, h * 0.16f)
            lineTo(w * 0.60f, h * 0.84f)
            lineTo(w * 0.36f, h * 0.64f)
            lineTo(w * 0.14f, h * 0.64f)
            close()
        }
        drawPath(cone, color = color, style = Stroke(width = 1.6.dp.toPx()))
        if (muted) {
            drawLine(color, Offset(w * 0.72f, h * 0.32f), Offset(w * 0.94f, h * 0.68f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(color, Offset(w * 0.94f, h * 0.32f), Offset(w * 0.72f, h * 0.68f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
        } else {
            drawArc(
                color = color,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(w * 0.56f, h * 0.28f),
                size = Size(w * 0.30f, h * 0.44f),
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun ChatIcon(color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val bubble = Path().apply {
            moveTo(w * 0.12f, h * 0.18f)
            lineTo(w * 0.88f, h * 0.18f)
            lineTo(w * 0.88f, h * 0.68f)
            lineTo(w * 0.44f, h * 0.68f)
            lineTo(w * 0.22f, h * 0.88f)
            lineTo(w * 0.22f, h * 0.68f)
            lineTo(w * 0.12f, h * 0.68f)
            close()
        }
        drawPath(bubble, color = color, style = Stroke(width = 1.5.dp.toPx()))
        drawLine(color, Offset(w * 0.28f, h * 0.38f), Offset(w * 0.72f, h * 0.38f), strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.28f, h * 0.52f), Offset(w * 0.58f, h * 0.52f), strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
    }
}
