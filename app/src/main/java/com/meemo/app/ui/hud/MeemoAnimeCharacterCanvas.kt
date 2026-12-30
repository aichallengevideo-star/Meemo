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
import androidx.compose.runtime.getValue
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
    val bobPx = breath * 5f + (if (state == AssistantState.SPEAKING) -smoothAudio * 6f else 0f)
    val breathScale = 1f + breath * 0.014f + (if (state == AssistantState.SPEAKING) smoothAudio * 0.022f else 0f)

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
                    translationY = bobPx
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
                    contentScale = ContentScale.Crop,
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

                // Live audio-reactive talking mouth animation overlay
                if (state == AssistantState.SPEAKING && smoothAudio > 0.14f) {
                    val mx = w * 0.525f
                    val my = h * 0.422f
                    val openW = w * (0.040f + smoothAudio * 0.022f)
                    val openH = h * (0.012f + smoothAudio * 0.025f)
                    drawOval(
                        color = Color(0xFFD64B6A).copy(alpha = 0.88f),
                        topLeft = Offset(mx - openW / 2f, my - openH / 2f),
                        size = Size(openW, openH)
                    )
                    drawOval(
                        color = Color(0xFFFFA5B8).copy(alpha = 0.85f),
                        topLeft = Offset(mx - openW * 0.30f, my),
                        size = Size(openW * 0.60f, openH * 0.40f)
                    )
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
