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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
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
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Full-body animated cute sci-fi anime companion (MEEMO) drawn natively on Compose Canvas.
 * Features articulated arms/hands, legs/boots, swaying hair, blinking anime eyes,
 * independent expressive eyebrows, rosy cheeks, live audio-synced mouth lip-sync,
 * and a luminous cyan+amber holographic pedestal ring underneath.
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

    // Periodic natural eye blinking (every ~3.2s)
    var blinkAmount by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) {
            blinkAmount = 0f
            return@LaunchedEffect
        }
        while (true) {
            delay((2600L..4100L).random())
            blinkAmount = 1f
            delay(130L)
            blinkAmount = 0f
        }
    }

    val smoothBlink by animateFloatAsState(
        targetValue = blinkAmount,
        animationSpec = tween(durationMillis = 70),
        label = "eyeBlink"
    )

    val smoothAudio by animateFloatAsState(
        targetValue = if (state == AssistantState.SPEAKING || state == AssistantState.LISTENING) {
            audioLevel.coerceIn(0f, 1f)
        } else 0f,
        animationSpec = tween(durationMillis = 75),
        label = "mouthAudio"
    )

    val transition = rememberInfiniteTransition(label = "animeLoop")

    val breathPhase by if (shouldAnimate) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI.toFloat()),
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (state) {
                        AssistantState.SPEAKING -> 1900
                        AssistantState.LISTENING -> 2400
                        AssistantState.BOOT -> 1400
                        else -> 3200
                    },
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "breathPhase"
        )
    } else {
        animateFloatAsState(targetValue = 0f, label = "breathStatic")
    }

    val haloRotation by if (shouldAnimate) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 24_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "haloRot"
        )
    } else {
        animateFloatAsState(targetValue = 0f, label = "haloStatic")
    }

    val waveOsc by if (shouldAnimate) {
        transition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "waveOsc"
        )
    } else {
        animateFloatAsState(targetValue = 0f, label = "waveStatic")
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val scale = min(w / 220f, h / 320f)
            val cx = w * 0.5f
            val baseY = h * 0.90f

            val breath = sin(breathPhase)
            val bobY = breath * 3.5f * scale + (if (isGreetingWave || state == AssistantState.SPEAKING) -waveOsc * 2.2f * scale else 0f)
            val headTilt = when {
                state == AssistantState.LISTENING -> 5.5f + breath * 1.5f
                state == AssistantState.THINKING -> -4.5f + breath * 1.2f
                isGreetingWave -> 4.0f * waveOsc
                else -> breath * 1.8f
            }

            // Palette
            val skin = Color(0xFFFFE5D6)
            val skinShadow = Color(0xFFF4C6B4)
            val hairDark = Color(0xFF132440)
            val hairMid = Color(0xFF1F3B68)
            val hairTip = MeemoColors.CyanCore
            val suitWhite = Color(0xFFEBF6FF)
            val suitNavy = Color(0xFF10223D)
            val cyan = if (state == AssistantState.OFFLINE) MeemoColors.MutedSlate else MeemoColors.CyanCore
            val amber = MeemoColors.AmberAccent
            val blush = Color(0xFFFF8FAB)

            val activeAlpha = if (state == AssistantState.PAUSED) 0.55f else 1f

            // 1. Subtle back aura behind anime girl
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        cyan.copy(alpha = 0.22f * activeAlpha),
                        amber.copy(alpha = 0.10f * activeAlpha),
                        Color.Transparent
                    ),
                    center = Offset(cx, baseY - 150f * scale),
                    radius = 128f * scale
                ),
                radius = 128f * scale,
                center = Offset(cx, baseY - 150f * scale)
            )

            // Subtle rotating technical halo behind shoulders/head (pays homage to original MEEMO core!)
            val haloCenter = Offset(cx, baseY - 210f * scale + bobY * 0.5f)
            rotate(degrees = haloRotation, pivot = haloCenter) {
                drawCircle(
                    color = cyan.copy(alpha = 0.30f * activeAlpha),
                    radius = 68f * scale,
                    center = haloCenter,
                    style = Stroke(width = 1.4f * scale, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f * scale, 8f * scale), 0f))
                )
                drawArc(
                    color = amber.copy(alpha = 0.42f * activeAlpha),
                    startAngle = -60f,
                    sweepAngle = 95f,
                    useCenter = false,
                    topLeft = Offset(haloCenter.x - 76f * scale, haloCenter.y - 76f * scale),
                    size = Size(152f * scale, 152f * scale),
                    style = Stroke(width = 2.0f * scale, cap = StrokeCap.Round)
                )
            }

            // 2. Glowing Holographic Floor Pedestal
            drawPedestal(cx, baseY, scale, haloRotation, cyan, amber, activeAlpha, state == AssistantState.LISTENING, smoothAudio)

            // 3. Back Flowing Hair (sways gently)
            val hairSway = breath * 6f * scale
            val backHair = Path().apply {
                moveTo(cx - 32f * scale, baseY - 220f * scale + bobY)
                cubicTo(
                    cx - 56f * scale + hairSway, baseY - 170f * scale + bobY,
                    cx - 60f * scale + hairSway * 1.3f, baseY - 115f * scale,
                    cx - 44f * scale + hairSway * 1.6f, baseY - 92f * scale
                )
                quadraticTo(cx, baseY - 102f * scale, cx + 44f * scale + hairSway * 1.6f, baseY - 92f * scale)
                cubicTo(
                    cx + 60f * scale + hairSway * 1.3f, baseY - 115f * scale,
                    cx + 56f * scale + hairSway, baseY - 170f * scale + bobY,
                    cx + 32f * scale, baseY - 220f * scale + bobY
                )
                close()
            }
            drawPath(
                path = backHair,
                brush = Brush.verticalGradient(
                    colors = listOf(hairDark, hairMid, hairTip.copy(alpha = 0.72f * activeAlpha)),
                    startY = baseY - 245f * scale,
                    endY = baseY - 90f * scale
                )
            )

            // 4. Full Articulated Legs & Futuristic Knee-High Boots
            val legBounce = if (isGreetingWave || state == AssistantState.SPEAKING) waveOsc * 2.5f * scale else 0f
            drawLeg(cx - 17f * scale, baseY - 100f * scale + bobY * 0.4f, baseY - legBounce.coerceAtLeast(0f), -4f * scale, scale, skin, suitNavy, suitWhite, cyan, amber, activeAlpha)
            drawLeg(cx + 17f * scale, baseY - 100f * scale + bobY * 0.4f, baseY + legBounce.coerceAtMost(0f), 4f * scale, scale, skin, suitNavy, suitWhite, cyan, amber, activeAlpha)

            // 5. Arms (articulated shoulder -> elbow -> hand!)
            val shoulderY = baseY - 160f * scale + bobY
            val leftShoulder = Offset(cx - 24f * scale, shoulderY)
            val rightShoulder = Offset(cx + 24f * scale, shoulderY)

            val (leftElbow, leftHand, rightElbow, rightHand) = when {
                isGreetingWave -> {
                    // Right arm raised joyfully waving, left hand relaxed on hip
                    QuadPoints(
                        Offset(cx - 38f * scale, shoulderY + 26f * scale),
                        Offset(cx - 26f * scale, shoulderY + 46f * scale),
                        Offset(cx + 46f * scale, shoulderY - 10f * scale),
                        Offset(cx + 58f * scale + waveOsc * 11f * scale, shoulderY - 42f * scale)
                    )
                }
                state == AssistantState.BOOT -> {
                    // Reaching out left & right summoning the HUD panels!
                    val spread = 8f * scale * breath
                    QuadPoints(
                        Offset(cx - 48f * scale, shoulderY + 8f * scale),
                        Offset(cx - 72f * scale - spread, shoulderY - 12f * scale),
                        Offset(cx + 48f * scale, shoulderY + 8f * scale),
                        Offset(cx + 72f * scale + spread, shoulderY - 12f * scale)
                    )
                }
                state == AssistantState.LISTENING -> {
                    // Right hand cupped attentively near ear/headset!
                    QuadPoints(
                        Offset(cx - 36f * scale, shoulderY + 26f * scale),
                        Offset(cx - 30f * scale, shoulderY + 52f * scale),
                        Offset(cx + 48f * scale, shoulderY - 4f * scale),
                        Offset(cx + 38f * scale, shoulderY - 36f * scale)
                    )
                }
                state == AssistantState.THINKING -> {
                    // Left hand thoughtfully resting near chin
                    QuadPoints(
                        Offset(cx - 42f * scale, shoulderY + 12f * scale),
                        Offset(cx - 12f * scale, shoulderY - 18f * scale),
                        Offset(cx + 36f * scale, shoulderY + 28f * scale),
                        Offset(cx + 28f * scale, shoulderY + 54f * scale)
                    )
                }
                state == AssistantState.SPEAKING -> {
                    // Lively expressive gesture hands bouncing with audioLevel!
                    val lift = smoothAudio * 18f * scale
                    QuadPoints(
                        Offset(cx - 44f * scale, shoulderY + 20f * scale - lift * 0.4f),
                        Offset(cx - 56f * scale, shoulderY + 2f * scale - lift),
                        Offset(cx + 44f * scale, shoulderY + 20f * scale - lift * 0.5f),
                        Offset(cx + 56f * scale, shoulderY + 6f * scale - lift * 0.8f)
                    )
                }
                else -> {
                    // Calm relaxed swaying idle stance
                    QuadPoints(
                        Offset(cx - 38f * scale, shoulderY + 27f * scale),
                        Offset(cx - 42f * scale + breath * 2.5f * scale, shoulderY + 56f * scale),
                        Offset(cx + 38f * scale, shoulderY + 27f * scale),
                        Offset(cx + 42f * scale - breath * 2.5f * scale, shoulderY + 56f * scale)
                    )
                }
            }

            drawArticulatedArm(leftShoulder, leftElbow, leftHand, scale, suitWhite, suitNavy, skin, cyan, activeAlpha)
            drawArticulatedArm(rightShoulder, rightElbow, rightHand, scale, suitWhite, suitNavy, skin, amber, activeAlpha)

            // 6. Cyber Jacket Torso + Pleated Skirt
            val skirtTopY = baseY - 122f * scale + bobY
            val skirtBottomY = baseY - 88f * scale + bobY * 0.6f
            val skirt = Path().apply {
                moveTo(cx - 20f * scale, skirtTopY)
                lineTo(cx + 20f * scale, skirtTopY)
                lineTo(cx + 40f * scale + hairSway * 0.25f, skirtBottomY)
                quadraticTo(cx, skirtBottomY + 7f * scale, cx - 40f * scale + hairSway * 0.25f, skirtBottomY)
                close()
            }
            drawPath(skirt, color = suitNavy)
            // Glowing cyan skirt hem trim
            drawPath(
                path = Path().apply {
                    moveTo(cx - 39f * scale + hairSway * 0.25f, skirtBottomY - 1f * scale)
                    quadraticTo(cx, skirtBottomY + 6f * scale, cx + 39f * scale + hairSway * 0.25f, skirtBottomY - 1f * scale)
                },
                color = cyan.copy(alpha = 0.9f * activeAlpha),
                style = Stroke(width = 2.4f * scale, cap = StrokeCap.Round)
            )
            // Amber waist belt ribbon
            drawRoundRect(
                color = amber.copy(alpha = 0.85f * activeAlpha),
                topLeft = Offset(cx - 21f * scale, skirtTopY - 3f * scale),
                size = Size(42f * scale, 6f * scale),
                cornerRadius = CornerRadius(3f * scale, 3f * scale)
            )

            // Torso Jacket
            val torsoTopY = shoulderY - 4f * scale
            val torso = Path().apply {
                moveTo(cx - 23f * scale, torsoTopY)
                lineTo(cx + 23f * scale, torsoTopY)
                lineTo(cx + 19f * scale, skirtTopY)
                lineTo(cx - 19f * scale, skirtTopY)
                close()
            }
            drawPath(torso, color = suitWhite)
            // Inner navy vest accent
            val vest = Path().apply {
                moveTo(cx - 10f * scale, torsoTopY)
                lineTo(cx + 10f * scale, torsoTopY)
                lineTo(cx + 13f * scale, skirtTopY)
                lineTo(cx - 13f * scale, skirtTopY)
                close()
            }
            drawPath(vest, color = suitNavy)
            // Glowing mini MEEMO chest core emblem!
            val chestCenter = Offset(cx, torsoTopY + 17f * scale)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(MeemoColors.IceWhite, cyan, Color.Transparent),
                    center = chestCenter,
                    radius = 9f * scale
                ),
                radius = 9f * scale,
                center = chestCenter
            )
            drawCircle(color = cyan, radius = 4.2f * scale, center = chestCenter, style = Stroke(width = 1.4f * scale))

            // 7. Neck
            drawRoundRect(
                color = skinShadow,
                topLeft = Offset(cx - 6.5f * scale, torsoTopY - 12f * scale),
                size = Size(13f * scale, 15f * scale),
                cornerRadius = CornerRadius(4f * scale, 4f * scale)
            )

            // 8. Cute Animated Head, Face, Eyes, Eyebrows, Mouth, Hair & Cyber Neko Headset
            val headCenter = Offset(cx, baseY - 210f * scale + bobY)
            rotate(degrees = headTilt, pivot = headCenter) {
                // Cyber Cat-Ear / Headset Fins
                drawHeadset(headCenter, scale, cyan, amber, state == AssistantState.LISTENING, activeAlpha)

                // Face oval (cute anime chin)
                val face = Path().apply {
                    moveTo(headCenter.x - 31f * scale, headCenter.y - 12f * scale)
                    cubicTo(
                        headCenter.x - 31f * scale, headCenter.y - 42f * scale,
                        headCenter.x + 31f * scale, headCenter.y - 42f * scale,
                        headCenter.x + 31f * scale, headCenter.y - 12f * scale
                    )
                    cubicTo(
                        headCenter.x + 31f * scale, headCenter.y + 18f * scale,
                        headCenter.x + 12f * scale, headCenter.y + 30f * scale,
                        headCenter.x, headCenter.y + 32f * scale
                    )
                    cubicTo(
                        headCenter.x - 12f * scale, headCenter.y + 30f * scale,
                        headCenter.x - 31f * scale, headCenter.y + 18f * scale,
                        headCenter.x - 31f * scale, headCenter.y - 12f * scale
                    )
                    close()
                }
                drawPath(face, color = skin)

                // Rosy anime cheeks
                val blushAlpha = if (isGreetingWave || state == AssistantState.SPEAKING) 0.56f else 0.36f
                drawOval(
                    color = blush.copy(alpha = blushAlpha),
                    topLeft = Offset(headCenter.x - 24f * scale, headCenter.y + 7f * scale),
                    size = Size(12f * scale, 6f * scale)
                )
                drawOval(
                    color = blush.copy(alpha = blushAlpha),
                    topLeft = Offset(headCenter.x + 12f * scale, headCenter.y + 7f * scale),
                    size = Size(12f * scale, 6f * scale)
                )

                // Expressive Anime Eyes (with real blink + state mood!)
                val happyEyes = isGreetingWave
                val eyeY = headCenter.y + 1f * scale
                drawAnimeEye(headCenter.x - 13.5f * scale, eyeY, scale, smoothBlink, happyEyes, state, cyan, activeAlpha)
                drawAnimeEye(headCenter.x + 13.5f * scale, eyeY, scale, smoothBlink, happyEyes, state, cyan, activeAlpha)

                // Independent Expressive Eyebrows
                drawEyebrows(headCenter, scale, state, isGreetingWave, hairDark)

                // Tiny cute anime nose dot
                drawCircle(color = skinShadow.copy(alpha = 0.9f), radius = 1.1f * scale, center = Offset(headCenter.x, headCenter.y + 9.5f * scale))

                // Real-time Lip-Sync Mouth!
                drawAnimeMouth(headCenter.x, headCenter.y + 18.5f * scale, scale, state, smoothAudio, isGreetingWave)

                // Layered Anime Hair Bangs & Side Locks
                val bangs = Path().apply {
                    moveTo(headCenter.x - 35f * scale, headCenter.y - 4f * scale)
                    cubicTo(
                        headCenter.x - 38f * scale, headCenter.y - 46f * scale,
                        headCenter.x + 38f * scale, headCenter.y - 46f * scale,
                        headCenter.x + 35f * scale, headCenter.y - 4f * scale
                    )
                    // Sweeping front fringe strands
                    lineTo(headCenter.x + 28f * scale, headCenter.y + 20f * scale)
                    lineTo(headCenter.x + 22f * scale, headCenter.y - 10f * scale)
                    lineTo(headCenter.x + 10f * scale, headCenter.y - 4f * scale)
                    lineTo(headCenter.x + 2f * scale, headCenter.y - 16f * scale)
                    lineTo(headCenter.x - 6f * scale, headCenter.y - 3f * scale)
                    lineTo(headCenter.x - 17f * scale, headCenter.y - 11f * scale)
                    lineTo(headCenter.x - 24f * scale, headCenter.y - 4f * scale)
                    lineTo(headCenter.x - 29f * scale, headCenter.y + 20f * scale)
                    close()
                }
                drawPath(
                    path = bangs,
                    brush = Brush.verticalGradient(
                        colors = listOf(hairDark, hairMid),
                        startY = headCenter.y - 45f * scale,
                        endY = headCenter.y + 18f * scale
                    )
                )

                // Glossy cyan anime hair highlight arc
                drawArc(
                    color = cyan.copy(alpha = 0.55f * activeAlpha),
                    startAngle = 210f,
                    sweepAngle = 115f,
                    useCenter = false,
                    topLeft = Offset(headCenter.x - 24f * scale, headCenter.y - 34f * scale),
                    size = Size(48f * scale, 22f * scale),
                    style = Stroke(width = 2.6f * scale, cap = StrokeCap.Round)
                )

                // Cute glowing hair clip (amber star/bar)
                drawLine(
                    color = amber,
                    start = Offset(headCenter.x - 24f * scale, headCenter.y - 18f * scale),
                    end = Offset(headCenter.x - 13f * scale, headCenter.y - 22f * scale),
                    strokeWidth = 3.2f * scale,
                    cap = StrokeCap.Round
                )
            }

            // 9. Floating Sparkles when greeting / speaking / booting!
            if (isGreetingWave || state == AssistantState.BOOT || state == AssistantState.SPEAKING) {
                val sparkAlpha = (0.45f + 0.45f * (waveOsc * 0.5f + 0.5f)) * activeAlpha
                drawSparkle(Offset(cx - 58f * scale, baseY - 220f * scale + bobY), 6.5f * scale, cyan.copy(alpha = sparkAlpha))
                drawSparkle(Offset(cx + 62f * scale, baseY - 248f * scale - bobY), 7.5f * scale, amber.copy(alpha = sparkAlpha))
                drawSparkle(Offset(cx + 50f * scale, baseY - 175f * scale + bobY * 0.5f), 5f * scale, MeemoColors.IceWhite.copy(alpha = sparkAlpha))
            }
        }
    }
}

