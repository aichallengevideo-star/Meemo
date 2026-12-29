package com.meemo.app.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.HorizontalDivider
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

/**
 * Left vertical sci-fi System Diagnostics rail inspired by the Iron Man desktop HUD reference.
 * Displays 100% REAL Android hardware telemetry: RAM, ROM, CPU/Processor, Battery/Temp, Net, Uptime.
 */
@Composable
fun TelemetryRail(
    telemetry: DeviceTelemetry,
    modifier: Modifier = Modifier
) {
    val railShape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp)
    val batteryColor = when {
        telemetry.batteryCharging -> MeemoColors.SuccessTeal
        telemetry.batteryPercent <= 15 -> MeemoColors.DangerCoral
        telemetry.batteryPercent <= 30 -> MeemoColors.AmberAccent
        else -> MeemoColors.CyanCore
    }
    val ramColor = when {
        telemetry.ramPercent >= 85 -> MeemoColors.DangerCoral
        telemetry.ramPercent >= 70 -> MeemoColors.AmberAccent
        else -> MeemoColors.CyanCore
    }
    val romColor = when {
        telemetry.romPercent >= 90 -> MeemoColors.DangerCoral
        telemetry.romPercent >= 75 -> MeemoColors.AmberAccent
        else -> MeemoColors.CyanElectric
    }

    Column(
        modifier = modifier
            .clip(railShape)
            .background(MeemoColors.BgSurface)
            .border(1.dp, MeemoColors.CyanCore.copy(alpha = 0.42f), railShape)
            .padding(horizontal = 9.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "SYS DIAG",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 8.5.sp,
                letterSpacing = 1.2.sp,
                color = MeemoColors.CyanCore
            )
            Text(
                text = "LIVE",
                fontFamily = FontFamily.Monospace,
                fontSize = 7.5.sp,
                letterSpacing = 0.8.sp,
                color = MeemoColors.SuccessTeal
            )
        }

        HorizontalDivider(color = MeemoColors.CyanCore.copy(alpha = 0.22f), thickness = 0.8.dp)

        // 1. RAM Ring + Readout + Sparkline Graph
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            MiniArcMeter(
                fraction = telemetry.ramFraction,
                label = "${telemetry.ramPercent}%",
                color = ramColor
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column {
                Text(
                    text = "RAM",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                    color = ramColor
                )
                Text(
                    text = "${TelemetryFormatter.bytesToGb(telemetry.ramUsedBytes)}/${TelemetryFormatter.bytesToGb(telemetry.ramTotalBytes)}G",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.sp,
                    color = MeemoColors.IceWhite,
                    maxLines = 1
                )
            }
        }
        SciFiSparkline(
            samples = telemetry.ramHistory,
            lineColor = ramColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
        )

        HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.28f), thickness = 0.7.dp)

        // 2. ROM / Storage Segmented Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ROM",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                color = romColor
            )
            Text(
                text = "${telemetry.romPercent}%",
                fontFamily = FontFamily.Monospace,
                fontSize = 8.5.sp,
                color = MeemoColors.IceWhite
            )
        }
        SegmentedBarMeter(
            fraction = telemetry.romFraction,
            segments = 10,
            activeColor = romColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(9.dp)
        )
        Text(
            text = "${TelemetryFormatter.bytesToGb(telemetry.romUsedBytes)} / ${TelemetryFormatter.bytesToGb(telemetry.romTotalBytes)} GB",
            fontFamily = FontFamily.Monospace,
            fontSize = 7.8.sp,
            color = MeemoColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.28f), thickness = 0.7.dp)

        // 3. CPU / Processor Waveform Bar Graph
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CPU ${telemetry.cpuSourceLabel}",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 8.2.sp,
                color = MeemoColors.AmberSoft
            )
            Text(
                text = "${telemetry.cpuPercent}%",
                fontFamily = FontFamily.Monospace,
                fontSize = 8.5.sp,
                color = MeemoColors.IceWhite
            )
        }
        CpuWaveformBars(
            samples = telemetry.cpuHistory,
            barColor = MeemoColors.AmberAccent,
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
        )
        Text(
            text = buildString {
                append(telemetry.processorLabel)
                append(" • ")
                append(telemetry.cpuCores)
                append("C")
                telemetry.cpuFreqMhz?.let { append(" @${it}M") }
            },
            fontFamily = FontFamily.Monospace,
            fontSize = 7.2.sp,
            color = MeemoColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.28f), thickness = 0.7.dp)

        // 4. Battery & Thermal Readout
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (telemetry.batteryCharging) "PWR ⚡" else "BAT",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 8.2.sp,
                color = batteryColor
            )
            Text(
                text = "${telemetry.batteryPercent}%",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 8.5.sp,
                color = batteryColor
            )
        }
        SegmentedBarMeter(
            fraction = (telemetry.batteryPercent / 100f).coerceIn(0f, 1f),
            segments = 8,
            activeColor = batteryColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
        )
        Text(
            text = "TEMP ${String.format(Locale.ENGLISH, "%.1f", telemetry.batteryTempC)}°C",
            fontFamily = FontFamily.Monospace,
            fontSize = 7.5.sp,
            color = MeemoColors.TextSecondary
        )

        HorizontalDivider(color = MeemoColors.MutedSlate.copy(alpha = 0.28f), thickness = 0.7.dp)

        // 5. Network & Uptime compact footer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "NET",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 6.8.sp,
                    color = MeemoColors.TextSecondary
                )
                Text(
                    text = telemetry.networkLabel,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 7.8.sp,
                    color = if (telemetry.networkLabel == "OFFLINE") MeemoColors.DangerCoral else MeemoColors.SuccessTeal
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "UP",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 6.8.sp,
                    color = MeemoColors.TextSecondary
                )
                Text(
                    text = TelemetryFormatter.formatUptime(telemetry.uptimeMs),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 7.8.sp,
                    color = MeemoColors.CyanCore
                )
            }
        }
    }
}

