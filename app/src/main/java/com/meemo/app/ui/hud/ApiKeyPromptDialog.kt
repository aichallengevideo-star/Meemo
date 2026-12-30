package com.meemo.app.ui.hud

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.meemo.app.core.GEMINI_FEMALE_VOICES
import com.meemo.app.ui.theme.MeemoColors

enum class QuickKeyProvider(
    val label: String,
    val helpText: String,
    val portalUrl: String,
    val supportsUnifiedBrainAndVoice: Boolean
) {
    GEMINI_FREE(
        label = "GEMINI (FREE)",
        helpText = "1 FREE key = Human Female Voice + Smart AI Brain! Open aistudio.google.com → Create API key.",
        portalUrl = "https://aistudio.google.com/apikey",
        supportsUnifiedBrainAndVoice = true
    ),
    ELEVENLABS(
        label = "ELEVENLABS",
        helpText = "Ultra-natural warm female voice 'Sarah' (free ~10k chars/mo). Open elevenlabs.io → Profile → API Keys.",
        portalUrl = "https://elevenlabs.io/app/settings/api-keys",
        supportsUnifiedBrainAndVoice = false
    ),
    GROQ_FREE(
        label = "GROQ (FREE)",
        helpText = "Fast free AI Brain from console.groq.com → API Keys.",
        portalUrl = "https://console.groq.com/keys",
        supportsUnifiedBrainAndVoice = false
    ),
    OPENROUTER(
        label = "OPENROUTER",
        helpText = "Free ':free' AI models from openrouter.ai/keys.",
        portalUrl = "https://openrouter.ai/keys",
        supportsUnifiedBrainAndVoice = false
    )
}

data class ApiKeyDialogState(
    val title: String = "API Key Setup",
    val reason: String = "Paste a free key once to unlock MEEMO's human female voice and smart AI brain.",
    val defaultProvider: QuickKeyProvider = QuickKeyProvider.GEMINI_FREE,
    val pendingPromptToRetry: String? = null,
    val testVoiceAfterSave: Boolean = true
)

