package com.jaxson.bubbleai

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import kotlin.math.sin

/**
 * One view that is both the small floating orb and the big chat card.
 * p = 0 -> small orb at startRect.  p = 1 -> card filling the window, face on top, chat below.
 */
class OrbView(ctx: Context, private val face: FaceRenderer, private val isBubble: Boolean) : FrameLayout(ctx) {

    var p: Float = 0f
        set(v) { field = v; applyWeb(); invalidate() }
    var ringMode: Int = 0            // 0 none, 1 working, 2 attention
        set(v) { field = v; invalidate() }
    val startRect = RectF()
    var onOutside: (() -> Unit)? = null
    var onBack: (() -> Unit)? = null

    private var web: View? = null
    private val dn = ctx.resources.displayMetrics.density
    private val m = 10f * dn
    private var faceSize = 76f * dn
    private var compact = false
    private var maxH = 0
    private var faceAnim: ValueAnimator? = null

    private val bodyP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B0B0B.toInt() }
    private val edgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = 1.5f * dn
    }
    private val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = 2f * dn
    }
    private val scrimP = Paint()
    private val rb = RectF()
    private val re = RectF()
    private val rf = RectF()
    private val rr = RectF()

    init { setWillNotDraw(false) }

    fun addWeb(v: View) {
        web = v
        addView(v, LayoutParams(-1, -1))
        layoutWeb()
        applyWeb()
    }

    private fun applyWeb() {
        val w = web ?: return
        w.alpha = ((p - 0.65f) / 0.35f).coerceIn(0f, 1f)
    }

    private fun layoutWeb() {
        val w = web ?: return
        val lp = w.layoutParams as? LayoutParams ?: return
        val side = (m + 8f * dn).toInt()
        val top = (m + faceSize + 22f * dn).toInt()
        if (lp.topMargin != top || lp.leftMargin != side) {
            lp.setMargins(side, top, side, side)
            w.layoutParams = lp
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (isBubble) {
            val i = 8f * dn
            startRect.set(i, i, w - i, h - i)
            return
        }
        if (h > maxH) maxH = h
        setCompact(h < maxH * 0.78f)   // keyboard is up -> shrink the face header
    }

    private fun setCompact(c: Boolean) {
        if (c == compact) return
        compact = c
        val target = (if (c) 40f else 76f) * dn
        faceAnim?.cancel()
        faceAnim = ValueAnimator.ofFloat(faceSize, target).apply {
            duration = 220
            addUpdateListener {
                faceSize = it.animatedValue as Float
                layoutWeb()
                invalidate()
            }
            start()
        }
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    override fun onDraw(cv: Canvas) {
        super.onDraw(cv)
        face.update(System.nanoTime())
        val w = width.toFloat()
        val h = height.toFloat()
        val q = p

        if (q > 0f) {
            scrimP.color = Color.argb((115 * q).toInt(), 0, 0, 0)
            cv.drawRect(0f, 0f, w, h, scrimP)
        }

        re.set(m, m, w - m, h - m)
        rb.set(
            lerp(startRect.left, re.left, q), lerp(startRect.top, re.top, q),
            lerp(startRect.right, re.right, q), lerp(startRect.bottom, re.bottom, q)
        )
        val rad = lerp(startRect.width() * 0.26f, 30f * dn, q)

        if (ringMode != 0 && q < 0.02f) {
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
        edgeP.alpha = lerp(150f, 70f, q).toInt()
        cv.drawRoundRect(rb, rad, rad, edgeP)

        val fs = faceSize
        val fl = (w - fs) / 2f
        val ft = re.top + 12f * dn
        rf.set(
            lerp(startRect.left, fl, q), lerp(startRect.top, ft, q),
            lerp(startRect.right, fl + fs, q), lerp(startRect.bottom, ft + fs, q)
        )
        face.draw(cv, rf)

        val moving = q > 0.001f && q < 0.999f
        if (!face.settled() || ringMode != 0 || moving) postInvalidateOnAnimation()
        else postInvalidateDelayed(100)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        invalidate()
    }

    override fun dispatchKeyEvent(ev: KeyEvent): Boolean {
        if (!isBubble && ev.keyCode == KeyEvent.KEYCODE_BACK && p > 0.5f) {
            if (ev.action == KeyEvent.ACTION_UP) onBack?.invoke()
            return true
        }
        return super.dispatchKeyEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (isBubble || p < 0.9f) return super.onTouchEvent(ev)
        if (ev.action == MotionEvent.ACTION_UP) {
            re.set(m, m, width - m, height - m)
            if (!re.contains(ev.x, ev.y)) onOutside?.invoke()
        }
        return true
    }
}
