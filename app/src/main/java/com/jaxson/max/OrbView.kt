package com.jaxson.max

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

class OrbView(ctx: Context) : View(ctx) {
    enum class State { IDLE, LISTENING, THINKING, WORKING }

    private var cur = 0xFF3A7BFF.toInt()
    private var colorAnim: ValueAnimator? = null

    var state = State.IDLE
        set(v) {
            if (field != v) {
                field = v
                colorAnim?.cancel()
                colorAnim = ValueAnimator.ofObject(ArgbEvaluator(), cur, target(v)).apply {
                    duration = 250
                    addUpdateListener { cur = it.animatedValue as Int; invalidate() }
                    start()
                }
            }
        }
    var level = 0f

    private var t = 0f
    private val dens = ctx.resources.displayMetrics.density
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val core = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1600
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); colorAnim?.cancel(); super.onDetachedFromWindow() }

    private fun target(s: State) = when (s) {
        State.IDLE -> 0xFF3A7BFF.toInt()
        State.LISTENING -> 0xFF00E5FF.toInt()
        State.THINKING -> 0xFFB388FF.toInt()
        State.WORKING -> 0xFF69F0AE.toInt()
    }

    private fun a(c: Int, al: Int) = Color.argb(al.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val base = min(width, height) * 0.20f
        val amp = when (state) {
            State.IDLE -> 0.04f
            State.LISTENING -> 0.08f + 0.15f * level
            State.THINKING -> 0.08f
            State.WORKING -> 0.05f
        }
        val speed = if (state == State.THINKING) 2f else 1f
        val r = base * (1f + amp * sin(t * 2f * PI.toFloat() * speed))
        val col = cur

        glow.shader = RadialGradient(
            cx, cy, r * 1.9f, intArrayOf(a(col, 160), a(col, 60), a(col, 0)),
            floatArrayOf(0.45f, 0.7f, 1f), Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r * 1.9f, glow)

        ring.strokeWidth = 2f * dens
        when (state) {
            State.LISTENING -> {
                ring.color = a(col, ((1f - t) * 150).toInt())
                c.drawCircle(cx, cy, r * (1.15f + 0.7f * t), ring)
            }
            State.THINKING -> {
                ring.strokeWidth = 3f * dens
                ring.color = a(Color.WHITE, 210)
                val rr = r * 1.35f
                c.drawArc(RectF(cx - rr, cy - rr, cx + rr, cy + rr), t * 360f, 90f, false, ring)
            }
            State.WORKING -> {
                ring.color = a(col, 110)
                c.drawCircle(cx, cy, r * 1.3f, ring)
            }
            else -> {}
        }

        val dark = Color.rgb(Color.red(col) / 3, Color.green(col) / 3, Color.blue(col) / 3)
        core.shader = RadialGradient(
            cx - r * 0.3f, cy - r * 0.3f, r * 1.3f, intArrayOf(Color.WHITE, col, dark), null, Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r, core)
    }
}
