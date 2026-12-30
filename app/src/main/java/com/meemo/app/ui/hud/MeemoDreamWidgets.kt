package com.meemo.app.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meemo.app.core.DeviceTelemetry
import com.meemo.app.core.TelemetryFormatter
import com.meemo.app.ui.theme.MeemoColors
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

val NeonViolet = Color(0xFFB35CFF)
val NeonPink = Color(0xFFFF5EC4)
val NeonGreen = Color(0xFF39FF88)
val NeonBlue = Color(0xFF339DFF)

/**
 * Top 5 horizontal neon telemetry cards matching user's dream UI mockup:
 * RAM | ROM | Battery | Temp | CPU (with live filled purple sparkline!)
 */
@Composable
fun TopTelemetryCardsRow(
    telemetry: DeviceTelemetry,
    modifier: Modifier = Modifier
) {
    val batColor = when {
        telemetry.batteryCharging -> NeonGreen
        telemetry.batteryPercent <= 15 -> MeemoColors.DangerCoral
        telemetry.batteryPercent <= 30 -> MeemoColors.AmberAccent
        else -> NeonGreen
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        NeonStatCard(
            title = "RAM",
            value = "${TelemetryFormatter.bytesToGb(telemetry.ramUsedBytes)}G",
            sub = "/ ${TelemetryFormatter.bytesToGb(telemetry.ramTotalBytes)}G",
            fraction = telemetry.ramFraction,
            accent = MeemoColors.CyanCore,
            modifier = Modifier.weight(1f)
        )
        NeonStatCard(
            title = "ROM",
            value = "${TelemetryFormatter.bytesToGb(telemetry.romUsedBytes)}G",
            sub = "${telemetry.romPercent}%",
            fraction = telemetry.romFraction,
            accent = NeonBlue,
            modifier = Modifier.weight(1f)
        )
        NeonStatCard(
            title = if (telemetry.batteryCharging) "PWR⚡" else "BAT",
            value = "${telemetry.batteryPercent}%",
            sub = TelemetryFormatter.formatUptime(telemetry.uptimeMs),
            fraction = (telemetry.batteryPercent / 100f).coerceIn(0f, 1f),
            accent = batColor,
            modifier = Modifier.weight(1f)
        )
        NeonStatCard(
            title = "TEMP",
            value = "${String.format(Locale.ENGLISH, "%.1f", telemetry.batteryTempC)}°",
            sub = telemetry.networkLabel,
            fraction = ((telemetry.batteryTempC - 20f) / 35f).coerceIn(0.15f, 1f),
            accent = MeemoColors.AmberAccent,
            modifier = Modifier.weight(1f)
        )
        // CPU card with purple filled sparkline graph
        val shape = RoundedCornerShape(10.dp)
        Column(
            modifier = Modifier
                .weight(1.08f)
                .height(64.dp)
                .clip(shape)
                .background(MeemoColors.BgSurface.copy(alpha = 0.88f))
                .border(1.dp, NeonViolet.copy(alpha = 0.65f), shape)
                .padding(horizontal = 5.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CPU",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 7.5.sp,
                    color = NeonViolet,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${telemetry.cpuPercent}%",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MeemoColors.IceWhite
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
            ) {
                val samples = if (telemetry.cpuHistory.size >= 2) telemetry.cpuHistory else listOf(0.1f, 0.18f, 0.14f)
                val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
                val line = Path()
                val fill = Path()
                samples.forEachIndexed { idx, v ->
                    val x = idx * stepX
                    val y = size.height - (v.coerceIn(0.08f, 1f) * (size.height - 2f)) - 1f
                    if (idx == 0) {
                        line.moveTo(x, y)
                        fill.moveTo(x, size.height)
                        fill.lineTo(x, y)
                    } else {
                        line.lineTo(x, y)
                        fill.lineTo(x, y)
                    }
                }
                fill.lineTo(size.width, size.height)
                fill.close()
                drawPath(
                    fill,
                    brush = Brush.verticalGradient(listOf(NeonViolet.copy(alpha = 0.55f), Color.Transparent))
                )
                drawPath(line, color = NeonViolet, style = Stroke(width = 1.5f))
            }
        }
    }
}

@Composable
private fun NeonStatCard(
    title: String,
    value: String,
    sub: String,
    fraction: Float,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .height(64.dp)
            .clip(shape)
            .background(MeemoColors.BgSurface.copy(alpha = 0.88f))
            .border(1.dp, accent.copy(alpha = 0.62f), shape)
            .padding(horizontal = 5.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontFamily = FontFamily.Monospace,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1
        )
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MeemoColors.IceWhite,
            maxLines = 1,
            overflow = TextOverflow.Clip
        )
        Text(
            text = sub,
            fontFamily = FontFamily.Monospace,
            fontSize = 6.8.sp,
            color = MeemoColors.TextSecondary,
            maxLines = 1
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.5.dp)
        ) {
            drawRoundRect(
                color = MeemoColors.MutedSlate.copy(alpha = 0.3f),
                cornerRadius = CornerRadius(4f, 4f)
            )
            drawRoundRect(
                color = accent,
                size = Size(size.width * fraction.coerceIn(0.06f, 1f), size.height),
                cornerRadius = CornerRadius(4f, 4f)
            )
        }
    }
}