/**
 * Sci-fi API key popup that now PRE-FILLS saved keys, displays a green `SAVED ✓` badge,
 * and includes a Show/Hide toggle so the key box NEVER looks empty after saving!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApiKeyPromptDialog(
    dialogState: ApiKeyDialogState,
    existingKeys: Map<QuickKeyProvider, String> = emptyMap(),
    currentGeminiVoice: String = "Leda",
    onDismiss: () -> Unit,
    onSave: (
        provider: QuickKeyProvider,
        apiKey: String,
        useForVoiceToo: Boolean,
        geminiVoiceId: String
    ) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var selectedProvider by remember(dialogState) { mutableStateOf(dialogState.defaultProvider) }
    var keyInput by remember(selectedProvider, existingKeys) {
        mutableStateOf(existingKeys[selectedProvider].orEmpty())
    }
    var showKeyPlain by remember { mutableStateOf(false) }
    var useForVoiceToo by remember(dialogState) { mutableStateOf(true) }
    var selectedGeminiVoice by remember(currentGeminiVoice) {
        mutableStateOf(currentGeminiVoice.ifBlank { "Leda" })
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val savedForSelected = existingKeys[selectedProvider].orEmpty()
    val maskedPreview = if (savedForSelected.length >= 8) {
        "${savedForSelected.take(4)}••••${savedForSelected.takeLast(4)}"
    } else if (savedForSelected.isNotEmpty()) {
        "••••"
    } else ""

    val shape = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .clip(shape)
                .background(MeemoColors.BgSurfaceSolid)
                .border(1.4.dp, MeemoColors.CyanCore.copy(alpha = 0.72f), shape)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MEEMO • QUICK KEY SETUP",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    letterSpacing = 1.4.sp,
                    color = MeemoColors.AmberSoft
                )
                if (savedForSelected.isNotEmpty()) {
                    Text(
                        text = "SAVED ✓ ($maskedPreview)",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.5.sp,
                        color = MeemoColors.SuccessTeal
                    )
                }
            }
            Text(
                text = dialogState.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MeemoColors.IceWhite
            )
            Text(
                text = dialogState.reason,
                style = MaterialTheme.typography.bodyMedium,
                color = MeemoColors.TextSecondary
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QuickKeyProvider.entries.forEach { p ->
                    val selected = p == selectedProvider
                    val hasSaved = existingKeys[p].orEmpty().isNotEmpty()
                    Text(
                        text = if (hasSaved) "${p.label} ✓" else p.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MeemoColors.BgVoid else MeemoColors.IceWhite,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (selected) MeemoColors.CyanCore else MeemoColors.BgDeepNavy)
                            .border(
                                1.dp,
                                when {
                                    selected -> MeemoColors.CyanCore
                                    hasSaved -> MeemoColors.SuccessTeal.copy(alpha = 0.7f)
                                    else -> MeemoColors.MutedSlate
                                },
                                RoundedCornerShape(6.dp)
                            )
                            .clickable {
                                selectedProvider = p
                                errorMsg = null
                            }
                            .padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MeemoColors.BgDeepNavy)
                    .border(1.dp, MeemoColors.AmberAccent.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = selectedProvider.helpText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MeemoColors.AmberSoft
                )
                Text(
                    text = "OPEN GET-KEY PAGE ↗",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = MeemoColors.CyanCore,
                    modifier = Modifier.clickable {
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(selectedProvider.portalUrl))
                            )
                        } catch (_: Exception) {
                        }
                    }
                )
            }

            if (selectedProvider == QuickKeyProvider.GEMINI_FREE) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = useForVoiceToo,
                        onCheckedChange = { useForVoiceToo = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = MeemoColors.CyanCore,
                            checkmarkColor = MeemoColors.BgVoid
                        )
                    )
                    Text(
                        text = "Use same key for Human Female Voice",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MeemoColors.IceWhite
                    )
                }
                if (useForVoiceToo) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GEMINI_FEMALE_VOICES.forEach { v ->
                            val selected = selectedGeminiVoice == v.id
                            Text(
                                text = v.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MeemoColors.BgVoid else MeemoColors.IceWhite,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (selected) MeemoColors.AmberAccent else MeemoColors.BgDeepNavy)
                                    .border(
                                        1.dp,
                                        if (selected) MeemoColors.AmberAccent else MeemoColors.MutedSlate,
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable { selectedGeminiVoice = v.id }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = {
                        keyInput = it
                        errorMsg = null
                    },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text(if (savedForSelected.isNotEmpty()) "API Key (Saved)" else "Paste API Key") },
                    visualTransformation = if (showKeyPlain) VisualTransformation.None else PasswordVisualTransformation(),
                    isError = errorMsg != null,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MeemoColors.CyanCore,
                        unfocusedBorderColor = if (savedForSelected.isNotEmpty()) MeemoColors.SuccessTeal else MeemoColors.MutedSlate,
                        focusedTextColor = MeemoColors.IceWhite,
                        unfocusedTextColor = MeemoColors.IceWhite,
                        cursorColor = MeemoColors.CyanCore
                    )
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HudActionButton(
                        label = "Paste",
                        accentColor = MeemoColors.CyanElectric,
                        onClick = {
                            val pasted = clipboard.getText()?.text
                                ?.let { com.meemo.app.data.SecureKeyStore.sanitizeApiKey(it) }
                                .orEmpty()
                            if (pasted.isNotEmpty()) {
                                keyInput = pasted
                                errorMsg = null
                            } else {
                                errorMsg = "Clipboard is empty."
                            }
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (showKeyPlain) "HIDE KEY" else "SHOW KEY",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = MeemoColors.CyanCore,
                    modifier = Modifier.clickable { showKeyPlain = !showKeyPlain }
                )
                Text(
                    text = "Encrypted locally (AES-256-GCM)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MeemoColors.TextSecondary
                )
            }

            if (errorMsg != null) {
                Text(
                    text = errorMsg.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MeemoColors.DangerCoral
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudActionButton(
                    label = "Close",
                    accentColor = MeemoColors.MutedSlate,
                    onClick = onDismiss,
                    modifier = Modifier.weight(0.75f)
                )
                HudActionButton(
                    label = "Save & Test Voice",
                    accentColor = MeemoColors.CyanCore,
                    isActive = true,
                    onClick = {
                        val clean = com.meemo.app.data.SecureKeyStore.sanitizeApiKey(keyInput)
                        if (clean.length < 10) {
                            errorMsg = "Please paste a valid API key."
                        } else {
                            onSave(selectedProvider, clean, useForVoiceToo, selectedGeminiVoice)
                        }
                    },
                    modifier = Modifier.weight(1.25f)
                )
            }
        }
    }
}
