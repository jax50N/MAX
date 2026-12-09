package com.max.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The floating orb. IDLE: crimson core. LISTENING: audio-reactive bars. THINKING: rotating geometry. HUD: locked diamond. */
class OrbView(ctx: Context) : View(ctx) {
    enum class S { IDLE, LISTENING, THINKING, SPEAKING }

    var state = S.IDLE
        private set
    private var level = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val t0 = System.nanoTime()
    private val pi = PI.toFloat()

    fun setState(s: S) { state = s; invalidate() }
    fun setLevel(l: Float) { level = level * 0.4f + l * 0.6f }

    private fun poly(cx: Float, cy: Float, r: Float, n: Int, rot: Float): Path {
        path.reset()
        for (i in 0 until n) {
            val a = rot + i * 2f * pi / n
            val x = cx + r * cos(a)
            val y = cy + r * sin(a)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    override fun onDraw(c: Canvas) {
        val dp = resources.displayMetrics.density
        val cx = width / 2f
        val cy = height / 2f
        val r = min(cx, cy) - 2f * dp
        val t = (System.nanoTime() - t0) / 1e9f

        p.style = Paint.Style.FILL
        p.color = BLACK
        c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.5f * dp
        p.color = CRIMSON
        c.drawCircle(cx, cy, r, p)

        when (state) {
            S.IDLE -> {
                val pulse = 0.5f + 0.5f * sin(t * 2f)
                p.style = Paint.Style.FILL
                p.color = CRIMSON
                p.alpha = (170 + 85 * pulse).toInt()
                c.drawCircle(cx, cy, r * (0.26f + 0.04f * pulse), p)
                p.alpha = 255
            }
            S.LISTENING -> {
                p.style = Paint.Style.FILL
                p.color = HOT
                c.drawCircle(cx, cy, r * 0.2f, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.2f * dp
                p.strokeCap = Paint.Cap.ROUND
                val lv = max(level, 0.12f)
                val r0 = r * 0.32f
                for (i in 0 until 24) {
                    val a = i * (2f * pi / 24f)
                    val len = r * (0.08f + 0.42f * lv * (0.45f + 0.55f * abs(sin(t * 7f + i * 0.9f))))
                    c.drawLine(cx + r0 * cos(a), cy + r0 * sin(a), cx + (r0 + len) * cos(a), cy + (r0 + len) * sin(a), p)
                }
                p.strokeCap = Paint.Cap.BUTT
            }
            S.THINKING -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.2f * dp
                p.color = HOT
                c.save()
                c.rotate((t * 200f) % 360f, cx, cy)
                c.drawPath(poly(cx, cy, r * 0.64f, 3, -pi / 2f), p)
                c.restore()
                p.color = CRIMSON
                c.save()
                c.rotate(-((t * 120f) % 360f), cx, cy)
                c.drawPath(poly(cx, cy, r * 0.46f, 4, 0f), p)
                c.restore()
                p.style = Paint.Style.FILL
                p.color = HOT
                c.drawCircle(cx, cy, r * 0.1f, p)
            }
            S.SPEAKING -> {
                p.style = Paint.Style.FILL
                p.color = HOT
                c.drawCircle(cx, cy, r * 0.22f, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2f * dp
                p.color = CRIMSON
                for (k in 0 until 3) {
                    val f = (t * 1.2f + k / 3f) % 1f
                    p.alpha = (255 * (1f - f)).toInt()
                    c.drawCircle(cx, cy, r * (0.3f + 0.6f * f), p)
                }
                p.alpha = 255
            }
        }
        if (state == S.IDLE) postInvalidateDelayed(100) else postInvalidateOnAnimation()
    }
}
