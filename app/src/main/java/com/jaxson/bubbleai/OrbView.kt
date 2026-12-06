package com.jaxson.bubbleai

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.sin

/** The floating orb: a black rounded square with Max's face. This is the whole UI. */
class OrbView(ctx: Context, private val face: FaceRenderer) : View(ctx) {

    var ringMode: Int = 0            // 0 none, 1 working, 2 listening / attention
        set(v) { field = v; invalidate() }

    private val dn = ctx.resources.displayMetrics.density
    private val bodyP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B0B0B.toInt() }
    private val edgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = 1.5f * dn; alpha = 150
    }
    private val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = 2f * dn
    }
    private val rb = RectF()
    private val rr = RectF()

    override fun onDraw(cv: Canvas) {
        super.onDraw(cv)
        face.update(System.nanoTime())
        val i = 8f * dn
        rb.set(i, i, width - i, height - i)
        val rad = rb.width() * 0.26f

        if (ringMode != 0) {
            val tt = (System.nanoTime() / 1e9).toFloat()
            if (ringMode == 2) {
                val ph = (tt * 1.1f) % 1f
                ringP.alpha = ((1f - ph) * 230).toInt()
                val g = ph * 7f * dn
                rr.set(rb.left - g, rb.top - g, rb.right + g, rb.bottom + g)
                cv.drawRoundRect(rr, rad + g, rad + g, ringP)
            } else {
                val s = 0.5f + 0.5f * sin(tt * 3f)
                ringP.alpha = (70 + 110 * s).toInt()
                val g = (2f + 2f * s) * dn
                rr.set(rb.left - g, rb.top - g, rb.right + g, rb.bottom + g)
                cv.drawRoundRect(rr, rad + g, rad + g, ringP)
            }
        }

        cv.drawRoundRect(rb, rad, rad, bodyP)
        cv.drawRoundRect(rb, rad, rad, edgeP)
        face.draw(cv, rb)

        if (!face.settled() || ringMode != 0) postInvalidateOnAnimation() else postInvalidateDelayed(100)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        invalidate()
    }
}
