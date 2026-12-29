package com.meemo.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.meemo.app.core.AssistantState
import com.meemo.app.core.HudUiState
import com.meemo.app.ui.hud.HudActionButton
import com.meemo.app.ui.theme.MeemoColors
import java.util.Locale

/**
 * Phase 2 Setup & Diagnostics sheet:
 * - Edit or clear locally saved preferred name
 * - Voice engine selection, speech rate & pitch tuning + Test Voice button
 * - Reduced motion / low-power animations
 * - Orb animation state previewer
 * - Truthful module status across PRD Phases 1–6
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickSettingsSheet(
    uiState: HudUiState,
    onDismiss: () -> Unit,
    onSaveName: (String) -> Unit,
    onClearName: () -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit,
    onSelectVoice: (String) -> Unit,
    onRateChanged: (Float) -> Unit,
    onPitchChanged: (Float) -> Unit,
    onTestVoice: () -> Unit,
    onPreviewState: (AssistantState) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var editedName by remember(uiState.preferredName) { mutableStateOf(uiState.preferredName) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MeemoColors.BgSurfaceSolid,
        contentColor = MeemoColors.IceWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "MEEMO SETUP & DIAGNOSTICS",
                style = MaterialTheme.typography.titleLarge,
                color = MeemoColors.CyanCore
            )

            // Preferred Name section
            Text("PERSONALIZATION (LOCAL ONLY)", style = MaterialTheme.typography.labelMedium)
            OutlinedTextField(
                value = editedName,
                onValueChange = { editedName = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Preferred name") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MeemoColors.CyanCore,
                    unfocusedBorderColor = MeemoColors.MutedSlate,
                    focusedTextColor = MeemoColors.IceWhite,
                    unfocusedTextColor = MeemoColors.IceWhite,
                    cursorColor = MeemoColors.CyanCore
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HudActionButton(
                    label = "Update Name",
                    accentColor = MeemoColors.CyanCore,
                    isActive = true,
                    onClick = { onSaveName(editedName) },
                    modifier = Modifier.weight(1f)
                )
                HudActionButton(
                    label = "Clear",
                    accentColor = MeemoColors.DangerCoral,
                    onClick = {
                        editedName = ""
                        onClearName()
                    },
                    modifier = Modifier.weight(0.6f)
                )
            }

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.35f))

            // Voice Output Tuning (Phase 2)
            Text(
                text = if (uiState.isTtsReady) "VOICE ENGINE (LIVE)" else "VOICE ENGINE (INITIALIZING / UNAVAILABLE)",
                style = MaterialTheme.typography.labelMedium,
                color = if (uiState.isTtsReady) MeemoColors.AmberSoft else MeemoColors.DangerCoral
            )

            Text(
                text = "Speech Rate: ${String.format(Locale.ENGLISH, "%.2f", uiState.ttsRate)}x",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = uiState.ttsRate,
                onValueChange = onRateChanged,
                valueRange = 0.7f..1.4f,
                colors = SliderDefaults.colors(
                    thumbColor = MeemoColors.CyanCore,
                    activeTrackColor = MeemoColors.CyanCore
                )
            )

            Text(
                text = "Pitch (Warm/Robotic Tune): ${String.format(Locale.ENGLISH, "%.2f", uiState.ttsPitch)}",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = uiState.ttsPitch,
                onValueChange = onPitchChanged,
                valueRange = 0.75f..1.45f,
                colors = SliderDefaults.colors(
                    thumbColor = MeemoColors.AmberAccent,
                    activeTrackColor = MeemoColors.AmberAccent
                )
            )

            if (uiState.availableVoices.isNotEmpty()) {
                Text("Select Voice (${uiState.availableVoices.size} detected):", style = MaterialTheme.typography.bodyMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    uiState.availableVoices.take(8).forEach { voice ->
                        val selected = voice.name == uiState.ttsVoiceName
                        Text(
                            text = voice.displayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MeemoColors.BgVoid else MeemoColors.IceWhite,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (selected) MeemoColors.CyanCore else MeemoColors.BgDeepNavy
                                )
                                .border(
                                    1.dp,
                                    if (selected) MeemoColors.CyanCore else MeemoColors.MutedSlate,
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable { onSelectVoice(voice.name) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            HudActionButton(
                label = "Test MEEMO Voice",
                accentColor = MeemoColors.AmberAccent,
                isActive = uiState.isTtsReady,
                onClick = onTestVoice,
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.35f))

            // Motion / Power safeguard
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Reduced Motion / Low Power", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Pauses continuous orb rotation to save battery.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Switch(
                    checked = uiState.isReducedMotion,
                    onCheckedChange = onToggleReducedMotion,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MeemoColors.BgVoid,
                        checkedTrackColor = MeemoColors.CyanCore,
                        uncheckedBorderColor = MeemoColors.MutedSlate
                    )
                )
            }

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.35f))

            // Orb animation previewer
            Text("ORB STATE PREVIEW", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    AssistantState.IDLE,
                    AssistantState.LISTENING,
                    AssistantState.THINKING,
                    AssistantState.SPEAKING,
                    AssistantState.PAUSED,
                    AssistantState.OFFLINE
                ).forEach { candidate ->
                    HudActionButton(
                        label = candidate.badgeLabel,
                        accentColor = if (candidate == AssistantState.SPEAKING || candidate == AssistantState.THINKING) {
                            MeemoColors.AmberAccent
                        } else if (candidate == AssistantState.OFFLINE) {
                            MeemoColors.DangerCoral
                        } else {
                            MeemoColors.CyanCore
                        },
                        isActive = uiState.assistantState == candidate,
                        onClick = { onPreviewState(candidate) }
                    )
                }
            }

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.35f))

            // Truthful module status matrix (per PRD §17 item 20)
            Text("MODULE STATUS (PRD PHASES)", style = MaterialTheme.typography.labelMedium)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MeemoColors.BgDeepNavy)
                    .border(1.dp, MeemoColors.MutedSlate.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ModuleStatusRow("HUD, Orb & Live Telemetry", "LIVE (Phase 1+)", MeemoColors.SuccessTeal)
                ModuleStatusRow("Voice STT / TTS & Chat", "LIVE (Phase 2)", MeemoColors.SuccessTeal)
                ModuleStatusRow("Hybrid AI Router", "PENDING (Phase 3)", MeemoColors.AmberSoft)
                ModuleStatusRow("Memory Manager (Room)", "PENDING (Phase 4)", MeemoColors.AmberSoft)
                ModuleStatusRow("Floating Sphere Overlay", "PENDING (Phase 5)", MeemoColors.AmberSoft)
                ModuleStatusRow("Hey Meemo Wake Word", "PENDING (Phase 6)", MeemoColors.AmberSoft)
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ModuleStatusRow(title: String, status: String, color: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, color = MeemoColors.IceWhite)
        Text(text = status, style = MaterialTheme.typography.labelSmall, color = color)
    }
}
