package com.robotdil.fire

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import androidx.compose.ui.graphics.toArgb
import com.robotdil.fire.behavior.FireMode
import com.robotdil.fire.ui.orbColor
import kotlin.math.abs
import kotlin.math.min

/**
 * Orbe flotante de AUREX sobre las demás apps (como una mascota). Se arrastra con el dedo y al tocarlo
 * hace lo mismo que el orbe de la app. Requiere el permiso «Mostrar sobre otras apps».
 */
class OrbOverlay(private val ctx: Context, private val engine: FireViewModel) {

    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: OrbView? = null
    private var params: WindowManager.LayoutParams? = null

    fun show(mode: FireMode) {
        view?.let { it.mode = mode; return }
        try {
            val size = (ctx.resources.displayMetrics.density * 72).toInt()
            val p = WindowManager.LayoutParams(
                size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            p.gravity = Gravity.TOP or Gravity.START
            p.x = ctx.resources.displayMetrics.widthPixels - size
            p.y = ctx.resources.displayMetrics.heightPixels / 3
            val v = OrbView(ctx, mode, p)
            wm.addView(v, p)
            view = v
            params = p
        } catch (e: Exception) {
            view = null // Sin permiso o sin ventana disponible: no pasa nada.
        }
    }

    fun hide() {
        val v = view ?: return
        try {
            wm.removeView(v)
        } catch (e: Exception) {
            // Ya quitada.
        }
        view = null
    }

    private inner class OrbView(context: Context, var mode: FireMode, val lp: WindowManager.LayoutParams) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var t = 0f
        private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3000
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
        }
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false

        override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
        override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

        override fun onDraw(c: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = min(width, height) * 0.30f
            val col = orbColor(mode).toArgb()
            val active = mode != FireMode.AWAKE && mode != FireMode.SLEEPING
            val speed = when (mode) { FireMode.THINKING -> 4f; FireMode.SPEAKING, FireMode.LISTENING -> 2f; FireMode.SLEEPING -> 0.3f; else -> 1f }
            val a = if (mode == FireMode.SLEEPING) 0.45f else 1f
            val pulse = 1f + (if (active) 0.1f else 0.04f) * kotlin.math.sin(t * 6.2832f * (if (active) 3 else 1))

            paint.style = Paint.Style.FILL
            paint.shader = RadialGradient(cx, cy, r * 2.2f, withAlpha(col, (120 * a).toInt()), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r * 2.2f, paint)

            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = r * 0.07f
            paint.color = withAlpha(col, (140 * a).toInt())
            c.drawCircle(cx, cy, r * 1.25f * pulse, paint)
            val oval = RectF(cx - r * 1.05f, cy - r * 1.05f, cx + r * 1.05f, cy + r * 1.05f)
            paint.strokeWidth = r * 0.16f
            paint.color = withAlpha(col, (230 * a).toInt())
            for (i in 0 until 3) c.drawArc(oval, -t * 360f * speed + i * 120f, 60f, false, paint)
            // Partículas en órbita
            paint.style = Paint.Style.FILL
            for (i in 0 until 8) {
                val ang = Math.toRadians((i * 45.0) + t * 360.0 * (if (i % 2 == 0) 1 else -1) * (0.4 + speed * 0.1))
                val rad = r * (1.45f + 0.12f * (i % 3))
                paint.color = withAlpha(Color.WHITE, ((90 + 20 * (i % 4)) * a).toInt())
                c.drawCircle(cx + (kotlin.math.cos(ang) * rad).toFloat(), cy + (kotlin.math.sin(ang) * rad).toFloat(), r * 0.05f, paint)
            }

            paint.style = Paint.Style.FILL
            paint.shader = RadialGradient(
                cx, cy, r * 0.8f * pulse,
                intArrayOf(Color.WHITE, withAlpha(col, 220), withAlpha(col, 20)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
            c.drawCircle(cx, cy, r * 0.8f * pulse, paint)
            paint.shader = null
        }

        private fun withAlpha(c: Int, a: Int) = Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    if (moved) {
                        lp.x = (startX + dx).toInt()
                        lp.y = (startY + dy).toInt()
                        try { wm.updateViewLayout(this, lp) } catch (ex: Exception) { }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) engine.onOrbTap()
                    // Deslizar hacia abajo (más de ~90 dp) lo quita; vuelve a salir cuando digas «Aurex».
                    else if (e.rawY - downY > resources.displayMetrics.density * 90 && abs(e.rawX - downX) < resources.displayMetrics.density * 120) engine.dismissOrb()
                }
            }
            return true
        }
    }
}
