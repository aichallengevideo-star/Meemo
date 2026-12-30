package com.meemo.app.agent

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import kotlin.math.min

/**
 * Click-through neon AI cursor & Set-of-Mark numbered overlay (`FLAG_NOT_TOUCHABLE` so user
 * touches ALWAYS pass directly through to apps underneath!).
 * Features:
 * - Animated glowing cyan/violet arrow cursor that smoothly glides to `(x, y)`
 * - Expanding neon tap ripple when MEEMO clicks
 * - Optional crisp numbered Set-of-Mark badges (`1`, `2`, `3`...) over screen controls
 */
class MeemoCursorOverlay(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private var overlayView: CursorCanvasView? = null

    val screenWidth: Int get() = context.resources.displayMetrics.widthPixels
    val screenHeight: Int get() = context.resources.displayMetrics.heightPixels

    @Volatile
    var cursorX: Float = screenWidth * 0.5f
        private set

    @Volatile
    var cursorY: Float = screenHeight * 0.5f
        private set

    private fun ensureAttached(): CursorCanvasView? {
        if (!Settings.canDrawOverlays(context)) return null
        overlayView?.let { return it }
        val wm = windowManager ?: return null
        val view = CursorCanvasView(context).apply {
            setCursorImmediate(cursorX, cursorY)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        return try {
            wm.addView(view, params)
            overlayView = view
            ScreenAgentBridge.updateStatus { it.copy(cursorVisible = true) }
            view
        } catch (_: Exception) {
            null
        }
    }

    fun glideTo(targetX: Float, targetY: Float, showRipple: Boolean = false, onArrived: (() -> Unit)? = null) {
        val clampedX = targetX.coerceIn(16f, (screenWidth - 16f).coerceAtLeast(16f))
        val clampedY = targetY.coerceIn(32f, (screenHeight - 32f).coerceAtLeast(32f))
        val startX = cursorX
        val startY = cursorY
        cursorX = clampedX
        cursorY = clampedY

        mainHandler.post {
            val view = ensureAttached()
            if (view == null) {
                onArrived?.invoke()
                return@post
            }
            view.cursorVisible = true
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 260L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    val f = anim.animatedValue as Float
                    view.setCursorImmediate(
                        startX + (clampedX - startX) * f,
                        startY + (clampedY - startY) * f
                    )
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (showRipple) view.triggerRipple(clampedX, clampedY)
                        onArrived?.invoke()
                    }
                })
                start()
            }
        }
    }

    fun triggerClickRipple(x: Float = cursorX, y: Float = cursorY) {
        mainHandler.post {
            val view = ensureAttached() ?: return@post
            view.triggerRipple(x, y)
        }
    }

    fun showNumberBadges(elements: List<UiElement>) {
        mainHandler.post {
            val view = ensureAttached() ?: return@post
            view.setBadges(elements)
            ScreenAgentBridge.updateStatus { it.copy(showingNumbers = elements.isNotEmpty(), lastElementsCount = elements.size) }
        }
    }

    fun hideNumberBadges() {
        mainHandler.post {
            overlayView?.setBadges(emptyList())
            ScreenAgentBridge.updateStatus { it.copy(showingNumbers = false) }
        }
    }

    fun hideAll() {
        mainHandler.post {
            overlayView?.let { v ->
                try {
                    windowManager?.removeView(v)
                } catch (_: Exception) {
                }
            }
            overlayView = null
            ScreenAgentBridge.updateStatus { it.copy(cursorVisible = false, showingNumbers = false) }
        }
    }
}

private class CursorCanvasView(context: Context) : View(context) {

    var cursorVisible = true
    private var cx = 360f
    private var cy = 720f
    private var rippleX = 0f
    private var rippleY = 0f
    private var rippleProgress = 1f
    private var badges: List<UiElement> = emptyList()

    private val density = resources.displayMetrics.density
    private val arrowPath = Path()
    private val badgeRect = RectF()

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6600E5FF")
    }
    private val arrowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FF00E5FF")
    }
    private val arrowStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.1f * density
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#FFB35CFF")
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
    }
    private val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#DF061224")
    }
    private val badgeBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        color = Color.parseColor("#FF00E5FF")
    }
    private val boxOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.0f * density
        color = Color.parseColor("#6600E5FF")
    }
    private val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFE8FAFF")
        textSize = 10.5f * density
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    fun setCursorImmediate(x: Float, y: Float) {
        cx = x
        cy = y
        invalidate()
    }

    fun setBadges(items: List<UiElement>) {
        badges = items
        invalidate()
    }

    fun triggerRipple(x: Float, y: Float) {
        rippleX = x
        rippleY = y
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 380L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                rippleProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        // 1. Set-of-Mark numbered badges (OpenSky pattern)
        for (el in badges) {
            val l = el.left.toFloat()
            val t = el.top.toFloat()
            val r = el.right.toFloat()
            val b = el.bottom.toFloat()
            canvas.drawRoundRect(l, t, r, b, 6f * density, 6f * density, boxOutline)

            val pillW = 20f * density
            val pillH = 16f * density
            val bx = l.coerceIn(2f * density, (width - pillW - 2f * density).coerceAtLeast(2f))
            val by = (t - 2f * density).coerceIn(2f * density, (height - pillH - 2f * density).coerceAtLeast(2f))
            badgeRect.set(bx, by, bx + pillW, by + pillH)
            canvas.drawRoundRect(badgeRect, 5f * density, 5f * density, badgeBg)
            badgeBorder.color = if (el.isEditable) Color.parseColor("#FFFF5EC4") else Color.parseColor("#FF00E5FF")
            canvas.drawRoundRect(badgeRect, 5f * density, 5f * density, badgeBorder)
            canvas.drawText(el.id.toString(), badgeRect.centerX(), badgeRect.centerY() + 3.8f * density, badgeText)
        }

        // 2. Tap ripple animation
        if (rippleProgress < 1f) {
            val alpha = ((1f - rippleProgress) * 235).toInt().coerceIn(0, 255)
            val rad = (10f + rippleProgress * 32f) * density
            ripplePaint.color = Color.argb(alpha, 0, 229, 255)
            canvas.drawCircle(rippleX, rippleY, rad, ripplePaint)
            ripplePaint.color = Color.argb((alpha * 0.7f).toInt(), 255, 94, 196)
            canvas.drawCircle(rippleX, rippleY, rad * 0.6f, ripplePaint)
        }

        // 3. Glowing neon arrow cursor
        if (cursorVisible) {
            val s = min(1.25f, density * 0.42f).coerceAtLeast(0.85f) * 22f
            canvas.drawCircle(cx + s * 0.25f, cy + s * 0.30f, s * 0.62f, glowPaint)
            arrowPath.reset()
            arrowPath.moveTo(cx, cy)
            arrowPath.lineTo(cx, cy + s * 1.15f)
            arrowPath.lineTo(cx + s * 0.30f, cy + s * 0.86f)
            arrowPath.lineTo(cx + s * 0.56f, cy + s * 1.28f)
            arrowPath.lineTo(cx + s * 0.72f, cy + s * 1.18f)
            arrowPath.lineTo(cx + s * 0.46f, cy + s * 0.76f)
            arrowPath.lineTo(cx + s * 0.88f, cy + s * 0.74f)
            arrowPath.close()
            canvas.drawPath(arrowPath, arrowFill)
            canvas.drawPath(arrowPath, arrowStroke)
        }
    }
}
