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
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meemo.app.core.AssistantState
import com.meemo.app.ui.theme.MeemoColors

/**
 * Subtle near-black / deep-navy sci-fi HUD backdrop with micro-grid and radial depth glow.
 */
@Composable
fun HudBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(MeemoColors.BgDeepNavy, MeemoColors.BgVoid, MeemoColors.BgDeepNavy)
            )
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x1400BFFF), Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * 0.44f),
                radius = size.width * 0.95f
            )
        )

        val step = 42.dp.toPx()
        var x = 0f
        while (x <= size.width) {
            drawLine(
                color = MeemoColors.GridLine,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 0.8f
            )
            x += step
        }
        var y = 0f
        while (y <= size.height) {
            drawLine(
                color = MeemoColors.GridLine,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 0.8f
            )
            y += step
        }
    }
}

/**
 * Top status bar with Image 1's fine ruler ticks, MEEMO identity, live state badge, and clock.
 */
@Composable
fun TopStatusStrip(
    state: AssistantState,
    clockText: String,
    onMemoryClick: () -> Unit = {},
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        // Fine ruler tick strip inspired by Reference Image 1 top bar
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
        ) {
            val tickCount = 36
            val dx = size.width / (tickCount - 1)
            for (i in 0 until tickCount) {
                val x = i * dx
                val major = i % 6 == 0
                val h = if (major) size.height else size.height * 0.45f
                drawLine(
                    color = if (major) MeemoColors.CyanCore.copy(alpha = 0.6f)
                    else MeemoColors.MutedSlate.copy(alpha = 0.4f),
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = if (major) 2f else 1.1f
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "MEEMO",
                    style = MaterialTheme.typography.titleLarge,
                    color = MeemoColors.CyanCore
                )
                Text(
                    text = "COMPANION • PHASE 4 AI+MEM",
                    style = MaterialTheme.typography.labelSmall,
                    color = MeemoColors.TextSecondary
                )
            }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatePill(state = state)

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = clockText,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    letterSpacing = 1.2.sp,
                    color = MeemoColors.IceWhite
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "MEM",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeemoColors.AmberSoft,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onMemoryClick)
                            .padding(horizontal = 3.dp, vertical = 1.dp)
                            .semantics { contentDescription = "Open MEEMO memory" }
                    )
                    Text(
                        text = "SETUP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MeemoColors.CyanCore,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onSettingsClick)
                            .padding(horizontal = 3.dp, vertical = 1.dp)
                            .semantics { contentDescription = "Open MEEMO settings" }
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun StatePill(state: AssistantState) {
    val dotColor = when (state) {
        AssistantState.LISTENING -> MeemoColors.SuccessTeal
        AssistantState.THINKING -> MeemoColors.AmberAccent
        AssistantState.SPEAKING -> MeemoColors.AmberSoft
        AssistantState.OFFLINE -> MeemoColors.DangerCoral
        AssistantState.PAUSED -> MeemoColors.MutedSlate
        AssistantState.BOOT -> MeemoColors.CyanElectric
        AssistantState.IDLE -> MeemoColors.CyanCore
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MeemoColors.BgSurface)
            .border(1.dp, dotColor.copy(alpha = 0.65f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(50))
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = state.badgeLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MeemoColors.IceWhite,
            maxLines = 1
        )
    }
}

/**
 * Compact circular HUD gauge reflecting real local app state only
 * (date, voice status, AI module readiness) — never fake hardware telemetry.
 */
@Composable
fun MiniCircularGauge(
    topLabel: String,
    centerValue: String,
    bottomLabel: String,
    sweepFraction: Float,
    accentColor: Color = MeemoColors.CyanCore,
    sizeDp: Dp = 66.dp,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(sizeDp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 3.2.dp.toPx()
                drawCircle(
                    color = accentColor.copy(alpha = 0.16f),
                    style = Stroke(width = stroke)
                )
                drawArc(
                    color = accentColor.copy(alpha = 0.88f),
                    startAngle = -90f,
                    sweepAngle = 360f * sweepFraction.coerceIn(0f, 1f),
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawCircle(
                    color = MeemoColors.MutedSlate.copy(alpha = 0.35f),
                    radius = size.minDimension * 0.39f,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = topLabel,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 7.5.sp,
                    letterSpacing = 0.6.sp,
                    color = MeemoColors.TextSecondary,
                    maxLines = 1
                )
                Text(
                    text = centerValue,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MeemoColors.IceWhite,
                    maxLines = 1
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = bottomLabel,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor.copy(alpha = 0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Touch-safe chamfered sci-fi control button (minimum 48 dp height).
 */
@Composable
fun HudActionButton(
    label: String,
    accentColor: Color,
    isActive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp)
    val bgColor = if (isActive) accentColor.copy(alpha = 0.24f) else MeemoColors.BgSurface
    val borderColor = if (isActive) accentColor else accentColor.copy(alpha = 0.55f)

    Box(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(bgColor)
            .border(1.2.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = if (isActive) MeemoColors.IceWhite else accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