@Composable
private fun MiniArcMeter(
    fraction: Float,
    label: String,
    color: Color
) {
    Box(
        modifier = Modifier.size(38.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val stroke = 3.dp.toPx()
            drawCircle(color = color.copy(alpha = 0.16f), style = Stroke(width = stroke))
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * fraction.coerceIn(0f, 1f),
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawCircle(
                color = MeemoColors.MutedSlate.copy(alpha = 0.35f),
                radius = size.minDimension * 0.34f,
                style = Stroke(width = 0.8.dp.toPx())
            )
        }
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 8.sp,
            color = MeemoColors.IceWhite,
            maxLines = 1
        )
    }
}

@Composable
private fun SciFiSparkline(
    samples: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        // Subtle baseline grid
        drawLine(
            color = lineColor.copy(alpha = 0.16f),
            start = Offset(0f, size.height * 0.5f),
            end = Offset(size.width, size.height * 0.5f),
            strokeWidth = 0.8f
        )
        drawRect(
            color = lineColor.copy(alpha = 0.14f),
            style = Stroke(width = 0.9f)
        )

        if (samples.isEmpty()) return@Canvas
        val padded = if (samples.size == 1) listOf(samples.first(), samples.first()) else samples
        val stepX = size.width / (padded.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()
        padded.forEachIndexed { idx, value ->
            val x = idx * stepX
            val y = size.height - (value.coerceIn(0.05f, 1f) * (size.height - 3f)) - 1.5f
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.32f), Color.Transparent)
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 1.6f, cap = StrokeCap.Round)
        )

        // Glowing latest sample point
        val lastY = size.height - (padded.last().coerceIn(0.05f, 1f) * (size.height - 3f)) - 1.5f
        drawCircle(color = MeemoColors.IceWhite, radius = 2.4f, center = Offset(size.width - 1.5f, lastY))
    }
}

@Composable
private fun SegmentedBarMeter(
    fraction: Float,
    segments: Int,
    activeColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val gap = 2.dp.toPx()
        val segWidth = ((size.width - gap * (segments - 1)) / segments).coerceAtLeast(2f)
        val activeCount = (fraction.coerceIn(0f, 1f) * segments).toInt().let {
            if (fraction > 0.01f && it == 0) 1 else it
        }
        for (i in 0 until segments) {
            val x = i * (segWidth + gap)
            val isLit = i < activeCount
            drawRoundRect(
                color = if (isLit) activeColor else MeemoColors.MutedSlate.copy(alpha = 0.22f),
                topLeft = Offset(x, 0f),
                size = Size(segWidth, size.height),
                cornerRadius = CornerRadius(1.5f, 1.5f)
            )
        }
    }
}

@Composable
private fun CpuWaveformBars(
    samples: List<Float>,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        drawRect(
            color = barColor.copy(alpha = 0.14f),
            style = Stroke(width = 0.9f)
        )
        val count = 16
        val gap = 1.8.dp.toPx()
        val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1.5f)
        val padded = if (samples.size >= count) {
            samples.takeLast(count)
        } else {
            List(count - samples.size) { 0.06f } + samples
        }

        padded.forEachIndexed { idx, value ->
            val v = value.coerceIn(0.08f, 1f)
            val h = v * (size.height - 4f)
            val x = idx * (barW + gap)
            val y = size.height - h - 2f
            drawRect(
                color = if (idx == count - 1) MeemoColors.AmberSoft else barColor.copy(alpha = 0.72f),
                topLeft = Offset(x, y),
                size = Size(barW, h)
            )
        }
    }
}
