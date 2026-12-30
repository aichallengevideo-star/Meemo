package com.meemo.app.ui.hud

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.meemo.app.R
import com.meemo.app.core.AssistantState
import com.meemo.app.ui.theme.MeemoColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Clean, seamless Cyber-Neko Anime Companion (fixed portrait edges — ZERO sharp rotated box corners
 * and ZERO misaligned floating face circle!).
 * - Dual-pose Crossfade (`idle` raised hand ↔ `listening` earcup hand)
 * - Smooth breathing motion & energy halo rings behind her
 * - Real-time lip-sync talking mouth overlay when speaking
 */
@Composable
fun MeemoAnimeCharacterCanvas(
    state: AssistantState,
    reducedMotion: Boolean,
    isActive: Boolean,
    audioLevel: Float,
    isGreetingWave: Boolean = false,
    modifier: Modifier = Modifier
) {
    val shouldAnimate = isActive && !reducedMotion

    val smoothAudio by animateFloatAsState(
        targetValue = if (state == AssistantState.SPEAKING || state == AssistantState.LISTENING) {
            audioLevel.coerceIn(0f, 1f)
        } else 0f,
        animationSpec = tween(durationMillis = 70),
        label = "charAudio"
    )

    var blinkTarget by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) {
            blinkTarget = 0f
            return@LaunchedEffect
        }
        while (true) {
            delay((2900L..4300L).random())
            blinkTarget = 1f
            delay(130L)
            blinkTarget = 0f
        }
    }
    val smoothBlink by animateFloatAsState(
        targetValue = blinkTarget,
        animationSpec = tween(durationMillis = 65),
        label = "charBlink"
    )

    val transition = rememberInfiniteTransition(label = "dreamCharLoop")
    val breathPhase by if (shouldAnimate) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI.toFloat()),
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (state) {
                        AssistantState.SPEAKING -> 1700
                        AssistantState.LISTENING -> 2400
                        else -> 3200
                    },
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "breath"
        )
    } else {
        animateFloatAsState(targetValue = 0f, label = "breathStatic")
    }

    val ringRot by if (shouldAnimate) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 20_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ringRot"
        )
    } else {
        animateFloatAsState(targetValue = 0f, label = "ringStatic")
    }

    // Secondary incommensurate rhythm for organic, non-robotic human-like head & shoulder motion!
    val lookPhase by if (shouldAnimate) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI.toFloat()),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 6_900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "lookPhase"
        )
    } else {
        animateFloatAsState(targetValue = 0f, label = "lookStatic")
    }

    val gestureWave by if (shouldAnimate) {
        transition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "gesture"
        )
    } else {
        animateFloatAsState(targetValue = 0f, label = "gestureStatic")
    }

    val breath = sin(breathPhase)
    val lookX = sin(lookPhase)
    val lookY = sin(lookPhase * 1.4f + 0.8f)

    val swayX = lookX * (if (state == AssistantState.SPEAKING) 7.5f else 5.2f)
    val bobPx = breath * 6.5f + lookY * 2.5f + (if (state == AssistantState.SPEAKING) -smoothAudio * 8f else 0f)
    val headTiltZ = when {
        state == AssistantState.LISTENING -> 3.6f + lookX * 1.9f
        state == AssistantState.THINKING -> -3.8f + lookX * 1.5f
        state == AssistantState.SPEAKING -> lookX * 2.6f + gestureWave * (1.2f + smoothAudio * 2.2f)
        isGreetingWave -> gestureWave * 3.4f
        else -> lookX * 2.4f + breath * 0.9f
    }
    // Live2D-style subtle 3D perspective head turn & speaking nod!
    val headTurnY = lookX * (if (state == AssistantState.THINKING) 9.5f else 6.8f)
    val headNodX = when (state) {
        AssistantState.SPEAKING -> sin(breathPhase * 2f) * (2.5f + smoothAudio * 4.2f)
        AssistantState.LISTENING -> 3.2f + lookY * 1.8f
        AssistantState.THINKING -> -2.8f + lookY * 1.6f
        else -> lookY * 2.8f
    }
    val breathScale = 1f + breath * 0.016f + (if (state == AssistantState.SPEAKING) smoothAudio * 0.025f else 0f)

    val cyan = if (state == AssistantState.OFFLINE) MeemoColors.MutedSlate else MeemoColors.CyanCore
    val ringAccent = when (state) {
        AssistantState.LISTENING -> MeemoColors.SuccessTeal
        AssistantState.SPEAKING -> NeonPink
        else -> NeonViolet
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Soft rounded portrait framed INSIDE giant rotating cyan+violet concentric rings (NO tilted rectangular edges!)
        Box(
            modifier = Modifier
                .fillMaxHeight(0.95f)
                .aspectRatio(0.75f)
                .clip(RoundedCornerShape(48))
                .graphicsLayer {
                    cameraDistance = 16f * density
                    translationX = swayX
                    translationY = bobPx
                    rotationZ = headTiltZ
                    rotationY = headTurnY
                    rotationX = headNodX
                    scaleX = breathScale
                    scaleY = breathScale
                    alpha = if (state == AssistantState.PAUSED) 0.72f else 1f
                },
            contentAlignment = Alignment.Center
        ) {
            val targetDrawable = when (state) {
                AssistantState.LISTENING, AssistantState.PAUSED, AssistantState.OFFLINE -> R.drawable.meemo_char_listening
                else -> R.drawable.meemo_char_idle
            }
            Crossfade(
                targetState = targetDrawable,
                animationSpec = tween(durationMillis = 360),
                label = "meemoPoseCrossfade"
            ) { drawableRes ->
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = "MEEMO Anime Companion",
                    // FillBounds guarantees 1:1 exact alignment on 0.75 aspectRatio container so mouth & eyes NEVER shift!
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Soft vignette + audio-synced talking mouth overlay + sparkles
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color.Transparent, Color(0x88030614), Color(0xFF020714)),
                        center = Offset(w * 0.50f, h * 0.44f),
                        radius = w * 0.68f
                    )
                )

                // Exact pixel-verified coordinates measured on 864x1152 portrait grid!
                val skinTone = Color(0xFFFFE3CE)
                val lashTone = Color(0xFF221B2E)

                // 1. Live audio-reactive talking mouth animation at exact mouth (0.511, 0.449)
                if (state == AssistantState.SPEAKING && smoothAudio > 0.14f) {
                    val mx = w * 0.511f
                    val my = h * 0.449f
                    val maskW = w * 0.072f
                    val maskH = h * 0.028f
                    val openW = w * (0.044f + smoothAudio * 0.020f)
                    val openH = h * (0.014f + smoothAudio * 0.022f)

                    // Soft skin patch covering closed smile line cleanly underneath open talking mouth
                    drawOval(
                        color = skinTone,
                        topLeft = Offset(mx - maskW / 2f, my - maskH / 2f),
                        size = Size(maskW, maskH)
                    )
                    drawOval(
                        color = Color(0xFFD04864),
                        topLeft = Offset(mx - openW / 2f, my - openH / 2f),
                        size = Size(openW, openH)
                    )
                    drawOval(
                        color = Color(0xFFFFA2B6),
                        topLeft = Offset(mx - openW * 0.30f, my + openH * 0.04f),
                        size = Size(openW * 0.60f, openH * 0.38f)
                    )
                    drawOval(
                        color = Color(0xFF782A3A),
                        topLeft = Offset(mx - openW / 2f, my - openH / 2f),
                        size = Size(openW, openH),
                        style = Stroke(width = 1.6f)
                    )
                }

                // 2. Soft, exact eye blink overlay at measured eye centers (0.434, 0.365) & (0.594, 0.376)
                if (smoothBlink > 0.2f) {
                    val b = smoothBlink.coerceIn(0f, 1f)
                    val alphaLid = (b * 0.96f).coerceIn(0f, 1f)
                    // Left eye
                    val lx = w * 0.434f
                    val ly = h * 0.366f
                    val lw = w * 0.092f
                    val lh = h * 0.050f * b
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(skinTone.copy(alpha = alphaLid), skinTone.copy(alpha = alphaLid * 0.85f), Color.Transparent),
                            center = Offset(lx, ly),
                            radius = lw * 0.62f
                        ),
                        topLeft = Offset(lx - lw / 2f, ly - lh / 2f),
                        size = Size(lw, lh)
                    )
                    if (b > 0.65f) {
                        drawArc(
                            color = lashTone.copy(alpha = b),
                            startAngle = 15f,
                            sweepAngle = 150f,
                            useCenter = false,
                            topLeft = Offset(lx - lw * 0.42f, ly - lh * 0.24f),
                            size = Size(lw * 0.84f, lh * 0.56f),
                            style = Stroke(width = 3.2f, cap = StrokeCap.Round)
                        )
                    }

                    // Right eye
                    val rx = w * 0.594f
                    val ry = h * 0.376f
                    val rw = w * 0.086f
                    val rh = h * 0.048f * b
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(skinTone.copy(alpha = alphaLid), skinTone.copy(alpha = alphaLid * 0.85f), Color.Transparent),
                            center = Offset(rx, ry),
                            radius = rw * 0.62f
                        ),
                        topLeft = Offset(rx - rw / 2f, ry - rh / 2f),
                        size = Size(rw, rh)
                    )
                    if (b > 0.65f) {
                        drawArc(
                            color = lashTone.copy(alpha = b),
                            startAngle = 15f,
                            sweepAngle = 150f,
                            useCenter = false,
                            topLeft = Offset(rx - rw * 0.42f, ry - rh * 0.24f),
                            size = Size(rw * 0.84f, rh * 0.56f),
                            style = Stroke(width = 3.0f, cap = StrokeCap.Round)
                        )
                    }
                }

                // Subtle sparkles around shoulders when speaking/greeting
                if (state == AssistantState.SPEAKING || state == AssistantState.BOOT || isGreetingWave) {
                    val alpha = 0.55f + 0.35f * (gestureWave * 0.5f + 0.5f)
                    drawSparkleAt(Offset(w * 0.20f, h * 0.38f), 10f, cyan.copy(alpha = alpha))
                    drawSparkleAt(Offset(w * 0.80f, h * 0.22f), 11f, NeonPink.copy(alpha = alpha))
                }
            }
        }

        // Crisp concentric rotating neon ring halo drawn cleanly around the rounded portrait!
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.5f, size.height * 0.49f)
            val r = min(size.width, size.height) * 0.485f

            rotate(degrees = ringRot, pivot = c) {
                drawArc(
                    color = cyan.copy(alpha = 0.88f),
                    startAngle = 105f,
                    sweepAngle = 145f,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 3.2f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = ringAccent.copy(alpha = 0.88f),
                    startAngle = -75f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 3.2f, cap = StrokeCap.Round)
                )
            }
            rotate(degrees = -ringRot * 1.3f, pivot = c) {
                drawCircle(
                    color = ringAccent.copy(alpha = 0.42f + smoothAudio * 0.25f),
                    radius = r * 1.05f,
                    center = c,
                    style = Stroke(
                        width = 1.6f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                    )
                )
            }
        }
    }
}

private fun DrawScope.drawSparkleAt(center: Offset, r: Float, color: Color) {
    val p = Path().apply {
        moveTo(center.x, center.y - r)
        lineTo(center.x + r * 0.28f, center.y - r * 0.28f)
        lineTo(center.x + r, center.y)
        lineTo(center.x + r * 0.28f, center.y + r * 0.28f)
        lineTo(center.x, center.y + r)
        lineTo(center.x - r * 0.28f, center.y + r * 0.28f)
        lineTo(center.x - r, center.y)
        lineTo(center.x - r * 0.28f, center.y - r * 0.28f)
        close()
    }
    drawPath(p, color = color)
}