private data class QuadPoints(val le: Offset, val lh: Offset, val re: Offset, val rh: Offset)

private fun DrawScope.drawPedestal(
    cx: Float,
    baseY: Float,
    scale: Float,
    rot: Float,
    cyan: Color,
    amber: Color,
    alpha: Float,
    isListening: Boolean,
    audio: Float
) {
    val rx = (74f + (if (isListening) audio * 12f else 0f)) * scale
    val ry = 18f * scale
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(cyan.copy(alpha = 0.28f * alpha), Color.Transparent),
            center = Offset(cx, baseY),
            radius = rx * 1.15f
        ),
        topLeft = Offset(cx - rx * 1.15f, baseY - ry * 1.4f),
        size = Size(rx * 2.3f, ry * 2.8f)
    )
    drawOval(
        color = cyan.copy(alpha = 0.72f * alpha),
        topLeft = Offset(cx - rx, baseY - ry),
        size = Size(rx * 2f, ry * 2f),
        style = Stroke(width = 2.0f * scale)
    )
    drawOval(
        color = amber.copy(alpha = 0.60f * alpha),
        topLeft = Offset(cx - rx * 0.74f, baseY - ry * 0.72f),
        size = Size(rx * 1.48f, ry * 1.44f),
        style = Stroke(width = 1.4f * scale, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f * scale, 7f * scale), rot * 0.5f))
    )
}

