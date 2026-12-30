package com.meemo.app.overlay

import android.animation.ValueAnimator
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import com.meemo.app.MainActivity
import kotlin.math.abs

/**
 * Phase 5: Draggable breathing floating sphere overlay (`SYSTEM_ALERT_WINDOW`).
 * - Appears ONLY after explicit user-granted Android overlay permission.
 * - Tap sphere -> restores full-screen MEEMO and removes overlay cleanly.
 * - Tap obvious `×` close badge -> removes overlay cleanly immediately.
 * - Drag anywhere -> snaps smoothly to left/right screen edge on release.
 * - Zero hidden microphone recording (respects Android 15/16 background rules).
 */
class MeemoFloatingOrbService : Service() {

    private var windowManager: WindowManager? = null
    private var orbView: FloatingOrbView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val density = resources.displayMetrics.density
        val widthPx = (72 * density).toInt()
        val heightPx = (98 * density).toInt() // includes obvious `×` close badge underneath!

        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - widthPx - (12 * density).toInt()
            y = (resources.displayMetrics.heightPixels * 0.34f).toInt()
        }
        layoutParams = params

        val view = FloatingOrbView(
            context = this,
            onTapRestore = {
                val launch = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                }
                startActivity(launch)
                stopSelf()
            },
            onTapClose = {
                stopSelf()
            },
            onDragDelta = { dx, dy ->
                val p = layoutParams ?: return@FloatingOrbView
                p.x += dx
                p.y = (p.y + dy).coerceIn(0, (resources.displayMetrics.heightPixels - heightPx).coerceAtLeast(0))
                try {
                    windowManager?.updateViewLayout(orbView, p)
                } catch (_: Exception) {
                }
            },
            onDragRelease = {
                snapToEdge(widthPx)
            }
        )
        orbView = view
        try {
            windowManager?.addView(view, params)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun snapToEdge(widthPx: Int) {
        val p = layoutParams ?: return
        val screenW = resources.displayMetrics.widthPixels
        val margin = (8 * resources.displayMetrics.density).toInt()
        val targetX = if (p.x + widthPx / 2 < screenW / 2) margin else screenW - widthPx - margin
        val startX = p.x
        ValueAnimator.ofInt(startX, targetX).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                p.x = anim.animatedValue as Int
                try {
                    windowManager?.updateViewLayout(orbView, p)
                } catch (_: Exception) {
                }
            }
            start()
        }
    }

    override fun onDestroy() {
        orbView?.stopAnimations()
        try {
            if (orbView != null) {
                windowManager?.removeView(orbView)
            }
        } catch (_: Exception) {
        }
        orbView = null
        super.onDestroy()
    }

    companion object {
        fun start(context: Context): Boolean {
            return if (Settings.canDrawOverlays(context)) {
                try {
                    context.startService(Intent(context, MeemoFloatingOrbService::class.java))
                    true
                } catch (_: Exception) {
                    false
                }
            } else false
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, MeemoFloatingOrbService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}

private class FloatingOrbView(
    context: Context,
    private val onTapRestore: () -> Unit,
    private val onTapClose: () -> Unit,
    private val onDragDelta: (Int, Int) -> Unit,
    private val onDragRelease: () -> Unit
) : View(context) {

    private var rotDeg = 0f
    private var pulse = 0f
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var moved = false
    private val touchSlop = 12f * resources.displayMetrics.density

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E0F7FF")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private val rotAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 6000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            rotDeg = it.animatedValue as Float
            invalidate()
        }
        start()
    }

    private val pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1900L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        addUpdateListener {
            pulse = it.animatedValue as Float
            invalidate()
        }
        start()
    }

    fun stopAnimations() {
        rotAnimator.cancel()
        pulseAnimator.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val cx = width / 2f
        val orbCy = 36f * d
        val baseR = 27f * d

        // Outer soft neon cyan/violet halo
        fillPaint.shader = RadialGradient(
            cx, orbCy, baseR * (1.28f + 0.1f * pulse),
            intArrayOf(Color.parseColor("#9900E5FF"), Color.parseColor("#44B35CFF"), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, orbCy, baseR * (1.28f + 0.1f * pulse), fillPaint)
        fillPaint.shader = null

        // Inner dark core
        fillPaint.color = Color.parseColor("#EE040B16")
        canvas.drawCircle(cx, orbCy, baseR * 0.88f, fillPaint)

        // Orbiting cyan + violet arcs
        val arcRect = RectF(cx - baseR * 0.94f, orbCy - baseR * 0.94f, cx + baseR * 0.94f, orbCy + baseR * 0.94f)
        ringPaint.strokeWidth = 2.6f * d
        ringPaint.strokeCap = Paint.Cap.ROUND
        ringPaint.color = Color.parseColor("#00E5FF")
        canvas.drawArc(arcRect, rotDeg, 150f, false, ringPaint)
        ringPaint.color = Color.parseColor("#B35CFF")
        canvas.drawArc(arcRect, rotDeg + 180f, 120f, false, ringPaint)

        // Center MEEMO "M" badge
        textPaint.textSize = 18f * d
        canvas.drawText("M", cx, orbCy + 6.5f * d, textPaint)

        // Obvious accessible `×` close button pill below the sphere
        val closeCy = 81f * d
        val closeR = 11f * d
        fillPaint.color = Color.parseColor("#DD101A2C")
        canvas.drawCircle(cx, closeCy, closeR, fillPaint)
        ringPaint.strokeWidth = 1.4f * d
        ringPaint.color = Color.parseColor("#FFFF4D5A")
        canvas.drawCircle(cx, closeCy, closeR, ringPaint)
        textPaint.textSize = 12f * d
        canvas.drawText("×", cx, closeCy + 4.2f * d, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                moved = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - lastRawX
                val dy = event.rawY - lastRawY
                if (abs(event.rawX - downRawX) > touchSlop || abs(event.rawY - downRawY) > touchSlop) {
                    moved = true
                }
                if (moved) {
                    onDragDelta(dx.toInt(), dy.toInt())
                }
                lastRawX = event.rawX
                lastRawY = event.rawY
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (moved) {
                    onDragRelease()
                } else {
                    val d = resources.displayMetrics.density
                    if (event.y >= 67f * d) {
                        onTapClose()
                    } else {
                        onTapRestore()
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