/**
 * Spinning cyan/violet holographic wireframe globe from user's dream UI mockup.
 */
@Composable
fun HoloGlobe(
    rotationDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val r = size.minDimension * 0.44f
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(MeemoColors.CyanCore.copy(alpha = 0.35f), NeonBlue.copy(alpha = 0.14f), Color.Transparent),
                center = c,
                radius = r * 1.25f
            ),
            radius = r * 1.25f,
            center = c
        )
        drawCircle(color = MeemoColors.CyanCore.copy(alpha = 0.85f), radius = r, center = c, style = Stroke(width = 1.4.dp.toPx()))
        // Latitude lines
        listOf(-0.55f, 0f, 0.55f).forEach { lat ->
            val y = c.y + lat * r
            val halfW = r * kotlin.math.sqrt((1f - lat * lat).coerceAtLeast(0.01f))
            drawOval(
                color = MeemoColors.CyanCore.copy(alpha = 0.42f),
                topLeft = Offset(c.x - halfW, y - r * 0.12f),
                size = Size(halfW * 2f, r * 0.24f),
                style = Stroke(width = 0.9.dp.toPx())
            )
        }
        // Rotating longitude meridians
        for (i in 0 until 3) {
            val angle = ((rotationDeg + i * 60f) % 180f) * (PI.toFloat() / 180f)
            val rx = (cos(angle) * r).let { kotlin.math.abs(it).coerceAtLeast(r * 0.08f) }
            drawOval(
                color = if (i == 0) NeonViolet.copy(alpha = 0.65f) else MeemoColors.CyanCore.copy(alpha = 0.45f),
                topLeft = Offset(c.x - rx, c.y - r),
                size = Size(rx * 2f, r * 2f),
                style = Stroke(width = 0.9.dp.toPx())
            )
        }
    }
}

/**
 * Full-width glowing neon audio waveform bar matching the dream mockup.
 */
@Composable
fun NeonWaveformBar(
    audioLevel: Float,
    phaseRad: Float,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp, topEnd = 4.dp, bottomStart = 4.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    listOf(MeemoColors.BgDeepNavy.copy(alpha = 0.95f), Color(0xFF120C28))
                )
            )
            .border(
                1.2.dp,
                Brush.horizontalGradient(listOf(MeemoColors.CyanCore, NeonViolet)),
                shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Canvas(
            modifier = Modifier
                .width(78.dp)
                .height(28.dp)
        ) {
            val bars = 18
            val gap = 2.dp.toPx()
            val bw = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(1.5f)
            val amp = 0.22f + audioLevel.coerceIn(0f, 1f) * 0.78f
            for (i in 0 until bars) {
                val centerWeight = 1f - kotlin.math.abs((i - bars / 2f) / (bars / 2f)) * 0.65f
                val w = (sin(phaseRad * 3.5f + i * 0.65f) * 0.5f + 0.5f) * amp * centerWeight
                val bh = (w * size.height).coerceAtLeast(3f)
                drawRoundRect(
                    color = if (i % 3 == 0) NeonViolet else accent,
                    topLeft = Offset(i * (bw + gap), (size.height - bh) / 2f),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = MeemoColors.IceWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                color = accent.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(accent)
        )
    }
}

/**
 * Sleek bottom 6-icon navigation dock matching the dream mockup:
 * Home | Voice | Memory | Pause | Settings | Exit
 */
@Composable
fun BottomNavDock(
    isMuted: Boolean,
    isPaused: Boolean,
    memoryCount: Int,
    onHome: () -> Unit,
    onVoice: () -> Unit,
    onMemory: () -> Unit,
    onPause: () -> Unit,
    onSettings: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MeemoColors.BgSurface.copy(alpha = 0.96f))
            .border(
                1.dp,
                Brush.horizontalGradient(listOf(MeemoColors.CyanCore.copy(alpha = 0.55f), NeonViolet.copy(alpha = 0.55f))),
                RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        NavItem("Home", "⌂", MeemoColors.CyanCore, onHome)
        NavItem(if (isMuted) "Muted" else "Voice", if (isMuted) "✕" else "♪", if (isMuted) MeemoColors.MutedSlate else NeonViolet, onVoice)
        NavItem(if (memoryCount > 0) "Mem($memoryCount)" else "Memory", "◈", MeemoColors.CyanElectric, onMemory)
        NavItem(if (isPaused) "Resume" else "Pause", if (isPaused) "▸" else "❚❚", MeemoColors.AmberSoft, onPause)
        NavItem("Setup", "⚙", NeonViolet, onSettings)
        NavItem("End", "⏻", NeonPink, onExit)
    }
}

@Composable
private fun NavItem(label: String, glyph: String, color: Color, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = glyph, fontSize = 14.sp, color = color, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = label,
            fontFamily = FontFamily.SansSerif,
            fontSize = 9.sp,
            color = MeemoColors.IceWhite.copy(alpha = 0.9f),
            maxLines = 1
        )
    }
}
