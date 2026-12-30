package com.meemo.app.ui.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.meemo.app.core.VoiceOption
import com.meemo.app.ui.hud.HudActionButton
import com.meemo.app.ui.hud.NeonViolet
import com.meemo.app.ui.theme.MeemoColors

/**
 * First-run (and on-demand) Permissions + Offline Voice Pack Download Wizard.
 * Lets the user grant Microphone, Notifications, and optional Overlay permissions,
 * and download Google's free offline Hindi/English Voice Pack so voice works even offline
 * or when Gemini Leda hits free-tier HTTP 429 quota!
 */
@Composable
fun PermissionsAndVoicePackDialog(
    availableVoices: List<VoiceOption>,
    allowOfflineFallbackOn429: Boolean,
    isUsingOfflinePackOnly: Boolean,
    onToggleOfflineFallback: (Boolean) -> Unit,
    onDownloadVoicePack: () -> Unit,
    onUseOfflinePackPrimary: () -> Unit,
    onKeepLedaPrimary: () -> Unit,
    onTestVoice: () -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkMic() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    fun checkNotif() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else true
    fun checkOverlay() = Settings.canDrawOverlays(context)

    var micGranted by remember { mutableStateOf(checkMic()) }
    var notifGranted by remember { mutableStateOf(checkNotif()) }
    var overlayGranted by remember { mutableStateOf(checkOverlay()) }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                micGranted = checkMic()
                notifGranted = checkNotif()
                overlayGranted = checkOverlay()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        micGranted = checkMic()
        notifGranted = checkNotif()
    }

    val offlineHindiCount = availableVoices.count { it.isOffline && it.localeTag.lowercase().startsWith("hi") }
    val offlineEnglishCount = availableVoices.count { it.isOffline && it.localeTag.lowercase().startsWith("en") }

    val shape = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)

    Dialog(
        onDismissRequest = onDone,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(shape)
                .background(MeemoColors.BgSurfaceSolid)
                .border(1.4.dp, MeemoColors.CyanCore.copy(alpha = 0.78f), shape)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "MEEMO • SETUP WIZARD",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                letterSpacing = 1.4.sp,
                color = MeemoColors.AmberSoft
            )
            Text(
                text = "Permissions & Offline Voice Pack",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MeemoColors.IceWhite
            )
            Text(
                text = "Ek baar zaroori permissions aur free Offline Hindi/English Voice Pack setup kar lo taaki voice offline mein aur Gemini 429 quota ke waqt bhi bina ruke kaam kare!",
                style = MaterialTheme.typography.bodyMedium,
                color = MeemoColors.TextSecondary
            )

            // PERMISSIONS SECTION
            PermissionRow(
                title = "Microphone (Silent Voice)",
                granted = micGranted,
                onAllow = {
                    multiPermLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                }
            )
            PermissionRow(
                title = "Notifications (Session Status)",
                granted = notifGranted,
                onAllow = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        multiPermLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                    }
                }
            )
            PermissionRow(
                title = "Overlay (Optional Floating Orb)",
                granted = overlayGranted,
                onAllow = {
                    try {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    } catch (_: Exception) {
                    }
                }
            )

            if (!micGranted || !notifGranted) {
                HudActionButton(
                    label = "Grant Required Permissions",
                    accentColor = MeemoColors.CyanCore,
                    isActive = true,
                    onClick = {
                        val reqs = buildList {
                            if (!micGranted) add(Manifest.permission.RECORD_AUDIO)
                            if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }.toTypedArray()
                        if (reqs.isNotEmpty()) multiPermLauncher.launch(reqs)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.35f))

            // OFFLINE VOICE PACK SECTION
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MeemoColors.BgDeepNavy)
                    .border(1.dp, NeonViolet.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "OFFLINE VOICE PACK (FREE • NO LIMIT)",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                    color = NeonViolet
                )
                Text(
                    text = "Installed offline: $offlineHindiCount Hindi • $offlineEnglishCount English",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (offlineHindiCount > 0) MeemoColors.SuccessTeal else MeemoColors.AmberSoft
                )
                Text(
                    text = "Google TTS installer se Hindi (India) aur English (India) voice pack download karo — 100% offline chalega, zero HTTP 429 error!",
                    style = MaterialTheme.typography.labelSmall,
                    color = MeemoColors.TextSecondary
                )
                HudActionButton(
                    label = "Download Offline Voice Pack ↗",
                    accentColor = MeemoColors.AmberAccent,
                    isActive = true,
                    onClick = onDownloadVoicePack,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HudActionButton(
                        label = "Use Offline",
                        accentColor = MeemoColors.SuccessTeal,
                        isActive = isUsingOfflinePackOnly,
                        onClick = onUseOfflinePackPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    HudActionButton(
                        label = "Use Leda",
                        accentColor = NeonViolet,
                        isActive = !isUsingOfflinePackOnly,
                        onClick = onKeepLedaPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Auto Offline Fallback on 429", style = MaterialTheme.typography.bodyLarge, color = MeemoColors.IceWhite)
                    Text(
                        "If Leda hits Gemini quota, seamlessly speak with downloaded Offline Voice Pack.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeemoColors.TextSecondary
                    )
                }
                Switch(
                    checked = allowOfflineFallbackOn429,
                    onCheckedChange = onToggleOfflineFallback,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MeemoColors.BgVoid,
                        checkedTrackColor = MeemoColors.SuccessTeal
                    )
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudActionButton(
                    label = "Test Voice",
                    accentColor = MeemoColors.CyanElectric,
                    onClick = onTestVoice,
                    modifier = Modifier.weight(0.85f)
                )
                HudActionButton(
                    label = "Start MEEMO",
                    accentColor = MeemoColors.CyanCore,
                    isActive = true,
                    onClick = onDone,
                    modifier = Modifier.weight(1.15f)
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    onAllow: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MeemoColors.BgDeepNavy)
            .border(
                1.dp,
                if (granted) MeemoColors.SuccessTeal.copy(alpha = 0.6f) else MeemoColors.MutedSlate.copy(alpha = 0.4f),
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, color = MeemoColors.IceWhite, modifier = Modifier.weight(1f))
        Text(
            text = if (granted) "GRANTED ✓" else "ALLOW",
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            color = if (granted) MeemoColors.SuccessTeal else MeemoColors.CyanCore,
            modifier = if (granted) Modifier else Modifier
                .clip(RoundedCornerShape(4.dp))
                .clickable(onClick = onAllow)
                .padding(horizontal = 6.dp, vertical = 3.dp)
        )
    }
}
