package com.jaxson.bubbleai

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Animated emoji-style face. Every feature is a number that glides toward the
 * target pose, so moods morph into each other instead of snapping.
 * Moods: smile grin sad wow think worry love sleep wink angry cool
 */
class FaceRenderer {
    var mood: String = "smile"
        private set

    private val n = 21
    private var cur = pose("smile")
    private var tgt = pose("smile")
    private var lookX = 0f
    private var lookY = 0f
    private var lookTx = 0f
    private var lookTy = 0f
    private var nextLook = 1f
    private var nextBlink = 2f
    private var blinkT = -1f
    private var pop = 0f
    private var clock = 0f
    private var last = 0L
    private var maxDelta = 0f

    private val path = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 2.5f; strokeCap = Paint.Cap.ROUND
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD; textSize = 13f
    }

    // order: eyeW eyeH eyeY spread | browL browR tilt browA | curve mouthW mouthY mouthX open wave
    //        arcL arcR arcDir | heart shades z sweat
    private fun pose(m: String): FloatArray = when (m) {
        "grin" -> floatArrayOf(6f, 7f, 40f, 17f, 0f, 0f, 0f, 0f, 0f, 24f, 60f, 0f, 1f, 0f, 1f, 1f, 1f, 0f, 0f, 0f, 0f)
        "sad" -> floatArrayOf(6f, 6f, 42f, 17f, 0f, 0f, -1f, 1f, -0.8f, 16f, 72f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f)
        "wow" -> floatArrayOf(7f, 9f, 38f, 17f, 3f, 3f, 0f, 1f, 0f, 7f, 64f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f)
        "think" -> floatArrayOf(6f, 6f, 40f, 17f, 0f, 5f, 0f, 1f, 0f, 11f, 70f, 6f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f)
        "worry" -> floatArrayOf(6f, 7f, 41f, 17f, 0f, 0f, -1f, 1f, 0f, 20f, 70f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        "love" -> floatArrayOf(6f, 7f, 40f, 17f, 0f, 0f, 0f, 0f, 0.8f, 18f, 64f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 0f, 0f, 0f)
        "sleep" -> floatArrayOf(6f, 7f, 44f, 17f, 0f, 0f, 0f, 0f, 0f, 6f, 68f, 0f, 0.5f, 0f, 1f, 1f, -1f, 0f, 0f, 1f, 0f)
        "wink" -> floatArrayOf(6f, 7f, 40f, 17f, 0f, 0f, 0f, 0f, 0.7f, 20f, 64f, 0f, 0f, 0f, 0f, 1f, 1f, 0f, 0f, 0f, 0f)
        "angry" -> floatArrayOf(6f, 5f, 42f, 17f, 0f, 0f, 1f, 1f, -0.5f, 18f, 70f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f)
        "talk" -> floatArrayOf(6f, 7f, 40f, 17f, 0f, 0f, 0f, 0f, 0.25f, 14f, 64f, 0f, 0.6f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f)
        "cool" -> floatArrayOf(6f, 7f, 40f, 17f, 0f, 0f, 0f, 0f, 0.5f, 18f, 66f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 0f, 0f)
        else -> floatArrayOf(6f, 7f, 40f, 17f, 0f, 0f, 0f, 0f, 0.6f, 20f, 64f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f)
    }

    fun setMood(m: String) {
        if (m == mood) return
        mood = m
        tgt = pose(m)
        pop = 0.14f
    }

    fun update(now: Long) {
        var dt = if (last == 0L) 0.016f else (now - last) / 1e9f
        last = now
        if (dt > 0.05f) dt = 0.05f
        if (dt < 0f) dt = 0f
        clock += dt

        val k = 1f - exp(-dt * 14f)
        var md = 0f
        for (i in 0 until n) {
            val d = tgt[i] - cur[i]
            cur[i] += d * k
            md = max(md, abs(d))
        }
        maxDelta = md

        // gaze
        if (mood == "think") {
            lookTx = sin(clock * 2.2f) * 4f
            lookTy = -2f
        } else if (mood == "smile" || mood == "sad" || mood == "angry" || mood == "worry") {
            if (clock > nextLook) {
                lookTx = (Math.random().toFloat() - 0.5f) * 6f
                lookTy = (Math.random().toFloat() - 0.5f) * 4f
                nextLook = clock + 1.2f + Math.random().toFloat() * 2.3f
            }
        } else {
            lookTx = 0f
            lookTy = 0f
        }
        val kl = 1f - exp(-dt * 9f)
        lookX += (lookTx - lookX) * kl
        lookY += (lookTy - lookY) * kl

        // blink
        if (blinkT < 0f && clock > nextBlink) blinkT = 0f
        if (blinkT >= 0f) {
            blinkT += dt / 0.16f
            if (blinkT >= 1f) {
                blinkT = -1f
                nextBlink = clock + 2f + Math.random().toFloat() * 3.5f
            }
        }

        pop += (0f - pop) * (1f - exp(-dt * 11f))
    }

    /** true when nothing is moving, so the view can redraw slowly */
    fun settled(): Boolean {
        if (mood == "think" || mood == "love" || mood == "sleep" || mood == "worry" || mood == "talk") return false
        return maxDelta < 0.02f && blinkT < 0f && pop < 0.004f &&
            abs(lookX - lookTx) < 0.05f && abs(lookY - lookTy) < 0.05f
    }

    fun draw(cv: Canvas, r: RectF) {
        cv.save()
        cv.translate(r.left, r.top)
        cv.scale(r.width() / 100f, r.height() / 100f)
        val ps = 1f + pop
        cv.scale(ps, ps, 50f, 50f)
        drawFace(cv)
        cv.restore()
    }

    private fun drawFace(cv: Canvas) {
        val eyeW = cur[0]; val eyeH = cur[1]; val eyeY = cur[2]; val spread = cur[3]
        val bL = cur[4]; val bR = cur[5]; val tilt = cur[6]; val bA = cur[7]
        val curve = cur[8]; val mW = cur[9]; val mY = cur[10]; val mX = cur[11]
        val open = if (mood == "talk") (0.5f + 0.5f * sin(clock * 13f)).coerceIn(0.05f, 1f) * 0.9f else cur[12]
        val wave = cur[13]
        val arcL = cur[14]; val arcR = cur[15]; val dir = cur[16]
        val heart = cur[17]; val shades = cur[18]; val z = cur[19]; val sweat = cur[20]
        val blink = if (blinkT >= 0f) sin(PI.toFloat() * blinkT) else 0f

        // ---- eyes ----
        for (i in 0..1) {
            val side = if (i == 0) -1f else 1f
            val cx = 50f + side * spread + lookX
            val cy = eyeY + lookY
            val arc = if (i == 0) arcL else arcR
            val wN = (1f - max(arc, max(heart, shades))).coerceIn(0f, 1f)
            if (wN > 0.02f) {
                fill.alpha = (wN * 255).toInt()
                val hh = max(1.2f, eyeH * (1f - 0.92f * blink))
                cv.drawRoundRect(cx - eyeW, cy - hh, cx + eyeW, cy + hh, 3.5f, 3.5f, fill)
            }
            if (arc > 0.02f) {
                line.alpha = (arc * 255).toInt()
                path.reset()
                path.moveTo(cx - 8f, cy + dir * 3f)
                path.quadTo(cx, cy - dir * 9f, cx + 8f, cy + dir * 3f)
                cv.drawPath(path, line)
            }
            if (heart > 0.02f) drawHeart(cv, cx, cy, heart)
            if (shades > 0.02f) {
                val a = (shades * 255).toInt()
                fill.alpha = a
                cv.drawRoundRect(cx - 13f, cy - 8f, cx + 13f, cy + 7f, 4f, 4f, fill)
                dark.alpha = a
                cv.drawLine(cx - 6f, cy + 4f, cx + 2f, cy - 5f, dark)
                if (i == 0) {
                    line.alpha = a
                    cv.drawLine(50f - spread + 13f, cy - 3f, 50f + spread - 13f, cy - 3f, line)
                }
            }
        }

        // ---- brows ----
        if (bA > 0.02f) {
            line.alpha = (bA * 255).toInt()
            val oldW = line.strokeWidth
            line.strokeWidth = 4f
            for (i in 0..1) {
                val side = if (i == 0) -1f else 1f
                val bx = 50f + side * spread
                val lift = if (i == 0) bL else bR
                val by = eyeY - eyeH - 9f - lift
                val innerX = bx - side * 8f
                val outerX = bx + side * 8f
                cv.drawLine(outerX, by - tilt * 2.5f, innerX, by + tilt * 5f, line)
            }
            line.strokeWidth = oldW
        }

        // ---- mouth ----
        val mx = 50f + mX
        val ctrl = mY + curve * 28f
        val smooth = 1f - wave
        if (smooth > 0.02f) {
            line.alpha = (smooth * 255).toInt()
            path.reset()
            path.moveTo(mx - mW, mY)
            path.quadTo(mx, ctrl, mx + mW, mY)
            cv.drawPath(path, line)
        }
        if (wave > 0.02f) {
            line.alpha = (wave * 255).toInt()
            path.reset()
            path.moveTo(mx - mW, mY)
            for (k in 0 until 4) {
                val x1 = mx - mW + (2f * mW) * (k + 1) / 4f
                val xc = mx - mW + (2f * mW) * (k + 0.5f) / 4f
                val yc = mY + (if (k % 2 == 0) -6f else 6f) * wave
                path.quadTo(xc, yc, x1, mY)
            }
            cv.drawPath(path, line)
        }
        if (open > 0.03f) {
            fill.alpha = (min(1f, open * 3f) * 255).toInt()
            path.reset()
            path.moveTo(mx - mW, mY)
            path.quadTo(mx, ctrl, mx + mW, mY)
            path.quadTo(mx, ctrl + open * 36f, mx - mW, mY)
            path.close()
            cv.drawPath(path, fill)
        }

        // ---- extras ----
        if (z > 0.02f) {
            for (j in 0..1) {
                val ph = ((clock * 0.5f) + j * 0.5f) % 1f
                txt.alpha = ((1f - ph) * z * 255).toInt()
                cv.drawText("z", 68f + ph * 10f, 30f - ph * 14f, txt)
            }
        }
        if (sweat > 0.02f) {
            val d = ((clock % 1.8f) / 1.8f) * 4f
            fill.alpha = (sweat * 255).toInt()
            path.reset()
            path.moveTo(80f, 18f + d)
            path.quadTo(73f, 29f + d, 80f, 31f + d)
            path.quadTo(87f, 29f + d, 80f, 18f + d)
            path.close()
            cv.drawPath(path, fill)
        }
    }

    private fun drawHeart(cv: Canvas, cx: Float, cy: Float, a: Float) {
        val s = 1f + 0.1f * sin(clock * 6f)
        fill.alpha = (a * 255).toInt()
        path.reset()
        path.moveTo(cx, cy + 8f * s)
        path.cubicTo(cx - 15f * s, cy - 2f * s, cx - 6f * s, cy - 12f * s, cx, cy - 4f * s)
        path.cubicTo(cx + 6f * s, cy - 12f * s, cx + 15f * s, cy - 2f * s, cx, cy + 8f * s)
        path.close()
        cv.drawPath(path, fill)
    }
}
