package com.meemo.app.ui.hud

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.meemo.app.core.AssistantState
import com.meemo.app.ui.theme.MeemoColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Central MEEMO radial HUD core rendered natively with Jetpack Compose Canvas.
 * Synthesizes Reference Image 2 (pure black depth, cyan + amber-orange concentric rings,
 * tick combs, dashed arcs, callout spokes, crosshair iris) with subtle angled side brackets
 * inspired by Reference Image 1.
 *
 * Pauses continuous animation when [isActive] is false (lifecycle ON_STOP) or [reducedMotion] is true.
 */
@Composable
fun MeemoOrbCanvas(
    state: AssistantState,
    reducedMotion: Boolean,
    isActive: Boolean,
    audioLevel: Float = 0f,
    modifier: Modifier = Modifier
) {
    val shouldAnimate = isActive && !reducedMotion && state != AssistantState.PAUSED && state != AssistantState.OFFLINE
    val smoothAudio by animateFloatAsState(
        targetValue = if (state == AssistantState.LISTENING || state == AssistantState.SPEAKING) {
            audioLevel.coerceIn(0f, 1f)
        } else 0f,
        animationSpec = tween(durationMillis = 90),
        label = "audioLevel"
    )

    val revealProgress by animateFloatAsState(
        targetValue = if (state == AssistantState.BOOT) 0.72f else 1f,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "orbReveal"
    )

    val orangeWeight by animateFloatAsState(
        targetValue = when (state) {
            AssistantState.SPEAKING -> 0.85f
            AssistantState.THINKING -> 0.65f
            AssistantState.OFFLINE -> 0.75f
            AssistantState.LISTENING -> 0.30f
            AssistantState.PAUSED -> 0.25f
            else -> 0.45f
        },
        animationSpec = tween(durationMillis = 550),
        label = "orangeWeight"
    )

    val energyAlpha by animateFloatAsState(
        targetValue = when (state) {
            AssistantState.PAUSED -> 0.42f
            AssistantState.OFFLINE -> 0.55f
            AssistantState.BOOT -> 0.65f
            else -> 1f
        },
        animationSpec = tween(durationMillis = 450),
        label = "energyAlpha"
    )

    val transition = rememberInfiniteTransition(label = "meemoOrbLoop")

    val slowRotation by if (shouldAnimate) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 36_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "slowRot"
        )
    } else {
        animateFloatAsState(targetValue = 0f, label = "slowRotStatic")
    }

    val midRotation by if (shouldAnimate) {
        transition.animateFloat(
            initialValue = 360f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (state) {
                        AssistantState.THINKING -> 6_500
                        AssistantState.LISTENING -> 10_000
                        AssistantState.SPEAKING -> 14_000
                        else -> 22_000
                    },
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "midRot"
        )
    } else {
        animateFloatAsState(targetValue = 0f, label = "midRotStatic")
    }

    val fastArcRotation by if (shouldAnimate) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (state) {
                        AssistantState.THINKING -> 4_200
                        AssistantState.LISTENING -> 7_000
                        AssistantState.SPEAKING -> 9_000
                        else -> 16_000
                    },
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "fastArcRot"
        )
    } else {
        animateFloatAsState(targetValue = 0f, label = "fastArcStatic")
    }

    val breathe by if (shouldAnimate) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (state) {
                        AssistantState.LISTENING -> 1_300
                        AssistantState.SPEAKING -> 900
                        AssistantState.THINKING -> 1_500
                        else -> 3_800
                    },
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "breathe"
        )
    } else {
        animateFloatAsState(targetValue = 0.25f, label = "breatheStatic")
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = min(size.width, size.height) * 0.46f * revealProgress
            if (maxR <= 0f) return@Canvas

            val primaryCyan = if (state == AssistantState.OFFLINE) MeemoColors.MutedSlate else MeemoColors.CyanCore
            val secondaryBlue = if (state == AssistantState.OFFLINE) MeemoColors.MutedSlate else MeemoColors.CyanElectric
            val accentAmber = MeemoColors.AmberAccent
            val softAmber = MeemoColors.AmberSoft

            // 1. Deep radial halo backdrop (cyan left + warm amber right, per Reference Image 2)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryCyan.copy(alpha = (0.20f + 0.08f * breathe) * energyAlpha),
                        secondaryBlue.copy(alpha = 0.08f * energyAlpha),
                        Color.Transparent
                    ),
                    center = Offset(center.x - maxR * 0.14f, center.y),
                    radius = maxR * 1.12f
                ),
                radius = maxR * 1.12f,
                center = Offset(center.x - maxR * 0.14f, center.y)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentAmber.copy(alpha = (0.18f + 0.10f * breathe) * orangeWeight * energyAlpha),
                        softAmber.copy(alpha = 0.06f * orangeWeight * energyAlpha),
                        Color.Transparent
                    ),
                    center = Offset(center.x + maxR * 0.18f, center.y),
                    radius = maxR * 1.05f
                ),
                radius = maxR * 1.05f,
                center = Offset(center.x + maxR * 0.18f, center.y)
            )

            // 2. Subtle angled wing brackets (inspired by Reference Image 1)
            drawSideBrackets(center, maxR, primaryCyan.copy(alpha = 0.24f * energyAlpha), accentAmber.copy(alpha = 0.22f * energyAlpha))

            // 3. Outer delicate callout spokes & hairline guide rings (Image 2 signature)
            rotate(degrees = slowRotation * 0.35f, pivot = center) {
                drawOuterCallouts(center, maxR, primaryCyan, accentAmber, energyAlpha, orangeWeight)
            }

            drawCircle(
                color = primaryCyan.copy(alpha = 0.16f * energyAlpha),
                radius = maxR * 0.96f,
                center = center,
                style = Stroke(width = 1.2f)
            )

            // 4. Outer fine tick comb (72 marks alternating cyan left / amber right)
            rotate(degrees = slowRotation, pivot = center) {
                drawTickRing(
                    center = center,
                    innerR = maxR * 0.855f,
                    outerR = maxR * 0.91f,
                    majorOuterR = maxR * 0.945f,
                    tickCount = 72,
                    majorEvery = 6,
                    leftColor = primaryCyan.copy(alpha = 0.55f * energyAlpha),
                    rightColor = accentAmber.copy(alpha = (0.35f + 0.45f * orangeWeight) * energyAlpha),
                    strokeWidth = 1.8f
                )
            }

            // 5. Dual-hemisphere luminous primary ring (cyan left, warm orange right)
            val mainRingR = maxR * 0.72f + (if (state == AssistantState.LISTENING) maxR * (0.022f * breathe + 0.045f * smoothAudio) else 0f)
            rotate(degrees = fastArcRotation, pivot = center) {
                drawArc(
                    color = primaryCyan.copy(alpha = 0.85f * energyAlpha),
                    startAngle = 98f,
                    sweepAngle = 164f,
                    useCenter = false,
                    topLeft = Offset(center.x - mainRingR, center.y - mainRingR),
                    size = Size(mainRingR * 2f, mainRingR * 2f),
                    style = Stroke(width = 4.2f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = accentAmber.copy(alpha = (0.45f + 0.5f * orangeWeight) * energyAlpha),
                    startAngle = -82f,
                    sweepAngle = 148f,
                    useCenter = false,
                    topLeft = Offset(center.x - mainRingR, center.y - mainRingR),
                    size = Size(mainRingR * 2f, mainRingR * 2f),
                    style = Stroke(width = 3.8f, cap = StrokeCap.Round)
                )
                // Luminous flare nodes along ring
                drawFlareNode(center, mainRingR, 180f, MeemoColors.IceWhite.copy(alpha = 0.9f * energyAlpha), primaryCyan.copy(alpha = 0.55f * energyAlpha), 14f)
                drawFlareNode(center, mainRingR, -20f, softAmber.copy(alpha = 0.95f * energyAlpha), accentAmber.copy(alpha = 0.55f * energyAlpha), 13f)
            }

            // Outer soft glow companion ring
            drawCircle(
                color = secondaryBlue.copy(alpha = 0.25f * energyAlpha),
                radius = mainRingR * 1.07f,
                center = center,
                style = Stroke(width = 1.6f)
            )

            // 6. Counter-rotating dashed precision ring
            val dashedR = maxR * 0.62f
            rotate(degrees = midRotation, pivot = center) {
                drawCircle(
                    color = primaryCyan.copy(alpha = 0.62f * energyAlpha),
                    radius = dashedR,
                    center = center,
                    style = Stroke(
                        width = 2.6f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 10f, 4f, 10f), 0f)
                    )
                )
                // Segmented bright inner orange highlight arcs
                drawArc(
                    color = softAmber.copy(alpha = (0.35f + 0.5f * orangeWeight) * energyAlpha),
                    startAngle = 30f,
                    sweepAngle = 46f,
                    useCenter = false,
                    topLeft = Offset(center.x - dashedR * 0.93f, center.y - dashedR * 0.93f),
                    size = Size(dashedR * 1.86f, dashedR * 1.86f),
                    style = Stroke(width = 4.6f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = primaryCyan.copy(alpha = 0.85f * energyAlpha),
                    startAngle = 210f,
                    sweepAngle = 58f,
                    useCenter = false,
                    topLeft = Offset(center.x - dashedR * 0.93f, center.y - dashedR * 0.93f),
                    size = Size(dashedR * 1.86f, dashedR * 1.86f),
                    style = Stroke(width = 4.6f, cap = StrokeCap.Round)
                )
            }

            // 7. Speaking / Listening radial harmonic equalizer bars (coupled to real mic RMS!)
            if (state == AssistantState.SPEAKING || state == AssistantState.LISTENING || state == AssistantState.THINKING) {
                drawRadialWaves(
                    center = center,
                    baseR = maxR * 0.51f,
                    maxAmp = maxR * (if (state == AssistantState.SPEAKING) 0.12f else 0.06f + 0.09f * smoothAudio),
                    phase = fastArcRotation * (PI.toFloat() / 180f) * 2.2f,
                    breathe = (breathe * 0.65f + smoothAudio * 0.9f).coerceIn(0f, 1f),
                    cyanColor = primaryCyan.copy(alpha = 0.78f * energyAlpha),
                    amberColor = accentAmber.copy(alpha = 0.72f * energyAlpha)
                )
            }

            // 8. Listening outward pulse ripples
            if (state == AssistantState.LISTENING && shouldAnimate) {
                val r1 = maxR * (0.48f + 0.44f * breathe)
                val r2 = maxR * (0.42f + 0.44f * ((breathe + 0.5f) % 1f))
                drawCircle(
                    color = primaryCyan.copy(alpha = (1f - breathe) * 0.35f),
                    radius = r1,
                    center = center,
                    style = Stroke(width = 2.2f)
                )
                drawCircle(
                    color = primaryCyan.copy(alpha = (1f - ((breathe + 0.5f) % 1f)) * 0.25f),
                    radius = r2,
                    center = center,
                    style = Stroke(width = 1.6f)
                )
            }

            // 9. Inner precision tick ring
            rotate(degrees = -midRotation * 0.6f, pivot = center) {
                drawTickRing(
                    center = center,
                    innerR = maxR * 0.415f,
                    outerR = maxR * 0.445f,
                    majorOuterR = maxR * 0.468f,
                    tickCount = 48,
                    majorEvery = 8,
                    leftColor = MeemoColors.IceWhite.copy(alpha = 0.48f * energyAlpha),
                    rightColor = softAmber.copy(alpha = (0.30f + 0.45f * orangeWeight) * energyAlpha),
                    strokeWidth = 1.4f
                )
            }

            // 10. Inner luminous iris core + crosshair reticle
            val coreR = maxR * (0.28f + 0.025f * breathe)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        MeemoColors.IceWhite.copy(alpha = (0.55f + 0.2f * breathe) * energyAlpha),
                        primaryCyan.copy(alpha = 0.42f * energyAlpha),
                        secondaryBlue.copy(alpha = 0.16f * energyAlpha),
                        Color.Transparent
                    ),
                    center = center,
                    radius = coreR * 1.48f
                ),
                radius = coreR * 1.48f,
                center = center
            )

            drawCircle(
                color = primaryCyan.copy(alpha = 0.88f * energyAlpha),
                radius = coreR,
                center = center,
                style = Stroke(width = 2.8f)
            )
            drawCircle(
                color = MeemoColors.BgVoid.copy(alpha = 0.72f),
                radius = coreR * 0.78f,
                center = center
            )
            drawCircle(
                color = accentAmber.copy(alpha = (0.35f + 0.45f * orangeWeight) * energyAlpha),
                radius = coreR * 0.56f,
                center = center,
                style = Stroke(
                    width = 2.0f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                )
            )

            // Central AI iris jewel
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        MeemoColors.IceWhite.copy(alpha = 0.92f * energyAlpha),
                        primaryCyan.copy(alpha = 0.75f * energyAlpha),
                        if (orangeWeight > 0.6f) accentAmber.copy(alpha = 0.45f * energyAlpha) else Color.Transparent
                    ),
                    center = center,
                    radius = coreR * 0.28f
                ),
                radius = coreR * 0.28f,
                center = center
            )

            // Subtle crosshair lines
            val crossOuter = maxR * 0.42f
            val crossInner = coreR * 0.40f
            val crossColor = primaryCyan.copy(alpha = 0.30f * energyAlpha)
            drawLine(crossColor, Offset(center.x - crossOuter, center.y), Offset(center.x - crossInner, center.y), strokeWidth = 1.1f)
            drawLine(crossColor, Offset(center.x + crossInner, center.y), Offset(center.x + crossOuter, center.y), strokeWidth = 1.1f)
            drawLine(crossColor, Offset(center.x, center.y - crossOuter), Offset(center.x, center.y - crossInner), strokeWidth = 1.1f)
            drawLine(crossColor, Offset(center.x, center.y + crossInner), Offset(center.x, center.y + crossOuter), strokeWidth = 1.1f)
        }
    }
}

