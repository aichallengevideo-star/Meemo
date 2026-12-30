package com.meemo.app.overlay

import android.animation.ValueAnimator
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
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
import com.meemo.app.R
import kotlin.math.abs
import kotlin.math.sin

/**
 * Phase 5/6 Upgraded Floating Avatar Overlay (`SYSTEM_ALERT_WINDOW`):
 * - Displays the ACTUAL cute MEEMO cyber-neko anime girl avatar in a compact circular frame!
 * - Subtle human-like breathing bob + head-tilt sway + glowing rotating cyan/violet halo rings!
 * - Automatically spawns when the user leaves the app (unless explicitly ended).
 * - Tap avatar -> restores full-screen MEEMO; Drag -> snaps to edge; Tap `×` -> closes cleanly.
 */
class MeemoFloatingOrbService : Service() {

    private var windowManager: WindowManager? = null
    private var orbView: FloatingAvatarView? = null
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
        val widthPx = (78 * density).toInt()
        val heightPx = (104 * density).toInt()

        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - widthPx - (10 * density).toInt()
            y = (resources.displayMetrics.heightPixels * 0.30f).toInt()
        }
        layoutParams = params

        val view = FloatingAvatarView(
            context = this,
            onTapRestore = {
                val launch = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                }
                startActivity(launch)
                stopSelf()
            },
            onTapClose = {
                com.meemo.app.service.MeemoForegroundService.onStopRequested?.invoke()
                com.meemo.app.service.MeemoForegroundService.stop(this)
                stopSelf()
            },
            onDragDelta = { dx, dy ->
                val p = layoutParams ?: return@FloatingAvatarView
                p.x += dx
                p.y = (p.y + dy).coerceIn(0, (resources.displayMetrics.heightPixels - heightPx).coerceAtLeast(0))
                try {
                    windowManager?.updateViewLayout(orbView, p)
                } catch (_: Exception) {
                }
            },
            onDragRelease = { snapToEdge(widthPx) }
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
        ValueAnimator.ofInt(p.x, targetX).apply {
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
            if (orbView != null) windowManager?.removeView(orbView)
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

private class FloatingAvatarView(
    context: Context,
    private val onTapRestore: () -> Unit,
    private val onTapClose: () -> Unit,
    private val onDragDelta: (Int, Int) -> Unit,
    private val onDragRelease: () -> Unit
) : View(context) {

    private var rotDeg = 0f
    private var swayPhase = 0f
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var moved = false
    private val touchSlop = 12f * resources.displayMetrics.density

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val avatarPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E0F7FF")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private val avatarBitmap: Bitmap? = try {
        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
        BitmapFactory.decodeResource(resources, R.drawable.meemo_char_idle, opts)
    } catch (_: Exception) {
        null
    }

    private val rotAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 6500L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            rotDeg = it.animatedValue as Float
            invalidate()
        }
        start()
    }

    private val swayAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2.0).toFloat()).apply {
        duration = 3200L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            swayPhase = it.animatedValue as Float
            invalidate()
        }
        start()
    }

    fun stopAnimations() {
        rotAnimator.cancel()
        swayAnimator.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val cx = width / 2f
        val bobY = sin(swayPhase) * 2.2f * d
        val tilt = sin(swayPhase * 0.7f) * 4.5f
        val orbCy = 39f * d + bobY
        val baseR = 29f * d

        // Outer glowing cyan/violet halo
        fillPaint.shader = RadialGradient(
            cx, orbCy, baseR * 1.24f,
            intArrayOf(Color.parseColor("#8800E5FF"), Color.parseColor("#44B35CFF"), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, orbCy, baseR * 1.24f, fillPaint)
        fillPaint.shader = null

        // Anime girl circular avatar cropped on her cute smiling face!
        avatarBitmap?.let { bmp ->
            val r = baseR * 0.90f
            canvas.save()
            canvas.rotate(tilt, cx, orbCy)
            val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = (r * 2.35f) / bmp.width.coerceAtLeast(1)
            val matrix = Matrix().apply {
                setScale(scale, scale)
                postTranslate(cx - bmp.width * scale * 0.51f, orbCy - bmp.height * scale * 0.365f)
            }
            shader.setLocalMatrix(matrix)
            avatarPaint.shader = shader
            canvas.drawCircle(cx, orbCy, r, avatarPaint)
            canvas.restore()
        } ?: run {
            fillPaint.color = Color.parseColor("#EE040B16")
            canvas.drawCircle(cx, orbCy, baseR * 0.90f, fillPaint)
            textPaint.textSize = 18f * d
            canvas.drawText("M", cx, orbCy + 6f * d, textPaint)
        }

        // Orbiting cyan + violet neon rings
        val arcRect = RectF(cx - baseR * 0.96f, orbCy - baseR * 0.96f, cx + baseR * 0.96f, orbCy + baseR * 0.96f)
        ringPaint.strokeWidth = 2.6f * d
        ringPaint.strokeCap = Paint.Cap.ROUND
        ringPaint.color = Color.parseColor("#00E5FF")
        canvas.drawArc(arcRect, rotDeg, 155f, false, ringPaint)
        ringPaint.color = Color.parseColor("#B35CFF")
        canvas.drawArc(arcRect, rotDeg + 180f, 125f, false, ringPaint)

        // Obvious `×` close button badge
        val closeCy = 86f * d
        val closeR = 11f * d
        fillPaint.color = Color.parseColor("#EE0E1A2E")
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
                if (moved) onDragDelta(dx.toInt(), dy.toInt())
                lastRawX = event.rawX
                lastRawY = event.rawY
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (moved) {
                    onDragRelease()
                } else {
                    val d = resources.displayMetrics.density
                    if (event.y >= 72f * d) onTapClose() else onTapRestore()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
