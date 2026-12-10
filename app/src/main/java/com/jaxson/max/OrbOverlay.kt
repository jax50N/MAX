package com.jaxson.max

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max

/** Floating orb + speech caption drawn over every app. Needs the "display over other apps" permission. */
class OrbOverlay(
    private val ctx: Context,
    private val prefs: Prefs,
    private val onTap: () -> Unit
) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val main = Handler(Looper.getMainLooper())
    private val dp = ctx.resources.displayMetrics.density
    private val size = (72 * dp).toInt()
    private val orb = OrbView(ctx)
    private val caption = TextView(ctx)
    private var orbLp: WindowManager.LayoutParams? = null
    private var capLp: WindowManager.LayoutParams? = null
    private var shown = false
    private var working = false
    private var userX = 0
    private var userY = 0
    private val hideCaption = Runnable { caption.visibility = View.GONE }

    private val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

    @Suppress("DEPRECATION")
    private fun screen(): Point {
        val p = Point()
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            p.set(b.width(), b.height())
        } else {
            wm.defaultDisplay.getRealSize(p)
        }
        return p
    }

    private fun statusBar(): Int {
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) ctx.resources.getDimensionPixelSize(id) else (24 * dp).toInt()
    }

    fun show() {
        main.post { doShow() }
    }

    private fun doShow() {
        if (shown) return
        val sc = screen()
        userX = if (prefs.orbX >= 0) prefs.orbX else (sc.x - size) / 2
        userY = if (prefs.orbY >= 0) prefs.orbY else statusBar() + (8 * dp).toInt()

        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags, PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = userX
        lp.y = userY
        orbLp = lp

        caption.setTextColor(Color.WHITE)
        caption.textSize = 14f
        val pad = (10 * dp).toInt()
        caption.setPadding(pad, pad / 2, pad, pad / 2)
        caption.maxWidth = (280 * dp).toInt()
        val bgd = GradientDrawable()
        bgd.setColor(Color.parseColor("#E6101015"))
        bgd.cornerRadius = 16 * dp
        bgd.setStroke((1 * dp).toInt(), Color.parseColor("#33FFFFFF"))
        caption.background = bgd
        caption.visibility = View.GONE

        val cl = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        )
        cl.gravity = Gravity.TOP or Gravity.START
        capLp = cl

        orb.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0
            var sy = 0
            var tx = 0f
            var ty = 0f
            var moved = false

            override fun onTouch(v: View, e: MotionEvent): Boolean {
                val l = orbLp ?: return false
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = l.x; sy = l.y; tx = e.rawX; ty = e.rawY; moved = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (e.rawX - tx).toInt()
                        val dy = (e.rawY - ty).toInt()
                        if (abs(dx) > 10 || abs(dy) > 10) moved = true
                        if (moved && !working) {
                            l.x = sx + dx
                            l.y = sy + dy
                            wm.updateViewLayout(orb, l)
                            placeCaption()
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            onTap()
                        } else if (!working) {
                            userX = l.x
                            userY = l.y
                            prefs.orbX = userX
                            prefs.orbY = userY
                        }
                    }
                }
                return true
            }
        })

        wm.addView(orb, lp)
        wm.addView(caption, cl)
        shown = true
    }

    fun hide() {
        main.post {
            if (shown) {
                try {
                    wm.removeView(orb)
                    wm.removeView(caption)
                } catch (e: Exception) {
                }
                shown = false
            }
            main.removeCallbacksAndMessages(null)
        }
    }

    fun setMood(m: OrbView.Mood) { main.post { orb.mood = m } }
    fun setTalking(t: Boolean) { main.post { orb.talking = t } }
    fun setLevel(rms: Float) { orb.setRms(rms) }

    fun say(text: String, holdMs: Long = 4000) {
        main.post {
            if (!shown) return@post
            caption.text = text
            caption.visibility = View.VISIBLE
            placeCaption()
            main.removeCallbacks(hideCaption)
            main.postDelayed(hideCaption, holdMs)
        }
    }

    fun moveToWork() { main.post { animateTo(true) } }
    fun moveHome() { main.post { animateTo(false) } }

    private fun animateTo(work: Boolean) {
        val lp = orbLp ?: return
        if (!shown || working == work) return
        working = work
        val sc = screen()
        val tx = if (work) (16 * dp).toInt() else userX
        val ty = if (work) sc.y - size - (110 * dp).toInt() else userY
        val fx = lp.x
        val fy = lp.y
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 450
        anim.interpolator = DecelerateInterpolator()
        anim.addUpdateListener { a ->
            val f = a.animatedValue as Float
            lp.x = (fx + (tx - fx) * f).toInt()
            lp.y = (fy + (ty - fy) * f).toInt()
            if (shown) {
                wm.updateViewLayout(orb, lp)
                placeCaption()
            }
        }
        anim.start()
    }

    private fun placeCaption() {
        val ol = orbLp ?: return
        val cl = capLp ?: return
        if (!shown || caption.visibility != View.VISIBLE) return
        val sc = screen()
        caption.measure(
            View.MeasureSpec.makeMeasureSpec(sc.x - (32 * dp).toInt(), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val w = caption.measuredWidth
        val h = caption.measuredHeight
        val gap = (8 * dp).toInt()
        val margin = (8 * dp).toInt()
        val cx = ol.x + size / 2
        val x = (cx - w / 2).coerceIn(margin, max(margin, sc.x - w - margin))
        val below = ol.y + size + gap + h < sc.y - (120 * dp).toInt()
        val y = if (below) ol.y + size + gap else ol.y - gap - h
        cl.x = x
        cl.y = y
        wm.updateViewLayout(caption, cl)
    }
}