private fun DrawScope.drawTickRing(
    center: Offset,
    innerR: Float,
    outerR: Float,
    majorOuterR: Float,
    tickCount: Int,
    majorEvery: Int,
    leftColor: Color,
    rightColor: Color,
    strokeWidth: Float
) {
    for (i in 0 until tickCount) {
        val angleDeg = i * (360f / tickCount)
        val rad = angleDeg * (PI.toFloat() / 180f)
        val isMajor = i % majorEvery == 0
        val rEnd = if (isMajor) majorOuterR else outerR
        val cosA = cos(rad)
        val sinA = sin(rad)
        val color = if (cosA >= 0.05f) rightColor else leftColor
        drawLine(
            color = color,
            start = Offset(center.x + cosA * innerR, center.y + sinA * innerR),
            end = Offset(center.x + cosA * rEnd, center.y + sinA * rEnd),
            strokeWidth = if (isMajor) strokeWidth * 1.4f else strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawOuterCallouts(
    center: Offset,
    maxR: Float,
    cyan: Color,
    amber: Color,
    energyAlpha: Float,
    orangeWeight: Float
) {
    val angles = floatArrayOf(-58f, -28f, 18f, 52f, 128f, 162f, 202f, 236f)
    angles.forEachIndexed { idx, deg ->
        val rad = deg * (PI.toFloat() / 180f)
        val cosA = cos(rad)
        val sinA = sin(rad)
        val start = Offset(center.x + cosA * maxR * 0.90f, center.y + sinA * maxR * 0.90f)
        val endR = if (idx % 2 == 0) maxR * 1.04f else maxR * 0.99f
        val end = Offset(center.x + cosA * endR, center.y + sinA * endR)
        val col = if (cosA > 0f) amber.copy(alpha = (0.3f + 0.4f * orangeWeight) * energyAlpha)
        else cyan.copy(alpha = 0.36f * energyAlpha)
        drawLine(col, start, end, strokeWidth = 1.4f, cap = StrokeCap.Round)
        drawCircle(col, radius = 3.2f, center = end)
    }
}

private fun DrawScope.drawFlareNode(
    center: Offset,
    radius: Float,
    angleDeg: Float,
    coreColor: Color,
    glowColor: Color,
    glowRadius: Float
) {
    val rad = angleDeg * (PI.toFloat() / 180f)
    val pos = Offset(center.x + cos(rad) * radius, center.y + sin(rad) * radius)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(coreColor, glowColor, Color.Transparent),
            center = pos,
            radius = glowRadius
        ),
        radius = glowRadius,
        center = pos
    )
    drawCircle(color = coreColor, radius = glowRadius * 0.24f, center = pos)
}

private fun DrawScope.drawRadialWaves(
    center: Offset,
    baseR: Float,
    maxAmp: Float,
    phase: Float,
    breathe: Float,
    cyanColor: Color,
    amberColor: Color
) {
    val bars = 40
    for (i in 0 until bars) {
        val deg = i * (360f / bars)
        val rad = deg * (PI.toFloat() / 180f)
        val wave = (sin(phase + i * 0.65f) * 0.5f + 0.5f) * (0.45f + 0.55f * breathe)
        val rEnd = baseR + maxAmp * (0.22f + wave)
        val cosA = cos(rad)
        val sinA = sin(rad)
        val color = if (cosA >= 0f) amberColor else cyanColor
        drawLine(
            color = color,
            start = Offset(center.x + cosA * baseR, center.y + sinA * baseR),
            end = Offset(center.x + cosA * rEnd, center.y + sinA * rEnd),
            strokeWidth = 2.6f,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawSideBrackets(
    center: Offset,
    maxR: Float,
    leftColor: Color,
    rightColor: Color
) {
    val dx = maxR * 1.02f
    val h = maxR * 0.34f
    val bevel = maxR * 0.08f
    val leftPath = Path().apply {
        moveTo(center.x - dx + bevel, center.y - h)
        lineTo(center.x - dx, center.y - h + bevel)
        lineTo(center.x - dx, center.y + h - bevel)
        lineTo(center.x - dx + bevel, center.y + h)
    }
    val rightPath = Path().apply {
        moveTo(center.x + dx - bevel, center.y - h)
        lineTo(center.x + dx, center.y - h + bevel)
        lineTo(center.x + dx, center.y + h - bevel)
        lineTo(center.x + dx - bevel, center.y + h)
    }
    drawPath(leftPath, color = leftColor, style = Stroke(width = 1.6f, cap = StrokeCap.Round))
    drawPath(rightPath, color = rightColor, style = Stroke(width = 1.6f, cap = StrokeCap.Round))
}
