package com.jaxson.max

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** Max's orb: a glowing ball. Colour shows the mood, size pulses when listening or talking. */
class OrbView(context: Context) : View(context) {

    enum class Mood {
        IDLE, LISTENING, THINKING, WORKING, HAPPY, SAD, CONFUSED, SLEEPING;

        companion object {
            fun parse(s: String?): Mood = when (s?.lowercase()) {
                "happy", "excited" -> HAPPY
                "sad" -> SAD
                "confused" -> CONFUSED
                "sleepy", "sleeping" -> SLEEPING
                else -> IDLE
            }
        }
    }

    var mood: Mood = Mood.IDLE
        set(v) { field = v; invalidate() }

    var talking: Boolean = false
        set(v) { field = v; invalidate() }

    var level: Float = 0f

    fun setRms(rms: Float) {
        level = ((rms + 2f) / 12f).coerceIn(0f, 1f)
    }

    private val core = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()
    private var shaderCol = 0
    private var shaderSize = 0f

    private fun accent(): Int = when (mood) {
        Mood.IDLE -> Color.parseColor("#6CF0FF")
        Mood.LISTENING -> Color.parseColor("#7CFFB2")
        Mood.THINKING -> Color.parseColor("#B69CFF")
        Mood.WORKING -> Color.parseColor("#FFC857")
        Mood.HAPPY -> Color.parseColor("#FFE066")
        Mood.SAD -> Color.parseColor("#7AA7FF")
        Mood.CONFUSED -> Color.parseColor("#FF9F6B")
        Mood.SLEEPING -> Color.parseColor("#556070")
    }

    private fun mix(c: Int, to: Int, f: Float): Int {
        val r = (Color.red(c) + (Color.red(to) - Color.red(c)) * f).toInt()
        val g = (Color.green(c) + (Color.green(to) - Color.green(c)) * f).toInt()
        val b = (Color.blue(c) + (Color.blue(to) - Color.blue(c)) * f).toInt()
        return Color.rgb(r, g, b)
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        val t = SystemClock.uptimeMillis()
        val col = accent()
        val cx = s / 2f
        val cy = s / 2f

        var r = s * 0.24f
        if (talking) {
            r *= 1f + 0.12f * abs(sin(t / 120.0)).toFloat()
        } else if (mood == Mood.LISTENING) {
            r *= 1f + 0.35f * level
        } else if (mood == Mood.IDLE || mood == Mood.SLEEPING) {
            r *= 1f + 0.03f * sin(t / 700.0).toFloat()
        }

        if (col != shaderCol || s != shaderSize) {
            shaderCol = col
            shaderSize = s
            core.shader = RadialGradient(
                cx - s * 0.06f, cy - s * 0.08f, s * 0.34f,
                intArrayOf(mix(col, Color.WHITE, 0.55f), col, mix(col, Color.BLACK, 0.45f)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        glow.color = col
        glow.alpha = 55
        c.drawCircle(cx, cy, r * 1.55f, glow)
        c.drawCircle(cx, cy, r, core)

        if (mood == Mood.THINKING || mood == Mood.WORKING) {
            arc.color = col
            arc.strokeWidth = s * 0.045f
            val rr = r * 1.4f
            rect.set(cx - rr, cy - rr, cx + rr, cy + rr)
            c.drawArc(rect, ((t / 4) % 360).toFloat(), 100f, false, arc)
        }

        postInvalidateDelayed(if (mood == Mood.IDLE || mood == Mood.SLEEPING) 50L else 33L)
    }
}
