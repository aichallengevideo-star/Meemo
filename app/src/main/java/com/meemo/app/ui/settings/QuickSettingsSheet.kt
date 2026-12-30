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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meemo.app.ai.AiConfig
import com.meemo.app.ai.AiMode
import com.meemo.app.ai.AiProviderPreset
import com.meemo.app.core.AssistantState
import com.meemo.app.core.CloudTtsConfig
import com.meemo.app.core.CloudTtsProvider
import com.meemo.app.core.GEMINI_FEMALE_VOICES
import com.meemo.app.core.HudUiState
import com.meemo.app.core.VoiceMood
import com.meemo.app.ui.hud.HudActionButton
import com.meemo.app.ui.theme.MeemoColors
import java.util.Locale

/**
 * Phase 3 Setup & Diagnostics sheet:
 * - Personalization (preferred name)
 * - Continuous Auto-Listen & Silent Mic Beep controls
 * - Hybrid AI Brain configuration (encrypted Keystore storage, zero hardcoded secrets)
 * - Voice engine selection, rate, pitch & Test Voice
 * - Reduced motion toggle & Orb previewer
 * - Truthful module status matrix
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickSettingsSheet(
    uiState: HudUiState,
    onDismiss: () -> Unit,
    onSaveName: (String) -> Unit,
    onClearName: () -> Unit,
    onToggleContinuous: (Boolean) -> Unit,
    onToggleMuteBeep: (Boolean) -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit,
    onSaveAiConfig: (AiConfig) -> Unit,
    onClearAiKey: () -> Unit,
    onSelectVoiceMood: (VoiceMood) -> Unit,
    onSaveCloudTtsConfig: (CloudTtsConfig) -> Unit,
    onClearCloudTtsKey: () -> Unit,
    onInstallHdVoices: () -> Unit,
    onOpenQuickKeyPopup: () -> Unit,
    onOpenSetupWizard: () -> Unit = {},
    onSelectVoice: (String) -> Unit,
    onRateChanged: (Float) -> Unit,
    onPitchChanged: (Float) -> Unit,
    onTestVoice: () -> Unit,
    onPreviewState: (AssistantState) -> Unit,
    onOpenAccessibilitySettings: () -> Unit = {},
    onToggleScreenNumbers: () -> Unit = {},
    onTestCursorGlide: () -> Unit = {},
    onHideCursorOverlay: () -> Unit = {},
    onUseOllamaPreset: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val agentStatus by com.meemo.app.agent.ScreenAgentBridge.status.collectAsState()
    var editedName by remember(uiState.preferredName) { mutableStateOf(uiState.preferredName) }

    var aiMode by remember(uiState.aiConfig.mode) { mutableStateOf(uiState.aiConfig.mode) }
    var aiPreset by remember(uiState.aiConfig.preset) { mutableStateOf(uiState.aiConfig.preset) }
    var aiBaseUrl by remember(uiState.aiConfig.baseUrl) { mutableStateOf(uiState.aiConfig.baseUrl) }
    var aiModel by remember(uiState.aiConfig.model) { mutableStateOf(uiState.aiConfig.model) }
    var aiApiKey by remember(uiState.aiConfig.apiKey) { mutableStateOf(uiState.aiConfig.apiKey) }
    var showAiKey by remember { mutableStateOf(false) }

    var ttsProvider by remember(uiState.cloudTtsConfig.provider) { mutableStateOf(uiState.cloudTtsConfig.provider) }
    var ttsBaseUrl by remember(uiState.cloudTtsConfig.baseUrl) { mutableStateOf(uiState.cloudTtsConfig.baseUrl) }
    var ttsModel by remember(uiState.cloudTtsConfig.model) { mutableStateOf(uiState.cloudTtsConfig.model) }
    var ttsVoiceId by remember(uiState.cloudTtsConfig.voiceId) { mutableStateOf(uiState.cloudTtsConfig.voiceId) }
    var ttsApiKey by remember(uiState.cloudTtsConfig.apiKey) { mutableStateOf(uiState.cloudTtsConfig.apiKey) }
    var showTtsKey by remember { mutableStateOf(false) }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "MEEMO SETUP & AI BRAIN",
                style = MaterialTheme.typography.titleLarge,
                color = MeemoColors.CyanCore
            )

            HudActionButton(
                label = "Quick API Key & Human Voice Popup",
                accentColor = MeemoColors.AmberAccent,
                isActive = true,
                onClick = {
                    onDismiss()
                    onOpenQuickKeyPopup()
                },
                modifier = Modifier.fillMaxWidth()
            )
            HudActionButton(
                label = "Permissions & Offline Voice Pack Wizard",
                accentColor = MeemoColors.CyanCore,
                onClick = {
                    onDismiss()
                    onOpenSetupWizard()
                },
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.35f))

            // OpenSky / Skydive AI Cursor Control Panel (0 API Key!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MeemoColors.BgDeepNavy)
                    .border(
                        1.dp,
                        if (agentStatus.isServiceEnabled) MeemoColors.SuccessTeal else MeemoColors.CyanCore.copy(alpha = 0.6f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SKYDIVE AI CURSOR (0 API KEY)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MeemoColors.CyanCore
                    )
                    Text(
                        text = if (agentStatus.isServiceEnabled) "ACTIVE ✓" else "OFF",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (agentStatus.isServiceEnabled) MeemoColors.SuccessTeal else MeemoColors.AmberSoft
                    )
                }
                Text(
                    text = "Voice: \"numbers dikhao\", \"5 click karo\", \"cursor upar/left/right\", \"scroll down\", \"Search par click karo\", \"type hello\", \"back\". Passwords & UPI apps auto-blocked!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MeemoColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HudActionButton(
                        label = if (agentStatus.isServiceEnabled) "Settings" else "Enable Cursor",
                        accentColor = if (agentStatus.isServiceEnabled) MeemoColors.SuccessTeal else MeemoColors.AmberAccent,
                        isActive = !agentStatus.isServiceEnabled,
                        onClick = onOpenAccessibilitySettings
                    )
                    HudActionButton(
                        label = if (agentStatus.showingNumbers) "Hide #" else "Show #",
                        accentColor = MeemoColors.CyanCore,
                        onClick = {
                            onDismiss()
                            onToggleScreenNumbers()
                        }
                    )
                    HudActionButton(
                        label = "Test Glide",
                        accentColor = MeemoColors.CyanElectric,
                        onClick = {
                            onDismiss()
                            onTestCursorGlide()
                        }
                    )
                    HudActionButton(
                        label = "Hide",
                        accentColor = MeemoColors.MutedSlate,
                        onClick = onHideCursorOverlay
                    )
                }
            }

            // Preferred Name
            Text("PERSONALIZATION (LOCAL ONLY)", style = MaterialTheme.typography.labelMedium)
            OutlinedTextField(
                value = editedName,
                onValueChange = { editedName = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Preferred name") },
                colors = meemoFieldColors()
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
                    modifier = Modifier.weight(0.55f)
                )
            }

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.35f))

            // Listening Behavior Switches
            Text("LISTENING BEHAVIOR", style = MaterialTheme.typography.labelMedium)
            SettingSwitchRow(
                title = "Auto-Listen (Continuous Mode)",
                subtitle = "Automatically keeps listening after MEEMO finishes speaking.",
                checked = uiState.continuousListeningEnabled,
                onCheckedChange = onToggleContinuous
            )
            SettingSwitchRow(
                title = "Mute Mic Start Beep",
                subtitle = "Silences Android's beep briefly when starting SpeechRecognizer.",
                checked = uiState.muteMicBeep,
                onCheckedChange = onToggleMuteBeep
            )

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.35f))

            // PHASE 3: Hybrid AI Brain
            Text("AI BRAIN (PHASE 3 • HYBRID ROUTER)", style = MaterialTheme.typography.labelMedium, color = MeemoColors.AmberSoft)
            Text(
                text = "Keys are encrypted locally with Android Keystore (AES-256-GCM). Free cloud tiers have provider rate limits; hardware queries stay instant & local.",
                style = MaterialTheme.typography.bodyMedium
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AiMode.entries.forEach { mode ->
                    PillChoice(
                        label = mode.label,
                        selected = aiMode == mode,
                        accent = MeemoColors.CyanCore,
                        onClick = { aiMode = mode }
                    )
                }
            }

            if (aiMode != AiMode.LOCAL_ONLY) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiProviderPreset.entries.forEach { preset ->
                        PillChoice(
                            label = preset.label,
                            selected = aiPreset == preset,
                            accent = MeemoColors.AmberAccent,
                            onClick = {
                                aiPreset = preset
                                aiBaseUrl = preset.defaultBaseUrl
                                aiModel = preset.defaultModel
                            }
                        )
                    }
                }
                Text(
                    text = aiPreset.hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MeemoColors.AmberSoft
                )
                OutlinedTextField(
                    value = aiBaseUrl,
                    onValueChange = { aiBaseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("API Base URL") },
                    colors = meemoFieldColors()
                )
                OutlinedTextField(
                    value = aiModel,
                    onValueChange = { aiModel = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Model ID") },
                    colors = meemoFieldColors()
                )
                OutlinedTextField(
                    value = aiApiKey,
                    onValueChange = { aiApiKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(if (uiState.aiConfig.apiKey.isNotBlank()) "API Key (SAVED ✓)" else "API Key (optional for local proxy)") },
                    visualTransformation = if (showAiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    colors = meemoFieldColors()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (showAiKey) "HIDE KEY" else "SHOW KEY",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = MeemoColors.CyanCore,
                        modifier = Modifier.clickable { showAiKey = !showAiKey }
                    )
                    if (uiState.aiConfig.apiKey.isNotBlank()) {
                        Text(
                            text = "SAVED ✓ (${uiState.aiConfig.apiKey.take(4)}•••${uiState.aiConfig.apiKey.takeLast(4)})",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            color = MeemoColors.SuccessTeal
                        )
                    }
                }
            }

            HudActionButton(
                label = "1-Tap Local Ollama (127.0.0.1 • Free No-Key)",
                accentColor = MeemoColors.SuccessTeal,
                onClick = {
                    aiMode = AiMode.HYBRID
                    aiPreset = AiProviderPreset.CUSTOM
                    aiBaseUrl = "http://127.0.0.1:11434/v1"
                    aiModel = "qwen2.5:1.5b"
                    aiApiKey = ""
                    onUseOllamaPreset()
                },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudActionButton(
                    label = "Save AI Config",
                    accentColor = MeemoColors.AmberAccent,
                    isActive = true,
                    onClick = {
                        onSaveAiConfig(
                            AiConfig(
                                mode = aiMode,
                                preset = aiPreset,
                                baseUrl = aiBaseUrl,
                                model = aiModel,
                                apiKey = aiApiKey
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
                HudActionButton(
                    label = "Clear Key",
                    accentColor = MeemoColors.DangerCoral,
                    onClick = {
                        aiApiKey = ""
                        onClearAiKey()
                    },
                    modifier = Modifier.weight(0.55f)
                )
            }

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.35f))

            // Voice Output Tuning (Upgraded: Mood Presets + HD Ranking + Optional Cloud Neural Voice)
            Text(
                text = if (uiState.isTtsReady) "${uiState.activeVoiceBadge} (LIVE)" else "VOICE ENGINE (INITIALIZING)",
                style = MaterialTheme.typography.labelMedium,
                color = if (uiState.isTtsReady) MeemoColors.SuccessTeal else MeemoColors.DangerCoral
            )
            Text("Voice Mood:", style = MaterialTheme.typography.bodyMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VoiceMood.entries.forEach { mood ->
                    PillChoice(
                        label = mood.label,
                        selected = uiState.voiceMood == mood,
                        accent = MeemoColors.AmberAccent,
                        onClick = { onSelectVoiceMood(mood) }
                    )
                }
            }

            Text(
                text = "Voice Provider (Optional Neural Cloud):",
                style = MaterialTheme.typography.bodyMedium
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CloudTtsProvider.entries.forEach { p ->
                    PillChoice(
                        label = p.label,
                        selected = ttsProvider == p,
                        accent = MeemoColors.CyanCore,
                        onClick = {
                            ttsProvider = p
                            if (p != CloudTtsProvider.SYSTEM_HD) {
                                ttsBaseUrl = p.defaultBaseUrl
                                ttsModel = p.defaultModel
                                ttsVoiceId = p.defaultVoiceId
                            }
                        }
                    )
                }
            }
            Text(
                text = ttsProvider.hint,
                style = MaterialTheme.typography.labelSmall,
                color = MeemoColors.AmberSoft
            )

            if (ttsProvider == CloudTtsProvider.GEMINI_TTS) {
                Text("Select Human Female Voice (saves instantly):", style = MaterialTheme.typography.bodyMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GEMINI_FEMALE_VOICES.forEach { gv ->
                        PillChoice(
                            label = gv.label,
                            selected = ttsVoiceId == gv.id,
                            accent = MeemoColors.AmberAccent,
                            onClick = {
                                ttsVoiceId = gv.id
                                onSaveCloudTtsConfig(
                                    CloudTtsConfig(
                                        provider = CloudTtsProvider.GEMINI_TTS,
                                        baseUrl = ttsBaseUrl.ifBlank { CloudTtsProvider.GEMINI_TTS.defaultBaseUrl },
                                        model = ttsModel.ifBlank { CloudTtsProvider.GEMINI_TTS.defaultModel },
                                        voiceId = gv.id,
                                        apiKey = ttsApiKey.ifBlank { if (aiPreset == AiProviderPreset.GEMINI) aiApiKey else "" }
                                    )
                                )
                            }
                        )
                    }
                }
            }

            if (ttsProvider != CloudTtsProvider.SYSTEM_HD) {
                OutlinedTextField(
                    value = ttsBaseUrl,
                    onValueChange = { ttsBaseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("TTS Base URL") },
                    colors = meemoFieldColors()
                )
                OutlinedTextField(
                    value = ttsModel,
                    onValueChange = { ttsModel = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("TTS Model") },
                    colors = meemoFieldColors()
                )
                OutlinedTextField(
                    value = ttsVoiceId,
                    onValueChange = { ttsVoiceId = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Voice ID (e.g. Leda / Aoede / Sarah / nova)") },
                    colors = meemoFieldColors()
                )
                OutlinedTextField(
                    value = ttsApiKey,
                    onValueChange = { ttsApiKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(if (uiState.cloudTtsConfig.apiKey.isNotBlank()) "TTS API Key (SAVED ✓)" else "TTS API Key (encrypted locally)") },
                    visualTransformation = if (showTtsKey) VisualTransformation.None else PasswordVisualTransformation(),
                    colors = meemoFieldColors()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (showTtsKey) "HIDE KEY" else "SHOW KEY",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = MeemoColors.CyanCore,
                        modifier = Modifier.clickable { showTtsKey = !showTtsKey }
                    )
                    if (uiState.cloudTtsConfig.apiKey.isNotBlank()) {
                        Text(
                            text = "ACTIVE KEY ✓ (${uiState.cloudTtsConfig.apiKey.take(4)}•••${uiState.cloudTtsConfig.apiKey.takeLast(4)})",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            color = MeemoColors.SuccessTeal
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudActionButton(
                    label = "Save Voice",
                    accentColor = MeemoColors.CyanCore,
                    isActive = true,
                    onClick = {
                        onSaveCloudTtsConfig(
                            CloudTtsConfig(
                                provider = ttsProvider,
                                baseUrl = ttsBaseUrl,
                                model = ttsModel,
                                voiceId = ttsVoiceId,
                                apiKey = ttsApiKey
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
                if (ttsProvider != CloudTtsProvider.SYSTEM_HD) {
                    HudActionButton(
                        label = "Clear Key",
                        accentColor = MeemoColors.DangerCoral,
                        onClick = {
                            ttsApiKey = ""
                            onClearCloudTtsKey()
                        },
                        modifier = Modifier.weight(0.55f)
                    )
                }
            }

            Text(
                text = "Speech Rate: ${String.format(Locale.ENGLISH, "%.2f", uiState.ttsRate)}x",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = uiState.ttsRate,
                onValueChange = onRateChanged,
                valueRange = 0.75f..1.35f,
                colors = SliderDefaults.colors(
                    thumbColor = MeemoColors.CyanCore,
                    activeTrackColor = MeemoColors.CyanCore
                )
            )
            Text(
                text = "Pitch (Soft/Warm Tune): ${String.format(Locale.ENGLISH, "%.2f", uiState.ttsPitch)}",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = uiState.ttsPitch,
                onValueChange = onPitchChanged,
                valueRange = 0.85f..1.30f,
                colors = SliderDefaults.colors(
                    thumbColor = MeemoColors.AmberAccent,
                    activeTrackColor = MeemoColors.AmberAccent
                )
            )

            if (uiState.availableVoices.isNotEmpty()) {
                Text(
                    text = "Phone HD Voices (tap any to hear preview & select):",
                    style = MaterialTheme.typography.labelSmall,
                    color = MeemoColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    uiState.availableVoices.take(12).forEach { voice ->
                        PillChoice(
                            label = voice.displayLabel,
                            selected = voice.name == uiState.ttsVoiceName,
                            accent = if (voice.isHighQuality) MeemoColors.SuccessTeal else MeemoColors.CyanCore,
                            onClick = { onSelectVoice(voice.name) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudActionButton(
                    label = "Test Voice",
                    accentColor = MeemoColors.AmberAccent,
                    isActive = uiState.isTtsReady,
                    onClick = onTestVoice,
                    modifier = Modifier.weight(1f)
                )
                HudActionButton(
                    label = "HD Packs",
                    accentColor = MeemoColors.CyanElectric,
                    onClick = onInstallHdVoices,
                    modifier = Modifier.weight(0.7f)
                )
            }

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.35f))

            SettingSwitchRow(
                title = "Reduced Motion / Low Power",
                subtitle = "Pauses continuous orb rotation to save battery.",
                checked = uiState.isReducedMotion,
                onCheckedChange = onToggleReducedMotion
            )

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.35f))

            // Orb state preview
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
                ModuleStatusRow("HUD, Anime Girl & Telemetry", "LIVE (Phase 1+)", MeemoColors.SuccessTeal)
                ModuleStatusRow("Continuous Voice & Chat", "LIVE (Phase 2+)", MeemoColors.SuccessTeal)
                ModuleStatusRow("Hybrid AI Router + Keystore", "LIVE (Phase 3)", MeemoColors.SuccessTeal)
                ModuleStatusRow("Persistent Memory Manager", "LIVE (Phase 4)", MeemoColors.SuccessTeal)
                ModuleStatusRow("Floating Anime Avatar Overlay", "LIVE (Phase 5)", MeemoColors.SuccessTeal)
                ModuleStatusRow("Foreground Session & Wake Prep", "LIVE (Phase 6)", MeemoColors.SuccessTeal)
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MeemoColors.BgVoid,
                checkedTrackColor = MeemoColors.CyanCore,
                uncheckedBorderColor = MeemoColors.MutedSlate
            )
        )
    }
}

@Composable
private fun PillChoice(
    label: String,
    selected: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (selected) MeemoColors.BgVoid else MeemoColors.IceWhite,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) accent else MeemoColors.BgDeepNavy)
            .border(1.dp, if (selected) accent else MeemoColors.MutedSlate, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp)
    )
}

@Composable
private fun meemoFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MeemoColors.CyanCore,
    unfocusedBorderColor = MeemoColors.MutedSlate,
    focusedTextColor = MeemoColors.IceWhite,
    unfocusedTextColor = MeemoColors.IceWhite,
    cursorColor = MeemoColors.CyanCore
)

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
