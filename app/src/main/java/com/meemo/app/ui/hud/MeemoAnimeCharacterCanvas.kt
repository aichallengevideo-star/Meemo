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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.meemo.app.R
import com.meemo.app.core.AssistantState
import com.meemo.app.ui.theme.MeemoColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * High-detail Cyber-Neko Anime Companion (MEEMO) matching the user's dream UI mockup:
 * - Renders `meemo_char_idle.jpg` seamlessly inside giant rotating cyan + violet neon rings
 * - Adds smooth Live2D-style breathing bob, head/body tilt, hand energy aura & speaking bounce
 * - Live audio-reactive lip-sync mouth animation synced to real speaking pulse
 * - Glowing ear-cup ring pulse when listening & sparkling excitement when greeting/activated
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

    var blinkPhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) {
            blinkPhase = 0f
            return@LaunchedEffect
        }
        while (true) {
            delay((2800L..4400L).random())
            blinkPhase = 1f
            delay(120L)
            blinkPhase = 0f
        }
    }
    val smoothBlink by animateFloatAsState(
        targetValue = blinkPhase,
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
                        AssistantState.BOOT -> 1300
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
                animation = tween(durationMillis = 22_000, easing = LinearEasing),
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
    val bobPx = breath * 6f + (if (state == AssistantState.SPEAKING) -smoothAudio * 8f else 0f)
    val tiltDeg = when {
        state == AssistantState.LISTENING -> 2.8f + breath * 1.1f
        state == AssistantState.THINKING -> -2.6f + breath * 0.9f
        isGreetingWave -> 2.2f * gestureWave
        state == AssistantState.SPEAKING -> gestureWave * (1.2f + smoothAudio * 1.8f)
        else -> breath * 1.1f
    }
    val breathScale = 1f + breath * 0.015f + (if (state == AssistantState.SPEAKING) smoothAudio * 0.025f else 0f)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.5f, size.height * 0.48f)
            val r = min(size.width, size.height) * 0.47f
            val cyan = if (state == AssistantState.OFFLINE) MeemoColors.MutedSlate else MeemoColors.CyanCore
            val violet = if (state == AssistantState.OFFLINE) MeemoColors.MutedSlate else NeonViolet

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        cyan.copy(alpha = 0.28f + smoothAudio * 0.16f),
                        violet.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = c,
                    radius = r * 1.25f
                ),
                radius = r * 1.25f,
                center = c
            )

            rotate(degrees = ringRot, pivot = c) {
                drawArc(
                    color = cyan.copy(alpha = 0.85f),
                    startAngle = 110f,
                    sweepAngle = 135f,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 3.2f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = violet.copy(alpha = 0.85f),
                    startAngle = -70f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 3.0f, cap = StrokeCap.Round)
                )
                drawCircle(
                    color = cyan.copy(alpha = 0.42f),
                    radius = r * 0.88f,
                    center = c,
                    style = Stroke(
                        width = 1.6f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 10f), 0f)
                    )
                )
            }

            rotate(degrees = -ringRot * 1.4f, pivot = c) {
                drawCircle(
                    color = violet.copy(alpha = 0.48f),
                    radius = r * 0.78f,
                    center = c,
                    style = Stroke(
                        width = 2.0f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 12f), 0f)
                    )
                )
            }

            val baseY = size.height * 0.91f
            val rx = min(size.width * 0.44f, r * 1.05f)
            drawOval(
                color = cyan.copy(alpha = 0.68f),
                topLeft = Offset(c.x - rx, baseY - 14f),
                size = Size(rx * 2f, 28f),
                style = Stroke(width = 2.2f)
            )
            drawOval(
                color = violet.copy(alpha = 0.55f),
                topLeft = Offset(c.x - rx * 0.76f, baseY - 9f),
                size = Size(rx * 1.52f, 18f),
                style = Stroke(width = 1.4f)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxHeight(0.95f)
                .aspectRatio(0.75f)
                .graphicsLayer {
                    translationY = bobPx
                    rotationZ = tiltDeg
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

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Seamless edge fade into dark space HUD rings
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color.Transparent, Color(0xCC030614), Color(0xFF010409)),
                        center = Offset(w * 0.50f, h * 0.44f),
                        radius = w * 0.72f
                    )
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0x99010409), Color.Transparent, Color.Transparent, Color(0xEE010409)),
                        startY = 0f,
                        endY = h
                    )
                )

                // Live audio-reactive talking mouth animation overlay!
                if (state == AssistantState.SPEAKING && smoothAudio > 0.14f) {
                    val mx = w * 0.528f
                    val my = h * 0.422f
                    val openW = w * (0.044f + smoothAudio * 0.022f)
                    val openH = h * (0.013f + smoothAudio * 0.026f)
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

                // Subtle soft eye blink shimmer
                if (smoothBlink > 0.18f) {
                    val lidColor = Color(0xFF2B2444).copy(alpha = smoothBlink * 0.82f)
                    drawOval(
                        color = lidColor,
                        topLeft = Offset(w * 0.39f, h * 0.315f),
                        size = Size(w * 0.10f, h * 0.048f * smoothBlink)
                    )
                    drawOval(
                        color = lidColor,
                        topLeft = Offset(w * 0.56f, h * 0.295f),
                        size = Size(w * 0.095f, h * 0.045f * smoothBlink)
                    )
                }

                // Hand gesture glow aura + sparkles
                val handPos = Offset(w * 0.33f, h * 0.60f)
                if (state == AssistantState.SPEAKING || state == AssistantState.BOOT || isGreetingWave) {
                    val hr = w * (0.09f + 0.06f * (gestureWave * 0.5f + 0.5f))
                    drawCircle(
                        color = MeemoColors.CyanCore.copy(alpha = 0.32f),
                        radius = hr,
                        center = handPos,
                        style = Stroke(width = 2.2f)
                    )
                    drawSparkleAt(Offset(w * 0.24f, h * 0.48f), 11f, MeemoColors.CyanCore.copy(alpha = 0.85f))
                    drawSparkleAt(Offset(w * 0.78f, h * 0.24f), 12f, NeonPink.copy(alpha = 0.85f))
                    drawSparkleAt(Offset(w * 0.72f, h * 0.16f), 8f, MeemoColors.IceWhite.copy(alpha = 0.75f))
                }

                if (state == AssistantState.LISTENING) {
                    val earPos = Offset(w * 0.69f, h * 0.34f)
                    val er = w * (0.07f + smoothAudio * 0.09f)
                    drawCircle(
                        color = MeemoColors.SuccessTeal.copy(alpha = 0.55f),
                        radius = er,
                        center = earPos,
                        style = Stroke(width = 2.6f)
                    )
                }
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
