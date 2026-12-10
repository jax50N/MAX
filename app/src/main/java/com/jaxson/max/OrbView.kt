package com.jaxson.max

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** Max's face. A rounded black square with eyes and a mouth that change with mood. */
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

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0B0B0F") }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()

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

    private fun eye(c: Canvas, cx: Float, cy: Float, w: Float, h: Float) {
        rect.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        c.drawRoundRect(rect, w / 2, w / 2, fill)
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        val t = SystemClock.uptimeMillis()
        val col = accent()

        rect.set(s * 0.04f, s * 0.04f, s * 0.96f, s * 0.96f)
        c.drawRoundRect(rect, s * 0.28f, s * 0.28f, bg)
        ring.color = col
        ring.strokeWidth = s * 0.04f
        ring.alpha = if (mood == Mood.LISTENING) (170 + 80 * sin(t / 180.0)).toInt() else 220
        c.drawRoundRect(rect, s * 0.28f, s * 0.28f, ring)

        fill.color = col
        line.color = col
        line.strokeWidth = s * 0.055f

        val phase = (t % 3600).toFloat()
        val blink = if (phase < 140f) abs(phase - 70f) / 70f else 1f

        val ex1 = s * 0.33f
        val ex2 = s * 0.67f
        val ey = s * 0.40f
        val ew = s * 0.13f
        var eh = s * 0.20f * blink
        var dx = 0f
        var dy = 0f
        when (mood) {
            Mood.LISTENING -> eh = s * 0.26f * blink
            Mood.THINKING -> {
                dx = sin(t / 350.0).toFloat() * s * 0.05f
                dy = -s * 0.03f
            }
            Mood.WORKING -> eh = s * 0.07f
            Mood.SLEEPING -> eh = s * 0.02f
            else -> {}
        }

        if (mood == Mood.HAPPY) {
            rect.set(ex1 - s * 0.10f, ey - s * 0.07f, ex1 + s * 0.10f, ey + s * 0.09f)
            c.drawArc(rect, 200f, 140f, false, line)
            rect.set(ex2 - s * 0.10f, ey - s * 0.07f, ex2 + s * 0.10f, ey + s * 0.09f)
            c.drawArc(rect, 200f, 140f, false, line)
        } else if (mood == Mood.CONFUSED) {
            eye(c, ex1 + dx, ey + dy, ew, eh * 1.3f)
            eye(c, ex2 + dx, ey + dy, ew, eh * 0.6f)
        } else {
            eye(c, ex1 + dx, ey + dy, ew, eh)
            eye(c, ex2 + dx, ey + dy, ew, eh)
        }

        val mx = s * 0.5f
        val my = s * 0.70f
        if (talking) {
            val open = (0.04f + 0.10f * abs(sin(t / 110.0)).toFloat()) * s
            rect.set(mx - s * 0.10f, my - open / 2, mx + s * 0.10f, my + open / 2)
            c.drawRoundRect(rect, s * 0.05f, s * 0.05f, fill)
        } else {
            when (mood) {
                Mood.LISTENING -> c.drawCircle(mx, my, s * (0.04f + 0.05f * level), line)
                Mood.HAPPY -> {
                    rect.set(mx - s * 0.17f, my - s * 0.14f, mx + s * 0.17f, my + s * 0.08f)
                    c.drawArc(rect, 10f, 160f, false, line)
                }
                Mood.SAD -> {
                    rect.set(mx - s * 0.13f, my - s * 0.02f, mx + s * 0.13f, my + s * 0.18f)
                    c.drawArc(rect, 200f, 140f, false, line)
                }
                Mood.CONFUSED -> c.drawLine(mx - s * 0.12f, my + s * 0.02f, mx + s * 0.12f, my - s * 0.02f, line)
                Mood.THINKING, Mood.WORKING -> c.drawLine(mx - s * 0.09f, my, mx + s * 0.09f, my, line)
                Mood.SLEEPING -> c.drawCircle(mx, my, s * 0.03f, line)
                Mood.IDLE -> {
                    rect.set(mx - s * 0.11f, my - s * 0.08f, mx + s * 0.11f, my + s * 0.05f)
                    c.drawArc(rect, 20f, 140f, false, line)
                }
            }
        }

        postInvalidateDelayed(if (mood == Mood.IDLE || mood == Mood.SLEEPING) 60L else 33L)
    }
}
