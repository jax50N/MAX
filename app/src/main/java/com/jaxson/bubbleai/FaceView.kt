package com.jaxson.bubbleai

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.view.View

/** Black rounded-square face. Moods: smile grin sad wow think worry love sleep wink */
class FaceView(c: Context) : View(c) {
    var mood: String = "smile"
        set(v) { field = v; invalidate() }

    private var blink = false
    private val h = Handler(Looper.getMainLooper())

    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0D0D0D.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x77FFFFFF; style = Paint.Style.STROKE; strokeWidth = 2f
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD
    }

    private val blinker = object : Runnable {
        override fun run() {
            blink = true; invalidate()
            h.postDelayed({ blink = false; invalidate() }, 130)
            h.postDelayed(this, 2500L + (Math.random() * 3000).toLong())
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        h.postDelayed(blinker, 2000)
    }

    override fun onDetachedFromWindow() {
        h.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
    }

    override fun onDraw(cv: Canvas) {
        val s = Math.min(width, height) / 100f
        cv.save()
        cv.scale(s, s)
        val r = RectF(3f, 3f, 97f, 97f)
        cv.drawRoundRect(r, 24f, 24f, body)
        cv.drawRoundRect(r, 24f, 24f, ring)
        when (mood) {
            "grin" -> { eyes(cv); grin(cv) }
            "sad" -> { eyes(cv); curve(cv, 32f, 76f, 50f, 60f, 68f, 76f) }
            "wow" -> { eyes(cv); cv.drawRoundRect(43f, 60f, 57f, 80f, 7f, 7f, fill) }
            "think" -> {
                eyes(cv, 3f, -4f)
                cv.drawLine(54f, 24f, 76f, 21f, line)
                cv.drawLine(36f, 70f, 64f, 70f, line)
            }
            "worry" -> {
                eyes(cv)
                val p = Path()
                p.moveTo(28f, 70f)
                p.quadTo(34f, 62f, 40f, 70f)
                p.quadTo(46f, 78f, 52f, 70f)
                p.quadTo(58f, 62f, 64f, 70f)
                p.quadTo(70f, 78f, 72f, 70f)
                cv.drawPath(p, line)
            }
            "love" -> {
                heart(cv, 34f, 42f); heart(cv, 66f, 42f)
                curve(cv, 30f, 64f, 50f, 80f, 70f, 64f)
            }
            "sleep" -> {
                curve(cv, 24f, 44f, 34f, 52f, 44f, 44f)
                curve(cv, 56f, 44f, 66f, 52f, 76f, 44f)
                cv.drawOval(44f, 64f, 56f, 76f, fill)
                txt.textSize = 18f; cv.drawText("z", 60f, 32f, txt)
                txt.textSize = 12f; cv.drawText("z", 76f, 20f, txt)
            }
            "wink" -> {
                eyes(cv, 0f, 0f, true)
                curve(cv, 56f, 46f, 66f, 34f, 76f, 46f)
                curve(cv, 30f, 64f, 50f, 80f, 70f, 64f)
            }
            else -> { eyes(cv); curve(cv, 30f, 64f, 50f, 80f, 70f, 64f) } // smile
        }
        cv.restore()
    }

    private fun eyes(cv: Canvas, dx: Float = 0f, dy: Float = 0f, skipRight: Boolean = false) {
        val hh = if (blink) 2f else 14f
        val xs = floatArrayOf(34f, 66f)
        for (i in 0..1) {
            if (skipRight && i == 1) continue
            val cx = xs[i] + dx
            val cy = 42f + dy
            cv.drawRoundRect(cx - 6f, cy - hh / 2f, cx + 6f, cy + hh / 2f, 3f, 3f, fill)
        }
    }

    private fun curve(cv: Canvas, x1: Float, y1: Float, cx: Float, cy: Float, x2: Float, y2: Float) {
        val p = Path()
        p.moveTo(x1, y1)
        p.quadTo(cx, cy, x2, y2)
        cv.drawPath(p, line)
    }

    private fun grin(cv: Canvas) {
        val p = Path()
        p.moveTo(28f, 60f)
        p.lineTo(72f, 60f)
        p.quadTo(72f, 82f, 50f, 82f)
        p.quadTo(28f, 82f, 28f, 60f)
        p.close()
        cv.drawPath(p, fill)
    }

    private fun heart(cv: Canvas, cx: Float, cy: Float) {
        val p = Path()
        p.moveTo(cx, cy + 8f)
        p.cubicTo(cx - 15f, cy - 2f, cx - 6f, cy - 12f, cx, cy - 4f)
        p.cubicTo(cx + 6f, cy - 12f, cx + 15f, cy - 2f, cx, cy + 8f)
        p.close()
        cv.drawPath(p, fill)
    }
}