private fun DrawScope.drawLeg(
    hipX: Float,
    hipY: Float,
    footY: Float,
    spreadX: Float,
    scale: Float,
    skin: Color,
    navy: Color,
    white: Color,
    cyan: Color,
    amber: Color,
    alpha: Float
) {
    val ankleX = hipX + spreadX
    val ankleY = footY - 10f * scale
    // Upper thigh
    drawLine(skin, Offset(hipX, hipY), Offset((hipX + ankleX) * 0.5f, (hipY + ankleY) * 0.45f), strokeWidth = 11.5f * scale, cap = StrokeCap.Round)
    // Cyber knee-high boot
    val kneePos = Offset((hipX + ankleX) * 0.5f, (hipY + ankleY) * 0.46f)
    drawLine(navy, kneePos, Offset(ankleX, ankleY), strokeWidth = 12f * scale, cap = StrokeCap.Round)
    // White cuff + glowing cyan collar
    drawLine(white, kneePos, Offset(kneePos.x + spreadX * 0.15f, kneePos.y + 8f * scale), strokeWidth = 13.5f * scale, cap = StrokeCap.Round)
    drawLine(cyan.copy(alpha = 0.9f * alpha), Offset(kneePos.x - 6f * scale, kneePos.y + 1f * scale), Offset(kneePos.x + 6f * scale, kneePos.y + 1f * scale), strokeWidth = 2f * scale, cap = StrokeCap.Round)
    // Boot foot + glowing amber sole
    drawRoundRect(
        color = white,
        topLeft = Offset(ankleX - 8f * scale, footY - 12f * scale),
        size = Size(16f * scale, 11f * scale),
        cornerRadius = CornerRadius(4f * scale, 4f * scale)
    )
    drawLine(
        color = amber.copy(alpha = 0.9f * alpha),
        start = Offset(ankleX - 7f * scale, footY - 1.5f * scale),
        end = Offset(ankleX + 7f * scale, footY - 1.5f * scale),
        strokeWidth = 2.4f * scale,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawArticulatedArm(
    shoulder: Offset,
    elbow: Offset,
    hand: Offset,
    scale: Float,
    white: Color,
    navy: Color,
    skin: Color,
    glow: Color,
    alpha: Float
) {
    drawLine(white, shoulder, elbow, strokeWidth = 9.5f * scale, cap = StrokeCap.Round)
    drawLine(navy, elbow, hand, strokeWidth = 8.2f * scale, cap = StrokeCap.Round)
    drawCircle(color = glow.copy(alpha = 0.85f * alpha), radius = 4.6f * scale, center = elbow, style = Stroke(width = 1.6f * scale))
    // Cute rounded hand
    drawCircle(color = skin, radius = 5.6f * scale, center = hand)
}

private fun DrawScope.drawHeadset(
    headCenter: Offset,
    scale: Float,
    cyan: Color,
    amber: Color,
    isListening: Boolean,
    alpha: Float
) {
    // Glowing cat-ear cyber fins!
    val leftEar = Path().apply {
        moveTo(headCenter.x - 24f * scale, headCenter.y - 26f * scale)
        lineTo(headCenter.x - 32f * scale, headCenter.y - 52f * scale)
        lineTo(headCenter.x - 10f * scale, headCenter.y - 34f * scale)
        close()
    }
    val rightEar = Path().apply {
        moveTo(headCenter.x + 24f * scale, headCenter.y - 26f * scale)
        lineTo(headCenter.x + 32f * scale, headCenter.y - 52f * scale)
        lineTo(headCenter.x + 10f * scale, headCenter.y - 34f * scale)
        close()
    }
    drawPath(leftEar, color = Color(0xFF10223D))
    drawPath(rightEar, color = Color(0xFF10223D))
    drawPath(leftEar, color = cyan.copy(alpha = 0.9f * alpha), style = Stroke(width = 1.8f * scale))
    drawPath(rightEar, color = amber.copy(alpha = 0.9f * alpha), style = Stroke(width = 1.8f * scale))

    // Ear cups glowing bright when listening
    val cupGlow = if (isListening) MeemoColors.SuccessTeal else cyan
    drawCircle(color = cupGlow.copy(alpha = 0.85f * alpha), radius = 5.8f * scale, center = Offset(headCenter.x - 32f * scale, headCenter.y + 1f * scale))
    drawCircle(color = cupGlow.copy(alpha = 0.85f * alpha), radius = 5.8f * scale, center = Offset(headCenter.x + 32f * scale, headCenter.y + 1f * scale))
}

private fun DrawScope.drawAnimeEye(
    cx: Float,
    cy: Float,
    scale: Float,
    blink: Float,
    happy: Boolean,
    state: AssistantState,
    cyan: Color,
    alpha: Float
) {
    if (happy) {
        // Joyful anime ^ ^ crescent eyes!
        drawArc(
            color = Color(0xFF12233E),
            startAngle = 200f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(cx - 7.5f * scale, cy - 3f * scale),
            size = Size(15f * scale, 10f * scale),
            style = Stroke(width = 2.6f * scale, cap = StrokeCap.Round)
        )
        return
    }
    val openFactor = (1f - blink).coerceIn(0.08f, 1f) * if (state == AssistantState.PAUSED) 0.45f else 1f
    val eyeW = 14f * scale
    val eyeH = 15f * scale * openFactor
    if (openFactor < 0.25f) {
        drawLine(Color(0xFF12233E), Offset(cx - eyeW * 0.5f, cy), Offset(cx + eyeW * 0.5f, cy), strokeWidth = 2.3f * scale, cap = StrokeCap.Round)
        return
    }
    val lookUpY = if (state == AssistantState.THINKING) -2f * scale else 0f
    // Sclera
    drawOval(
        color = Color.White,
        topLeft = Offset(cx - eyeW * 0.5f, cy - eyeH * 0.5f),
        size = Size(eyeW, eyeH)
    )
    // Luminous cyan-sapphire iris
    drawOval(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF0A2463), cyan.copy(alpha = alpha)),
            startY = cy - eyeH * 0.42f + lookUpY,
            endY = cy + eyeH * 0.45f + lookUpY
        ),
        topLeft = Offset(cx - eyeW * 0.36f, cy - eyeH * 0.42f + lookUpY),
        size = Size(eyeW * 0.72f, eyeH * 0.84f)
    )
    // Pupil
    drawCircle(color = Color(0xFF071324), radius = 2.6f * scale, center = Offset(cx, cy + lookUpY))
    // Crisp anime sparkles
    drawCircle(color = Color.White, radius = 2.2f * scale, center = Offset(cx - 2.6f * scale, cy - 3.2f * scale + lookUpY))
    drawCircle(color = Color.White.copy(alpha = 0.8f), radius = 1.1f * scale, center = Offset(cx + 2.8f * scale, cy + 2.4f * scale + lookUpY))
    // Upper lash curve
    drawArc(
        color = Color(0xFF0F1F3A),
        startAngle = 195f,
        sweepAngle = 150f,
        useCenter = false,
        topLeft = Offset(cx - eyeW * 0.55f, cy - eyeH * 0.62f),
        size = Size(eyeW * 1.1f, eyeH * 0.9f),
        style = Stroke(width = 2.5f * scale, cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawEyebrows(
    headCenter: Offset,
    scale: Float,
    state: AssistantState,
    happy: Boolean,
    color: Color
) {
    val lift = when {
        happy -> -2.5f * scale
        state == AssistantState.LISTENING -> -1.5f * scale
        state == AssistantState.THINKING -> -1.2f * scale
        else -> 0f
    }
    val innerTilt = when (state) {
        AssistantState.THINKING -> 2.4f * scale
        AssistantState.PAUSED -> 1.8f * scale
        else -> 0f
    }
    val y = headCenter.y - 11.5f * scale + lift
    drawLine(color, Offset(headCenter.x - 19f * scale, y), Offset(headCenter.x - 8f * scale, y - innerTilt * 0.3f), strokeWidth = 1.8f * scale, cap = StrokeCap.Round)
    drawLine(color, Offset(headCenter.x + 8f * scale, y + innerTilt), Offset(headCenter.x + 19f * scale, y - 0.8f * scale), strokeWidth = 1.8f * scale, cap = StrokeCap.Round)
}

private fun DrawScope.drawAnimeMouth(
    cx: Float,
    cy: Float,
    scale: Float,
    state: AssistantState,
    audioLevel: Float,
    happy: Boolean
) {
    val mouthColor = Color(0xFFD65770)
    when {
        state == AssistantState.SPEAKING && audioLevel > 0.14f -> {
            val openH = (4f + audioLevel * 10f) * scale
            val openW = (9f + audioLevel * 5f) * scale
            drawOval(
                color = mouthColor,
                topLeft = Offset(cx - openW * 0.5f, cy - openH * 0.45f),
                size = Size(openW, openH)
            )
            // Soft tongue highlight
            drawOval(
                color = Color(0xFFFFA5B8),
                topLeft = Offset(cx - openW * 0.28f, cy + openH * 0.08f),
                size = Size(openW * 0.56f, openH * 0.36f)
            )
        }
        happy -> {
            val smile = Path().apply {
                moveTo(cx - 8f * scale, cy - 1f * scale)
                quadraticTo(cx, cy + 9f * scale, cx + 8f * scale, cy - 1f * scale)
                close()
            }
            drawPath(smile, color = mouthColor)
        }
        state == AssistantState.LISTENING -> {
            // Cute attentive tiny "o" smile
            drawOval(
                color = mouthColor,
                topLeft = Offset(cx - 3.2f * scale, cy - 2f * scale),
                size = Size(6.4f * scale, 5.6f * scale)
            )
        }
        else -> {
            // Warm gentle closed smile
            drawArc(
                color = mouthColor,
                startAngle = 15f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(cx - 6.5f * scale, cy - 4f * scale),
                size = Size(13f * scale, 8f * scale),
                style = Stroke(width = 1.9f * scale, cap = StrokeCap.Round)
            )
        }
    }
}

private fun DrawScope.drawSparkle(center: Offset, r: Float, color: Color) {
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
