package com.max.assistant

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.sin

class Hud(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(g: Canvas) {
        val t = SystemClock.uptimeMillis() / 1000f
        val s = MaxService.state
        val color = when (s) {
            "LISTENING" -> Color.GREEN; "THINKING" -> Color.YELLOW
            "SPEAKING" -> Color.MAGENTA; "OFFLINE" -> Color.GRAY; else -> Color.CYAN
        }
        val x = width / 2f; val y = height / 2f
        val r = minOf(x, y) * 0.75f
        val speed = if (s == "SAY HEY MAX") 30f else 120f
        p.color = color; p.style = Paint.Style.STROKE
        for (k in 0..2) {
            val q = r * (1f - k * 0.18f)
            p.strokeWidth = 10f - k * 2
            val start = t * speed * (if (k == 1) -1 else 1) + k * 40
            for (j in 0..2) g.drawArc(x - q, y - q, x + q, y + q, start + j * 120, 80f, false, p)
        }
        p.style = Paint.Style.FILL; p.alpha = 60
        g.drawCircle(x, y, r * (0.4f + 0.05f * sin(t * if (s == "SPEAKING") 12f else 2f)), p)
        p.alpha = 255; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.MONOSPACE
        p.textSize = r * 0.22f; g.drawText("MAX", x, y + r * 0.07f, p)
        p.textSize = r * 0.11f; g.drawText(s, x, y + r * 1.22f, p)
        postInvalidateDelayed(33)
    }
}
