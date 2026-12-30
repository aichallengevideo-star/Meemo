package com.meemo.app.ui.onboarding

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.meemo.app.ai.OllamaHelper
import com.meemo.app.ai.OllamaStatus
import com.meemo.app.ui.hud.HudActionButton
import com.meemo.app.ui.theme.MeemoColors
import kotlinx.coroutines.launch

/**
 * Guided Ollama Local AI Auto-Setup screen for new users (zero API key, 100% free & offline!).
 * - Auto-detects if Ollama is running at `http://127.0.0.1:11434`.
 * - If not installed/running yet: 1-tap Copy setup command + Open Termux (or download Termux link).
 * - If running: 1-tap live model download (`/api/pull` with live progress bar!) and auto-activates MEEMO.
 * - Recommended model adapts automatically to the user's real device RAM!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OllamaSetupDialog(
    totalRamBytes: Long,
    onModelReady: (modelTag: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val totalRamGb = remember(totalRamBytes) { totalRamBytes / (1024.0 * 1024.0 * 1024.0) }
    val recommended = remember(totalRamGb) { OllamaHelper.recommendedModelForRamGb(totalRamGb) }

    var selectedTag by remember(recommended) { mutableStateOf(recommended.tag) }
    var status by remember { mutableStateOf<OllamaStatus?>(null) }
    var checking by remember { mutableStateOf(true) }
    var isPulling by remember { mutableStateOf(false) }
    var pullStatus by remember { mutableStateOf("") }
    var pullProgress by remember { mutableFloatStateOf(0f) }
    var copiedMsg by remember { mutableStateOf<String?>(null) }

    suspend fun refreshStatus() {
        checking = true
        status = OllamaHelper.checkStatus()
        checking = false
    }

    LaunchedEffect(Unit) {
        refreshStatus()
    }

    val setupCmd = remember(selectedTag) { OllamaHelper.buildTermuxSetupCommand(selectedTag) }
    val shape = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)

    Dialog(
        onDismissRequest = { if (!isPulling) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(shape)
                .background(MeemoColors.BgSurfaceSolid)
                .border(1.4.dp, MeemoColors.SuccessTeal.copy(alpha = 0.78f), shape)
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
                    text = "OLLAMA • LOCAL AI AUTO-SETUP",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    letterSpacing = 1.2.sp,
                    color = MeemoColors.SuccessTeal
                )
                Text(
                    text = when {
                        checking -> "SCANNING..."
                        status?.isRunning == true -> "ONLINE ✓"
                        else -> "NOT DETECTED"
                    },
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 8.5.sp,
                    color = if (status?.isRunning == true) MeemoColors.SuccessTeal else MeemoColors.AmberSoft
                )
            }

            Text(
                text = "Run MEEMO Free & Offline (No API Key!)",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                color = MeemoColors.IceWhite
            )
            Text(
                text = "Detected RAM: ${String.format("%.1f", totalRamGb)} GB → Recommended model: ${recommended.label} (${recommended.sizeLabel}).",
                style = MaterialTheme.typography.bodyMedium,
                color = MeemoColors.TextSecondary
            )

            // Model selector
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OllamaHelper.curatedModels.forEach { m ->
                    val selected = selectedTag == m.tag
                    val isRec = m.tag == recommended.tag
                    val isInstalled = status?.installedModels?.any { it.startsWith(m.tag) } == true
                    Text(
                        text = buildString {
                            append(m.label)
                            if (isInstalled) append(" ✓")
                            else if (isRec) append(" ★")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MeemoColors.BgVoid else MeemoColors.IceWhite,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (selected) MeemoColors.SuccessTeal else MeemoColors.BgDeepNavy)
                            .border(
                                1.dp,
                                when {
                                    selected -> MeemoColors.SuccessTeal
                                    isInstalled -> MeemoColors.CyanCore
                                    else -> MeemoColors.MutedSlate
                                },
                                RoundedCornerShape(6.dp)
                            )
                            .clickable(enabled = !isPulling) { selectedTag = m.tag }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }

            val chosenInfo = OllamaHelper.curatedModels.firstOrNull { it.tag == selectedTag } ?: recommended
            Text(
                text = "${chosenInfo.sizeLabel} • ${chosenInfo.hint}",
                style = MaterialTheme.typography.labelSmall,
                color = MeemoColors.AmberSoft
            )

            if (status?.isRunning == true) {
                // Ollama IS running! Show installed models or 1-tap Pull!
                val installed = status?.installedModels.orEmpty()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MeemoColors.BgDeepNavy)
                        .border(1.dp, MeemoColors.SuccessTeal.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (installed.isNotEmpty()) {
                            "Installed models: ${installed.joinToString(", ")}"
                        } else {
                            "Ollama is running, no model downloaded yet!"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MeemoColors.IceWhite
                    )
                    if (isPulling) {
                        LinearProgressIndicator(
                            progress = { pullProgress },
                            modifier = Modifier.fillMaxWidth(),
                            color = MeemoColors.SuccessTeal,
                            trackColor = MeemoColors.MutedSlate.copy(alpha = 0.35f)
                        )
                        Text(
                            text = "${(pullProgress * 100).toInt()}% • $pullStatus",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MeemoColors.CyanCore
                        )
                    } else {
                        val alreadyHasSelected = installed.any { it.startsWith(selectedTag) }
                        if (alreadyHasSelected) {
                            HudActionButton(
                                label = "Activate $selectedTag Now ✓",
                                accentColor = MeemoColors.SuccessTeal,
                                isActive = true,
                                onClick = { onModelReady(selectedTag) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            HudActionButton(
                                label = "Download & Auto-Setup $selectedTag",
                                accentColor = MeemoColors.CyanCore,
                                isActive = true,
                                onClick = {
                                    isPulling = true
                                    pullProgress = 0.02f
                                    pullStatus = "Connecting to Ollama..."
                                    scope.launch {
                                        val res = OllamaHelper.pullModel(selectedTag) { st, frac ->
                                            pullStatus = st
                                            if (frac != null) pullProgress = frac
                                        }
                                        isPulling = false
                                        res.onSuccess { tag ->
                                            pullProgress = 1f
                                            pullStatus = "Ready!"
                                            onModelReady(tag)
                                        }.onFailure { err ->
                                            pullStatus = "Error: ${err.message ?: "pull failed"}"
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    if (!isPulling && pullStatus.startsWith("Error:")) {
                        Text(pullStatus, style = MaterialTheme.typography.labelSmall, color = MeemoColors.DangerCoral)
                    }
                }
            } else {
                // Ollama NOT detected yet on device: honest guided Termux 1-line setup!
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MeemoColors.BgDeepNavy)
                        .border(1.dp, MeemoColors.AmberAccent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Ollama isn't running on this phone yet. Follow these 2 quick steps:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MeemoColors.IceWhite
                    )
                    Text(
                        text = "1. Copy the 1-line setup command below & paste it in Termux (downloads Ollama + $selectedTag).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeemoColors.TextSecondary
                    )
                    Text(
                        text = setupCmd,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        color = MeemoColors.CyanCore,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(MeemoColors.BgVoid)
                            .padding(8.dp)
                    )
                    Text(
                        text = "2. Come back here & tap 'Check & Auto-Setup'.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeemoColors.TextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HudActionButton(
                            label = "Copy & Open Termux",
                            accentColor = MeemoColors.AmberAccent,
                            isActive = true,
                            onClick = {
                                clipboard.setText(AnnotatedString(setupCmd))
                                copiedMsg = "Command copied! Paste it inside Termux."
                                val termuxLaunch = context.packageManager.getLaunchIntentForPackage("com.termux")
                                if (termuxLaunch != null) {
                                    termuxLaunch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(termuxLaunch)
                                } else {
                                    try {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/termux/termux-app/releases/latest"))
                                        )
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (copiedMsg != null) {
                        Text(copiedMsg.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MeemoColors.SuccessTeal)
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudActionButton(
                    label = if (checking) "Checking..." else "Check Again",
                    accentColor = MeemoColors.CyanCore,
                    onClick = { if (!isPulling && !checking) scope.launch { refreshStatus() } },
                    modifier = Modifier.weight(1f)
                )
                HudActionButton(
                    label = "Skip",
                    accentColor = MeemoColors.MutedSlate,
                    onClick = { if (!isPulling) onDismiss() },
                    modifier = Modifier.weight(0.65f)
                )
            }
        }
    }
}
